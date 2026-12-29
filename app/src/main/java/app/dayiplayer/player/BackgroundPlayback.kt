package app.dayiplayer.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.dayiplayer.R
import app.dayiplayer.DayiPlayerApp
import app.dayiplayer.ui.t
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import android.media.session.PlaybackState as SessionState

/**
 * "Keep playing in the background", and a radio station when the screen goes off (phones and tablets only): while Dayi Player is out of sight the sound goes on in
 * this foreground service, with play/pause and stop in a media notification. The activity starts it while it is
 * still on screen (Android doesn't let a hidden app start one) and stops it when Dayi Player comes back.
 */
class BackgroundPlayback : Service() {

    private val player get() = (application as DayiPlayerApp).graph.player
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaSession? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (session == null) begin()
        when (intent?.action) {
            ACTION_TOGGLE -> player.engine.togglePause()
            ACTION_STOP -> stopAll()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        session = MediaSession(this, app.dayiplayer.APP_NAME).apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (player.engine.state.value.isPaused) player.engine.togglePause() }
                override fun onPause() { if (!player.engine.state.value.isPaused) player.engine.togglePause() }
                override fun onStop() = stopAll()
            })
            isActive = true
        }
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(paused = false, title = player.current.value?.name), type)
        running = true
        scope.launch {
            combine(player.engine.state, player.current) { state, channel -> state to channel?.name }.collect { (state, title) ->
                val song = songOf(state.song, title)
                if (song != artSong) { artSong = song; art = null; fetchArt(song) }
                // Playback ended (Stop, the sleep timer, an error it gave up on): nothing left to keep going.
                if (state.channelKey == null && !state.isBuffering) { stopSelf(); return@collect }
                session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, song ?: title ?: app.dayiplayer.APP_NAME).apply { if (song != null) putString(MediaMetadata.METADATA_KEY_ARTIST, title) }.apply { art?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }.build())
                session?.setPlaybackState(
                    SessionState.Builder()
                        .setActions(SessionState.ACTION_PLAY or SessionState.ACTION_PAUSE or SessionState.ACTION_PLAY_PAUSE or SessionState.ACTION_STOP)
                        .setState(if (state.isPaused) SessionState.STATE_PAUSED else SessionState.STATE_PLAYING, SessionState.PLAYBACK_POSITION_UNKNOWN, if (state.isPaused) 0f else 1f)
                        .build(),
                )
                androidx.core.content.ContextCompat.getSystemService(this@BackgroundPlayback, NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(state.isPaused, title, song))
            }
        }
    }

    /** The cover of the song now playing (shown on the lock screen and in the notification) and the song it belongs to. */
    private var art: android.graphics.Bitmap? = null
    private var artSong: String? = null
    private var artJob: kotlinx.coroutines.Job? = null

    /** Looks the cover up and, if this is still the song on the air, shows it: the notification and the session are made again. */
    private fun fetchArt(song: String?) {
        artJob?.cancel()
        if (song == null) return
        val graph = (application as DayiPlayerApp).graph
        artJob = scope.launch {
            if (!graph.settings.latest.radioCovers) return@launch
            val bitmap = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val url = graph.covers.find(song) ?: return@withContext null
                runCatching {
                    graph.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r ->
                        if (r.isSuccessful) r.body?.bytes()?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) } else null
                    }
                }.getOrNull()
            } ?: return@launch
            if (artSong != song) return@launch
            art = bitmap
            val state = player.engine.state.value
            val title = player.current.value?.name
            session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, song).putString(MediaMetadata.METADATA_KEY_ARTIST, title).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap).build())
            androidx.core.content.ContextCompat.getSystemService(this@BackgroundPlayback, NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(state.isPaused, title, song))
        }
    }

    /** Stop pressed in the notification: playback stops (freeing the provider connection) and so does the service. */
    private fun stopAll() {
        player.onAppHidden(resumeLater = false)
        stopSelf()
    }

    // Icon-based actions need Android 6; Android 5.x (Fire OS 5, the legacy build) takes the resource id.
    @Suppress("DEPRECATION")
    private fun button(icon: Int, label: String, intent: PendingIntent): Notification.Action =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Notification.Action.Builder(Icon.createWithResource(this, icon), label, intent).build()
        else Notification.Action.Builder(icon, label, intent).build()

    private fun notification(paused: Boolean, title: String?, song: String? = null): Notification {
        val manager = androidx.core.content.ContextCompat.getSystemService(this, NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager?.createNotificationChannel(NotificationChannel(CHANNEL, t("Background playback"), NotificationManager.IMPORTANCE_LOW))
        fun action(name: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, BackgroundPlayback::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // The launcher's own intent brings back the running Dayi Player (not a second copy).
        val open = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            ?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setSmallIcon(R.mipmap.ic_launcher_foreground)
            .setContentTitle(title ?: app.dayiplayer.APP_NAME)
            .setContentText(song ?: t("Playing in the background"))
            .setContentIntent(open)
            .apply { art?.let { setLargeIcon(it) } }
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(button(if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause, if (paused) t("Play") else t("Pause"), action(ACTION_TOGGLE, 1)))
            .addAction(button(android.R.drawable.ic_menu_close_clear_cancel, t("Stop"), action(ACTION_STOP, 2)))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 1).also { s -> session?.let { s.setMediaSession(it.sessionToken) } })
            .build()
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        session?.release()
        session = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 7301
        private const val CHANNEL = "background_playback"
        private const val ACTION_TOGGLE = "app.dayiplayer.action.TOGGLE_PAUSE"
        private const val ACTION_STOP = "app.dayiplayer.action.STOP"

        /** The service is up (the sound is going on out of sight). */
        @Volatile var running = false
            private set

        /** Phones and tablets only (TVs lag and error with it), with the setting on, something playing and no picture-in-picture. */
        fun wanted(tv: Boolean, settingOn: Boolean, playing: Boolean, inPip: Boolean, radioScreenOff: Boolean = false): Boolean =
            !tv && (settingOn || radioScreenOff) && playing && !inPip

        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, BackgroundPlayback::class.java))

        fun stop(context: Context) {
            context.stopService(Intent(context, BackgroundPlayback::class.java))
        }
    }
}
