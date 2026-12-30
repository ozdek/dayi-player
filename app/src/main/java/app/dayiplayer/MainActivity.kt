package app.dayiplayer

import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import app.dayiplayer.data.sync.SyncScheduler
import app.dayiplayer.ui.AppRoot
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.theme.DayiPlayerTheme

/** Older code and the tests know the activity by this name (it is also the default launcher entry, an alias). */
typealias MainActivity = DayiPlayerActivity

/** Android 7 has picture-in-picture on some TVs only and not this call for it: what offers it is hidden there. */
internal val pipSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

class DayiPlayerActivity : ComponentActivity() {

    private val graph get() = (application as DayiPlayerApp).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // GitHub #115 (Huawei): Back at the first screen closed Tiviate while "Keep playing in the background" went on, and
        // coming back built every screen again, which stopped and reloaded the stream. With the sound going on, Back now
        // leaves Tiviate as Home does (Android 12 and later already do so). Added first, so every screen's own Back wins.
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (soundGoesOn()) {
                    moveTaskToBack(true)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
        // TVs stay landscape; phones and tablets turn freely (upright = video and list, sideways = fullscreen).
        if (app.dayiplayer.ui.forcedFormFactor == app.dayiplayer.ui.FormFactor.TV || app.dayiplayer.ui.isTvDevice(this)) {
            requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            app.dayiplayer.ui.phone.Rotation.free(this)
            if (savedInstanceState == null) app.dayiplayer.ui.phone.Rotation.uprightFullscreen.value = false
            // "Turn with the device, even with auto-rotate off" (discussion #69), applied as soon as it changes.
            lifecycleScope.launch {
                graph.settings.settings.map { it.followTilt }.distinctUntilChanged().collect { app.dayiplayer.ui.phone.Rotation.setFollowTilt(this@DayiPlayerActivity, it) }
            }
            lifecycleScope.launch { graph.settings.settings.collect { app.dayiplayer.ui.phone.Rotation.keepUpright = it.menu.fullscreenUpright } }
            // The theme's fullscreen flag (for TVs) hid the status bar on phones too (GitHub #73). AppRoot shows or hides it,
            // following "Show the status bar when the phone is upright": the old flag lost to AppRoot after fullscreen video.
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            // Draw under see-through system bars (the screens keep clear of them); light icons on the dark app.
            enableEdgeToEdge(
                statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            )
            // The screens shrink above the on-screen keyboard instead of being covered by it.
            @Suppress("DEPRECATION")
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        setContent {
            val settings by graph.settings.screenSettings.collectAsState(initial = remember { app.dayiplayer.ui.theme.ThemeMemory.settings(this) })
            // What shows behind the screens for a moment, such as while the app starts or turns.
            androidx.compose.runtime.LaunchedEffect(settings) { app.dayiplayer.ui.theme.ThemeMemory.save(this@DayiPlayerActivity, settings) }
            DayiPlayerTheme(settings) {
                val page = app.dayiplayer.ui.theme.Tokens.Background
                androidx.compose.runtime.LaunchedEffect(page) { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(page.toArgb())) }
                CompositionLocalProvider(LocalGraph provides graph) { AppRoot() }
            }
        }
        HomeChannels.parse(intent?.dataString)?.let { graph.openChannel.value = it }
        HomeChannels.parseTitle(intent?.dataString)?.let { graph.openTitle.value = it }
        // Not again after a restore restarts the screen, nor when Dayi Player is reopened from Recents (Android replays the
        // intent that opened the file there; GitHub #45).
        if (savedInstanceState == null && intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            backupIn(intent)?.let { graph.restoreRequest.value = it }
            app.dayiplayer.data.backup.SyncCode.parse(intent.dataString)?.let { graph.pairRequest.value = it }
            // A sports notification tapped: Sports opens on its game (AppRoot's start reads it).
            intent?.getStringExtra(app.dayiplayer.data.SportsAlertWorker.EXTRA_GAME)?.let { app.dayiplayer.ui.search.SportsMode.pendingGame = it }
        }
        lifecycleScope.launch { lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { graph.deviceSync.watch() } }
        HomeChannels.start(this, graph)
        if (Build.VERSION.SDK_INT >= 33) {
            lifecycleScope.launch {
                graph.settings.settings.first { it.reminders.isNotEmpty() }
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7)
                }
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            graph.settings.settings.first().let { SyncScheduler.schedulePeriodic(this@DayiPlayerActivity, it.updateIntervalHours, it.playlistUpdate.hours) }
            if (app.dayiplayer.data.Follows.decode(graph.settings.settings.first().menu.followedSeries).isNotEmpty()) app.dayiplayer.data.Follows.schedule(this@DayiPlayerActivity, true)
        }
        // Simkl connected: its lists are fetched once a day.
        lifecycleScope.launch(Dispatchers.IO) {
            graph.trackers.connected.map { it.isNotEmpty() }.distinctUntilChanged().collect { app.dayiplayer.data.TrackerWorker.schedule(this@DayiPlayerActivity, it) }
        }
        // Settings → Sports → Sports alerts when Dayı Player is closed: the 15-minute look runs while it, the scores and a followed
        // team are on, and stops when any of them goes (also after a restore, a synced setup or an update).
        lifecycleScope.launch(Dispatchers.IO) {
            graph.settings.settings.map(app.dayiplayer.data.SportsAlertWorker::wanted).distinctUntilChanged()
                .collect { app.dayiplayer.data.SportsAlertWorker.schedule(this@DayiPlayerActivity, it) }
        }
        // Sleep timer fired: playback has stopped; leave the app so the TV can go to sleep.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                graph.player.sleepDue.collect { due -> if (due) { graph.player.consumeSleepDue(); finish() } }
            }
        }
    }

    /**
     * The remote's Back always goes to the app's back handling. Without this, Compose may spend Back
     * on moving focus out of a list (focus "exit"), so Back would not close an open channel list.
     */
    private var longBackFired = false
    private var failsafeFired = false

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) { longBackFired = false; failsafeFired = false }
                    // Held Back (about half a second): straight back to the player.
                    if (!longBackFired && event.eventTime - event.downTime >= LONG_BACK_MS) {
                        longBackFired = true
                        graph.longBack.tryEmit(Unit)
                    }
                    // Held on (5 s): the failsafe of Settings → Remote buttons, the normal keys come back.
                    if (!failsafeFired && event.eventTime - event.downTime >= app.dayiplayer.ui.player.RemoteButtons.FAILSAFE_MS) {
                        failsafeFired = true
                        restoreNormalKeys()
                    }
                }
                KeyEvent.ACTION_UP -> if (!event.isCanceled && !longBackFired) onBackPressedDispatcher.onBackPressed()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun restoreNormalKeys() = lifecycleScope.launch {
        var changed = false
        graph.settings.update { s -> app.dayiplayer.ui.player.RemoteButtons.restoreNormalKeys(s).also { changed = it != s } }
        if (changed) android.widget.Toast.makeText(this@DayiPlayerActivity, app.dayiplayer.ui.t("The remote's normal keys are back"), android.widget.Toast.LENGTH_LONG).show()
    }

    /** Picture-in-picture (16:9); Android 8+, see [pipSupported]. */
    fun enterPip(): Boolean {
        if (!pipSupported) return false
        return runCatching {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }.getOrDefault(false)
    }

    /** "Switch to picture-in-picture on Home": only where the video is in view (fullscreen, the phone's Live screen), only while something plays. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val player = graph.player
        if (player.pipOnHome && player.fullscreenVisible && player.engine.state.value.isPlaying) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        graph.player.inPip.value = isInPictureInPictureMode
    }

    private companion object {
        const val LONG_BACK_MS = 600L
    }

    override fun onDestroy() {
        app.dayiplayer.ui.phone.Rotation.release()
        super.onDestroy()
    }

    /** A backup opened with Dayi Player: a file from a file manager, or the page behind a cloud backup's QR code. */
    private fun backupIn(intent: android.content.Intent?): android.net.Uri? =
        intent?.takeIf { it.action == android.content.Intent.ACTION_VIEW }?.data?.takeIf {
            it.scheme == "content" || it.scheme == "file" || app.dayiplayer.data.backup.CloudBackup.codeIn(it) != null
        }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        HomeChannels.parse(intent.dataString)?.let { graph.openChannel.value = it }
        HomeChannels.parseTitle(intent.dataString)?.let { graph.openTitle.value = it }
        app.dayiplayer.data.backup.SyncCode.parse(intent.dataString)?.let { graph.pairRequest.value = it }
        backupIn(intent)?.let { graph.restoreRequest.value = it }
        intent.getStringExtra(app.dayiplayer.data.SportsAlertWorker.EXTRA_GAME)?.let {
            app.dayiplayer.ui.search.SportsMode.pendingGame = it
            graph.openScreen.tryEmit(app.dayiplayer.ui.Screen.Sports)
        }
    }

    /** "Keep playing in the background" took over when Dayi Player left the screen (see [onPause]). */
    private var playingInBackground = false

    private val onTv get() = app.dayiplayer.ui.forcedFormFactor == app.dayiplayer.ui.FormFactor.TV || app.dayiplayer.ui.isTvDevice(this)

    /** Leaving now would keep the sound going in the background. */
    internal fun soundGoesOn(): Boolean =
        app.dayiplayer.player.BackgroundPlayback.wanted(onTv, graph.player.backgroundPlayback, graph.player.engine.state.value.isPlaying, inPip)

    /** Picture-in-picture came with Android 7; the legacy build runs on 5.1. */
    private val inPip get() = android.os.Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode

    /** The screen is going off with a radio station on: its sound goes on, "Keep playing in the background" or not. */
    private fun radioScreenOff(): Boolean {
        val player = graph.player
        if (!player.isSoundOnly(player.current.value, player.engine.state.value.videoHeight)) return false
        val power = androidx.core.content.ContextCompat.getSystemService(this, android.os.PowerManager::class.java)
        val keyguard = androidx.core.content.ContextCompat.getSystemService(this, android.app.KeyguardManager::class.java)
        return power?.isInteractive == false || keyguard?.isKeyguardLocked == true
    }

    // Started here, while still on screen: Android doesn't let a hidden app start a foreground service.
    override fun onPause() {
        super.onPause()
        val player = graph.player
        if (!isChangingConfigurations && !app.dayiplayer.player.ExternalPlayer.handedOff &&
            app.dayiplayer.player.BackgroundPlayback.wanted(onTv, player.backgroundPlayback, player.engine.state.value.isPlaying, inPip, radioScreenOff())
        ) {
            playingInBackground = runCatching { app.dayiplayer.player.BackgroundPlayback.start(this) }.isSuccess
        }
    }

    override fun onResume() {
        super.onResume()
        app.dayiplayer.player.ExternalPlayer.handedOff = false
        if (playingInBackground) {
            playingInBackground = false
            app.dayiplayer.player.BackgroundPlayback.stop(this)
        }
    }

    override fun onStart() {
        // A sleep timer that ended the sound in the background must not close Dayi Player as it comes back.
        if (playingInBackground) graph.player.consumeSleepDue()
        // Before super.onStart(): the screens' start effects run in it and may tune the channel left playing (#86).
        graph.player.foreground = true
        super.onStart()
        graph.player.resumeVodAfterHidden() // a film stopped by the screen saver comes back paused where it was
        // Settings → Sync: the other devices' changes come in when the app opens.
        graph.deviceSync.auto()
        // Back from the TV's sleep or home screen: an old guide updates as it does when the app starts (upstream, Reddit n8th8n:
        // sync ran on wake, the guide check only at the first start). The first start is AppRoot's.
        if (wasHidden) lifecycleScope.launch {
            val s = graph.settings.settings.first()
            if (graph.playlists.needsStartSync(s.playlistUpdate, s.updateOnStart)) SyncScheduler.syncNow(this@DayiPlayerActivity, atStart = true, delaySec = 45)
        }
    }

    /** The app left the screen at least once since it started (see [onStart]). */
    private var wasHidden = false

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) wasHidden = true
        app.dayiplayer.ui.phone.Rotation.release()
        // Free the provider connection (many accounts allow only one) whenever the app leaves the screen,
        // unless "Keep playing in the background" goes on with it.
        if (!isChangingConfigurations && !playingInBackground) graph.player.onAppHidden()
        if (!isChangingConfigurations) graph.deviceSync.auto(leaving = true)
        // A new app icon picked in Settings: switched once Dayi Player itself leaves the screen (see AppIcons). Not while a
        // file picker, an external player or the installer runs in Dayi Player's task: switching closes the task with them.
        // The pending check first: it is a local read, while asking the system about the task can wait on it.
        if (!isChangingConfigurations && AppIcons.pending(this) != null && dayiPlayerOnTop()) AppIcons.applyPending(this)
    }

    private fun dayiPlayerOnTop(): Boolean = runCatching {
        androidx.core.content.ContextCompat.getSystemService(this, android.app.ActivityManager::class.java)?.appTasks?.firstOrNull()?.taskInfo
            ?.let { if (android.os.Build.VERSION.SDK_INT >= 23) it.topActivity else it.baseIntent.component }?.packageName == packageName
    }.getOrDefault(false)
}
