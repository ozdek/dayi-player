package app.dayiplayer.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.headersOf
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom

/** Cloudflare refused the viewer's API token, or it opens no account or more than one. */
class CloudflareKeyRefused(message: String) : IOException(message)

/**
 * Puts the sync server (sync-relay/, whose files the app carries) in the viewer's own Cloudflare account, with the same
 * calls as `wrangler deploy`. Done again, it brings a server made earlier up to date and keeps what is on it. The API
 * token is used here only: it is never stored.
 */
class SyncServerSetup(
    private val http: OkHttpClient,
    /** The server's modules by name; [MAIN] is the one Cloudflare starts. */
    private val modules: Map<String, String>,
    private val api: String = "https://api.cloudflare.com/client/v4",
    private val address: (subdomain: String) -> String = { "https://$NAME.$it.workers.dev" },
    private val waitMs: Long = 5_000,
) {
    /** The new server's address, and whether it answers already: a new account's address can take some minutes. */
    data class Ready(val address: String, val answers: Boolean)

    suspend fun install(token: String): Ready = withContext(Dispatchers.IO) {
        val key = token.trim()
        // A header can't hold anything else, and OkHttp would name the token in its complaint.
        if (key.isEmpty() || key.any { it !in '!'..'~' }) throw CloudflareKeyRefused("Not a key")
        val accounts = call(key, "/accounts?per_page=50").getJSONArray("result")
        if (accounts.length() != 1) throw CloudflareKeyRefused("${accounts.length()} accounts")
        val workers = "/accounts/${accounts.getJSONObject(0).getString("id")}/workers"

        call(key, "$workers/scripts/$NAME", "PUT", upload(madeWith(key, workers)))
        val subdomain = subdomain(key, workers)
        val on = JSONObject().put("enabled", true).put("previews_enabled", false).toString().toRequestBody(JSON)
        call(key, "$workers/scripts/$NAME/subdomain", "POST", on)

        val server = address(subdomain)
        repeat(TRIES) {
            if (answers(server)) return@withContext Ready(server, true)
            delay(waitMs)
        }
        Ready(server, false)
    }

    /** The step of [MIGRATIONS] a server made earlier is at; null when there is none yet. */
    private fun madeWith(key: String, workers: String): String? = try {
        call(key, "$workers/services/$NAME").getJSONObject("result").optJSONObject("default_environment")?.optJSONObject("script")?.optString("migration_tag")?.ifEmpty { null }
    } catch (e: Refused) {
        if (e.code in NOT_THERE) null else throw e
    }

    private fun upload(madeWith: String?): RequestBody {
        val metadata = JSONObject().put("main_module", MAIN).put("compatibility_date", COMPATIBILITY_DATE).put(
            "bindings",
            JSONArray()
                .put(JSONObject().put("type", "durable_object_namespace").put("name", "BOXES").put("class_name", "Box"))
                .put(JSONObject().put("type", "durable_object_namespace").put("name", "METER").put("class_name", "Meter"))
                .put(limit("LIMITER", "1011", 60))
                .put(limit("NEW_LIMITER", "1012", 5)),
        )
        val steps = MIGRATIONS.drop(MIGRATIONS.indexOfFirst { it.first == madeWith } + 1)
        if (steps.isNotEmpty()) metadata.put(
            "migrations",
            JSONObject().put("new_tag", steps.last().first)
                .put("steps", JSONArray(steps.map { JSONObject().put("new_sqlite_classes", JSONArray(listOf(it.second))) }))
                .apply { madeWith?.let { put("old_tag", it) } },
        )
        return MultipartBody.Builder().setType(MultipartBody.FORM)
            .addPart(headersOf("Content-Disposition", "form-data; name=\"metadata\""), metadata.toString().toRequestBody(JSON))
            .apply {
                for ((name, code) in modules) addPart(headersOf("Content-Disposition", "form-data; name=\"$name\"; filename=\"$name\""), code.toByteArray().toRequestBody(MODULE))
            }.build()
    }

    private fun limit(name: String, id: String, perMinute: Int) =
        JSONObject().put("type", "ratelimit").put("name", name).put("namespace_id", id).put("simple", JSONObject().put("limit", perMinute).put("period", 60))

    /** The account's own part of its workers.dev addresses; an account that never had a Worker gets one. */
    private fun subdomain(key: String, workers: String): String = try {
        call(key, "$workers/subdomain").getJSONObject("result").getString("subdomain")
    } catch (e: Refused) {
        if (e.code !in NOT_THERE) throw e
        val random = SecureRandom()
        val name = "sync-" + String(CharArray(10) { "abcdefghjkmnpqrstvwxyz23456789".let { a -> a[random.nextInt(a.length)] } })
        call(key, "$workers/subdomain", "PUT", JSONObject().put("subdomain", name).toString().toRequestBody(JSON)).getJSONObject("result").getString("subdomain")
    }

    private fun answers(server: String): Boolean =
        runCatching { http.newCall(Request.Builder().url("$server/status").build()).execute().use { it.isSuccessful } }.getOrDefault(false)

    /** Cloudflare's own words and number for what went wrong. */
    private class Refused(val code: Int, message: String) : IOException(message)

    private fun call(key: String, path: String, method: String = "GET", body: RequestBody? = null): JSONObject {
        val request = Request.Builder().url(api + path).header("Authorization", "Bearer $key").method(method, body).build()
        http.newCall(request).execute().use { r ->
            val answer = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrNull()
            if (r.isSuccessful && answer?.optBoolean("success") == true) return answer
            val error = answer?.optJSONArray("errors")?.optJSONObject(0)
            val message = error?.optString("message")?.ifEmpty { null } ?: "HTTP ${r.code}"
            if (r.code == 401 || r.code == 403 || (path.startsWith("/accounts?") && r.code == 400)) throw CloudflareKeyRefused(message)
            throw Refused(error?.optInt("code") ?: 0, message)
        }
    }

    companion object {
        /** Not our own server's name: the developer, too, can try this without replacing it. */
        const val NAME = "my-dayiplayer-sync"
        const val MAIN = "index.js"
        const val COMPATIBILITY_DATE = "2026-12-01"
        /** As in sync-relay/wrangler.toml: step and the class it adds. */
        val MIGRATIONS = listOf("v1" to "Box", "v2" to "Meter")
        /** Cloudflare's page for a new API token, filled in: it may change Workers and read the account's name, nothing else. */
        val KEY_PAGE = "https://dash.cloudflare.com/profile/api-tokens?permissionGroupKeys=" +
            java.net.URLEncoder.encode("""[{"key":"workers_scripts","type":"edit"},{"key":"account_settings","type":"read"}]""", "UTF-8") +
            "&accountId=*&zoneId=all&name=Dayi%20Player%20sync"
        private const val TRIES = 24
        /** Cloudflare's numbers for a Worker or a workers.dev name that isn't there. */
        private val NOT_THERE = setOf(10007, 10090)
        private val JSON = "application/json".toMediaType()
        private val MODULE = "application/javascript+module".toMediaType()

        /** The files the build takes from sync-relay/src (app/build.gradle.kts). */
        fun modules(context: android.content.Context): Map<String, String> =
            context.assets.list("sync-server").orEmpty().associateWith { name -> context.assets.open("sync-server/$name").bufferedReader().use { it.readText() } }
    }
}
