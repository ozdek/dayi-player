package app.dayiplayer.data.backup

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.TreeMap

/** Where a synced setup is kept: the sync server (encrypted), a folder, WebDAV, the user's own Google Drive, or another device on the Wi-Fi. */
interface SyncStore {
    /** Tells stores apart in [SyncBases]: which setup was last seen there. */
    val id: String
    /** The setup kept there, or null when there is none yet. Throws when it can't be reached. */
    suspend fun read(): String?
    suspend fun write(json: String)
}

/** Another device wrote to the store between this sync's read and its write: read and merge again. */
class SyncStoreChanged : java.io.IOException("Another device synced at the same moment")

/** This device: its setup as a backup-format snapshot, and taking another one. */
interface SyncSide {
    suspend fun snapshot(): String
    suspend fun apply(json: String)
    /** No playlist yet: a new device takes the setup without asking. */
    suspend fun isEmpty(): Boolean
    /** Which of [channels] (playlist id, stable key) this device doesn't have now: a choice missing for them was not undone. */
    suspend fun absent(channels: Set<Pair<Long, String>>): Set<Pair<Long, String>> = emptySet()
}

/** What this device's setup and the store's were after the last sync with each store. */
interface SyncBases {
    suspend fun get(storeId: String): String?
    suspend fun set(storeId: String, state: String)
    /** What versions before 0.9.74 kept instead: a fingerprint of each part ([SyncEngine.parts]), here and there. */
    suspend fun legacy(storeId: String): Pair<String?, String?> = null to null
}

enum class SyncResult { IN_SYNC, SENT, RECEIVED, MERGED, CHOOSE, FAILED }

/** Why a sync failed, in words a viewer can act on (GitHub #92: "check the connection and the login" said nothing). */
enum class SyncProblem { WRONG_CODE, UNREACHABLE, GONE, REMOVED, BUSY, OTHER }

/** The setup these devices shared was deleted from the sync server, or moved to a new code: sending this one's would bring it back. */
class SyncGone : java.io.IOException("The synced setup was deleted")

private val BUSY = Regex("""HTTP (429|5\d\d)\b""")

fun syncProblem(e: Throwable): SyncProblem = when {
    e is SyncGone -> SyncProblem.GONE
    e is SyncRemoved -> SyncProblem.REMOVED
    e.message?.contains("HTTP 403") == true || e.message?.contains("HTTP 401") == true -> SyncProblem.WRONG_CODE
    // Full, over a daily limit (Cloudflare's own is a 429) or down for a moment: nothing here is wrong.
    BUSY.containsMatchIn(e.message.orEmpty()) -> SyncProblem.BUSY
    e is java.net.ConnectException || e is java.net.SocketTimeoutException || e is java.net.NoRouteToHostException ||
        e is java.net.UnknownHostException -> SyncProblem.UNREACHABLE
    else -> SyncProblem.OTHER
}

/** AUTO: what changed on each side; SEND / TAKE / MERGE: the viewer's answer to [SyncResult.CHOOSE] (or a forced direction). */
enum class SyncDirection { AUTO, SEND, TAKE, MERGE }

/**
 * Keeps one setup on several devices. Every playlist, favourite, channel choice and setting is compared on its own with
 * what it was at the last sync ([SyncMerge]): a favourite added on the phone and a channel hidden on the TV both reach
 * both. Never synced and both set up → [SyncResult.CHOOSE].
 */
class SyncEngine(private val side: SyncSide, private val bases: SyncBases) {

