package app.dayiplayer.data.backup

import org.json.JSONObject
import java.util.TreeMap

/**
 * Two devices' changes since their last sync, put together row by row. What only one side changed (or removed) goes to
 * the other; a row both changed is merged column by column. Each side is compared with what itself had then, not with
 * the other: something a device can't take over (a channel its provider doesn't list) doesn't count as its change.
 */
internal object SyncMerge {
    class Result(val local: SyncSetup, val remote: SyncSetup)

    /** [localBase] and [remoteBase]: both sides after the last sync, or empty for a first one, which keeps what either has. */
    fun merge(local: SyncSetup, remote: SyncSetup, localBase: SyncSetup, remoteBase: SyncSetup): Result {
        val l = local.copy(); val r = remote.copy(); val bl = localBase.copy(); val br = remoteBase.copy()
        // Profiles turned on on one device: what the others have without profiles is that first profile's.
        (r.mainProfile() ?: l.mainProfile())?.let { main -> for (s in listOf(l, r, bl, br)) if (!s.hasProfiles) s.giveMainTo(main) }

        nameGuessed(r, l, bl, br)
        dropGuessed(l, r, bl, br)

        val outL = l.copy(); val outR = r.copy()
        for ((table, column) in OWNERS) {
            mergeTable(table, l, r, bl, br, outL, outR)
            // One side removed a playlist (group, profile) that the other changed meanwhile: it stays, with what was in it.
            for (id in outL.rows[table].orEmpty().keys) {
                if (id !in l.table(table) && id in bl.table(table)) bringBack(column, id.toLong(), l, bl)
                if (id !in r.table(table) && id in br.table(table)) bringBack(column, id.toLong(), r, br)
            }
        }
        for (table in (l.rows.keys + r.rows.keys + bl.rows.keys + br.rows.keys) - OWNERS.keys) mergeTable(table, l, r, bl, br, outL, outR)

        mergeMaps(l.settings, r.settings, bl.settings, br.settings, outL.settings, outR.settings) { a, b, _, _ -> a ?: b }
        for (s in l.entries.keys + r.entries.keys) {
            fun of(x: SyncSetup) = x.entries[s] ?: TreeMap()
            mergeMaps(of(l), of(r), of(bl), of(br), outL.entries.getOrPut(s) { TreeMap() }, outR.entries.getOrPut(s) { TreeMap() }) { a, b, _, _ -> a ?: b }
        }
        for (o in listOf(outL, outR)) {
            o.autoSources.clear(); o.autoSources.putAll(l.autoSources + r.autoSources)
            for (x in listOf(l, r)) for ((t, c) in x.columns) o.columns.getOrPut(t) { sortedSetOf() } += c
            o.tidy()
        }
        return Result(outL, outR)
    }

    /**
     * An older version writes own groups without the playlist of each channel: a member of [r] that only seems to be of the
     * group's own playlist, and is known to be of another one, is that one (not a channel removed there and a new one here).
     */
    private fun nameGuessed(r: SyncSetup, vararg known: SyncSetup) {
        if (r.guessed.isEmpty()) return
        fun same(m: JSONObject) = m.getLong("groupId") to m.getString("stableKey")
        val members = known.flatMap { s -> s.table(MEMBERS).filterKeys { it !in s.guessed }.entries }.associate { it.key to it.value }
        val named = members.values.groupBy(::same)
        val table = r.table(MEMBERS)
        for (k in r.guessed) {
            if (k in members) continue
            val row = table[k] ?: continue
            val real = named[same(row)]?.singleOrNull() ?: continue
            table.remove(k)
            val fixed = JSONObject(row.toString()).put("playlistId", real.getLong("playlistId"))
            table[SyncSetup.key(MEMBERS, fixed)] = fixed
        }
    }

    /**
     * This device was on an older version at the last sync: a member of [l] that was only taken to be of the group's own
     * playlist, and is another one's in [r], goes, and [r]'s is new here.
     */
    private fun dropGuessed(l: SyncSetup, r: SyncSetup, bl: SyncSetup, br: SyncSetup) {
        val theirs = r.table(MEMBERS)
        for (k in l.guessed + bl.guessed) {
            if (k in theirs) continue
            val row = l.table(MEMBERS)[k] ?: continue
            val real = theirs.filter { (_, m) -> m.getLong("groupId") == row.getLong("groupId") && m.getString("stableKey") == row.getString("stableKey") }.keys
            if (real.isEmpty()) continue
            l.table(MEMBERS).remove(k); bl.table(MEMBERS).remove(k)
            for (x in real) if (x !in l.table(MEMBERS)) br.table(MEMBERS).remove(x)
        }
    }

    private const val MEMBERS = "custom_group_member"

