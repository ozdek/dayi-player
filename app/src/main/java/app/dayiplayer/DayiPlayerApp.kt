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
        graph = AppGraph(this)
        // Owner (0.7.7): useful features on by default, also for earlier installs, once.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) { graph.settings.turnOnNewDefaults() }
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
        // "Logos folder": its pictures are read at start and whenever another folder is picked.
        graph.appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            graph.settings.settings.map { it.logoFolder }.distinctUntilChanged().collect { app.dayiplayer.ui.components.LocalLogos.index(this@DayiPlayerApp, it) }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        app.dayiplayer.ui.components.LogoUrls.init(this)
        return buildImageLoader(this, graph.http)
    }
}
