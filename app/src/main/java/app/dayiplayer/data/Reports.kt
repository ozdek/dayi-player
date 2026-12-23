package app.dayiplayer.data

import android.content.Context
import android.os.Build
import app.dayiplayer.BuildConfig
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * "Send a report to the developer" (owner, 4 Dec 2026): the report goes to Dayi Player's relay (report-relay/ in the
 * source), which files it in the developer's private reports repository. Only when the viewer sends it, or turned on
 * automatic crash reports. What it holds: see PRIVACY.md.
 */
object Reports {
    /** The relay; empty until it runs, and then only Send logs (the share sheet) is offered. */
    const val RELAY = "https://dayiplayer-reports.santiyeci.workers.dev"

    /**
     * The relay in use (tests point it at their own server). Unit tests under Robolectric (a "robolectric" device) never
     * get the real one: a problem a test provokes on purpose was filed as a report from CI (14 Dec 2026).
     */
    @Volatile var relay: String = if (runCatching { Build.MANUFACTURER }.getOrNull() == "robolectric") "" else RELAY

    val available: Boolean get() = relay.isNotEmpty()

    /** Sends a [kind] ("report" or "crash") report with the viewer's [note]; the report's number, or an [IOException]. */
    suspend fun send(context: Context, http: OkHttpClient, kind: String, note: String): Int {
        val log = Logs.reportText(context, maxSystemLog = 60_000).takeLast(200_000)
        val number = post(http, relay, kind, note, log, BuildConfig.VERSION_NAME, Build.VERSION.RELEASE, "${Build.MANUFACTURER} ${Build.MODEL}")
        Logs.forgetCrash(context.filesDir)
        EventLog.note("Report", "sent as number $number")
        return number
    }

    /**
     * Something went wrong that Dayi Player noticed itself (a stream it can't decode, a broken search index): with
     * "Send crash and problem reports automatically" on, it goes to the developer, at most one a day per device.
     */
    suspend fun sendProblem(context: Context, http: OkHttpClient, note: String) {
        if (!available || !problemDue(context.filesDir, System.currentTimeMillis())) return
        problemSent(context.filesDir, System.currentTimeMillis()) // before sending: a failing relay isn't asked again and again
        runCatching { send(context, http, "problem", note) }
    }

    internal fun problemDue(dir: java.io.File, nowMs: Long): Boolean =
        java.io.File(dir, LAST_PROBLEM).takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()?.let { nowMs - it >= DAY } ?: true

    internal fun problemSent(dir: java.io.File, nowMs: Long) {
        runCatching { java.io.File(dir, LAST_PROBLEM).writeText(nowMs.toString()) }
    }

    /**
     * "Count me in the daily user number" (opt-in): at most one ping a day to the relay's /ping with a random install
     * number (made here, never from the device) and the version. Nothing else; the relay keeps only a daily hash of it.
     */
    suspend fun pingDaily(context: Context, http: OkHttpClient) {
        val now = System.currentTimeMillis()
        if (!available || !pingDue(context.filesDir, now)) return
        // The first ping of an install (or of an update that brought this): a short notice, once; it can be turned off in Settings → About.
        if (!java.io.File(context.filesDir, INSTALL_ID).exists()) withContext(Dispatchers.Main) {
            runCatching { android.widget.Toast.makeText(context, app.dayiplayer.ui.I18n.t("Dayı Player counts anonymous daily use. Turn it off in Settings → About."), android.widget.Toast.LENGTH_LONG).show() }
        }
        pingSent(context.filesDir, now) // before sending: a failing relay isn't asked again and again
        runCatching { ping(http, relay, installId(context.filesDir), BuildConfig.VERSION_NAME) }
    }

    internal fun pingDue(dir: java.io.File, nowMs: Long): Boolean =
        java.io.File(dir, LAST_PING).takeIf { it.exists() }?.readText()?.trim()?.toLongOrNull()?.let { nowMs - it >= DAY } ?: true

    internal fun pingSent(dir: java.io.File, nowMs: Long) {
        runCatching { java.io.File(dir, LAST_PING).writeText(nowMs.toString()) }
    }

    /** A random number for this install, made on first use. Not in backups' reach of any account; reinstalling makes a new one. */
    internal fun installId(dir: java.io.File): String {
        val file = java.io.File(dir, INSTALL_ID)
        file.takeIf { it.exists() }?.readText()?.trim()?.takeIf { it.length >= 16 }?.let { return it }
        return java.util.UUID.randomUUID().toString().also { runCatching { file.writeText(it) } }
    }

    internal suspend fun ping(http: OkHttpClient, relay: String, id: String, version: String) = withContext(Dispatchers.IO) {
        val body = JSONObject().put("id", id).put("version", version).toString().toRequestBody("application/json".toMediaType())
        http.newCall(Request.Builder().url("$relay/ping").post(body).build()).execute().use { it.body.string() }
    }

    private const val LAST_PING = "last-daily-ping"
    private const val INSTALL_ID = "install-id"
    private const val LAST_PROBLEM = "last-problem-report"
    private const val DAY = 86_400_000L

    internal suspend fun post(
        http: OkHttpClient, relay: String, kind: String, note: String, log: String, version: String, android: String, device: String,
    ): Int = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("kind", kind).put("version", version).put("android", android).put("device", device)
            .put("note", Logs.clean(note).take(2_000)).put("log", log)
            .toString().toRequestBody("application/json".toMediaType())
        http.newCall(Request.Builder().url("$relay/report").post(body).build()).execute().use { response ->
            val text = response.body.string()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (!response.isSuccessful) throw IOException(json?.optString("error")?.takeIf { it.isNotEmpty() } ?: "HTTP ${response.code}")
            json?.optInt("number", 0)?.takeIf { it > 0 } ?: throw IOException("The relay gave no report number")
        }
    }
}