    /** The tables others hang on, first, with the column that names them. */
    private val OWNERS = linkedMapOf("playlist" to "playlistId", "custom_group" to "groupId", "profile" to SyncSetup.OWNER)

    private fun bringBack(column: String, id: Long, side: SyncSetup, base: SyncSetup) {
        for ((t, m) in base.rows) if (t !in OWNERS || t == "custom_group") for ((k, row) in m) if (row.has(column) && row.getLong(column) == id) {
            side.table(t).let { if (k !in it) it[k] = row }
            if (t == "custom_group") bringBack("groupId", row.getLong("id"), side, base)
        }
    }

    private fun mergeTable(table: String, l: SyncSetup, r: SyncSetup, bl: SyncSetup, br: SyncSetup, outL: SyncSetup, outR: SyncSetup) =
        mergeMaps(
            l.table(table), r.table(table), bl.table(table), br.table(table), outL.table(table), outR.table(table),
            keepTrying = table == SyncSetup.CHANNELS || table == SyncSetup.LINKS,
        ) { a, b, ba, bb -> both(table, a, b, ba, bb) }

    /** [keepTrying]: what the other side has and this one couldn't take over yet is offered again. */
    private fun mergeMaps(
        l: Map<String, JSONObject>, r: Map<String, JSONObject>, bl: Map<String, JSONObject>, br: Map<String, JSONObject>,
        outL: MutableMap<String, JSONObject>, outR: MutableMap<String, JSONObject>, keepTrying: Boolean = false,
        both: (JSONObject?, JSONObject?, JSONObject?, JSONObject?) -> JSONObject?,
    ) {
        for (k in l.keys + r.keys) {
            val a = l[k]; val b = r[k]
            if (same(a, b)) { outL.put(k, a); outR.put(k, b); continue }
            val here = !same(a, bl[k]); val there = !same(b, br[k])
            val (x, y) = when {
                !here && !there -> if (keepTrying && a == null) b to b else a to b
                !here -> b to b
                !there -> a to a
                else -> both(a, b, bl[k], br[k]).let { it to it }
            }
            outL.put(k, x); outR.put(k, y)
        }
    }

    private fun MutableMap<String, JSONObject>.put(k: String, v: JSONObject?) { if (v == null) remove(k) else this[k] = v }

    fun same(a: JSONObject?, b: JSONObject?) = a === b || (a != null && b != null && SyncEngine.canonical(a) == SyncEngine.canonical(b))

    /** A row both sides changed. Removed on one and changed on the other: the change stays. */
    private fun both(table: String, a: JSONObject?, b: JSONObject?, ba: JSONObject?, bb: JSONObject?): JSONObject? {
        // No row here means "as the provider has it", so showing a channel again is a change like any other.
        val choices = table == SyncSetup.CHANNELS || table == "group_pref"
        if (!choices && (a == null || b == null)) return a ?: b
        when (table) {
            "history" -> {
                val newest = if (b!!.optLong("lastWatchedAt") > a!!.optLong("lastWatchedAt")) b else a
                val x = a.optLong("totalWatchSec"); val y = b.optLong("totalWatchSec")
                val before = (bb ?: ba)?.optLong("totalWatchSec")
                return JSONObject(newest.toString()).put("totalWatchSec", if (before == null) maxOf(x, y) else maxOf(x + y - before, x, y))
            }
            "watch_progress" -> return if (b!!.optLong("updatedAt") > a!!.optLong("updatedAt")) b else a
        }
        val out = JSONObject()
        fun JSONObject?.value(c: String): Any? = this?.opt(c) ?: if (choices && c in FLAGS) 0 else null
        for (c in listOfNotNull(a, b).flatMap { it.keys().asSequence() }.toSet()) {
            val x = a.value(c); val y = b.value(c)
            val here = text(x) != text(ba.value(c))
            (if (here || text(y) == text(bb.value(c))) x else y)?.let { out.put(c, it) }
        }
        if (choices) for (c in listOf("playlistId", "stableKey", "name")) if (!out.has(c) && c != "name") (a ?: b)!!.opt(c)?.let { out.put(c, it) }
        if (table == SyncSetup.CHANNELS) {
            if (out.optInt("renamed") == 0) out.remove("name")
            else if (!out.has("name")) (a?.opt("name") ?: b?.opt("name"))?.let { out.put("name", it) }
            if (out.optInt("hidden") == 0 && out.optInt("renamed") == 0 && listOf("customSort", "epgOverride", "ownNumber").none(out::has)) return null
        } else if (table == "group_pref") {
            if (!out.has("name")) out.put("name", (a ?: b)!!.get("name"))
            if (out.optInt("hidden") == 0 && !out.has("position") && !out.has("displayName")) return null
        }
        return out
    }

    private val FLAGS = setOf("hidden", "renamed")
    private fun text(v: Any?) = v?.toString()
}
