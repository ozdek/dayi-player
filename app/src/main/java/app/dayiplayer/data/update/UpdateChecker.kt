package app.dayiplayer.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.dayiplayer.data.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException

/** A newer Dayi Player on GitHub Releases. */
data class Release(
    val version: String, val apkUrl: String, val apkSize: Long, val notes: String,
    /** A GitHub pre-release: only for viewers with "Test builds" on. */
    val testBuild: Boolean = false,
) {
    fun offeredTo(testBuilds: Boolean) = !testBuild || testBuilds
}

/** Why an update couldn't be downloaded, as far as the viewer can do something about it. */
enum class DownloadProblem { CERTIFICATE, STORAGE, CONNECTION, OTHER }

/**
 * Updates for sideloaded installs: asks the project's GitHub Releases for the latest version, downloads
 * its APK and hands it to the system installer. Nothing else is sent — just one request to GitHub.
 */
object UpdateChecker {
    const val LATEST_URL = "https://api.github.com/repos/ozdek/dayi-player/releases/latest"
    private const val CHECK_EVERY_MS = 3 * 3_600_000L
    private const val LATER_MS = 24 * 3_600_000L

    const val RELEASES_URL = "https://api.github.com/repos/ozdek/dayi-player/releases?per_page=30"

    /**
     * True when [remote] is newer than [current]. Releases are x.y.z; test builds x.y.z-test.N (GitHub pre-releases), offered
     * only with [testBuilds] ("Test builds" in Settings). A release beats its own test builds.
     */
    fun isNewer(remote: String, current: String, testBuilds: Boolean = false): Boolean {
        val r = parts(remote) ?: return false
        val c = parts(current) ?: return false
        if (r.second != null && !testBuilds) return false
        for (i in 0 until maxOf(r.first.size, c.first.size)) {
            val a = r.first.getOrElse(i) { 0 }
            val b = c.first.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        val rt = r.second
        val ct = c.second
        return when {
            rt == null -> ct != null
            ct == null -> false
            else -> rt > ct
        }
    }

    /** x.y.z → (numbers, null); x.y.z-test.N → (numbers, N); anything else → null. */
    private fun parts(v: String): Pair<List<Int>, Int?>? {
        val m = Regex("""^[vV]?(\d+(?:\.\d+)*)(?:-test\.(\d+))?$""").matchEntire(v.trim()) ?: return null
        return m.groupValues[1].split('.').map { it.toInt() } to m.groupValues[2].takeIf { it.isNotEmpty() }?.toInt()
    }

    /** At most every three hours. A last check in the future (the clock was wrong) doesn't count. */
    fun dueForCheck(enabled: Boolean, lastCheckAt: Long, nowMs: Long): Boolean = enabled && nowMs - lastCheckAt !in 0 until CHECK_EVERY_MS

    /** Offer [remote] unless the viewer said "Later" to exactly that version within the last day. */
    fun shouldOffer(remote: String, current: String, asked: UpdateState, nowMs: Long, testBuilds: Boolean = false): Boolean =
        isNewer(remote, current, testBuilds) &&
            (remote.removePrefix("v") != asked.later?.removePrefix("v") || nowMs - asked.laterAt !in 0 until LATER_MS)

    /** The latest release from GitHub's JSON, or null for drafts, pre-releases or a release without an APK. */
    fun parseLatest(json: String, lite: Boolean = !app.dayiplayer.BuildConfig.VLC, legacy: Boolean = app.dayiplayer.BuildConfig.LEGACY): Release? =
        runCatching { release(JSONObject(json), testBuilds = false, lite, legacy) }.getOrNull()

    /**
     * The highest version in GitHub's list; with [testBuilds], pre-releases count too. The list's own order can't be trusted:
     * GitHub put 0.9.83.9 and .8 before .11 and .10.
     */
    fun parseNewest(json: String, testBuilds: Boolean, lite: Boolean = !app.dayiplayer.BuildConfig.VLC, legacy: Boolean = app.dayiplayer.BuildConfig.LEGACY): Release? = runCatching {
        val list = org.json.JSONArray(json)
        (0 until list.length()).mapNotNull { release(list.getJSONObject(it), testBuilds, lite, legacy) }
            .filter { parts(it.version) != null }
            .reduceOrNull { best, r -> if (isNewer(r.version, best.version, testBuilds = true)) r else best }
    }.getOrNull()

    private fun release(o: JSONObject, testBuilds: Boolean, lite: Boolean, legacy: Boolean): Release? {
        if (o.optBoolean("draft") || (o.optBoolean("prerelease") && !testBuilds)) return null
        val tag = o.getString("tag_name").removePrefix("v")
        val assets = o.optJSONArray("assets") ?: return null
        // The release holds several APKs (F-Droid's, TVphile's, the plain one). Only the plain one updates itself: installing
        // the F-Droid build over it removed "Check for updates" from About (it has no self-update).
        val all = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
        // The legacy build (Android 5.1, Fire OS 5) updates only to the legacy APK: the others need Android 7. No legacy APK, no offer.
        val isLegacy = { a: JSONObject -> a.optString("name").lowercase().contains("legacy") }
        if (legacy && all.none(isLegacy)) return null
        val apks = if (legacy) all.filter(isLegacy) else all.filterNot(isLegacy)
        // Releases up to 0.9.73 had a full APK (libVLC) and a lite one, and each build updates to its own. Later ones have one
        // APK, without libVLC and with no lite name: every build, lite ones too, takes that.
        val own = if (lite && !legacy) apks.filter { it.optString("name").lowercase().contains("lite") } else apks.filterNot { it.optString("name").lowercase().contains("lite") }
        val a = (own.ifEmpty { apks }).let { pool ->
            pool.firstOrNull { val n = it.optString("name").lowercase(); n.startsWith("dayi-player-") && !n.contains("fdroid") }
                ?: pool.firstOrNull { val n = it.optString("name").lowercase(); !n.contains("fdroid") && !n.startsWith("tvphile") }
        } ?: return null
        return Release(tag, a.getString("browser_download_url"), a.optLong("size"), o.optString("body"), testBuild = o.optBoolean("prerelease"))
    }

    /** Reddit (SignificanceWhole512): the check "resets". GitHub answers each address 60 times an hour, shared by all behind one VPN or provider: its release page then, which has no such limit. */
    private const val PAGE_URL = "https://github.com/ozdek/dayi-player/releases/latest"

    /** The release a link to its page names ("…/releases/tag/v1.6.2", where [PAGE_URL] leads); its size and notes aren't known. */
    internal fun fromPage(url: String): Release? {
        val tag = url.substringBefore('?').substringAfter("/releases/tag/", "").takeIf { parts(it) != null } ?: return null
        return Release(tag.removePrefix("v"), "https://github.com/ozdek/dayi-player/releases/download/$tag/Dayi-Player.apk", 0, "")
    }

    suspend fun latest(http: OkHttpClient, testBuilds: Boolean = false): Release? = askApi(http, testBuilds) ?: if (app.dayiplayer.BuildConfig.LEGACY) null else withContext(Dispatchers.IO) {
        runCatching { http.newCall(Request.Builder().url(PAGE_URL).head().build()).execute().use { fromPage(it.request.url.toString()) } }
            .onFailure { app.dayiplayer.data.EventLog.note("Update", "the release page didn't answer either: ${it.javaClass.simpleName}") }.getOrNull()
    }

    private suspend fun askApi(http: OkHttpClient, testBuilds: Boolean): Release? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(if (testBuilds) RELEASES_URL else LATEST_URL).header("Accept", "application/vnd.github+json").build()
            http.newCall(req).execute().use {
                if (!it.isSuccessful) error("HTTP ${it.code}") else if (testBuilds) parseNewest(it.body.string(), testBuilds = true) else parseLatest(it.body.string())
            }
        }.onFailure { app.dayiplayer.data.EventLog.note("Update", "GitHub's list of releases didn't answer: ${it.javaClass.simpleName} ${it.message.orEmpty().take(60)}") }.getOrNull()
    }

    internal fun folder(context: Context) = File(context.cacheDir, "updates")

    private fun apkFile(context: Context, release: Release) = File(folder(context), "Dayi Player-${release.version}.apk")

    /** The APK of [release] from an earlier [download], if it is whole. */
    fun downloaded(context: Context, release: Release): File? =
        apkFile(context, release).takeIf { it.isFile && release.apkSize > 0 && it.length() == release.apkSize }

    /** Downloads the APK into the app's cache; [onProgress] gets 0–100. While [gently], at about 1 MB a second. */
    suspend fun download(context: Context, http: OkHttpClient, release: Release, gently: () -> Boolean = { false }, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val whole = apkFile(context, release)
        val file = File(whole.path + ".part") // only a whole one gets the name that [downloaded] looks for
        // This version's half download stays: it goes on where it stopped.
        folder(context).apply { mkdirs(); listFiles()?.forEach { if (it != file) it.delete() } }
        fetch(http, release, file, gently, onProgress)
        if (!file.renameTo(whole)) throw IOException("Couldn't store the update")
        whole
    }

    /** A connection that breaks goes on where it stopped; five times without a byte more is the end of it. */
    internal suspend fun fetch(http: OkHttpClient, release: Release, file: File, gently: () -> Boolean = { false }, onProgress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        var last = -1
        var tries = 0
        while (true) {
            val have = file.length()
            if (release.apkSize > 0 && have == release.apkSize) return@withContext onProgress(100)
            try {
                val request = Request.Builder().url(release.apkUrl).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
                http.newCall(request).execute().use { resp ->
                    if (resp.code == 416) { // nothing after what is there: not this file, or its size isn't known
                        file.delete()
                        throw IOException("HTTP 416")
                    }
                    check(resp.isSuccessful) { "HTTP ${resp.code}" }
                    // 206: the rest of it. Anything else is the whole file again.
                    var done = if (resp.code == 206) have else 0L
                    val total = release.apkSize.takeIf { it > 0 } ?: resp.body.contentLength().takeIf { it > 0 }?.plus(done) ?: 0
                    resp.body.byteStream().use { input ->
                        java.io.FileOutputStream(file, done > 0).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                                if (pct != last) { last = pct; onProgress(pct) }
                                ensureActive()
                                if (gently()) delay(n / 1000L)
                            }
                        }
                    }
                    check(total <= 0 || done <= total) { "Another file than the release's" }
                    if (total > 0 && done < total) throw IOException("Incomplete download")
                }
                return@withContext
            } catch (e: IOException) {
                ensureActive()
                tries = if (file.length() > have) 1 else tries + 1
                if (tries >= 5) throw e
                delay(1_000L * tries)
            }
        }
    }

    /** What [e], thrown by [download], means. */
    fun problem(e: Throwable): DownloadProblem {
        val causes = generateSequence(e) { it.cause }.take(8).toList()
        return when {
            causes.any { it is CertificateException || it is CertPathValidatorException || it is SSLPeerUnverifiedException } -> DownloadProblem.CERTIFICATE
            causes.any { val m = it.message.orEmpty(); "ENOSPC" in m || "No space left" in m } -> DownloadProblem.STORAGE
            // Files that can't be written are IOExceptions too, but not the connection's fault.
            causes.any { it is FileNotFoundException } -> DownloadProblem.OTHER
            e is IOException -> DownloadProblem.CONNECTION
            else -> DownloadProblem.OTHER
        }
    }

    /**
     * Opens the system installer for [apk]. On Android 8+ the TV first needs "Install unknown apps" for
     * Dayi Player: when it isn't granted yet, that settings page opens instead and this returns false.
     */
    fun install(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val pages = listOf(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), // Fire OS: Developer options → Install unknown apps
                Intent(Settings.ACTION_SETTINGS),
            )
            for (page in pages) {
                if (runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) break
            }
            app.dayiplayer.data.EventLog.note("Update", "Install unknown apps isn't allowed for Dayi Player yet: its settings page opened")
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        // Haier TVs (Android 14, discussion #148, report 270): a file manager answered and only showed folders.
        // The system installer is asked by name; without one, Android chooses as before.
        val named = systemInstaller(context, view)?.let { Intent(view).setComponent(it) }
        if (named == null || runCatching { context.startActivity(named) }.isFailure) context.startActivity(view)
        // The installer's own answer doesn't come back here: where the update stops, the log shows how far it got (report 477).
        app.dayiplayer.data.EventLog.note("Update", "installer opened: ${named?.component?.packageName ?: "Android's choice"}")
        return true
    }

    /** The system's package installer among the apps that open [view], if any. */
    internal fun systemInstaller(context: Context, view: Intent): android.content.ComponentName? =
        context.packageManager.queryIntentActivities(view, 0).map { it.activityInfo }
            .firstOrNull { it.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 && "packageinstaller" in it.packageName }
            ?.let { android.content.ComponentName(it.packageName, it.name) }
}