    // Off the main thread: the stores read the other device's answer as it arrives, and Android refuses network
    // reads on the main thread ("Sync failed: NetworkOnMainThreadException", GitHub #104).
    suspend fun sync(store: SyncStore, direction: SyncDirection = SyncDirection.AUTO, onFailure: (Throwable) -> Unit = {}): SyncResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                var tries = 0
                while (true) {
                    try { return@runCatching syncHere(store, direction) } catch (e: SyncStoreChanged) { if (++tries >= TRIES) throw e }
                }
                @Suppress("UNREACHABLE_CODE") SyncResult.FAILED
            }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; onFailure(it); SyncResult.FAILED }
        }

    private suspend fun syncHere(store: SyncStore, direction: SyncDirection): SyncResult {
        // The store first: what the viewer changes here while it answers is in the snapshot.
        val remoteJson = store.read()
        val localJson = side.snapshot()
        if (remoteJson == null) {
            if (direction == SyncDirection.TAKE) return SyncResult.FAILED
            store.write(localJson)
            keep(store, SyncIds.match(SyncSetup.parse(localJson), SyncSetup(), null, false), SyncSetup.parse(localJson), SyncSetup.parse(localJson))
            return SyncResult.SENT
        }
        val remote = SyncSetup.parse(remoteJson)
        val base = bases.get(store.id)?.let(::JSONObject)
        val legacy = if (base == null) bases.legacy(store.id) else null to null
        val old = legacy.first != null && legacy.second != null
        val ids = SyncIds.match(SyncSetup.parse(localJson), remote, base?.optJSONObject("ids"), sameIds = old)
        val back = ids.reversed()
        val local = SyncSetup.parse(localJson, ids)

        var baseHere = SyncSetup(); var baseThere = SyncSetup()
        when {
            direction != SyncDirection.AUTO -> Unit
            base != null -> { baseHere = SyncSetup.parse(base.getString("local")); baseThere = SyncSetup.parse(base.getString("remote")) }
            old -> SyncLegacy.bases(localJson, remoteJson, local, remote, legacy.first!!, legacy.second!!).let { (h, t) -> baseHere = h; baseThere = t }
            side.isEmpty() -> baseHere = local
            local.fingerprint() == remote.fingerprint() -> Unit
            else -> return SyncResult.CHOOSE
        }
        keepAbsent(local, baseHere, back)
        val merged = when (direction) {
            SyncDirection.SEND -> SyncMerge.Result(local, local.copy().also { it.passOn(remote) })
            SyncDirection.TAKE -> SyncMerge.Result(remote.copy(), remote)
            else -> SyncMerge.merge(local, remote, baseHere, baseThere)
        }

        val before = local.fingerprint()
        val take = merged.local.fingerprint() != before
        val send = merged.remote.fingerprint() != remote.fingerprint()
        var now = local
        if (take) {
            side.apply(SyncSetup.parse(merged.local.toJson(local.active), back).toJson(back.profile(local.active)))
            now = SyncSetup.parse(side.snapshot(), ids)
        }
        if (send) store.write(merged.remote.toJson(local.active))
        keep(store, ids, now, if (send) merged.remote else remote)
        val received = take && now.fingerprint() != before
        return when {
            received && send -> SyncResult.MERGED
            received -> SyncResult.RECEIVED
            send -> SyncResult.SENT
            else -> SyncResult.IN_SYNC
        }
    }

    /** A hidden or renamed channel its playlist doesn't list right now (or hasn't loaded yet) wasn't shown again by the viewer. */
    private suspend fun keepAbsent(local: SyncSetup, base: SyncSetup, back: SyncIds) {
        val here = local.table(SyncSetup.CHANNELS)
        val gone = base.table(SyncSetup.CHANNELS).filterKeys { it !in here }
        if (gone.isEmpty()) return
        val where = gone.mapValues { (_, r) -> back.playlist(r.getLong("playlistId")) to r.getString("stableKey") }
        val absent = side.absent(where.values.toSet())
        for ((k, c) in where) if (c in absent) here[k] = gone.getValue(k)
    }

    private suspend fun keep(store: SyncStore, ids: SyncIds, local: SyncSetup, remote: SyncSetup) =
        bases.set(store.id, JSONObject().put("ids", ids.toJson()).put("local", local.toJson()).put("remote", remote.toJson()).toString())

    companion object {
        private const val TRIES = 4
        private val HEADER = listOf("app", "format", "version", "createdAt")
        /** Tables that only make sense together (ids pointing at each other) are one part. */
        private val TOGETHER = mapOf(
            "tables.epg_source" to "playlists", "tables.playlist" to "playlists", "autoSources" to "playlists",
            "tables.custom_group_member" to "tables.custom_group", "tables.kids_group" to "tables.profile",
        )

        /** Each table, each setting and each other section of a setup, by name ("tables.favorite", "settings.zoom"). */
        private fun slots(json: String): Map<String, Any?> {
            val o = JSONObject(json)
            val out = sortedMapOf<String, Any?>()
            for (k in o.keys()) {
                if (k in HEADER) continue
                val v = o.opt(k)
                if ((k == "tables" || k == "settings") && v is JSONObject) v.keys().forEach { out["$k.$it"] = v.opt(it) } else out[k] = v
            }
            return out
        }

        /** The setup's parts and a short fingerprint of each, as versions before 0.9.74 kept them. */
        fun parts(json: String): Map<String, String> =
            slots(json).entries.groupBy({ TOGETHER[it.key] ?: it.key }, { it.key + "=" + canonical(it.value) })
                .mapValues { (_, v) -> sha256(v.joinToString("\n")).take(16) }

        internal fun sha256(text: String) =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

        internal fun canonical(v: Any?): String = when (v) {
            is JSONObject -> v.keys().asSequence().sorted().joinToString(",", "{", "}") { JSONObject.quote(it) + ":" + canonical(v.opt(it)) }
            is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { canonical(v.opt(it)) }
            is String -> JSONObject.quote(v)
            null, JSONObject.NULL -> "null"
            else -> v.toString()
        }
    }
}

/**
 * The first sync after an update from a version that merged whole parts: it left only a fingerprint of each part. A part
 * that is still what it was then gives the state both sides had; one that changed on both keeps what either has.
 */
private object SyncLegacy {
    fun bases(localJson: String, remoteJson: String, local: SyncSetup, remote: SyncSetup, hereThen: String, thereThen: String): Pair<SyncSetup, SyncSetup> {
        val l = SyncEngine.parts(localJson); val r = SyncEngine.parts(remoteJson)
        val bl = JSONObject(hereThen); val br = JSONObject(thereThen)
        val here = SyncSetup(); val there = SyncSetup()
        fun part(name: String, copy: (from: SyncSetup, to: SyncSetup) -> Unit) {
            val sameHere = (l[name] ?: "") == bl.optString(name)
            val sameThere = (r[name] ?: "") == br.optString(name)
            if (sameHere) copy(local, here) else if (sameThere) copy(remote, here)
            if (sameThere) copy(remote, there) else if (sameHere) copy(local, there)
        }
        for (t in local.rows.keys + remote.rows.keys) {
            val name = when (t) {
                "playlist", "epg_source" -> "playlists"
                "custom_group_member" -> "tables.custom_group"
                SyncSetup.CHANNELS, SyncSetup.LINKS -> t
                else -> "tables.$t"
            }
            part(name) { from, to -> to.table(t).putAll(from.table(t)) }
        }
        for (k in local.settings.keys + remote.settings.keys) part("settings.$k") { from, to -> from.settings[k]?.let { to.settings[k] = it } }
        for (k in local.entries.keys + remote.entries.keys) part("settings.$k") { from, to -> from.entries[k]?.let { to.entries[k] = TreeMap(it) } }
        here.active = local.active
        there.active = remote.active
        return here to there
    }
}
