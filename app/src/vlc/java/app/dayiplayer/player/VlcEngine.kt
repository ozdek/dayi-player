package app.dayiplayer.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.media3.ui.PlayerView
import app.dayiplayer.data.AppSettings
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCUtil

/**
 * libVLC (3.x) as a second player (Settings → Player → Player engine). It plays what ExoPlayer can't: odd transport
 * streams, old codecs, broken playlists. It has no DRM, no live rewind and no quality list; those stay with ExoPlayer.
 * Must be used from the main thread.
 */
class VlcEngine(
    private val context: Context,
    private var settings: AppSettings,
    watchdog: StallWatchdog = StallWatchdog(),
) : PlaybackEngine {

    private data class Request(
        val url: String,
        val headers: Map<String, String>,
        val userAgent: String,
        val channelKey: String,
        /** The stream has played at least once: later errors reconnect to the same link. */
        val played: Boolean = false,
        /** A fixed length that can be moved through (a film), decided when it first plays. */
        val film: Boolean = false,
        val archiveChecked: Boolean = false,
        val startAtMs: Long = 0,
        val alternatives: List<String> = emptyList(),
        val subtitle: ExternalSubtitle? = null,
    )

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    /**
     * libVLC's own calls (set media, play, pause, stop, seek) wait for the previous stream to close, which takes seconds on a
     * stalled connection: on the main thread that froze the app (report #33). They all run on this thread instead, and the
     * main thread reads only what the player's events last said.
     */
    private val control = android.os.HandlerThread("VlcControl").apply { start() }
    private val ctl = Handler(control.looper)
    /** Counts opened streams: a stream asked for while an older one was still opening takes its place. */
    @Volatile private var openGen = 0
    @Volatile private var timeMs = 0L
    @Volatile private var lengthMs = 0L
    @Volatile private var seekable = false
    @Volatile private var videoTrack: IMedia.VideoTrack? = null
    @Volatile private var audioTrack: IMedia.AudioTrack? = null
    @Volatile private var statsNow: IMedia.Stats? = null

    private var request: Request? = null
    private var pausedAtMs: Long? = null
    private var handingOver = false
    private var boundView: PlayerView? = null
    @Volatile private var media: Media? = null
    private var rate = 1f

    var onEnded: (() -> Boolean)? = null
    var onGiveUp: ((PlaybackIssue, String?) -> Boolean)? = null
    var onArchiveIgnored: (() -> Unit)? = null

    @Volatile var archiveSpan: Pair<Long, Long>? = null
    @Volatile var archiveLive: String? = null

    val currentUrl: String? get() = request?.url
    var startCount: Int = 0
        private set

    private val retryRunnable = Runnable { startCurrent(keepPlace = true) }
    private val reconnector: Reconnector = Reconnector(
        watchdog,
        schedule = { delay, issue ->
            _state.update { it.copy(isBuffering = true, retrying = reconnector.attempt, notice = if (issue.longRetry) BUSY_NOTICE else null) }
            main.postDelayed(retryRunnable, delay)
        },
        giveUp = { issue, detail -> gaveUp(issue, detail) },
    )

    internal fun gaveUp(issue: PlaybackIssue, detail: String?) {
        handingOver = true
        openGen++
        ctl.post { runCatching { player.stop() } } // a stalled stream still holds the account's connection
        when {
            onGiveUp?.invoke(issue, detail) != true -> showIssue(issue, detail)
            handingOver -> _state.update { it.copy(isBuffering = true, retrying = 0, notice = null) }
        }
    }

    fun showIssue(issue: PlaybackIssue, detail: String?) {
        handingOver = false
        _state.update {
            it.copy(isBuffering = false, isPlaying = false, issue = issue, issueDetail = detail, error = issue.title, notice = null, retrying = 0)
        }
    }

    private val libVlc: LibVLC = LibVLC(context, vlcOptions(settings))
    private val player: MediaPlayer = MediaPlayer(libVlc).also { it.setEventListener { e -> onEvent(e) } }

    /** Size or sound format still unknown: they are only there once decoded, and libVLC sends no event for that. */
    private fun describeUntilKnown() {
        if (describesLeft <= 0 || request?.played != true || pausedAtMs != null) return
        val a = audioTrack
        if ((videoTrack?.width ?: 0) > 0 && a != null && a.channels > 0) { describesLeft = 0; return }
        describesLeft--
        describeStreams()
    }
    private var describesLeft = 0

    /** When the portal was last told that the box is still here. */
    private var stillHereAtMs = 0L

    private fun isPortal(url: String) = url.startsWith(app.dayiplayer.data.stalker.StalkerLinks.SCHEME + "://")

    private val tick = object : Runnable {
        override fun run() {
            describeUntilKnown()
            if (request != null) attachIfOnScreen() // sound that played on in the background gets its picture back
            if (request != null && pausedAtMs == null) {
                reconnector.onSample(SystemClock.elapsedRealtime(), _state.value.isPlaying, _state.value.isBuffering, timeMs)
                // A portal channel: the box's "still here" every 2 minutes while it plays (the same as for ExoPlayer).
                val playing = request?.url
                if (playing != null && isPortal(playing) && _state.value.isPlaying && SystemClock.elapsedRealtime() - stillHereAtMs >= 120_000) {
                    stillHereAtMs = SystemClock.elapsedRealtime()
                    scope.launch(Dispatchers.IO) { runCatching { app.dayiplayer.data.stalker.StalkerLinks.stillHere(playing) } }
                }
            }
            main.postDelayed(this, 1_000)
        }
    }

    init {
        main.postDelayed(tick, 1_000)
        ctl.post(object : Runnable {
            override fun run() { pollBytes(); statsNow = runCatching { media?.stats }.getOrNull(); ctl.postDelayed(this, 1_000) }
        })
    }

    private fun onEvent(e: MediaPlayer.Event) {
        val r = request ?: return
        when (e.type) {
            MediaPlayer.Event.Opening -> _state.update { it.copy(isBuffering = true) }
            MediaPlayer.Event.Buffering -> {
                val buffering = e.buffering < 100f || handingOver
                _state.update { it.copy(isBuffering = buffering) }
            }
            MediaPlayer.Event.Playing -> onPlaying(r)
            MediaPlayer.Event.Paused -> _state.update { it.copy(isPlaying = false) }
            MediaPlayer.Event.EncounteredError -> {
                app.dayiplayer.data.EventLog.note("Player", "libVLC error on ${app.dayiplayer.data.Logs.archiveForm(r.url)}")
                // A portal's link that never played: its other kind of link, once (libVLC gives no HTTP code to go by).
                if (!r.played && pausedAtMs == null && isPortal(r.url) && app.dayiplayer.data.stalker.StalkerLinks.failed(r.url)) {
                    app.dayiplayer.data.EventLog.note("Stalker", "the link failed (libVLC): trying the other one")
                    startCurrent()
                } else if (pausedAtMs == null) reconnector.onIssue(if (r.played) PlaybackIssue.NO_CONNECTION else PlaybackIssue.UNKNOWN, "libVLC error", played = r.played)
            }
            MediaPlayer.Event.EndReached -> {
                // Live TV never "ends": the provider closed the connection, so reconnect instead of freezing.
                if (pausedAtMs == null && onEnded?.invoke() != true) reconnector.onIssue(PlaybackIssue.NO_CONNECTION, "Stream ended")
            }
            MediaPlayer.Event.TimeChanged -> timeMs = e.timeChanged
            MediaPlayer.Event.SeekableChanged -> seekable = e.seekable
            MediaPlayer.Event.Vout, MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESSelected, MediaPlayer.Event.LengthChanged -> {
                if (e.type == MediaPlayer.Event.LengthChanged) { lengthMs = e.lengthChanged; checkArchiveWindow() }
                describeStreams()
            }
        }
    }

    private fun onPlaying(r: Request) {
        reconnector.onPlaying()
        describesLeft = DESCRIBE_TRIES
        if (!r.played) {
            app.dayiplayer.data.EventLog.note("Player", "Playing ${app.dayiplayer.data.Logs.archiveForm(r.url)} (libVLC)")
            val film = seekable && lengthMs > 0 && archiveSpan == null
            request = r.copy(played = true, film = film)
            if (isPortal(r.url)) app.dayiplayer.data.stalker.StalkerLinks.played(r.url)
        }
        if (rate != 1f) ctl.post { player.setRate(rate) }
        if (subtitleOffsetMs != 0) ctl.post { player.setSpuDelay(subtitleOffsetMs * 1_000L) }
        _state.update { it.copy(isPlaying = true, isBuffering = false, error = null, issue = null, retrying = 0, notice = null) }
        describeStreams()
        checkArchiveWindow()
    }

    /** Picture size, frame rate and sound label once the streams are known (read on the control thread, then shown). */
    private fun describeStreams() {
        val decoding = request?.played == true
        ctl.post {
            keepSubtitlesOff()
            if (!decoding) return@post // nothing is decoded yet: sizes and channels would read as 0
            val v = runCatching { mediaTracks().filterIsInstance<IMedia.VideoTrack>().firstOrNull() }.getOrNull()
            val a = runCatching { audioTrackInfo() }.getOrNull()
            val tracks = runCatching { mediaTracks() }.getOrDefault(emptyList())
            videoTrack = v
            audioTrack = a
            main.post {
                _state.update {
                    it.copy(
                        videoWidth = v?.width?.takeIf { w -> w > 0 } ?: it.videoWidth,
                        videoHeight = v?.height?.takeIf { h -> h > 0 } ?: it.videoHeight,
                        frameRate = v?.let { t -> fps(t) } ?: it.frameRate,
                        audioLabel = a?.let(::audioBadge) ?: it.audioLabel,
                        audioLanguages = tracks.filterIsInstance<IMedia.AudioTrack>().map { t -> t.language },
                        subtitleLanguages = tracks.filter { t -> t.type == IMedia.Track.Type.Text }.map { t -> t.language },
                    )
                }
            }
        }
    }

    /**
     * An archive link whose server answered with live TV (GitHub #31): live streams here have no length. Checked once per link:
     * the next form, or the caller takes over (the same rule as for ExoPlayer).
     */
    private fun checkArchiveWindow() {
        val r = request ?: return
        val span = archiveSpan ?: return
        if (r.archiveChecked || !r.played) return
        request = r.copy(archiveChecked = true)
        val length = lengthMs
        val live = !seekable || length <= 0
        val windowMs = if (live) 0L else length
        // No length at all cannot be told from a short window: only a seekable stream's length is judged.
        if (live || !archiveIgnored(r.url, archiveLive, false, windowMs, androidx.media3.common.C.TIME_UNSET, span.first, span.second, System.currentTimeMillis())) return
        val next = r.alternatives.firstOrNull()
        app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(r.url)}: the server sent live TV, not the archive (libVLC)")
        if (next != null) {
            request = r.copy(url = next, alternatives = r.alternatives.drop(1))
            startCurrent()
        } else {
            onArchiveIgnored?.invoke()
        }
    }

    override fun play(
        url: String, headers: Map<String, String>, userAgent: String, channelKey: String, startAtMs: Long, drm: DrmSpec?, manifestMime: String?,
        alternatives: List<String>, subtitle: ExternalSubtitle?, quick: Boolean,
    ) {
        main.removeCallbacks(retryRunnable)
        request = Request(url, headers, userAgent, channelKey, startAtMs = startAtMs, alternatives = alternatives, subtitle = subtitle)
        subsChosen = subtitle != null // a film's downloaded subtitle file is shown; everything else starts from the settings
        reconnector.reset()
        reconnector.quick = quick
        pausedAtMs = null
        rate = 1f
        timeMs = 0; lengthMs = 0; seekable = false; videoTrack = null; audioTrack = null
        _state.value = PlaybackState(channelKey = channelKey, isBuffering = true)
        startCurrent()
    }

    private fun isFilm(): Boolean = request?.film == true || archiveSpan != null

    private fun startCurrent(keepPlace: Boolean = false) {
        val r = request ?: return
        handingOver = false
        val place = if (keepPlace && isFilm()) timeMs.takeIf { it > 0 } else r.startAtMs.takeIf { it > 0 && !r.played }
        startCount++
        attachIfOnScreen()
        main.removeCallbacks(retryRunnable)
        reconnector.onStarted()
        val stalker = isPortal(r.url)
        if (stalker) {
            // A portal channel's link is asked for at every (re)connect, off the main thread.
            val started = startCount
            scope.launch(Dispatchers.IO) {
                val resolved = app.dayiplayer.data.stalker.StalkerLinks.resolve(r.url)
                val extra = app.dayiplayer.data.stalker.StalkerLinks.headers(r.url)
                kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                    if (startCount != started || request == null) return@withContext
                    if (resolved == null) showIssue(PlaybackIssue.CHANNEL_UNAVAILABLE, "The portal gave no link for this channel")
                    else open(r, resolved, r.headers + extra, place)
                }
            }
        } else {
            open(r, UdpProxy.rewrite(r.url, settings.udpProxy), r.headers, place)
        }
    }

    private fun open(r: Request, url: String, headers: Map<String, String>, place: Long?) {
        val gen = ++openGen
        val paused = pausedAtMs != null
        val caching = cachingMs()
        val settingsNow = settings
        ctl.post {
            if (gen != openGen) return@post // another stream was asked for meanwhile
            val m = Media(libVlc, Uri.parse(url))
            m.addOption(":http-user-agent=${r.userAgent}")
            headers.entries.firstOrNull { it.key.equals("Referer", ignoreCase = true) }?.let { m.addOption(":http-referrer=${it.value}") }
            m.addOption(":network-caching=$caching")
            m.addOption(":live-caching=$caching")
            if (settingsNow.audioOffsetMs != 0) m.addOption(":audio-desync=${settingsNow.audioOffsetMs}")
            if (place != null && place > 0) m.addOption(":start-time=${place / 1000.0}")
            m.setHWDecoderEnabled(!settingsNow.preferSoftwareDecoder, false)
            r.subtitle?.let { s -> m.addSlave(IMedia.Slave(IMedia.Slave.Type.Subtitle, 4, Uri.fromFile(java.io.File(s.path)).toString())) }
            // A radio's song: libVLC reports it as the media's "now playing" (the stream's ICY title).
            m.setEventListener { ev ->
                if (ev.type == IMedia.Event.MetaChanged && media === m) {
                    val song = (m.getMeta(IMedia.Meta.NowPlaying) ?: m.getMeta(IMedia.Meta.Title))?.trim()?.takeIf { it.isNotEmpty() }
                    _state.update { if (it.song == song) it else it.copy(song = song) }
                }
            }
            val old = media
            media = m
            lastRead = 0
            player.setMedia(m) // waits for the old stream to close: here, not on the main thread
            old?.release()
            if (gen != openGen) return@post
            player.play()
            if (paused) player.pause()
        }
    }

    /** What VLC gathers before it shows a picture: as long as ExoPlayer waits, and no less than VLC's own default of 1 s. */
    private fun cachingMs(): Int = settings.bufferPreset.startMs.coerceAtLeast(1_000)

    override fun togglePause() {
        if (request == null) return
        val paused = pausedAtMs
        if (paused == null) {
            ctl.post { player.pause() }
            pausedAtMs = SystemClock.elapsedRealtime()
            _state.update { it.copy(isPaused = true, isPlaying = false) }
        } else {
            pausedAtMs = null
            _state.update { it.copy(isPaused = false) }
            // A long pause on live TV: rejoin the live edge with a fresh connection.
            if (!isFilm() && SystemClock.elapsedRealtime() - paused > LIVE_REJOIN_MS) startCurrent() else ctl.post { player.play() }
        }
    }

    fun updateUrl(channelKey: String, url: String) {
        val r = request ?: return
        if (r.channelKey != channelKey || r.url == url) return
        request = r.copy(url = url)
    }

    fun goLive() {
        if (request == null) return
        pausedAtMs = null
        _state.update { it.copy(isPaused = false) }
        startCurrent()
    }

    override fun retryNow() {
        request = request?.copy(played = false)
        reconnector.reset()
        _state.update { it.copy(error = null, issue = null, issueDetail = null, isBuffering = true) }
        startCurrent(keepPlace = true)
    }

    override fun seekInfo(): SeekInfo? {
        val r = request ?: return null
        archiveSpan?.let { span ->
            val total = (span.second - span.first).coerceAtLeast(1L)
            return SeekInfo(timeMs.coerceIn(0, total), total, live = false)
        }
        if (!r.played || !seekable) return null
        val length = lengthMs
        if (length <= 0) return null
        return SeekInfo(timeMs.coerceIn(0, length), length, live = false)
    }

    override fun seekTo(positionMs: Long) {
        val info = seekInfo() ?: return
        val target = positionMs.coerceIn(0, info.durationMs)
        if (archiveSpan != null) app.dayiplayer.data.EventLog.note("Player", "Archive seek ${info.positionMs / 1000}s → ${target / 1000}s of ${info.durationMs / 1000}s (libVLC)")
        timeMs = target
        ctl.post { player.setTime(target) }
    }

    override fun seekBy(deltaMs: Long) {
        seekInfo()?.let { seekTo(it.positionMs + deltaMs) }
    }

    override fun setSpeed(speed: Float) {
        rate = speed
        ctl.post { player.setRate(speed) }
    }

    @Volatile override var subtitleOffsetMs: Int = 0
        private set

    override fun setSubtitleOffsetMs(offsetMs: Int) {
        if (offsetMs == subtitleOffsetMs) return
        subtitleOffsetMs = offsetMs
        ctl.post { player.setSpuDelay(offsetMs * 1_000L) }
    }

    override val speed: Float get() = rate

    override fun stop() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { stop() }; return }
        main.removeCallbacks(retryRunnable)
        request = null
        pausedAtMs = null
        handingOver = false
        openGen++
        ctl.post { runCatching { player.stop() } }
        _state.value = PlaybackState()
    }

    override fun release() {
        main.removeCallbacksAndMessages(null)
        openGen++
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        unbind()
        ctl.post {
            runCatching {
                player.setEventListener(null)
                player.stop()
                player.release()
                media?.release()
                libVlc.release()
            }
            media = null
            control.quitSafely()
        }
    }

    fun reconfigure(newSettings: AppSettings) {
        settings = newSettings
    }

    // -- Tracks -----------------------------------------------------------------------------------------------------

    private fun mediaTracks(): List<IMedia.Track> {
        val m = media ?: return emptyList()
        VlcTrackCache.clear(m)
        return (0 until m.trackCount).mapNotNull { runCatching { m.getTrack(it) }.getOrNull() }
    }

    private fun audioTrackInfo(): IMedia.AudioTrack? {
        val id = player.audioTrack
        val tracks = mediaTracks().filterIsInstance<IMedia.AudioTrack>()
        return tracks.firstOrNull { it.id == id } ?: tracks.firstOrNull()
    }

    private fun options(descriptions: Array<MediaPlayer.TrackDescription>?, selectedId: Int, type: Int): List<TrackOption> {
        val info = mediaTracks().filter { it.type == type }
        return descriptions.orEmpty().filter { it.id >= 0 }.map { d ->
            TrackOption(d.id, 0, d.name.orEmpty().ifBlank { "Track ${d.id}" }, d.id == selectedId, info.firstOrNull { it.id == d.id }?.language?.takeIf { it != "und" })
        }
    }

    override fun audioTracks(): List<TrackOption> = options(player.audioTracks, player.audioTrack, IMedia.Track.Type.Audio)
    override fun textTracks(): List<TrackOption> = options(player.spuTracks, player.spuTrack, IMedia.Track.Type.Text)

    /** libVLC picks the variant of an adaptive stream by itself: no quality list. */
    override fun videoTracks(): List<TrackOption> = emptyList()
    override fun selectVideo(option: TrackOption?) {}
    fun isAutoQuality(): Boolean = true

    override fun selectAudio(option: TrackOption) {
        app.dayiplayer.data.EventLog.note("Player", "Audio picked: ${option.label} (libVLC)")
        ctl.post { player.setAudioTrack(option.groupIndex); describeStreams() }
    }

    override fun selectText(option: TrackOption?) {
        subsChosen = option != null
        ctl.post { player.setSpuTrack(option?.groupIndex ?: -1) }
    }

    /**
     * libVLC switches on a subtitle track by itself (a default-flagged one, DVB, closed captions) and again whenever a new one
     * shows up in the stream, so "subtitles off" never held. Like ExoPlayer: off unless "for all channels" is on or the viewer
     * picked a track for this stream. Runs on the control thread.
     */
    @Volatile private var subsChosen = false

    private fun keepSubtitlesOff() {
        if (subsChosen || settings.subtitlesForAll) return
        if (runCatching { player.spuTrack }.getOrNull().let { it != null && it >= 0 }) runCatching { player.setSpuTrack(-1) }
    }

    // -- Stats ------------------------------------------------------------------------------------------------------

    private var lastRead = 0
    @Volatile private var loaded = 0L

    /** libVLC counts bytes in an Int that restarts with each media: the app keeps the running total (read on the control thread). */
    private fun pollBytes() {
        val s = runCatching { media?.stats }.getOrNull() ?: return
        val now = s.readBytes
        loaded += if (now >= lastRead) now - lastRead else now
        lastRead = now
    }

    override fun networkBytes(): Long = loaded

    override fun stats(): PlaybackStats {
        val v = videoTrack
        val a = audioTrack
        val s = statsNow
        return PlaybackStats(
            videoCodec = v?.let { codecName(it) },
            width = v?.width?.takeIf { it > 0 } ?: 0,
            height = v?.height?.takeIf { it > 0 } ?: 0,
            frameRate = v?.let { fps(it) } ?: _state.value.frameRate,
            videoBitrate = v?.bitrate?.takeIf { it > 0 },
            audioCodec = a?.let { codecName(it) },
            audioChannels = a?.channels?.takeIf { it > 0 } ?: 0,
            sampleRate = a?.rate?.takeIf { it > 0 } ?: 0,
            droppedFrames = s?.lostPictures ?: 0,
            // libVLC's input rate is bytes per millisecond-ish; ×8000 reads as kbit/s (what its own stats window shows).
            bandwidthKbps = ((s?.inputBitrate ?: 0f) * 8000).toLong(),
            decoder = if (settings.preferSoftwareDecoder) "libVLC (software)" else "libVLC (hardware if available)",
        )
    }

    // -- Picture ----------------------------------------------------------------------------------------------------

    /** The video goes into the surface of the screen's PlayerView (its ExoPlayer is detached): same sizing and zoom as ExoPlayer's. */
    override fun bindView(view: PlayerView) {
        if (boundView === view && player.vlcVout.areViewsAttached()) return
        unbind()
        boundView = view
        (view.videoSurfaceView as? SurfaceView)?.holder?.addCallback(surfaceBack)
        attach(view)
    }

    /**
     * libVLC lets go of the surface when the app leaves the screen, and never takes it back by itself: the sound came back
     * without a picture. ExoPlayer's view follows its surface; this does the same for libVLC.
     */
    private val surfaceBack = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            boundView?.let { if (!player.vlcVout.areViewsAttached()) attach(it) }
        }
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
        override fun surfaceDestroyed(holder: SurfaceHolder) {}
    }

    /**
     * Before a stream opens, and back on screen: with the view attached libVLC waits for its surface, and opens the picture
     * on it. Only while the app is on screen: playing on in the background there is no surface to wait for.
     */
    private fun attachIfOnScreen() {
        val view = boundView ?: return
        if (player.vlcVout.areViewsAttached() || !view.isAttachedToWindow) return
        if (view.findViewTreeLifecycleOwner()?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true) attach(view)
    }

    private fun attach(view: PlayerView) {
        view.player = null
        // The PlayerView's shutter would cover a picture it knows nothing about.
        view.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_shutter)?.visibility = android.view.View.GONE
        val surface = view.videoSurfaceView
        val vout = player.vlcVout
        when (surface) {
            is SurfaceView -> vout.setVideoView(surface)
            is TextureView -> vout.setVideoView(surface)
            else -> return
        }
        vout.attachViews()
    }

    /** Lets go of the screen's surface (when ExoPlayer takes the picture back, or at the end). */
    fun unbind() {
        runCatching { if (player.vlcVout.areViewsAttached()) player.vlcVout.detachViews() }
        (boundView?.videoSurfaceView as? SurfaceView)?.holder?.removeCallback(surfaceBack)
        boundView = null
    }

    private fun fps(t: IMedia.VideoTrack): Float? = if (t.frameRateNum > 0 && t.frameRateDen > 0) t.frameRateNum.toFloat() / t.frameRateDen else null

    private fun codecName(t: IMedia.Track): String = (t.codec?.takeIf { it.isNotBlank() } ?: t.originalCodec ?: "?").uppercase(Locale.ROOT)

    private fun audioBadge(a: IMedia.AudioTrack): String? {
        val channels = when (a.channels) { 1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; 0 -> null; else -> "${a.channels}ch" }
        val codec = when (a.codec?.lowercase(Locale.ROOT)) {
            "mp4a" -> "AAC"; "a52 ", "ac3", "a52" -> "Dolby Digital"; "eac3" -> "Dolby Digital+"; "dts", "dtsh" -> "DTS"; "mpga", "mp3" -> "MP3"; "mp2" -> "MP2"; "opus" -> "Opus"
            else -> a.codec?.uppercase(Locale.ROOT)
        }
        return listOfNotNull(codec, channels).joinToString(" ").ifEmpty { null }
    }

    companion object {
        private const val LIVE_REJOIN_MS = 30_000L
        /** Seconds the size and sound format are asked for after a start; a radio never gets a size. */
        private const val DESCRIBE_TRIES = 15
        private const val BUSY_NOTICE = "Your account is busy on another device — waiting for it to free up…"

        private fun vlcOptions(@Suppress("UNUSED_PARAMETER") s: AppSettings): ArrayList<String> = arrayListOf(
            "--http-reconnect",
            "--no-sub-autodetect-file",
        )
    }
}

/** Whether libVLC can run here: a phone or box with an ARM chip whose libraries load (the x86 libraries are left out of the APK). */
object VlcSupport {
    @Volatile private var checked: Boolean? = null

    fun available(context: Context): Boolean = checked ?: synchronized(this) {
        checked ?: runCatching {
            VLCUtil.hasCompatibleCPU(context) && android.os.Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "armeabi-v7a" } && run { LibVLC.loadLibraries(); true }
        }.getOrDefault(false).also { checked = it }
    }
}

/**
 * libVLC's [Media] keeps the first track list it read for good, and it is first read while the stream opens: tracks found
 * later (mostly the sound) and the picture's size, known only once decoded, never showed. Forgetting the kept list makes
 * the next read ask libVLC itself. The field is private: `VlcTrackCacheTest` fails if an update of the library renames it.
 */
internal object VlcTrackCache {
    private val kept = runCatching { Media::class.java.getDeclaredField("mNativeTracks").apply { isAccessible = true } }
        .onFailure { app.dayiplayer.data.EventLog.problem("Player", "libVLC's track list can't be refreshed: ${it.message}") }
        .getOrNull()

    fun clear(media: Media) {
        runCatching { synchronized(media) { kept?.set(media, null) } }
    }
}
