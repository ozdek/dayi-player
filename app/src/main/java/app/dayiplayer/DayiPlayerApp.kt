package app.dayiplayer

import android.app.Application
import app.dayiplayer.ui.images.buildImageLoader
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class DayiPlayerApp : Application(), SingletonImageLoader.Factory {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        // The language table's state is made here, before any screen draws: made first by a background thread (a restore)
        // while a screen was drawing, reading it closed Dayi Player ("created after the snapshot was taken", restore tests).
        app.dayiplayer.ui.I18n.current
        app.dayiplayer.data.Logs.keepCrashes(this)
        app.dayiplayer.data.EventLog.init(this)
        app.dayiplayer.data.MainThreadWatchdog().start()
        noteLastExit()
        noteBoot()
        watchForRestarts()
        graph = AppGraph(this)
        // Owner (0.7.7): useful features on by default, also for earlier installs, once.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { graph.settings.turnOnNewDefaults() }
        // A database SQLite found damaged started again (reports 337 and 483): the playlists saved from it come back.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                app.dayiplayer.data.db.DamageGuard.restoreRescued(this@DayiPlayerApp, app.dayiplayer.data.backup.Backup(graph.db, graph.settings, BuildConfig.VERSION_NAME)) { graph.playlists.syncChannels(it) }
            }
        }
        // A playlist deleted just before Dayı Player was closed: its channels, films and guide go now (the playlist went at once).
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { graph.playlists.deleteLeftovers() } }
        // Problems Dayi Player notices go to the developer when the viewer turned automatic reports on (Settings → About).
        app.dayiplayer.data.EventLog.onProblem = { note ->
            graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                if (graph.settings.settings.first().autoCrashReports) app.dayiplayer.data.Reports.sendProblem(this@DayiPlayerApp, graph.http, note)
            }
        }
        // "Count me in the daily user number" (off by default): one anonymous ping a day.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            while (true) { // a TV app can stay running for days, so it asks again every few hours (it pings at most once a day)
                if (graph.settings.settings.first().dailyCount) app.dayiplayer.data.Reports.pingDaily(this@DayiPlayerApp, graph.http)
                kotlinx.coroutines.delay(6 * 3_600_000L)
            }
        }
        // Playlist files from the phone that outlived their playlist (before deleting it took them along).
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { graph.playlists.removeLeftoverFiles() } }
        // Parental control's "Hide adult films and series": the film and series lists read it from the database. A restored
        // backup empties that, so it's put back whenever the two differ.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.flow.combine(graph.settings.settings.map { it.hideAdult }, graph.db.vod().adultHidden()) { want, has -> want to has }
                .distinctUntilChanged()
                .collect { (want, has) ->
                    if (want != has) runCatching { graph.library.hideAdult(want) }.onFailure { app.dayiplayer.data.EventLog.note("Library", "adult titles not marked: ${it.message}") }
                }
        }
        // 24/7 channels without a logo show the picture of the film or series they are named after.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { app.dayiplayer.ui.components.LibraryLogos.follow(graph.db) }
        // "Logos folder": its pictures are read at start and whenever another folder is picked.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            graph.settings.settings.map { it.logoFolder }.distinctUntilChanged().collect { app.dayiplayer.ui.components.LocalLogos.index(this@DayiPlayerApp, it) }
        }
        // Reports 403 and 404 (Fire TV, 384 MB): Dayı Player ran out of memory and the log didn't say what held it. Once the memory
        // in use passes 80 %, the log says how much and what was going on, once until it falls back.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            var said = false
            var told = false
            var tight = 0
            while (true) {
                kotlinx.coroutines.delay(60_000)
                val rt = Runtime.getRuntime()
                val used = rt.totalMemory() - rt.freeMemory()
                val high = used > rt.maxMemory() / 5 * 4
                // Report 433: pictures are the memory that can go at once; the viewer is told in plain words, once, if it stays
                // nearly full (instead of Dayı Player just closing).
                if (high) runCatching { coil3.SingletonImageLoader.get(this@DayiPlayerApp).memoryCache?.clear() }
                tight = if (used > rt.maxMemory() / 10 * 9) tight + 1 else 0
                if (tight >= 2 && !told) {
                    told = true
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            this@DayiPlayerApp,
                            app.dayiplayer.ui.tf("This device is low on memory (%d MB for apps). Dayı Player freed what it could. Fewer guide sources or a shorter guide (Settings → TV guide) help.", (rt.maxMemory() shr 20).toInt()),
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }
                if (high && !said) {
                    val s = graph.settings.latest
                    val engine = graph.player.engine
                    app.dayiplayer.data.EventLog.note(
                        "Memory", "${used shr 20} of ${rt.maxMemory() shr 20} MB in use; playing=${engine.state.value.isPlaying}, " +
                            "buffered=${kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { runCatching { engine.stats().bufferedMs / 1000 }.getOrNull() }} s, " +
                            "rewind=${s.liveRewind}, buffer=${s.bufferPreset.name}",
                    )
                }
                said = high
            }
        }
    }

    /**
     * Why the run before this one ended (Android 11+): a crash, the system freeing memory, the viewer closing it, and so on.
     * A report about a restarting box can then say whether Dayi Player was running and how it ended (report #48). Once per run.
     */
    private fun noteLastExit() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R) return
        runCatching {
            val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val last = am.getHistoricalProcessExitReasons(packageName, 0, 1).firstOrNull() ?: return
            val prefs = getSharedPreferences("exit_info", MODE_PRIVATE)
            if (prefs.getLong("seen", 0L) == last.timestamp) return
            prefs.edit().putLong("seen", last.timestamp).apply()
            val reason = when (last.reason) {
                android.app.ApplicationExitInfo.REASON_ANR -> "not responding (ANR)"
                android.app.ApplicationExitInfo.REASON_CRASH -> "crash"
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "closed by itself"
                android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "killed for memory"
                android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the viewer"
                android.app.ApplicationExitInfo.REASON_USER_STOPPED -> "stopped by the viewer"
                android.app.ApplicationExitInfo.REASON_SIGNALED -> "killed (signal ${last.status})"
                android.app.ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "a service it needs died"
                android.app.ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission change"
                android.app.ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "too many resources"
                android.app.ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
                android.app.ApplicationExitInfo.REASON_OTHER -> "other"
                else -> "unknown (${last.reason})"
            }
            val whenText = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(last.timestamp))
            val note = "Last run ended $whenText: $reason, was ${importance(last.importance)}" +
                (last.description?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
            app.dayiplayer.data.EventLog.note("App", note)
        }
    }

    /**
     * How long the box has been up and why it last started (Android's own boot reason, e.g. "kernel_panic"), once per run: a
     * restarting box (reports #48, #50, #53) otherwise left nothing to tell a panic from a power cut. Read off the main thread.
     */
    private fun noteBoot() {
        val upMin = android.os.SystemClock.elapsedRealtime() / 60_000
        Thread {
            val reason = runCatching {
                listOf("sys.boot.reason", "ro.boot.bootreason").firstNotNullOfOrNull { key ->
                    val p = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
                    p.inputStream.bufferedReader().use { it.readText() }.trim().takeIf { it.isNotEmpty() }
                }
            }.getOrNull()
            app.dayiplayer.data.EventLog.note("App", "Device up $upMin min" + (reason?.let { ", boot reason: $it" } ?: ""))
        }.apply { isDaemon = true }.start()
    }

    /** Writes down that the device went down while Dayı Player was on screen ([app.dayiplayer.data.RestartWatch]). */
    private fun watchForRestarts() {
        val watch = app.dayiplayer.data.RestartWatch(noBackupFilesDir, {
            android.provider.Settings.Global.getInt(contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0)
        })
        watch.lostAt()?.let { at ->
            val whenText = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(at))
            app.dayiplayer.data.EventLog.noteSaved("App", "The device restarted or lost power while Dayı Player was on screen (last seen $whenText)")
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var showing = 0
            override fun onActivityStarted(activity: android.app.Activity) { if (showing++ == 0) watch.shown() }
            override fun onActivityStopped(activity: android.app.Activity) { if (--showing == 0) watch.gone() }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityResumed(activity: android.app.Activity) {}
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
        // Turned off or restarted from the menu: screens aren't always stopped first, and that is no sudden restart.
        androidx.core.content.ContextCompat.registerReceiver(this, object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
                app.dayiplayer.data.EventLog.noteSaved("App", "The device is turning off or restarting in the usual way")
                watch.gone()
            }
        }, android.content.IntentFilter(android.content.Intent.ACTION_SHUTDOWN), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun importance(i: Int) = when {
        i <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "in the foreground"
        i <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
        i <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "running a service"
        else -> "in the background"
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        app.dayiplayer.ui.components.LogoUrls.init(this)
        return buildImageLoader(this, graph.http)
    }
}
