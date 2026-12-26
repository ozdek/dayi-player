package app.dayiplayer.data.update

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import app.dayiplayer.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * The newer version there is, its APK fetched ahead, and when the viewer is asked. [look] runs each time Dayi Player comes to
 * the front. What was found is kept on disk, so the menus' "New version" stays between checks and restarts.
 */
class Updates(
    private val context: Context,
    private val http: OkHttpClient,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val current: String = app.dayiplayer.BuildConfig.VERSION_NAME,
    private val metered: () -> Boolean = { isMetered(context) },
    private val latest: suspend (testBuilds: Boolean) -> Release? = { UpdateChecker.latest(http, it) },
) {
    private val known = MutableStateFlow<Release?>(null)
    /** The newer version, until it is installed. */
    val found: StateFlow<Release?> = known
    private val percent = MutableStateFlow(0)
    /** How far the download is, 0 to 100. */
    val progress: StateFlow<Int> = percent

    private val store = File(context.filesDir, "update.json")
    private var loaded = false
    private var triedAt: Long? = null
    private var fetching: Pair<Release, Deferred<File>>? = null
    /** The version whose download ahead failed: left to the Install button until the next start. */
    private var failed: String? = null
    /** The viewer waits for the download: full speed. Otherwise it leaves room for the channel that is playing. */
    @Volatile private var hurry = false

    /**
     * Checks when a check is due, fetches the APK of a newer version unless the connection is metered, and returns the
     * version to ask the viewer about now, if any.
     */
    suspend fun look(now: Long = System.currentTimeMillis()): Release? {
        val s = settings.settings.first()
        if (!s.checkUpdates) return null
        load()
        val quiet = triedAt?.let { SystemClock.elapsedRealtime() - it < RETRY_MS } ?: false
        if (!quiet && UpdateChecker.dueForCheck(true, s.update.lastCheck, now)) {
            triedAt = SystemClock.elapsedRealtime()
            // No answer (offline): asked again before the three hours are over.
            latest(s.testBuilds)?.let { r ->
                settings.update { it.copy(update = it.update.copy(lastCheck = now)) }
                triedAt = null
                note(r.takeIf { UpdateChecker.isNewer(it.version, current, s.testBuilds) })
            }
        }
        val release = known.value?.takeIf { it.offeredTo(s.testBuilds) } ?: return null
        if (failed != release.version && !metered() && roomFor(release)) {
            try {
                fetch(release).await()
            } catch (e: Exception) {
                coroutineContext.ensureActive() // left the app: the download goes on without us
                Log.w("Dayi Player", "Update download failed", e)
                failed = release.version
            }
        }
        val after = settings.settings.first()
        return release.takeIf { after.checkUpdates && UpdateChecker.shouldOffer(it.version, current, after.update, System.currentTimeMillis().coerceAtLeast(now), after.testBuilds) }
    }

    /** [release] is out and newer (null: there is none). */
    suspend fun note(release: Release?) {
        loaded = true
        known.value = release
        withContext(Dispatchers.IO) {
            runCatching {
                if (release != null) store.writeText(encode(release))
                else {
                    store.delete()
                    UpdateChecker.folder(context).deleteRecursively() // the APK of the version that now runs
                }
            }
        }
    }

    /** "Later", or the question closed: not asked again about [release] for a day. */
    suspend fun later(release: Release, now: Long = System.currentTimeMillis()) =
        settings.update { it.copy(update = it.update.copy(later = release.version, laterAt = now)) }

    /** The APK of [release] when it is already here. */
    fun ready(release: Release): File? = UpdateChecker.downloaded(context, release)

    /** The APK for the Install button: the one fetched ahead, the download under way, or a new one. */
    suspend fun apk(release: Release): File {
        hurry = true
        try {
            return fetch(release).await()
        } finally {
            hurry = false
        }
    }

    /** One download at a time, whoever asks for it. */
    @Synchronized
    private fun fetch(release: Release): Deferred<File> {
        fetching?.let { (r, job) ->
            if (r == release && job.isActive) return job
            job.cancel()
        }
        percent.value = 0
        val job = scope.async(Dispatchers.IO) {
            UpdateChecker.downloaded(context, release) ?: UpdateChecker.download(context, http, release, gently = { !hurry }) { percent.value = it }
        }
        fetching = release to job
        return job
    }

    private suspend fun load() {
        if (loaded) return
        val saved = withContext(Dispatchers.IO) { runCatching { decode(store.readText()) }.getOrNull() }
        if (loaded) return
        // Installed since: nothing newer any more, and its APK can go.
        note(saved?.takeIf { UpdateChecker.isNewer(it.version, current, testBuilds = true) })
    }

    private fun roomFor(release: Release): Boolean = ready(release) != null || context.cacheDir.usableSpace > maxOf(release.apkSize, MIN_APK) * 3

    companion object {
        private const val RETRY_MS = 10 * 60_000L
        private const val MIN_APK = 40L * 1024 * 1024

        /** Mobile data and the like. True without a connection too. */
        private fun isMetered(context: Context): Boolean =
            (context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)?.isActiveNetworkMetered ?: true

        internal fun encode(r: Release): String = JSONObject()
            .put("version", r.version).put("url", r.apkUrl).put("size", r.apkSize).put("notes", r.notes).put("test", r.testBuild).toString()

        internal fun decode(json: String): Release = JSONObject(json).let {
            Release(it.getString("version"), it.getString("url"), it.getLong("size"), it.optString("notes"), it.optBoolean("test"))
        }
    }
}
