package app.dayiplayer.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * A device that syncs with the code: [id] is made up on it, [name] is what it calls itself, [seen] when it last came by,
 * [version] the app's there then (null: 0.9.83, the first with a list, didn't say) and [given] the name a viewer gave it in the list.
 */
data class CloudDevice(val id: String, val name: String, val seen: Long, val version: String? = null, val given: String? = null) {
    val shown get() = given ?: name

    companion object {
        /** The first version that put itself on the list, without saying which it is. */
        const val FIRST_VERSION = "0.9.83"
    }
}

/** This device was taken off the list on another one. */
class SyncRemoved : IOException("This device was removed from sync")

/**
 * Which devices sync, kept inside the encrypted setup, so the server can't read it. Versions that don't know these
 * sections pass them on untouched ([SyncSetup.foreign]), and aren't on the list themselves.
 */
internal class CloudDevices(val listed: List<CloudDevice>, val removed: List<String>) {

    /** Not listed yet, renamed, updated, or listed as seen more than a day ago. */
    fun needs(me: CloudDevice): Boolean {
        val was = listed.firstOrNull { it.id == me.id } ?: return true
        return was.name != me.name || was.version != me.version || me.seen - was.seen !in 0..DAY_MS
    }

    /** [me] keeps the name it was given here. */
    fun with(me: CloudDevice): CloudDevices {
        val given = listed.firstOrNull { it.id == me.id }?.given
        return CloudDevices((listed.filter { it.id != me.id && me.seen - it.seen < KEEP_MS } + me.copy(given = given)).sortedBy { it.shown.lowercase() }, removed)
    }

    /** The device [id] under the name [given]; null: what it calls itself. */
    fun renamed(id: String, given: String?) = CloudDevices(listed.map { if (it.id == id) it.copy(given = given) else it }.sortedBy { it.shown.lowercase() }, removed)

    /** Off the list; [forGood]: that device stops syncing the next time it comes by. */
    fun without(id: String, forGood: Boolean) = CloudDevices(listed.filter { it.id != id }, if (forGood) (removed - id + id).takeLast(KEEP_REMOVED) else removed)

    fun into(setup: String): String = JSONObject(setup)
        .put(DEVICES, JSONArray(listed.map { JSONObject().put("id", it.id).put("name", it.name).put("seen", it.seen) }))
        .put(MORE, JSONObject().apply { for (d in listed) if (d.version != null || d.given != null) put(d.id, JSONObject().putOpt("version", d.version).putOpt("given", d.given)) })
        .put(REMOVED, JSONArray(removed)).toString()

    companion object {
        const val NAME_LENGTH = 40
        private const val DEVICES = "cloudDevices"
        /** What 0.9.83 doesn't know of a device, by its id: it writes the list anew, and would drop this from there. */
        private const val MORE = "cloudDevicesMore"
        private const val REMOVED = "cloudRemoved"
        /** The stores this setup was in under earlier codes: who synced there goes on from that state. */
        private const val FROM = "cloudFrom"
        private const val DAY_MS = 86_400_000L
        /** As long as the server keeps a setup nobody opens. */
        private const val KEEP_MS = 180 * DAY_MS
        private const val KEEP_REMOVED = 50
        private const val KEEP_FROM = 10

        fun of(setup: String): CloudDevices {
            val o = runCatching { JSONObject(setup) }.getOrDefault(JSONObject())
            val devices = o.optJSONArray(DEVICES) ?: JSONArray()
            val more = o.optJSONObject(MORE) ?: JSONObject()
            return CloudDevices(
                (0 until devices.length()).mapNotNull { devices.optJSONObject(it) }.map {
                    val extra = more.optJSONObject(it.optString("id")) ?: JSONObject()
                    CloudDevice(it.optString("id"), it.optString("name"), it.optLong("seen"), extra.optString("version").ifEmpty { null }, extra.optString("given").ifEmpty { null })
                },
                o.optJSONArray(REMOVED).strings(),
            )
        }

        fun from(setup: String): List<String> = JSONObject(setup).optJSONArray(FROM).strings()

        /** [setup] for a new code, after the one that opened [storeId]. */
        fun moved(setup: String, storeId: String): String =
            JSONObject(setup).put(FROM, JSONArray((from(setup) - storeId + storeId).takeLast(KEEP_FROM))).toString()

        private fun JSONArray?.strings() = (0 until (this?.length() ?: 0)).map { this!!.optString(it) }
    }
}

/**
 * The one-time code that adds a device: short, good for one device and ten minutes. The server keeps the pairing code
 * under it, encrypted with a key made from the one-time code, and hands it out once.
 */
class CloudLinks(private val http: OkHttpClient, private val server: String) {

    /** A new one-time code that stands for [pairing]. Throws [NoCloudLinks] on a server that is too old for them. */
    suspend fun offer(pairing: String): String = withContext(Dispatchers.Default) {
        val code = SyncCode.new(length = SyncCode.LINK_LENGTH)
        val keys = keys(code)
        call(request(keys).put(keys.seal(JSONObject().put("code", pairing).toString()).toRequestBody("application/octet-stream".toMediaType())).header("If-None-Match", "*").build()) { r ->
            if (r.code == 404) throw NoCloudLinks()
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        }
        code
    }

    /** The pairing code [code] stands for; null when it was used, ran out or never was. */
    suspend fun take(code: String): String? = withContext(Dispatchers.Default) {
        val keys = keys(code)
        call(request(keys).build()) { r ->
            when {
                r.code == 404 && r.header("Content-Type").orEmpty().startsWith("application/json") -> null
                !r.isSuccessful -> throw IOException("HTTP ${r.code}")
                else -> SyncCode.clean(JSONObject(keys.open(r.body?.bytes() ?: ByteArray(0))).getString("code")).takeIf { it.length == SyncCode.LENGTH }
            }
        }
    }

    suspend fun cancel(code: String): Unit = withContext(Dispatchers.Default) {
        call(request(keys(code)).delete().build()) { r -> if (!r.isSuccessful) throw IOException("HTTP ${r.code}") }
    }

    private fun request(keys: CodeKeys) = Request.Builder().url("$server/v1/link/${keys.name}").header("Authorization", "Bearer ${keys.secret}")

    private suspend fun <T> call(request: Request, use: (okhttp3.Response) -> T): T = withContext(Dispatchers.IO) { http.newCall(request).execute().use(use) }

    companion object {
        /** How long the server keeps one: LINK_MS in sync-relay/src/box.js. */
        const val KEEP_MS = 10 * 60_000L

        /** 50 random bits, stretched: hopeless to try out, all the more in ten minutes. */
        private fun keys(code: String): CodeKeys {
            val spec = PBEKeySpec(code.toCharArray(), "dayiplayer-link-1".toByteArray(), 100_000, 160)
            return CodeKeys(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded, "dayiplayer-link-1")
        }
    }
}

/** The viewer's own server runs a version without one-time codes. */
class NoCloudLinks : IOException("This server has no one-time codes")
