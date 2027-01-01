package app.dayiplayer.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.PlayerView
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.soundLanguages
import app.dayiplayer.data.textLanguages
import app.dayiplayer.data.StereoUpmixMode
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient

/**
 * Media3 ExoPlayer tuned for live IPTV on TV boxes: hardware decoding with fallback, fast start,
 * live speed pinned at 1.0×, automatic reconnect with backoff and a stall watchdog.
 * Must be used from the main thread.
 */
@OptIn(UnstableApi::class)
class Media3Engine(
    private val context: Context,
    private val http: OkHttpClient,
    private var settings: AppSettings,

    private val watchdog: StallWatchdog = StallWatchdog(),
) : PlaybackEngine {

    /**
     * The sound and subtitles picked on each channel are kept on this device.
     * shortcut: never trimmed (one short line per channel picked); trim if it grows large.
     */
    private val pickStore = context.getSharedPreferences("track_picks", Context.MODE_PRIVATE)

    private fun savePick(kind: Char, key: String, pick: TextPick?) = pickStore.edit().putString("$kind$key", pick?.encode().orEmpty()).apply()

    private data class Request(
        val url: String,
        val headers: Map<String, String>,
        val userAgent: String,
        val channelKey: String,
        val forcedMime: String? = null,
        /** The other format (.ts <-> .m3u8) was already tried for this channel. */
        val triedOtherFormat: Boolean = false,
        /** The channel's own link from the playlist (url may be the other format, after a fallback). */
        val originalUrl: String = url,
        /** The stream has played at least once: later errors reconnect to the same link, no format guessing. */
        val played: Boolean = false,
        /** Decided when it first plays: a film (fixed length), not live. A live list that later ends stays live. */
        val film: Boolean = false,
        /** An archive link was checked once its window was known (did the server ignore the archive query?). */
        val archiveChecked: Boolean = false,
        /** Resume point of a film, used for the first connection only. */
        val startAtMs: Long = 0,
        val drm: DrmSpec? = null,
        /** The stream type the playlist states (e.g. DASH for a link without ".mpd"). */
        val manifestMime: String? = null,
        /** Links still to try while nothing has played yet. */
        val alternatives: List<String> = emptyList(),
        val subtitle: ExternalSubtitle? = null,
    )

    /** Channels that only played in the other format: later tunes go straight to it (this run of the app). */
    private val workingUrl = HashMap<String, String>()

    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    private var request: Request? = null

    // Before [player], whose first build reads both.
    private val decoderChoice = PictureDecoderChoice()
    /** Set by [buildPlayer], one per player: its picture decoder is stuck and is to be closed without a flush. */
    private var decoderStuck = java.util.concurrent.atomic.AtomicBoolean()

    /** Sound against picture, µs (+ = sound later); read by the audio sink on the playback thread. */
    @Volatile private var audioOffsetUs: Long = settings.audioOffsetMs * 1_000L
    /** Subtitles against picture, µs (+ = subtitles later); read by the subtitle stream wrapper on the playback thread. */
    @Volatile private var subtitleOffsetUs: Long = settings.subtitleOffsetMs * 1_000L
    @Volatile private var rearSpeakerPercent = settings.rearSpeakerPercent
    private var surroundChecked = false
    private var subtitlesChecked = false
    /** The channel's tracks as last written to the log: each change once (a report shows what played). */
    private var tracksNoted: String? = null
    private var hdrNoted: String? = null
    /** When the portal was last told that the box is still here (see StalkerLinks.stillHere). */
    private var stillHereAtMs = 0L
    /** A Pluto TV session of this playback's own (see [withOwnPlutoSession]). */
    @Volatile private var plutoSid = java.util.UUID.randomUUID().toString()
    /** Rewind live TV (Settings → Rewind, films and series): the buffer on the device, and which link it holds (or couldn't). */
    private var liveBuffer: LiveBuffer? = null
    private var bufferedLink: String? = null
    private var bufferedLocal: String? = null
    private var unbufferable: String? = null
    /** The rewind buffer is taking a channel in (it holds a connection to the provider). */
    internal val rewindBufferAlive: Boolean get() = liveBuffer?.alive == true
    /** An HLS link that listed no sound: started again reading the stream itself instead of trusting its playlist. */
    private var hlsReadStream: String? = null
    /** The source playing reads an HLS list as one TS stream ([HlsAsTsDataSource]); and the channels that failed so. */
    private var allAudioPath = false
    // Kept by channel, not link: a link with a new token each tune would be tried (and waited for) every time.
    // Kept for a week across restarts, so each start of the app doesn't wait on the same channel again (upstream reports 427, 479).
    private val allAudioPrefs by lazy { context.getSharedPreferences("hls_all_audio", Context.MODE_PRIVATE) }
    private val allAudioFailed: MutableSet<String> by lazy {
        val weekAgo = System.currentTimeMillis() - WEEK_MS
        allAudioPrefs.getStringSet("failed", emptySet()).orEmpty()
            .mapNotNull { e -> e.substringBefore('|').toLongOrNull()?.takeIf { it > weekAgo }?.let { e.substringAfter('|') } }.toHashSet()
    }

    private fun rememberAllAudioFailed(channelKey: String) {
        allAudioFailed += channelKey
        val now = System.currentTimeMillis()
        val kept = allAudioPrefs.getStringSet("failed", emptySet()).orEmpty()
            .filter { e -> e.substringBefore('|').toLongOrNull()?.let { it > now - WEEK_MS } == true && e.substringAfter('|') != channelKey }
            .takeLast(500)
        allAudioPrefs.edit().putStringSet("failed", (kept + "$now|$channelKey").toSet()).apply()
    }

    /** Bytes the channel's own connections brought, as counted at the last tick. */
    private var tickBytes = 0L
    private var requestedAtMs = 0L
    private val answers = AnswerWatch()

    /** A decoder handed on from the channel before gave no picture on this device: each channel gets its own for this run of the app. */
    @androidx.annotation.VisibleForTesting
    @Volatile internal var decoderEachChannel = false

    /** The channel playing now when its stream is HLS. */
    private var hlsChannelKey: String? = null

    /**
     * HLS channels whose H.264 has no IDR frames (upstream GitHub #221): Media3's reader then gives the decoder nothing. Their
     * I-frames count as keyframes, as on plain TS links. Kept between runs.
     */
    private val nonIdrPrefs by lazy { context.getSharedPreferences("non_idr_hls", Context.MODE_PRIVATE) }
    private val nonIdrHlsChannels: MutableSet<String> by lazy {
        runCatching { nonIdrPrefs.getStringSet("channels", emptySet()).orEmpty().toMutableSet() }.getOrDefault(mutableSetOf())
    }

    /** True when [key] is newly noted. */
    private fun noteNonIdr(key: String): Boolean {
        if (!nonIdrHlsChannels.add(key)) return false
        // Past 500 channels the list starts again, and those are found once more when they are next watched.
        if (nonIdrHlsChannels.size > 500) { nonIdrHlsChannels.clear(); nonIdrHlsChannels += key }
        runCatching { nonIdrPrefs.edit().putStringSet("channels", HashSet(nonIdrHlsChannels)).apply() }
        return true
    }

    private fun nonIdrHlsExtractors(): androidx.media3.exoplayer.hls.HlsExtractorFactory =
        androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES, true)
            .experimentalSetCodecsToParseWithinGopSampleDependencies(C.VIDEO_CODEC_FLAG_H264 or C.VIDEO_CODEC_FLAG_H265)

    /** Seconds of the stream loaded, the sound decoding, and the picture's decoder given nothing: a stream without IDR frames. */
    private fun noPictureInput(p: ExoPlayer) {
        val key = hlsChannelKey ?: return
        if (key in nonIdrHlsChannels || p.videoFormat == null) return
        val video = p.videoDecoderCounters?.also { it.ensureUpdated() } ?: return
        val sound = p.audioDecoderCounters?.also { it.ensureUpdated() } ?: return
        // Sound sent undecoded (Dolby Digital) counts nothing in, only out.
        if (video.queuedInputBufferCount != 0 || sound.queuedInputBufferCount + sound.renderedOutputBufferCount == 0) return
        noteNonIdr(key)
        app.dayiplayer.data.EventLog.note("Player", "No picture reaches the decoder with ${p.totalBufferedDuration} ms of the stream loaded: the stream's I-frames count as keyframes for this channel")
        main.removeCallbacks(retryRunnable)
        reconnector.reset()
        rebuildAndResume()
    }

    /** The decoder took a second or more of pictures and gave none: not waited for until the "stuck loading" time. */
    private fun noPictureOutput() {
        val video = player.videoDecoderCounters?.also { it.ensureUpdated() } ?: return
        if (decoderEachChannel || softwareVideo || settings.useTunneling || SystemClock.elapsedRealtime() - requestedAtMs < 5_000) return
        if (video.queuedInputBufferCount < 30 || video.renderedOutputBufferCount + video.droppedBufferCount + video.skippedOutputBufferCount > 0) return
        decoderEachChannel = true
        app.dayiplayer.data.EventLog.note("Player", "The video decoder ${videoDecoder.orEmpty()} took ${video.queuedInputBufferCount} pictures and gave none: a new one, and one for each channel from now on")
        main.removeCallbacks(retryRunnable)
        reconnector.reset()
        rebuildAndResume()
    }

    /** The playback thread doesn't answer (a decoder that never returned, upstream report 507): the channel goes on with a new player. */
    private fun playerHung() {
        app.dayiplayer.data.EventLog.problem("Player", "The player stopped answering ($videoDecoder): a new one")
        main.removeCallbacks(retryRunnable)
        reconnector.reset()
        rebuildOnNewViewAndResume()
    }

    private fun rebuildOnNewViewAndResume() {
        val place = player.currentPosition.takeIf { (isFilm() || rewound) && player.playbackState != Player.STATE_ENDED }
        rebuildPlayerOnNewView()
        forgetTracks()
        if (place != null) player.seekTo(place)
        startCurrent(keepPlace = true)
    }

    private var refreshNs = 0L
    private var refreshAskedMs = 0L

    /** How long the screen shows one refresh, asked once a second ("Match refresh rate" changes it); 0 when it doesn't say. Playback thread. */
    private fun screenRefreshNs(): Long {
        val now = SystemClock.elapsedRealtime()
        if (refreshAskedMs == 0L || now - refreshAskedMs >= 1_000) {
            refreshAskedMs = now
            val rate = runCatching {
                (context.getSystemService(Context.DISPLAY_SERVICE) as android.hardware.display.DisplayManager).getDisplay(android.view.Display.DEFAULT_DISPLAY)?.refreshRate
            }.getOrNull()
            refreshNs = rate?.takeIf { it >= 20f }?.let { (1_000_000_000 / it).toLong() } ?: 0L
        }
        return refreshNs
    }
    private val bufferScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    /** Reddit (Mi Box S): MPEG-TS streams don't state their frame rate, so "Match refresh rate" measures it. */
    private val frameRateMeter = FrameRateMeter()
    private val countedRate = FrameCountRate()

    /** "Select surround audio track by default": once per channel, switch to a 5.1/7.1 track if there is one. */
    private fun preferSurround(tracks: Tracks) {
        val groups = tracks.groups
        if (groups.none { it.type == C.TRACK_TYPE_AUDIO }) return
        surroundChecked = true
        val current = tracks.selectedFormat(C.TRACK_TYPE_AUDIO)
        if ((current?.channelCount ?: 0) >= 6) return
        for (group in groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) {
                val f = group.getTrackFormat(i)
                if (group.isTrackSupported(i) && f.channelCount >= 6 && (current?.language == null || f.language == current.language)) {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i)).build()
                    return
                }
            }
        }
    }

    /** English channels: once per channel, show an English (or unlabelled) subtitle track if the stream has one. */
    private fun englishChannelSubtitles(tracks: Tracks) {
        val audio = tracks.selectedFormat(C.TRACK_TYPE_AUDIO) ?: return
        // Closed captions are injected into every TS stream (see EXTRACTORS) and only shown when chosen:
        // while they are the only text tracks, the stream's own subtitles may still be on their way, so decide again.
        val texts = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            .flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) && !isClosedCaptions(g.getTrackFormat(it)) }.map { g to it } }
        if (texts.isEmpty() && tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }) return
        subtitlesChecked = true
        if (!autoSubtitles(audio.language, settings.englishSubtitles, settings.subtitlesForAll)) return
        val pick = pickSubtitle(texts.map { (g, i) -> g.getTrackFormat(i).language }) ?: return
        val (group, index) = texts[pick]
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index)).build()
    }

    /** Called when a stream ends; returning true means the caller takes over (no reconnect). */
    var onEnded: (() -> Boolean)? = null

    /** The stream failed for good; true = the caller takes over and calls [showIssue] if nothing else plays. */
    var onGiveUp: ((PlaybackIssue, String?) -> Boolean)? = null

    /** The caller is finding another link: the spinner stays although the player is idle. */
    private var handingOver = false

    /** The link the next (re)connection will use. */
    val currentUrl: String? get() = request?.url

    /** How many times a stream connection was (re)opened; lets tests prove the guide never re-tunes. */
    var startCount: Int = 0
        private set
    private var pausedAtMs: Long? = null
    private var boundView: PlayerView? = null
    /** Goes up when the video needs a view of its own again: the screen then makes a new one and binds it. */
    val videoViewEpoch = MutableStateFlow(0)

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
        handingOver = true // set before stop(): its idle event must not hide the spinner
        player.stop() // a stalled stream still holds the account's connection
        dropBuffer() // and so does the rewind buffer; "Try again" takes the channel in afresh
        when {
            onGiveUp?.invoke(issue, detail) != true -> showIssue(issue, detail)
            handingOver -> _state.update { it.copy(isBuffering = true, retrying = 0, notice = null) } // not answered at once: still looking
        }
    }

    /** The error card for [issue]. */
    fun showIssue(issue: PlaybackIssue, detail: String?) {
        handingOver = false
        _state.update {
            it.copy(isBuffering = false, isPlaying = false, issue = issue, issueDetail = detail, error = issue.title, notice = null, retrying = 0)
        }
    }

    /** Time counts as loaded and nothing of it reaches the decoders ([RealLoadControl], reports 661, 680, 707). */
    private val emptyBuffer = EmptyBufferWatch()

    private val tick = object : Runnable {
        override fun run() {
            // Not elapsedRealtime: a device that slept has kept nobody waiting.
            if (request == null) answers.reset()
            else if (answers.onSample(SystemClock.uptimeMillis()) { answer -> Handler(player.playbackLooper).post { answer() } }) playerHung()
            val p = player
            val bytes = loaded.get()
            val came = bytes - tickBytes
            tickBytes = bytes
            if (request != null && pausedAtMs == null) {
                val buffering = p.playbackState == Player.STATE_BUFFERING
                // Logged: these restarts were silent, and a loop of them (report #234) left nothing to go on.
                val picture = p.videoDecoderCounters
                // Data still coming in is a slow start, not a stall.
                val arriving = came > 0 && p.totalBufferedDuration < 5_000
                val ready = p.totalBufferedDuration
                val given = listOfNotNull(p.videoDecoderCounters, p.audioDecoderCounters).sumOf { it.ensureUpdated(); it.queuedInputBufferCount }
                if (emptyBuffer.onSample(buffering && request?.played == true && ready >= settings.bufferPreset.restartMs + 2_000, given)) {
                    loadControl?.untrueMs = ready
                    app.dayiplayer.data.EventLog.note("Player", "$ready ms count as loaded and nothing of it reaches the decoders: loading goes on (${decoderCounts(p)})")
                }
                if (reconnector.onSample(SystemClock.elapsedRealtime(), p.isPlaying, buffering, p.currentPosition, arriving) { replaceStuckDecoder(picture) }) {
                    val r = request
                    if (r != null && leaveAllAudioPath(r, "stuck loading for ${settings.stuckRestartSec} s")) Unit
                    else if (r != null && archiveSpan != null && !r.played && r.alternatives.isNotEmpty()) {
                        // GitHub #105 (iLook): archive-…m3u8 answered with a list that then never loaded, and only that link was
                        // tried again; timeshift_rel-… worked. An archive link that never started gives way to the next form.
                        main.removeCallbacks(retryRunnable)
                        reconnector.reset()
                        val next = r.alternatives.first()
                        app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(r.url)} never started; next: ${app.dayiplayer.data.Logs.archiveForm(next)}")
                        _state.update { it.copy(retrying = 0, notice = null) }
                        request = r.copy(url = next, originalUrl = next, forcedMime = null, alternatives = r.alternatives.drop(1))
                        forgetArchiveForm()
                        startCurrent()
                    } else {
                        app.dayiplayer.data.EventLog.note("Player", (if (buffering) "Stuck loading for ${settings.stuckRestartSec} s (retry ${reconnector.attempt}, ${p.totalBufferedDuration} ms buffered)" else "Picture stuck for 10 s (retry ${reconnector.attempt})") + "; " + decoderCounts(p))
                    }
                }
                // A portal channel: the box's "still here" every 2 minutes while it plays, as a MAG box does; some portals end
                // the stream after a few minutes without it.
                val playing = request?.url
                if (playing != null && p.isPlaying && playing.startsWith(app.dayiplayer.data.stalker.StalkerLinks.SCHEME + "://") &&
                    SystemClock.elapsedRealtime() - stillHereAtMs >= 120_000
                ) {
                    stillHereAtMs = SystemClock.elapsedRealtime()
                    Thread { runCatching { app.dayiplayer.data.stalker.StalkerLinks.stillHere(playing) } }.start()
                }
                // Tunnelled video shows frames the app can't check for a frozen picture; a software decoder in use has nothing to fall back to.
                val video = p.videoFormat
                if (video != null && !softwareVideo && !settings.preferSoftwareDecoder && !settings.useTunneling) {
                    val counters = p.videoDecoderCounters?.also { it.ensureUpdated() }
                    val shown = counters?.renderedOutputBufferCount?.toLong()
                    // Without a surface (another app on top) no picture can be shown.
                    val surface = (boundView?.videoSurfaceView as? android.view.SurfaceView)?.holder?.surface?.isValid != false
                    val leftOut = counters?.let { it.droppedBufferCount.toLong() + it.skippedOutputBufferCount } ?: 0L
                    if (shown != null && frozenPicture.onSample(SystemClock.elapsedRealtime(), p.isPlaying && surface, shown, p.currentPosition, leftOut)) {
                        val what = "The picture stopped while the sound played (${video.sampleMimeType} ${video.width}×${video.height})"
                        if (!amlogicFailed(what, video)) {
                            val next = request?.let { decoderChoice.onFrozenPicture(it.channelKey, isAmlogicDecoder(videoDecoder), SystemClock.elapsedRealtime()) }
                            if (next == PictureDecoderChoice.Next.HARDWARE_AGAIN) {
                                app.dayiplayer.data.EventLog.note("Player", "$what: starting the channel again")
                                startCurrent(keepPlace = true)
                            } else {
                                app.dayiplayer.data.EventLog.note("Player", "$what: software video decoder for this channel")
                                rebuildAndResume()
                            }
                        }
                    } else if (shown != null && !isAmlogicDecoder(videoDecoder) && // that one has its own rules: a new decoder too soon panics the box
                        slowPicture.onSample(SystemClock.elapsedRealtime(), p.isPlaying, shown, counters.droppedBufferCount.toLong(), p.totalBufferedDuration)
                    ) {
                        app.dayiplayer.data.EventLog.note("Player", "Most frames dropped for 10 s with ${p.totalBufferedDuration / 1000} s buffered (${video.sampleMimeType} ${video.width}×${video.height}): a new player")
                        rebuildAndResume()
                    }
                }
                if (p.isPlaying) noteWatch(force = false)
                // frameRateMeter has no answer: tunnelled frames and "Compatible video mode" never reach it, and some decoders'
                // timestamps fit no rate. Count the frames instead, the dropped ones too, so a slow box doesn't read low.
                if (video != null && video.frameRate <= 0 && _state.value.frameRate == null) {
                    val frames = p.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount.toLong() + it.droppedBufferCount }
                    if (frames != null) countedRate.onSample(SystemClock.elapsedRealtime(), p.isPlaying, frames)?.let { fps -> _state.update { it.copy(frameRate = fps) } }
                }
                // Last: either may replace the player.
                if (p === player && p.playbackState == Player.STATE_BUFFERING && request?.played == false &&
                    SystemClock.elapsedRealtime() - requestedAtMs >= 3_000 && p.totalBufferedDuration >= 5_000
                ) {
                    noPictureInput(p)
                    noPictureOutput()
                }
            }
            main.postDelayed(this, 1_000)
        }
    }

    /** The text subtitle lines as they change (null: none), for AI subtitles; set only while those are on. */
    @Volatile var onCueText: ((String?) -> Unit)? = null

    /** The subtitles showing now are pictures (DVB): they have no words to translate, so AI subtitles leave them on screen. */
    val pictureCues = MutableStateFlow(false)

    private val listener = object : Player.Listener {
        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
            if (cueGroup.cues.isNotEmpty()) pictureCues.value = cueGroup.cues.all { it.bitmap != null }
            val send = onCueText ?: return
            // Text only: subtitles sent as pictures (DVB) have no words to translate.
            send(cueGroup.cues.mapNotNull { it.text?.toString()?.trim()?.ifEmpty { null } }.joinToString("\n").ifEmpty { null })
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            noteArchiveSeekable(timeline)
            checkArchiveWindow(timeline)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING || handingOver || decoderRetryPending) }
            if (playbackState == Player.STATE_BUFFERING) stallNotes.onBufferingStart(stallReading())
            else noteStallEnd()
            // Live TV never "ends": the provider closed the connection (or the HLS list ended), so reconnect
            // instead of leaving a frozen picture with no spinner.
            if (playbackState == Player.STATE_ENDED && request != null && pausedAtMs == null && onEnded?.invoke() != true) {
                reconnector.onIssue(PlaybackIssue.NO_CONNECTION, "Stream ended")
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                stallNotes.onPlaying()
                watch.begin(SystemClock.elapsedRealtime(), loaded.get(), player.videoDecoderCounters?.droppedBufferCount ?: 0)
                reconnector.onPlaying()
                request?.let {
                    if (!it.played) {
                        // The settings that change what is heard, for a report on a silent channel (TOX3 reports).
                        val how = listOfNotNull(
                            if (bufferedLocal != null && bufferedLink == it.url) "rewind" else null, // in use, not just switched on if (settings.useTunneling) "tunneling" else null,
                            if (settings.audioPassthrough) null else "passthrough off", if (settings.preferSoftwareAudio) "software audio" else null,
                            if (settings.matchRefreshRate) "refresh rate match" else null,
                            if (allAudioPath) "every sound track" else null,
                            if (settings.playback.volumeBoostDb > 0) "volume boost +${settings.playback.volumeBoostDb} dB" else null,
                            if (settings.playback.nightMode) "night mode" else null,
                            if (subtitleOffsetMs != 0) "subtitle sync ${if (subtitleOffsetMs > 0) "+" else ""}${subtitleOffsetMs} ms" else null,
                        ).joinToString(", ")
                        app.dayiplayer.data.EventLog.note("Player", "Playing ${app.dayiplayer.data.Logs.archiveForm(it.url)}" + if (how.isEmpty()) "" else " ($how)")
                        app.dayiplayer.data.EventLog.note("Player", "Started in ${"%.1f".format(Locale.US, (SystemClock.elapsedRealtime() - startedAtMs) / 1000.0)} s")
                        val film = player.isCurrentMediaItemSeekable && !player.isCurrentMediaItemLive && player.duration != C.TIME_UNSET
                        request = it.copy(played = true, film = film)
                        // A link from a few minutes ago isn't judged yet (archiveIgnored), so it proves nothing about its form.
                        archiveSpan?.let { span -> if (System.currentTimeMillis() - span.first - archiveOffsetMs >= 10 * 60_000) onArchivePlayed?.invoke(it.originalUrl) }
                        if (it.url.startsWith(app.dayiplayer.data.stalker.StalkerLinks.SCHEME + "://")) app.dayiplayer.data.stalker.StalkerLinks.played(it.url)
                    }
                }
            }
            _state.update {
                it.copy(
                    isPlaying = isPlaying,
                    error = if (isPlaying) null else it.error,
                    issue = if (isPlaying) null else it.issue,
                    retrying = if (isPlaying) 0 else it.retrying,
                    notice = if (isPlaying) null else it.notice,
                )
            }
        }

        /** The stream's own title (a radio's ICY song, "Artist - Title"); the item carries no title of its own, so it comes through. */
        override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
            // A change that names no title keeps the song already known (Dayı Radyo reads it the same way); play() clears it.
            val song = mediaMetadata.title?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return
            _state.update { if (it.song == song) it else it.copy(song = song) }
        }

        /** Whether the station offers song titles at all (its ICY header with a metadata interval), for the line the Radio screen shows when no song comes. */
        private fun noteIcy(tracks: Tracks) {
            var info: String? = null
            for (g in tracks.groups) for (i in 0 until g.length) {
                val md = g.getTrackFormat(i).metadata ?: continue
                for (k in 0 until md.length()) (md[k] as? androidx.media3.extractor.metadata.icy.IcyHeaders)?.let {
                    info = if (it.metadataInterval > 0) "ICY metaint=${it.metadataInterval}" else "ICY without song titles"
                }
            }
            val found = info ?: if (tracks.isEmpty) return else "no ICY header"
            app.dayiplayer.data.EventLog.note("Player", "Stream song info: $found")
            _state.update { if (it.songInfo == found) it else it.copy(songInfo = found) }
        }

        /** The stream's own song entries, read straight from the stream (as in Dayı Radyo, where this is the path that works): ICY title, or ID3 artist and title. */
        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            var title: String? = null
            var artist: String? = null
            for (i in 0 until metadata.length()) when (val e = metadata[i]) {
                is androidx.media3.extractor.metadata.icy.IcyInfo -> title = e.title
                is androidx.media3.extractor.metadata.id3.TextInformationFrame -> when (e.id) {
                    "TIT2" -> title = e.values.firstOrNull()
                    "TPE1" -> artist = e.values.firstOrNull()
                }
            }
            val t = title?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val a = artist?.trim()?.takeIf { it.isNotEmpty() && !t.contains(it, ignoreCase = true) }
            val song = if (a != null) "$a - $t" else t
            app.dayiplayer.data.EventLog.note("Player", "Stream song: $song")
            _state.update { if (it.song == song) it else it.copy(song = song) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _state.update { it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            answers.reset() // heard from: slow to start is not hung (reports 703, 714)
            noteIcy(tracks)
            // A track switch is asynchronous: the pickers redraw when the list they chose from finally changed.
            _state.update { it.copy(tracksVersion = it.tracksVersion + 1) }
            if (!audioChecked && restoreAudio()) Unit else if (settings.preferSurround && !surroundChecked) preferSurround(tracks)
            if (!subtitlesChecked && !restoreSubtitles()) englishChannelSubtitles(tracks)
            keepPicks()
            if (!tracks.isEmpty) describeTracks(tracks).takeIf { it != tracksNoted }?.let { tracksNoted = it; app.dayiplayer.data.EventLog.note("Player", "Tracks: $it") }
            // Raima (TOX3, reports #152 #153): HD channels played without sound, no audio track at all. Their HLS playlist names only
            // the video codec, and Media3's quick start believes it. Once per link: start again, reading the stream itself.
            val r = request
            if (r != null && hlsReadStream != r.url && player.currentMediaItem?.localConfiguration?.mimeType == androidx.media3.common.MimeTypes.APPLICATION_M3U8 &&
                tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO } && tracks.groups.none { it.type == C.TRACK_TYPE_AUDIO }
            ) {
                hlsReadStream = r.url
                app.dayiplayer.data.EventLog.note("Player", "No sound track listed: reading the stream itself")
                main.post { startCurrent(keepPlace = true) }
                return
            }
            val video = tracks.selectedFormat(C.TRACK_TYPE_VIDEO)
            val audio = tracks.selectedFormat(C.TRACK_TYPE_AUDIO)
            _state.update {
                it.copy(
                    frameRate = video?.frameRate?.takeIf { f -> f > 0 } ?: it.frameRate, audioLabel = audio?.let(::audioBadge),
                    videoCodecLabel = video?.let(::videoBadge),
                    audioLanguages = tracks.formats(C.TRACK_TYPE_AUDIO).map { f -> f.language },
                    // Not the closed captions Dayi Player offers on every MPEG-TS channel: those may well be empty.
                    subtitleLanguages = tracks.formats(C.TRACK_TYPE_TEXT).filterNot { f -> isClosedCaptions(f) && f.language == null }.map { f -> f.language },
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) = handleError(error)
    }

    /** Before [player]: building the first one sets it. */
    private var loadControl: RealLoadControl? = null

    // Declared after the listener/runnables above: Kotlin initialises properties in order.
    var player: ExoPlayer = buildPlayer(settings)
        private set

    init {
        watchdog.bufferingLimitMs = settings.stuckRestartSec * 1_000L
        applyPreferences(settings)
        main.post(tick)
    }

    /**
     * "For all channels" choices: the preferred audio language, and subtitles on (with a language)
     * or off. Per-channel picks are overrides that a channel change clears again.
     * [textDefaultChanged]: this call follows a change of the "for all channels" subtitle choice, which may overrule a channel's own pick.
     */
    private fun applyPreferences(s: AppSettings, keepOverrides: Boolean = false, textDefaultChanged: Boolean = false) {
        val builder = player.trackSelectionParameters.buildUpon()
            .apply { if (!keepOverrides) clearOverrides() }
            .setPreferredAudioLanguages(*s.soundLanguages.toTypedArray())
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, silentAudio)
            .setPreferredTextLanguages(*(if (s.subtitlesForAll) s.textLanguages else emptyList()).toTypedArray())
            .setSelectUndeterminedTextLanguage(s.subtitlesForAll)
            // Highest quality by default; "automatic" lets the stream drop to a lower one on a slow connection.
            .setForceHighestSupportedBitrate(s.highestQuality)
        // A channel's own subtitle choice (on or off) is in force while it plays: changing an unrelated
        // preference (audio language, quality) must not turn it back off or on.
        val ownPick = keepOverrides && !textDefaultChanged && request?.channelKey?.let { textPicks.containsKey(it) } == true
        if (!ownPick) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !s.subtitlesForAll)
            // The new default overrules the old pick; a stale override or remembered pick would win it back.
            if (textDefaultChanged) {
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                // The "all channels" choice overrules every channel's remembered pick, not just the one playing.
                textPicks.clear()
                pickStore.edit().apply { pickStore.all.keys.filter { it.firstOrNull() == TEXT_PICK }.forEach(::remove) }.apply()
            }
        }
        player.trackSelectionParameters = builder.build()
    }

    // Hardware tunneling bypasses PCM processing, so it is off while the stereo upmix, volume boost or night mode is on
    // (the setting itself is kept).
    private val AppSettings.useTunneling get() = tunneling && !videoTextureView && !stereoUpmix && !loudness
    private val AppSettings.loudness get() = playback.volumeBoostDb > 0 || playback.nightMode

    private fun buildPlayer(s: AppSettings): ExoPlayer {
        softwareVideo = request?.let { decoderChoice.softwareFor(it.channelKey) } == true
        val stuck = java.util.concurrent.atomic.AtomicBoolean().also { decoderStuck = it }
        val renderers = object : DefaultRenderersFactory(context) {
            // Our own picture renderer, for decoders that are stuck or can't be trusted (see FreshDecoderRenderer).
            override fun buildVideoRenderers(
                context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
                eventHandler: Handler, eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener, allowedVideoJoiningTimeMs: Long,
                out: ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                super.buildVideoRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, out)
                val at = out.indexOfFirst { it is androidx.media3.exoplayer.video.MediaCodecVideoRenderer }
                if (at < 0) return
                freshDecoderRenderer(context, getCodecAdapterFactory(), mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, stuck::get, newDecoder = { decoderEachChannel }, refreshNs = ::screenRefreshNs)
                    ?.let { out[at] = it }
            }

            // Audio sync: the picture follows the audio clock, so shifting the reported clock shifts sound against picture.
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? {
                // The device's passthrough abilities (without a Context the sink claims PCM only, forcing Dolby/DTS decoding).
                // It is asked about its sound formats only for streams that can be passed through (SelectiveAudioOutputProvider).
                @Suppress("DEPRECATION")
                val builder = if (s.audioPassthrough && !soundDamaged) {
                    DefaultAudioSink.Builder(context).selectiveOutput(context)
                } else {
                    // "Audio passthrough" off: the sink claims plain stereo PCM only, so Dolby/DTS are decoded here (FFmpeg if need be).
                    DefaultAudioSink.Builder()
                        .setAudioCapabilities(androidx.media3.exoplayer.audio.AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                }
                val processors = ArrayList<androidx.media3.common.audio.AudioProcessor>()
                // Live subtitles (a test, off by default): a copy of the channel's sound for the speech-to-text, before anything changes it.
                if (s.aiLiveSubtitles && s.aiService != app.dayiplayer.data.ai.AiService.OFF) processors += androidx.media3.exoplayer.audio.TeeAudioProcessor(app.dayiplayer.data.ai.LiveCaptions)
                if (s.stereoUpmix && !app.dayiplayer.BuildConfig.LEGACY) { // Fire OS 5 (API 22) has no 5.1 probing
                    val fullStereo = s.stereoUpmixMode == StereoUpmixMode.FULL_STEREO
                    processors += StereoUpmix(fullStereo, { rearSpeakerPercent }) { rate -> supportsPcm51(context, rate) }
                }
                // Volume boost and night mode: only in the chain while one is on, so the sound path is unchanged otherwise.
                if (s.loudness) processors += Loudness(s.playback.volumeBoostDb, s.playback.nightMode)
                processors += AudioLevelProcessor() // feeds the radio visualiser
                val sink = builder.setEnableFloatOutput(enableFloatOutput)
                    .enablePlaybackParams(enableAudioOutputPlaybackParams)
                    .setAudioProcessors(processors.toTypedArray())
                    .build()
                val onHole = { us: Long -> if (soundHoles++ == 0) app.dayiplayer.data.EventLog.note("Player", "Part of the sound is missing (${us / 1000} ms): silence in its place") }
                return object : SteadySoundSink(sink, onHole) {
                    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
                        return shiftAudioClock(super.getCurrentPositionUs(sourceEnded), audioOffsetUs)
                    }
                }
            }

            // GitHub #172: DVB subtitles (pictures, in MPEG-TS) reach the text renderer undecoded, and nothing was drawn.
            // Legacy decoding hands them to Media3's own DVB decoder; other subtitles take the same path as before.
            // Found by rodvieirasilva (PR #136).
            override fun buildTextRenderers(
                context: Context, output: androidx.media3.exoplayer.text.TextOutput, outputLooper: android.os.Looper,
                extensionRendererMode: Int, out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
            ) {
                out.add(androidx.media3.exoplayer.text.TextRenderer(output, outputLooper).apply { experimentalSetLegacyDecodingEnabled(true) })
            }
        }
            .setEnableDecoderFallback(true)
            // FFmpeg audio only when the device has no decoder for the track (AC3/DTS on many TV chips).
            .setExtensionRendererMode(if (s.preferSoftwareAudio || softwareAudio) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val decoders = if (s.preferSoftwareDecoder || softwareVideo) SOFTWARE_FIRST else MediaCodecSelector.DEFAULT
        // Samsung phones: their own MP2 decoder never starts the sound of some Full HD channels, so the picture waited for
        // good (upstream reports 327, 336). FFmpeg plays MP2 there.
        renderers.setMediaCodecSelector { mimeType, secure, tunneling ->
            val all = decoders.getDecoderInfos(mimeType, secure, tunneling)
            if (mimeType == MimeTypes.AUDIO_MPEG_L2 && FFMPEG_MP2) all.filterNot { it.name.startsWith(SAMSUNG_CODEC) } else all
        }

        val preset = s.bufferPreset
        val loadControl = RealLoadControl(preset, bufferLimitBytes(Runtime.getRuntime().maxMemory())).also { this.loadControl = it }
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setTunnelingEnabled(s.useTunneling)) // tunnelling needs a SurfaceView
        }
        return ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .setTrackSelector(trackSelector)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            // Report #237 (Vontar X3): the video's decoder let go of the screen slower than Media3's 2 s, which ended
            // playback ("Detaching surface timed out") as the picture moved between the guide's preview and fullscreen.
            .setDetachSurfaceTimeoutMs(4_000) // under the 5 s after which Android calls the app frozen
            .build()
            .apply {
                videoChangeFrameRateStrategy = frameRateStrategy(s)
                // Tunnelled playback reports no frames here: countedRate gets a TS stream's rate then.
                // Compatible video mode skips it (countedRate gets the rate then), unless the refresh rate is matched.
                if (!s.compatVideo || s.matchRefreshRate) setVideoFrameMetadataListener { presentationTimeUs, _, format, _ ->
                    watch.onFrame(presentationTimeUs)
                    if (format.frameRate <= 0) frameRateMeter.onFrame(presentationTimeUs)?.let { fps ->
                        if (_state.value.frameRate != fps) _state.update { s -> s.copy(frameRate = fps) }
                    }
                }
                playWhenReady = true
                addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                    override fun onDroppedVideoFrames(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                        if (watch.mayNoteDrop()) app.dayiplayer.data.EventLog.note("Player", "Dropped $droppedFrames frames in $elapsedMs ms (buffer ${player.totalBufferedDuration / 1000} s)")
                        // Amlogic boxes (reports #50, #53, #54): a decoder that drops hundreds of frames at once is about to take the box down.
                        if (dropBurst.onDropped(SystemClock.elapsedRealtime(), droppedFrames)) {
                            dropBurst.reset()
                            amlogicFailed("The picture decoder dropped $droppedFrames frames at once", player.videoFormat)
                        }
                    }
                    override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                        answers.reset()
                        videoDecoder = decoderName
                        freshPlayer = false
                    }
                    override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                        answers.reset()
                    }
                    override fun onVideoInputFormatChanged(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?) = noteHdr(format)
                })
                addListener(listener)
            }
    }

    /**
     * The video asks the screen for its frame rate only with "Match refresh rate" on. Asked by default, Android 14 TVs
     * with QMS (Google TV Streamer) switched the refresh rate on every channel and the picture froze while the sound
     * went on (Reddit: two Streamer viewers, and "A14 QMS: audio plays, video does not").
     */
    private fun frameRateStrategy(s: AppSettings) =
        if (s.matchRefreshRate) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF

    /** Rebuilds the player when buffer/decoder/tunneling settings change, resuming the current channel. */
    fun reconfigure(newSettings: AppSettings) {
        val needsRebuild = newSettings.bufferPreset != settings.bufferPreset ||
            newSettings.preferSoftwareDecoder != settings.preferSoftwareDecoder ||
            newSettings.preferSoftwareAudio != settings.preferSoftwareAudio ||
            newSettings.audioPassthrough != settings.audioPassthrough ||
            newSettings.stereoUpmixMode != settings.stereoUpmixMode ||
            newSettings.tunneling != settings.tunneling ||
            newSettings.videoTextureView != settings.videoTextureView ||
            // The sound chain, or how the stream is opened (subtitle sync moves live, and skip times are the film screen's).
            newSettings.playback.forEngine() != settings.playback.forEngine() ||
            (newSettings.aiLiveSubtitles && newSettings.aiService != app.dayiplayer.data.ai.AiService.OFF) !=
            (settings.aiLiveSubtitles && settings.aiService != app.dayiplayer.data.ai.AiService.OFF) ||
            newSettings.compatVideo != settings.compatVideo
        val prefsChanged = newSettings.audioLanguages != settings.audioLanguages ||
            newSettings.subtitlesForAll != settings.subtitlesForAll ||
            newSettings.subtitleLanguages != settings.subtitleLanguages ||
            newSettings.highestQuality != settings.highestQuality
        val subtitlesForAllChanged = newSettings.subtitlesForAll != settings.subtitlesForAll
        audioOffsetUs = newSettings.audioOffsetMs * 1_000L
        if (newSettings.subtitleOffsetMs != settings.subtitleOffsetMs) subtitleOffsetUs = newSettings.subtitleOffsetMs * 1_000L
        watchdog.bufferingLimitMs = newSettings.stuckRestartSec * 1_000L
        rearSpeakerPercent = newSettings.rearSpeakerPercent
        settings = newSettings
        player.videoChangeFrameRateStrategy = frameRateStrategy(newSettings)
        if (!needsRebuild) {
            // Keeps this channel's own picks: a subtitle chosen "for all channels" reset its sound track to the first (GitHub #137).
            if (prefsChanged) applyPreferences(newSettings, keepOverrides = true, textDefaultChanged = subtitlesForAllChanged)
            return
        }
        rebuildPlayer()
        // A new player starts with no tracks listed: put the channel's own audio/subtitle picks back as they arrive.
        audioChecked = false
        surroundChecked = false
        subtitlesChecked = false
        tracksNoted = null
        if (request != null) startCurrent(keepPlace = true)
    }

    override fun play(
        url: String, headers: Map<String, String>, userAgent: String, channelKey: String, startAtMs: Long, drm: DrmSpec?, manifestMime: String?,
        alternatives: List<String>, subtitle: ExternalSubtitle?, quick: Boolean,
    ) {
        main.removeCallbacks(retryRunnable)
        // Leaving a channel that hung the player: the next one doesn't wait for the 6 s to pass.
        if (answers.silentMs(SystemClock.uptimeMillis()) >= 2_500) {
            answers.reset()
            app.dayiplayer.data.EventLog.note("Player", "The player didn't answer as the channel was left ($videoDecoder): a new one")
            rebuildPlayerOnNewView()
        }
        requestedAtMs = SystemClock.elapsedRealtime()
        silentAudio = false
        plutoSid = java.util.UUID.randomUUID().toString()
        request = Request(
            workingUrl[channelKey]?.takeIf { StreamFallback.otherFormat(it) == url } ?: url, headers, userAgent, channelKey,
            originalUrl = url, startAtMs = startAtMs, drm = drm, manifestMime = manifestMime, alternatives = alternatives, subtitle = subtitle,
        )
        // On disk before the player changes over: a box that restarts here takes the last unsaved lines with it.
        app.dayiplayer.data.EventLog.noteSaved("Player", "Opening ${app.dayiplayer.data.Logs.archiveForm(url)}")
        cancelDecoderRetry()
        tooLargeNoted = false
        decoderChoice.onChannelStart()
        val damaged = channelKey in damagedSoundChannels
        // GitHub #241: without IDR frames, a decoder handed on from another channel broke this picture and the next channels' too.
        val newPlayer = damaged != soundDamaged || channelKey in nonIdrHlsChannels
        soundDamaged = damaged
        // The software picture decoder is a channel's own: the next one goes back to the box's hardware decoder.
        if (newPlayer || softwareVideo != decoderChoice.softwareFor(channelKey)) {
            noteWatch(force = true) // the last channel's line, while its player is still there
            watch.reset()
            rebuildPlayer()
        }
        reconnector.reset()
        reconnector.quick = quick
        pausedAtMs = null
        rewound = false
        forgetArchiveForm()
        applyPreferences(settings) // a new channel starts from the "for all channels" choices
        surroundChecked = false
        audioChecked = false
        subtitlesChecked = false
        tracksNoted = null
        hdrNoted = null
        frameRateMeter.reset()
        countedRate.reset()
        if (player.playbackParameters.speed != 1f) player.setPlaybackSpeed(1f) // a film's speed never carries over
        _state.value = PlaybackState(channelKey = channelKey, isBuffering = true)
        lastError = null
        dropBurst.reset()
        // Amlogic boxes (reports #50, #53, #54): a decoder rebuilt again within a second or so of the last start has panicked the box.
        // XGIMI projectors get the same gap (see isXgimi).
        main.removeCallbacks(zapRunnable)
        val wait = if (needsNewDecoderPerChannel(videoDecoder)) zapWaitMs(lastZapStartMs, SystemClock.elapsedRealtime()) else 0L
        lastZapStartMs = SystemClock.elapsedRealtime() + wait
        if (wait > 0) main.postDelayed(zapRunnable, wait) else startCurrent()
    }

    /** A film keeps its place when reconnecting or resuming after a long pause. */
    private fun isFilm(): Boolean = request?.film == true || archiveSpan != null

    private fun startCurrent(keepPlace: Boolean = false) {
        val r = request ?: return
        allAudioPath = false // set again below, once the source is built
        // An archive that can't seek would start over (Media3 plays such a stream from its start): it reopens at its place.
        if (keepPlace && archiveUnseekable && player.playbackState != Player.STATE_ENDED) {
            archiveLinkAt(r, archiveOffsetMs + player.currentPosition)?.let { request = it; return startCurrent() }
        }
        handingOver = false
        // A film reconnecting mid-way carries on where it was (at its end it starts again, as before). So does live TV
        // the viewer rewound: reconnecting must not throw them back to the live picture.
        val place = if (keepPlace && (isFilm() || rewound) && player.playbackState != Player.STATE_ENDED) player.currentPosition
            else r.startAtMs.takeIf { it > 0 && !r.played }
                // An archive starts at the programme's start: some servers hand it as a list the player reads as live, whose
                // default place is its live end, "now" (GitHub #16, EDEM). 1 ms, not 0: Media3 reads a start of 0 as "no start given".
                ?: 1L.takeIf { archiveSpan != null }
        // (A reconnecting archive stays where it was too: starting over would replay what was seen.)
        noteWatch(force = true) // the connection that ends here
        startCount++
        stallNotes.reset()
        watch.reset()
        startedAtMs = SystemClock.elapsedRealtime()
        startedBytes = loaded.get()
        main.removeCallbacks(notStarted)
        main.postDelayed(notStarted, NOT_STARTED_MS)
        main.removeCallbacks(retryRunnable)
        reconnector.onStarted()
        frozenPicture.reset()
        slowPicture.reset()
        soundHoles = 0
        loadControl?.untrueMs = 0
        // A player-side client: same pool as the app's, plus the catch-up end tag (see SealCatchupInterceptor).
        val network = OkHttpDataSource.Factory(http.newBuilder().addInterceptor(SealCatchupInterceptor()).addInterceptor(ManifestTokenInterceptor()).addInterceptor(LiveListInterceptor()).build())
            .setUserAgent(r.userAgent)
            // Radios send the song only to a client that asks for it: DefaultHttpDataSource does, OkHttpDataSource does not.
            .setDefaultRequestProperties(if (r.headers.keys.any { it.equals("Icy-MetaData", ignoreCase = true) }) r.headers else r.headers + ("Icy-MetaData" to "1"))
            .setTransferListener(byteCounter)
        // Links go over the network; recordings (file://) and picked files (content://) are read locally, recordings on a
        // network folder (smb://) from there.
        // Stalker portal channels are stored as stalker:// links: each connect (and reconnect) asks the portal for a fresh one.
        val dataSource = androidx.media3.datasource.ResolvingDataSource.Factory(androidx.media3.datasource.DefaultDataSource.Factory(context) { SmbOrOther(network.createDataSource()) { app.dayiplayer.data.record.NasConfig.from(settings) } }) { spec ->
            val proxied = UdpProxy.rewrite(spec.uri.toString(), settings.udpProxy)
            if (proxied != spec.uri.toString()) spec.withUri(android.net.Uri.parse(proxied))
            else if (spec.uri.scheme != app.dayiplayer.data.stalker.StalkerLinks.SCHEME) {
                val own = withOwnPlutoSession(spec.uri.toString(), plutoSid)
                if (own == spec.uri.toString()) spec else spec.withUri(android.net.Uri.parse(own))
            }
            else spec.withUri(android.net.Uri.parse(app.dayiplayer.data.stalker.StalkerLinks.resolve(spec.uri.toString()) ?: throw java.io.IOException("The portal gave no link for this channel")))
                .withAdditionalHeaders(app.dayiplayer.data.stalker.StalkerLinks.headers(spec.uri.toString()))
        }
        // Rewind live TV: an ordinary live link plays from the buffer once it has a few seconds (else as usual).
        val local = if (bufferable(r)) bufferedLocal?.takeIf { bufferedLink == r.url && liveBuffer?.alive == true } ?: run { startBuffer(r); return } else null
        // What plays now isn't buffered (an archive, a film, DRM): the buffer of the channel before it lets go of its connection.
        if (local == null) dropBuffer()
        val item = MediaItem.Builder()
            .setUri(local ?: r.url)
            .setMimeType(if (local != null) androidx.media3.common.MimeTypes.APPLICATION_M3U8 else r.forcedMime ?: r.manifestMime ?: StreamType.mimeFromUrl(r.url))
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(1f).setMaxPlaybackSpeed(1f).build())
            .apply {
                r.subtitle?.let { s ->
                    val mime = if (s.path.endsWith(".vtt", ignoreCase = true)) androidx.media3.common.MimeTypes.TEXT_VTT else androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
                    setSubtitleConfigurations(
                        listOf(
                            MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(java.io.File(s.path)))
                                .setMimeType(mime).setLanguage(s.language).setLabel(s.label).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build(),
                        ),
                    )
                }
            }
            .build()
        val live = archiveSpan == null && !r.channelKey.startsWith(VOD_KEY) && StreamType.lengthIsMadeUp(r.url)
        // Plain TS links hand the decoder whole pictures (WholePictures.kt) unless Settings → Playback turns it off. A beta
        // setting puts DVB subtitles on the stream's clock (SubtitleClock.kt). With both off the extractors stay as they are.
        // A channel whose damaged sound ended it once goes through the same readers of ours, which leave such frames out.
        val syncSubtitles = settings.playback.syncDvbSubtitles || r.channelKey in damagedSoundChannels
        val plain = if (settings.compatVideo) EXTRACTORS_COMPAT else EXTRACTORS
        val tsFlags = if (settings.compatVideo) 0 else TS_FLAGS
        // (The subtitle clock's factory does the FLV fix itself.)
        val extractors = when {
            settings.playback.wholePictures -> SubtitleClockExtractorsFactory(plain, tsFlags, TS_SUBTITLES) {
                if (syncSubtitles) SubtitleClockPayloadReaderFactory(tsFlags, TS_SUBTITLES, wholePictures = true)
                else WholePictureReaders(tsFlags, TS_SUBTITLES)
            }
            syncSubtitles -> SubtitleClockExtractorsFactory(plain, tsFlags, TS_SUBTITLES)
            else -> FlvFixingExtractors(plain)
        }
        val factory = DefaultMediaSourceFactory(if (live) androidx.media3.datasource.DataSource.Factory { LengthUnknown(dataSource.createDataSource()) } else dataSource, extractors)
        r.drm?.let { spec -> val manager = DrmSupport.sessionManager(spec, network); factory.setDrmSessionManagerProvider { manager } }
        // A kind of link this build has no player part for (rtsp://, Smooth Streaming): the error card, not a crash (report #132).
        val rawSource = try {
            val plainHls = r.drm == null && item.localConfiguration?.mimeType == androidx.media3.common.MimeTypes.APPLICATION_M3U8
            // A live HLS channel read as one TS stream (setting, off by default), so every sound PID is a track. Not archives,
            // films, DRM or the rewind buffer; a channel that failed so before it played goes back to the HLS player.
            allAudioPath = settings.playback.hlsAllAudio && plainHls && live && local == null && r.channelKey !in allAudioFailed
            hlsChannelKey = r.channelKey.takeIf { plainHls && !allAudioPath }
            val nonIdr = plainHls && r.channelKey in nonIdrHlsChannels
            if (allAudioPath) {
                androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory({ HlsAsTsDataSource(dataSource.createDataSource()) }, extractors)
                    .createMediaSource(item.buildUpon().setMimeType(androidx.media3.common.MimeTypes.VIDEO_MP2T).build())
            } else if (hlsReadStream == r.url && plainHls) {
                androidx.media3.exoplayer.hls.HlsMediaSource.Factory(dataSource).setAllowChunklessPreparation(false)
                    .setExtractorFactory(
                        if (syncSubtitles) SubtitleClockHlsExtractorFactory(ignorePlaylistCodecs = true, allowNonIdrKeyframes = nonIdr)
                        else HlsIgnoringPlaylistCodecs(if (nonIdr) nonIdrHlsExtractors() else androidx.media3.exoplayer.hls.HlsExtractorFactory.DEFAULT),
                    )
                    .createMediaSource(item)
            } else if (syncSubtitles && plainHls && item.localConfiguration?.subtitleConfigurations.isNullOrEmpty()) {
                // A subtitle file of the viewer's own is only added by the factory below: that one keeps the plain extractors.
                androidx.media3.exoplayer.hls.HlsMediaSource.Factory(dataSource).setExtractorFactory(SubtitleClockHlsExtractorFactory(allowNonIdrKeyframes = nonIdr)).createMediaSource(item)
            } else if (nonIdr && item.localConfiguration?.subtitleConfigurations.isNullOrEmpty()) {
                androidx.media3.exoplayer.hls.HlsMediaSource.Factory(dataSource).setExtractorFactory(nonIdrHlsExtractors()).createMediaSource(item)
            } else factory.createMediaSource(item)
        } catch (e: IllegalStateException) {
            val kind = android.net.Uri.parse(r.url).scheme ?: "?"
            app.dayiplayer.data.EventLog.problem("Player", "No player for $kind links: ${e.cause?.message ?: e.message}")
            showIssue(PlaybackIssue.UNSUPPORTED_FORMAT, "$kind://")
            return
        }
        val source = SubtitleOffsetMediaSource(rawSource) { subtitleOffsetUs }
        if (place != null) player.setMediaSource(source, place) else player.setMediaSource(source, /* resetPosition = */ true)
        player.prepare()
        if (pausedAtMs == null) player.play() else player.pause()
    }

    /**
     * Live (not a film or an archive), a web link with no DRM or DASH, and not already found unbufferable. A film or an
     * episode is known by its key: [Request.film] is only decided once it has played.
     */
    private fun bufferable(r: Request): Boolean = settings.liveRewind && !isFilm() && !r.channelKey.startsWith(VOD_KEY) && r.drm == null && unbufferable != r.url &&
        r.manifestMime != androidx.media3.common.MimeTypes.APPLICATION_MPD && (r.url.startsWith("http://") || r.url.startsWith("https://")) &&
        !r.url.substringBefore('?').endsWith(".mpd") && UdpProxy.rewrite(r.url, settings.udpProxy) == r.url

    /** The rewind buffer stops downloading and forgets what it kept: one-connection accounts need the connection back. */
    private fun dropBuffer() {
        bufferStart?.cancel()
        if (bufferedLink == null && liveBuffer?.alive != true) return
        liveBuffer?.clear()
        bufferedLink = null
        bufferedLocal = null
    }

    /** The buffer being started; what it leads to counts only while it is this one. */
    private var bufferStart: kotlinx.coroutines.Job? = null

    private fun startBuffer(r: Request) {
        // Asked for again (a retry, the app coming back) while it still starts: one download, and it plays once that is ready.
        if (bufferStart?.isActive == true && bufferedLink == r.url) return
        bufferStart?.cancel()
        val window = settings.liveRewindMinutes * 60_000L
        val buffer = liveBuffer?.takeIf { it.windowMs == window } ?: LiveBuffer(java.io.File(context.cacheDir, "live"), http, window).also { liveBuffer?.stop(); liveBuffer = it }
        bufferedLink = r.url
        bufferedLocal = null
        bufferStart = bufferScope.launch {
            val askedMs = SystemClock.elapsedRealtime()
            val local = buffer.start(r.url, r.userAgent, r.headers)
            if (request?.url != r.url) return@launch // another channel meanwhile
            if (local == null) {
                unbufferable = r.url
                app.dayiplayer.data.EventLog.note("Player", "The rewind buffer didn't start in ${(SystemClock.elapsedRealtime() - askedMs) / 1000} s (${buffer.failure}): playing without it")
            } else bufferedLocal = local
            bufferStart = null
            startCurrent()
        }
    }

    /**
     * Channels whose damaged Dolby Digital sound ended them (reports 649, 663, 678): read by our own readers, and the sound
     * decoded here, as silence can take the place of what is missing only in decoded sound. For this run of the app.
     */
    private val damagedSoundChannels = mutableSetOf<String>()
    private var soundDamaged = false

    /** Holes filled with silence since the channel started ([SteadySoundSink], on the playback thread). */
    @Volatile private var soundHoles = 0

    private fun damagedSound(error: PlaybackException) =
        generateSequence<Throwable>(error) { it.cause }.any { it is IndexOutOfBoundsException || it.message == "Sample MIME type is null." }

    /** The box's own sound decoder failed: FFmpeg's from now on, for this run of the app (GitHub #88). */
    private var softwareAudio = false

    /**
     * Neither the box's sound decoder nor FFmpeg can open this stream's sound (report #40: LATM AAC in TS that no decoder
     * takes): this channel plays its picture without sound instead of stopping. Cleared when another channel starts.
     */
    private var silentAudio = false

    /** Set by [buildPlayer]: this channel's picture is decoded in software, because the box's own decoder failed on it (see [PictureDecoderChoice]). */
    private var softwareVideo = false
    private val frozenPicture = FrozenPictureWatch()
    private val slowPicture = SlowPictureWatch()
    private val dropBurst = DropBurstWatch()
    private var lastZapStartMs: Long? = null
    private val zapRunnable = Runnable { startCurrent() }
    private var decoderRetryPending = false
    private var tooLargeNoted = false
    /** The player replaced another and has not opened its picture decoder yet. */
    private var freshPlayer = false
    private val freshPlayerRetry = Runnable {
        decoderRetryPending = false
        startCurrent(keepPlace = true)
    }
    private val decoderRetry = Runnable {
        decoderRetryPending = false
        dropBurst.reset()
        if (request != null) rebuildAndResume()
    }

    private fun cancelDecoderRetry() {
        main.removeCallbacks(decoderRetry)
        main.removeCallbacks(freshPlayerRetry)
        decoderRetryPending = false
    }

    /**
     * The box's Amlogic hardware decoder is failing (reports #50, #53, #54: it then panicked the whole box). A new player,
     * and so a new decoder, no sooner after the last start than a channel change would. False when it does not apply
     * (another decoder, software already in use, or a picture too large for software after a second failure).
     */
    private fun amlogicFailed(why: String, video: Format?): Boolean {
        val r = request ?: return false
        if (softwareVideo || settings.preferSoftwareDecoder || !isAmlogicDecoder(videoDecoder)) return false
        if (decoderRetryPending) return true // the same failure, already being dealt with
        val now = SystemClock.elapsedRealtime()
        val next = decoderChoice.onHardwareFailed(r.channelKey, video?.width ?: 0, video?.height ?: 0, now)
        val what = when (next) {
            PictureDecoderChoice.Next.HARDWARE_AGAIN -> "trying it afresh"
            PictureDecoderChoice.Next.SOFTWARE -> "software video decoder for this channel"
            PictureDecoderChoice.Next.NOTHING -> "again, and the picture is too large for the software one"
        }
        if (next != PictureDecoderChoice.Next.NOTHING || !tooLargeNoted) app.dayiplayer.data.EventLog.note("Player", "$why on $videoDecoder: $what")
        if (next == PictureDecoderChoice.Next.NOTHING) {
            tooLargeNoted = true
            return false
        }
        val wait = zapWaitMs(lastZapStartMs, now)
        lastZapStartMs = now + wait
        decoderRetryPending = true
        main.postDelayed(decoderRetry, wait)
        return true
    }

    /** A new player with the decoders chosen now; it plays nothing yet. */
    private fun rebuildPlayer() {
        // The place goes along: a new player for a setting or a speed started a film over.
        val at = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        player.removeListener(listener)
        player.release()
        player = buildPlayer(settings)
        if (at > 0) player.seekTo(at)
        applyPreferences(settings)
        boundView?.player = player
        freshPlayer = true
    }

    /**
     * A new player that never sees the old view's surface. Hiding and showing the view kept the same buffer queue, so
     * every new decoder was refused it ("already connected", report #123): only a new view gets a new one.
     */
    internal fun rebuildPlayerOnNewView() {
        boundView = null
        rebuildPlayer()
        videoViewEpoch.update { it + 1 }
    }

    /**
     * A player just built could not open its picture decoder. Releasing the old one gives up waiting after a moment, and
     * a stuck decoder then still holds the screen ("already connected", report #75): the same player once more, a little
     * later, before this counts against the box's decoder.
     */
    private fun retryFreshPlayer() {
        freshPlayer = false
        app.dayiplayer.data.EventLog.note("Player", "The new player could not open the picture decoder: once more in a moment")
        lastZapStartMs = SystemClock.elapsedRealtime() + FRESH_PLAYER_WAIT_MS
        decoderRetryPending = true
        main.postDelayed(freshPlayerRetry, FRESH_PLAYER_WAIT_MS)
        _state.update { it.copy(isBuffering = true) }
    }

    /** For the log: how much each decoder took in and gave out, which shows which one a stall is in (upstream report 318). */
    private fun decoderCounts(p: ExoPlayer): String {
        fun of(name: String, c: androidx.media3.exoplayer.DecoderCounters?) =
            c?.let { it.ensureUpdated(); "$name ${it.queuedInputBufferCount} in, ${it.renderedOutputBufferCount} out" } ?: "$name no decoder"
        return of("picture", p.videoDecoderCounters) + ", " + of("sound", p.audioDecoderCounters)
    }

    /**
     * A stall with the picture decoder stuck (report #113). Asking it to flush for the reconnect hung the player's thread,
     * and leaving the video then froze the app. So a new player, which closes that decoder without flushing it, and a new
     * video view, as a decoder that doesn't even close still holds the old surface. It plays nothing until the reconnect.
     */
    private fun replaceStuckDecoder(picture: androidx.media3.exoplayer.DecoderCounters?) {
        // Tunnelled frames aren't counted as shown.
        if (picture == null || settings.useTunneling) return
        picture.ensureUpdated()
        if (!pictureDecoderStuck(picture.queuedInputBufferCount, picture.renderedOutputBufferCount)) return
        app.dayiplayer.data.EventLog.note("Player", "The picture decoder is stuck (${picture.queuedInputBufferCount} in, ${picture.renderedOutputBufferCount} shown): a new player")
        val place = player.currentPosition.takeIf { isFilm() && player.playbackState != Player.STATE_ENDED }
        decoderStuck.set(true)
        rebuildPlayerOnNewView()
        forgetTracks()
        if (place != null) player.seekTo(place)
    }

    /** A new player lists no tracks yet: the channel's own sound and subtitle picks go back as they arrive. */
    private fun forgetTracks() {
        audioChecked = false
        surroundChecked = false
        subtitlesChecked = false
        tracksNoted = null
    }

    /** A new player with the decoders chosen now, carrying on where the stream was. */
    private fun rebuildAndResume() {
        val place = player.currentPosition.takeIf { (isFilm() || rewound) && player.playbackState != Player.STATE_ENDED }
        rebuildPlayer()
        forgetTracks()
        if (place != null) player.seekTo(place) // startCurrent reads a film's place from the player, and the new one knows none
        startCurrent(keepPlace = true)
    }

    /** A list read as one stream failed or stalled before it played: once, the usual HLS player instead. */
    private fun leaveAllAudioPath(r: Request, why: String): Boolean {
        if (!allAudioPath || r.played) return false
        rememberAllAudioFailed(r.channelKey)
        app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(r.url)}: every sound track failed (${app.dayiplayer.data.Logs.clean(why).take(160)}); the usual HLS player instead")
        main.removeCallbacks(retryRunnable)
        reconnector.reset()
        _state.update { it.copy(retrying = 0, notice = null) }
        startCurrent()
        return true
    }

    internal fun handleError(error: PlaybackException) {
        val r = request ?: return
        lastError = httpStatus(error)?.let { "HTTP $it" } ?: error.errorCodeName
        if (leaveAllAudioPath(r, generateSequence<Throwable>(error) { it.cause }.last().let { it.message ?: it.javaClass.simpleName })) return
        // Report 189: the rewind buffer's files were gone from the cache while the channel played. The take-in can't write
        // into a missing folder, so every retry opened the same missing list until the channel was changed.
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND && bufferedLocal != null &&
            player.currentMediaItem?.localConfiguration?.uri?.toString() == bufferedLocal
        ) {
            app.dayiplayer.data.EventLog.note("Player", "The rewind buffer's files are gone: starting it again")
            dropBuffer()
            _state.update { it.copy(isBuffering = true) }
            startCurrent()
            return
        }
        // A portal's link refused before it played (report 305: create_link's answered 404 every time): the channel's own
        // link, or back to create_link's, once each.
        val refused = httpStatus(error)
        // A portal that stops taking a session after a day (upstream GitHub #142): the next connect signs in anew.
        if (refused != null && refused in 400..499) app.dayiplayer.data.stalker.StalkerLinks.link(r.url)?.let { app.dayiplayer.data.stalker.StalkerLinks.refused += it.playlistId }
        if (!r.played && refused != null && refused in 400..599 && r.url.startsWith(app.dayiplayer.data.stalker.StalkerLinks.SCHEME + "://") &&
            app.dayiplayer.data.stalker.StalkerLinks.failed(r.url)
        ) {
            app.dayiplayer.data.EventLog.note("Stalker", "the link failed (HTTP $refused): trying the other one")
            startCurrent(keepPlace = true)
            return
        }
        when {
            damagedSound(error) && r.drm == null && damagedSoundChannels.add(r.channelKey) -> {
                soundDamaged = true
                app.dayiplayer.data.EventLog.note("Player", "The channel's sound comes damaged (${generateSequence<Throwable>(error) { it.cause }.last().message}): what can't be read is left out")
                rebuildAndResume()
                return
            }
            audioDecoderFailed(error) && !softwareAudio && !settings.preferSoftwareAudio -> {
                // GitHub #88 (Fire TV Stick 4K Max): MPEG Layer 2 sound that the box's decoder can't take. The same
                // channel again with the software decoder, as "Prefer software audio decoder" would.
                softwareAudio = true
                app.dayiplayer.data.EventLog.note("Player", "Sound decoder failed (${(error as androidx.media3.exoplayer.ExoPlaybackException).rendererFormat?.sampleMimeType}): software audio from now on")
                rebuildAndResume()
                return
            }
            audioDecoderFailed(error) && (softwareAudio || settings.preferSoftwareAudio) && !silentAudio -> {
                // The software decoder could not open the sound either: a picture without sound beats no picture.
                silentAudio = true
                app.dayiplayer.data.EventLog.note("Player", "No decoder can play this sound (${(error as androidx.media3.exoplayer.ExoPlaybackException).rendererFormat?.sampleMimeType}): playing without sound")
                onNotice?.invoke("This channel's sound can't be played on this device: playing without it")
                rebuildAndResume()
                return
            }
            freshPlayer && videoDecoderFailed(error) && error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> {
                retryFreshPlayer()
                return
            }
            videoDecoderFailed(error) && amlogicFailed("The picture decoder failed (${error.errorCodeName})", (error as androidx.media3.exoplayer.ExoPlaybackException).rendererFormat) -> {
                _state.update { it.copy(isBuffering = true) }
                return
            }
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                player.seekToDefaultPosition()
                player.prepare()
                return
            }
            // Raima (TOX3, report #166): the HLS playlist describes other tracks than the stream carries, so the player
            // can't match them. Read the stream itself (as for a playlist that lists no sound), before any other link
            // form: the .ts form of these links is refused (403), which then blamed the provider.
            hlsTracksMismatch(error) && hlsReadStream != r.url && r.drm == null &&
                player.currentMediaItem?.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8 -> {
                hlsReadStream = r.url
                app.dayiplayer.data.EventLog.note("Player", "The playlist's tracks don't match the stream: reading the stream itself")
                startCurrent(keepPlace = true)
                return
            }
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED && r.forcedMime == null && !r.played -> {
                // URL without an extension that is actually HLS: retry once as HLS.
                request = r.copy(forcedMime = MimeTypes.APPLICATION_M3U8)
                startCurrent()
                return
            }
        }
        val status = httpStatus(error)
        val issue = PlaybackIssue.classify(status, error.errorCode, r.played)
        // The server doesn't know this link: the next form of it.
        val next = r.alternatives.firstOrNull()
        if (next != null && !r.played && StreamFallback.nextFormWorthTrying(issue)) {
            app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(r.url)} failed (${status?.let { "HTTP $it" } ?: error.errorCodeName}); next: ${app.dayiplayer.data.Logs.archiveForm(next)}")
            request = r.copy(url = next, originalUrl = next, forcedMime = null, alternatives = r.alternatives.drop(1))
            forgetArchiveForm()
            startCurrent()
            return
        }
        // A catch-up link is built from the playlist's own catchup template: swapping the extension
        // produces a URL the provider never promised. On Huawei UWP archives the .ts form of a playseek
        // link 404s unconditionally, so when such a link hiccuped mid-playback the swap abandoned the
        // working stream for a dead one and the reconnect loop kept hitting 404.
        val other = if (r.url.contains("playseek=", ignoreCase = true)) null else StreamFallback.otherFormat(r.url)
        if (other != null && !r.played && StreamFallback.worthTrying(issue, r.triedOtherFormat)) {
            // Logged here too: a report showed only the other form's failure, never why the channel's own link failed.
            app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(r.url)} failed (${status?.let { "HTTP $it" } ?: error.errorCodeName}); trying ${app.dayiplayer.data.Logs.archiveForm(other)}")
            request = r.copy(url = other, forcedMime = null, triedOtherFormat = true)
            forgetArchiveForm()
            workingUrl[r.channelKey] = other // kept only if it plays (cleared below on a second failure)
            startCurrent()
            return
        }
        if (r.triedOtherFormat && !r.played) {
            // The other format failed too: reconnect attempts (and "Try again") use the channel's own link.
            workingUrl.remove(r.channelKey)
            request = r.copy(url = r.originalUrl, forcedMime = null)
        }
        // The deepest cause says where it failed ("Failed to connect to host:port"): a report alone showed no more than the code.
        // No message: the full class name and where it was thrown, which a shrunk build's mapping can look up ("l" alone, in
        // reports 239–289, and a bare IllegalArgumentException starting films, report 280, couldn't be).
        // Report 324: shrinking gave Media3's "stuck list" the name of an unrelated class; these say what happened in words.
        val cause = generateSequence(error.cause) { it.cause }.lastOrNull()?.let {
            " — " + when (it) {
                is androidx.media3.exoplayer.hls.playlist.HlsPlaylistTracker.PlaylistStuckException -> "the live list stopped updating"
                is androidx.media3.exoplayer.hls.playlist.HlsPlaylistTracker.PlaylistResetException -> "the live list started over"
                else -> app.dayiplayer.data.Logs.clean(it.message ?: "${it.javaClass.name} at ${it.stackTrace.firstOrNull()}")
            }
        }.orEmpty()
        val what = "${app.dayiplayer.data.Logs.archiveForm(r.url)}: ${status?.let { "HTTP $it" } ?: error.errorCodeName} (${issue.name}), played=${r.played}$cause"
        // A stream Dayi Player can't decode is Dayi Player's to fix; dead channels and busy accounts are the provider's.
        // Nor a picture larger than any of the device's decoders takes (upstream report 558: 4K H.264 on a small box).
        val beyondDevice = player.currentTracks.groups.any { g -> g.type == C.TRACK_TYPE_VIDEO && (0 until g.length).any { g.getTrackSupport(it) == C.FORMAT_EXCEEDS_CAPABILITIES } }
        if (issue == PlaybackIssue.UNSUPPORTED_FORMAT && !beyondDevice) app.dayiplayer.data.EventLog.problem("Player", what) else app.dayiplayer.data.EventLog.note("Player", what)
        reconnector.onIssue(issue, status?.let { "HTTP $it" } ?: error.errorCodeName, played = r.played)
    }

    override fun togglePause() {
        if (request == null) return
        val paused = pausedAtMs
        if (paused == null) {
            player.pause()
            pausedAtMs = SystemClock.elapsedRealtime()
            rewound = true // live TV picks up from here, behind the live picture
            _state.update { it.copy(isPaused = true) }
        } else {
            pausedAtMs = null
            _state.update { it.copy(isPaused = false) }
            when {
                isFilm() -> player.play() // a paused film carries on from the same place
                // Long pauses on live streams: rejoin the live edge with a fresh connection.
                SystemClock.elapsedRealtime() - paused > LIVE_REJOIN_MS -> { rewound = false; startCurrent() }
                else -> player.play()
            }
        }
    }

    /** A resync changed the playing channel's link (e.g. a rotated token): later reconnects use it. */
    fun updateUrl(channelKey: String, url: String) {
        val r = request ?: return
        if (r.channelKey != channelKey || r.originalUrl == url) return
        // Playing on the other format: follow the new link in that same format.
        val onFallback = r.url != r.originalUrl
        request = r.copy(url = if (onFallback) StreamFallback.otherFormat(url) ?: url else url, originalUrl = url, forcedMime = null)
    }

    /** Leaves a pause and rejoins the live edge with a fresh connection. */
    fun goLive() {
        if (request == null) return
        pausedAtMs = null
        rewound = false
        _state.update { it.copy(isPaused = false) }
        startCurrent()
    }

    override fun retryNow() {
        // "Try again" starts over from the best known link, with format guessing allowed again.
        request = request?.let { r ->
            r.copy(url = workingUrl[r.channelKey] ?: r.originalUrl, forcedMime = null, triedOtherFormat = false, played = false)
        }
        reconnector.reset()
        _state.update { it.copy(error = null, issue = null, issueDetail = null, isBuffering = true) }
        startCurrent(keepPlace = true)
    }

    /**
     * The archived programme playing (start, stop), or null for live TV. Some providers hand catch-up as a
     * list the player reads as live — the duration it reports then covers the last few segments — so the
     * programme's own span is what the bar measures against.
     */
    @Volatile var archiveSpan: Pair<Long, Long>? = null

    /** The channel's live link while an archive plays: an archive form that is this link plus a query can be ignored. */
    @Volatile var archiveLive: String? = null

    /**
     * The same archive from a later start (epoch ms), as the caller's list of forms: a stream that can't seek (an Xtream or
     * Flussonic .ts archive) reopens at the place instead, since Media3 sends a seek in it back to its start (GitHub #105).
     */
    @Volatile var archiveFrom: ((startMs: Long) -> List<String>)? = null

    /** How far into the programme the archive link playing starts (it was reopened there, or asked for from there). */
    private var archiveOffsetMs = 0L

    /** The link just handed to [play] starts this far into the programme (rewinding out of live TV). */
    fun startArchiveAt(offsetMs: Long) { archiveOffsetMs = offsetMs }

    /** An archive link started playing: the link as the caller listed it. */
    var onArchivePlayed: ((url: String) -> Unit)? = null

    /** The archive playing can't seek (its timeline says so): jumps and reconnects reopen it at the place. */
    private var archiveUnseekable = false

    /**
     * Report 325: the archive comes as a live-style list that holds only what has played so far of a timeshift from the
     * programme (?utc=, EDEM-style servers): a jump past its end reopens the link there, as for a stream that can't seek.
     */
    private var archiveGrowing = false

    /** Another archive link (or another channel) starts: what was found about the last one doesn't hold for it. */
    private fun forgetArchiveForm() {
        archiveOffsetMs = 0
        archiveUnseekable = false
        archiveGrowing = false
        main.removeCallbacks(reopenRunnable)
        reopenAt = null
    }

    /** The archive link in use starts part way into the programme: another engine has to start from the caller's own link. */
    internal val archiveReopened: Boolean get() = archiveSpan != null && archiveOffsetMs > 0

    private fun noteArchiveSeekable(timeline: androidx.media3.common.Timeline) {
        if (archiveSpan == null || archiveUnseekable || timeline.isEmpty) return
        val w = timeline.getWindow(player.currentMediaItemIndex.coerceIn(0, timeline.windowCount - 1), androidx.media3.common.Timeline.Window())
        if (w.isPlaceholder) return
        if (w.isLive && w.isSeekable) {
            if (!archiveGrowing) app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(request?.url.orEmpty())} is a growing list: a jump past its end reopens the archive there")
            archiveGrowing = true
            return
        }
        if (w.isSeekable) return
        archiveUnseekable = true
        app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(request?.url.orEmpty())} can't seek: a jump reopens the archive at that place")
    }

    /**
     * The archive link of the form playing now, from [targetMs] into the programme; null when there's no list to make it from.
     * [forwardFromMs]: a jump forward from there, which must not land back before it.
     */
    private fun archiveLinkAt(r: Request, targetMs: Long, forwardFromMs: Long? = null): Request? {
        val span = archiveSpan ?: return null
        val from = archiveFrom ?: return null
        fun form(startMs: Long) = runCatching { from(startMs) }.getOrNull()?.let { sameArchiveForm(it, r.alternatives.size) }
        var start = archiveReopenStart(span.first, span.second, targetMs, minutes = false, forwardFromMs)
        var link = form(start) ?: return null
        if (MINUTE_ARCHIVE.containsMatchIn(link)) {
            start = archiveReopenStart(span.first, span.second, targetMs, minutes = true, forwardFromMs)
            link = form(start) ?: return null
        }
        val url = if (r.url != r.originalUrl) StreamFallback.otherFormat(link) ?: link else link
        archiveOffsetMs = start - span.first
        app.dayiplayer.data.EventLog.note("Player", "Archive reopened ${archiveOffsetMs / 1000}s in: ${app.dayiplayer.data.Logs.archiveForm(url)}")
        return r.copy(url = url, originalUrl = link, archiveChecked = true)
    }

    /**
     * How far the archive link playing has got from where it starts: a live-style list that slides on (a timeshift) counts
     * from its first piece, not from where its window starts now; any other link is its own position.
     */
    private fun archiveLinkPositionMs(p: Player): Long {
        val t = p.currentTimeline
        if (t.isEmpty) return p.currentPosition
        val w = t.getWindow(p.currentMediaItemIndex.coerceIn(0, t.windowCount - 1), androidx.media3.common.Timeline.Window())
        return (if (w.isPlaceholder) 0 else w.positionInFirstPeriodMs.coerceAtLeast(0)) + p.currentPosition
    }

    /**
     * #105 (Denio-7): the archive link that plays, from the programme's start (a link reopened later in the programme is
     * made again from its start), for recording the programme; null while no archive plays.
     */
    fun archiveLinkFromStart(): String? {
        val r = request ?: return null
        val span = archiveSpan ?: return null
        if (archiveOffsetMs == 0L) return r.url
        val link = archiveFrom?.let { runCatching { it(span.first) }.getOrNull() }?.let { sameArchiveForm(it, r.alternatives.size) } ?: return null
        return if (r.url != r.originalUrl) StreamFallback.otherFormat(link) ?: link else link
    }

    /** A jump waiting to reopen the archive (held arrows send several): where it lands, and where the first one began. */
    private var reopenAt: Pair<Long, Long>? = null

    private val reopenRunnable = Runnable {
        val (target, began) = reopenAt ?: return@Runnable
        reopenAt = null
        val moved = request?.let { archiveLinkAt(it, target, began.takeIf { target > it }) } ?: return@Runnable
        request = moved
        reconnector.reset()
        _state.update { it.copy(isBuffering = true, error = null, issue = null, issueDetail = null) }
        startCurrent()
    }

    /** The server answered every archive link with live TV (GitHub #31): the caller plays the channel live and says so. */
    var onArchiveIgnored: (() -> Unit)? = null

    /** A short message for the viewer (the caller shows it), such as a channel playing without its sound. */
    var onNotice: ((String) -> Unit)? = null

    /**
     * Once an archive link's window is known (its timeline arrived): did the server ignore the archive query? Then the
     * next form, or the caller takes over. Checked once per link: a growing list (EDEM) changes its window all the time.
     */
    private fun checkArchiveWindow(timeline: androidx.media3.common.Timeline) {
        val r = request ?: return
        val span = archiveSpan ?: return
        if (r.archiveChecked || timeline.isEmpty) return
        val window = timeline.getWindow(player.currentMediaItemIndex.coerceIn(0, timeline.windowCount - 1), androidx.media3.common.Timeline.Window())
        if (window.durationMs == C.TIME_UNSET || window.durationMs <= 0) return // not known yet: the next update
        request = r.copy(archiveChecked = true)
        val now = System.currentTimeMillis()
        val form = app.dayiplayer.data.Logs.archiveForm(r.url)
        val from = span.first + archiveOffsetMs // where this link starts: later than the programme after a rewind out of live TV
        val list = archiveListNote(window.isLive, window.durationMs, window.windowStartTimeMs, from, now)
        if (!archiveIgnored(r.url, archiveLive, window.isLive, window.durationMs, window.windowStartTimeMs, from, span.second, now)) {
            app.dayiplayer.data.EventLog.note("Player", "$form: playing as the archive ($list)")
            return
        }
        // No clock in the list: a timeshift server (?utc=, ?offset=&utcstart=) answers with a live-style list that starts at
        // the programme, and one that ignored the query with its live list (#31): the live list itself tells them apart.
        val live = archiveLive
        val hls = player.currentManifest as? androidx.media3.exoplayer.hls.HlsManifest
        if (window.windowStartTimeMs == C.TIME_UNSET && hls != null && live != null) {
            val names = segmentNames(hls.mediaPlaylist.segments.map { it.url })
            val headers = r.headers + ("User-Agent" to r.userAgent)
            Thread {
                val liveNames = runCatching { liveSegmentNames(http, live, headers) }.getOrNull()
                main.post {
                    if (request?.url != r.url) return@post
                    when {
                        liveNames == null -> archiveIsLive(r, "$list; the live list didn't load to compare")
                        liveNames.none { it in names } -> app.dayiplayer.data.EventLog.note("Player", "$form: playing as the archive ($list, other segments than live TV: a timeshift from the programme)")
                        else -> archiveIsLive(r, "$list, the same segments as live TV")
                    }
                }
            }.start()
            return
        }
        archiveIsLive(r, list)
    }

    /** The server ignored the archive link: the next form, or the caller plays the channel live. */
    private fun archiveIsLive(r: Request, why: String) {
        val next = r.alternatives.firstOrNull()
        app.dayiplayer.data.EventLog.note("Player", "${app.dayiplayer.data.Logs.archiveForm(r.url)}: the server sent live TV, not the archive ($why)" + (next?.let { "; next: ${app.dayiplayer.data.Logs.archiveForm(it)}" } ?: ""))
        if (next != null) {
            request = r.copy(url = next, originalUrl = next, forcedMime = null, alternatives = r.alternatives.drop(1))
            forgetArchiveForm()
            startCurrent()
        } else {
            onArchiveIgnored?.invoke()
        }
    }

    override fun seekInfo(): SeekInfo? {
        val p = player
        // An archive knows its own span before the player has parsed anything: the bar is there from the
        // first moment of the stretch, so it does not blink away between one stretch and the next.
        archiveSpan?.let { span ->
            val total = (span.second - span.first).coerceAtLeast(1L)
            val at = reopenAt?.first ?: (archiveOffsetMs + archiveLinkPositionMs(p))
            return SeekInfo(at.coerceIn(0, total), total, live = false)
        }
        if (request == null || !p.isCurrentMediaItemSeekable) return null
        val duration = p.duration
        if (duration == C.TIME_UNSET || duration <= 0) return null
        val live = p.isCurrentMediaItemLive
        // A live list's last few segments aren't worth a bar; Dayi Player's own buffer (Rewind live TV) has one from the start.
        val ownBuffer = bufferedLocal != null && bufferedLink == request?.url
        if (live && duration < MIN_REWIND_MS && !ownBuffer) return null
        return SeekInfo(p.currentPosition.coerceIn(0, duration), duration, live, rewound = live && rewound)
    }

    /** The viewer paused live TV or moved back in it: the bar's Live button and Options → Back to live show. */
    private var rewound = false

    override fun seekTo(positionMs: Long) {
        val info = seekInfo() ?: return
        val target = positionMs.coerceIn(0, info.durationMs)
        // GitHub #105 (RWKomov): something sends an archive back to its start seconds after a jump; the report names the caller.
        val caller = if (target < 1_000 && info.positionMs > 10_000) " from " + Throwable().stackTrace.drop(1).take(4).joinToString(" < ") { "${it.className}.${it.methodName}:${it.lineNumber}" } else ""
        if (archiveSpan != null) app.dayiplayer.data.EventLog.note("Player", "Archive seek ${info.positionMs / 1000}s → ${target / 1000}s of ${info.durationMs / 1000}s$caller")
        // The archive of a programme still on air has nothing past now: a jump there goes back to the channel live.
        val span = archiveSpan
        if (span != null) {
            val now = System.currentTimeMillis()
            if (span.second > now && target > info.positionMs && target >= now - span.first - LIVE_EDGE_MS && onEnded?.invoke() == true) return
        }
        if (archiveSpan != null && (archiveUnseekable || archiveGrowing || archiveOffsetMs > 0) && archiveFrom != null && request != null) {
            // A growing list: within what it holds, an ordinary seek (its window counts from where it now starts).
            val w = player.currentTimeline.takeUnless { it.isEmpty }?.getWindow(player.currentMediaItemIndex, androidx.media3.common.Timeline.Window())
            val held = w?.takeIf { !it.isPlaceholder && it.durationMs != C.TIME_UNSET }?.let { it.positionInFirstPeriodMs.coerceAtLeast(0) to it.durationMs }
            val local = target - archiveOffsetMs
            if (!archiveUnseekable && reopenAt == null && held != null && local in held.first..(held.first + held.second - 3_000)) {
                player.seekTo(local - held.first)
                return
            }
            reopenAt = target to (reopenAt?.second ?: info.positionMs)
            main.removeCallbacks(reopenRunnable)
            main.postDelayed(reopenRunnable, REOPEN_WAIT_MS)
            return
        }
        // Forward into the live end of a rewind window: back to the live edge (going back always goes back, even in a short window).
        val toEdge = info.live && target >= info.durationMs - LIVE_EDGE_MS && target > info.positionMs
        if (info.live) rewound = !toEdge
        watchdog.reset() // a held arrow keeps the player loading: each jump starts the "stuck loading" time over
        if (toEdge) player.seekToDefaultPosition() else player.seekTo(target)
    }

    override fun seekBy(deltaMs: Long) {
        seekInfo()?.let { seekTo(it.positionMs + deltaMs) }
    }

    override fun setSpeed(speed: Float) = player.setPlaybackSpeed(speed)

    override val speed: Float get() = player.playbackParameters.speed

    override fun setSubtitleOffsetMs(offsetMs: Int) {
        subtitleOffsetUs = offsetMs * 1_000L
    }

    override val subtitleOffsetMs: Int get() = (subtitleOffsetUs / 1_000L).toInt()

    override fun stop() {
        // Callers may arrive from a background coroutine (e.g. after a playlist sync): the player only runs on its own thread.
        if (Looper.myLooper() != player.applicationLooper) { main.post { stop() }; return }
        main.removeCallbacks(retryRunnable)
        main.removeCallbacks(zapRunnable)
        cancelDecoderRetry()
        main.removeCallbacks(reopenRunnable)
        reopenAt = null
        request = null
        pausedAtMs = null
        handingOver = false
        val hdr = player.videoFormat?.let { HdrSupport.kindOf(it) } != null
        player.stop()
        player.clearMediaItems()
        _state.value = PlaybackState()
        dropBuffer()
        // Some TVs keep the screen in HDR while the old surface lives, and the menus look washed out (#231).
        if (hdr) rebuildPlayerOnNewView()
    }

    override fun release() {
        main.removeCallbacksAndMessages(null)
        bufferStart?.cancel()
        liveBuffer?.clear()
        player.removeListener(listener)
        player.release()
    }

    override fun audioTracks(): List<TrackOption> = options(C.TRACK_TYPE_AUDIO)
    override fun textTracks(): List<TrackOption> = options(C.TRACK_TYPE_TEXT)
    override fun videoTracks(): List<TrackOption> = options(C.TRACK_TYPE_VIDEO)

    override fun selectVideo(option: TrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val (group, index) = findTrack(option, C.TRACK_TYPE_VIDEO) ?: return
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
        }
        player.trackSelectionParameters = builder.build()
        restartIfTunneled()
    }

    /** True unless the viewer picked a fixed quality for this channel. */
    fun isAutoQuality(): Boolean = player.trackSelectionParameters.overrides.values.none { it.type == C.TRACK_TYPE_VIDEO }

    /** Counts what the network data sources read (not local files), for the Mb/s readout. */
    private val loaded = java.util.concurrent.atomic.AtomicLong()
    private val byteCounter = object : androidx.media3.datasource.TransferListener {
        override fun onTransferInitializing(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
            if (isNetwork) loaded.addAndGet(bytesTransferred.toLong())
        }
        override fun onTransferEnd(source: androidx.media3.datasource.DataSource, dataSpec: androidx.media3.datasource.DataSpec, isNetwork: Boolean) {}
    }

    override fun networkBytes(): Long = loaded.get()

    /** What the picture did while it played (see [WatchStats]). */
    private val watch = WatchStats()
    private var startedAtMs = 0L
    private var startedBytes = 0L

    private fun noteWatch(force: Boolean) {
        val v = player.videoFormat
        watch.summary(
            SystemClock.elapsedRealtime(), loaded.get(), player.videoDecoderCounters?.droppedBufferCount ?: 0,
            player.totalBufferedDuration, videoDecoder, v?.width ?: 0, v?.height ?: 0, force,
        )?.let { app.dayiplayer.data.EventLog.note("Player", it) }
    }

    /** A channel that has not shown a frame a few seconds after it was asked for (a 4K channel that never starts, report 25). */
    private val notStarted = Runnable {
        if (request != null && pausedAtMs == null && !player.isPlaying) {
            val state = when (player.playbackState) { Player.STATE_IDLE -> "idle"; Player.STATE_BUFFERING -> "buffering"; Player.STATE_READY -> "ready"; else -> "ended" }
            val v = player.videoFormat
            app.dayiplayer.data.EventLog.note(
                "Player", "Not playing ${NOT_STARTED_MS / 1000} s after it was asked for: $state, buffer ${player.totalBufferedDuration / 1000.0} s, " +
                    "${"%.1f".format(Locale.US, (loaded.get() - startedBytes) * 8 / 1_000_000.0)} Mb read, video ${v?.let { "${codecName(it)} ${it.width}×${it.height}" } ?: "none yet"}, decoder ${videoDecoder ?: "none yet"}; " +
                    whatWasAsked(),
            )
        }
    }

    /** What isn't playing and what it may be waiting for, for the log: never the server or the path (report 84 had neither). */
    internal fun whatWasAsked(): String {
        val r = request ?: return ""
        val kind = when {
            archiveSpan != null -> "archive"
            r.channelKey.startsWith(VOD_KEY) || r.film -> "film or series"
            else -> "live"
        }
        val type = r.url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
            .takeIf { it.length in 1..5 && it.all(Char::isLetterOrDigit) }?.let { ".$it" } ?: "no extension"
        return "$kind, $type, rewind ${if (settings.liveRewind) "on" else "off"}" +
            (if (bufferedLink == r.url && bufferedLocal == null && bufferable(r)) ", waiting for the rewind buffer" else "") +
            (lastError?.let { ", last error $it" } ?: "")
    }

    /** The last error of what was asked for, for [whatWasAsked]. */
    private var lastError: String? = null

    /** Each stall of a playing channel, one diary line (see [StallNotes]). */
    private val stallNotes = StallNotes()

    private fun stallReading() = StallNotes.Reading(
        SystemClock.elapsedRealtime(), player.totalBufferedDuration, loaded.get(), player.videoDecoderCounters?.droppedBufferCount ?: 0,
    )

    private fun noteStallEnd() {
        val v = player.videoFormat
        stallNotes.onBufferingEnd(stallReading(), videoDecoder, v?.width ?: 0, v?.height ?: 0)?.let { app.dayiplayer.data.EventLog.note("Player", it) }
    }

    /** The video decoder the player opened last (e.g. "c2.qti.avc.decoder", "OMX.google.h264.decoder"). */
    @Volatile private var videoDecoder: String? = null

    /** The picture's HDR against what the screen takes: written to the log once per start, and shown to the viewer when they don't match. */
    private fun noteHdr(format: Format) {
        val kind = HdrSupport.kindOf(format)
        val screen = if (kind == null) null else HdrSupport.screenTypes(context)
        val mismatch = HdrSupport.mismatch(kind, screen)
        if (kind != null && kind != hdrNoted) {
            app.dayiplayer.data.EventLog.note("Player", "Picture: $kind; HDR on this screen: ${screen?.let { if (it.isEmpty()) "none" else "types $it" } ?: "unknown"}")
        }
        hdrNoted = kind
        _state.update { if (it.hdrOnPlainScreen == mismatch) it else it.copy(hdrOnPlainScreen = mismatch) }
    }

    override fun stats(): PlaybackStats {
        val v = player.videoFormat
        val a = player.audioFormat
        return PlaybackStats(
            videoCodec = v?.let { codecName(it) },
            width = v?.width?.takeIf { it > 0 } ?: 0,
            height = v?.height?.takeIf { it > 0 } ?: 0,
            frameRate = v?.frameRate?.takeIf { it > 0 } ?: _state.value.frameRate,
            videoBitrate = v?.bitrate?.takeIf { it > 0 },
            audioCodec = a?.let { codecName(it) },
            audioChannels = a?.channelCount?.takeIf { it > 0 } ?: 0,
            sampleRate = a?.sampleRate?.takeIf { it > 0 } ?: 0,
            bufferedMs = player.totalBufferedDuration,
            droppedFrames = player.videoDecoderCounters?.droppedBufferCount ?: 0,
            decoder = videoDecoder,
            bandwidthKbps = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.getSingletonInstance(context).bitrateEstimate / 1000,
        )
    }

    private fun codecName(f: Format): String =
        (f.codecs?.substringBefore('.')?.takeIf { it.isNotBlank() } ?: f.sampleMimeType?.substringAfter('/') ?: "?").uppercase(Locale.ROOT)

    override fun selectAudio(option: TrackOption) {
        request?.channelKey?.let { key -> TextPick(option.language, option.label, option.formatKey).let { audioPicks[key] = it; savePick(AUDIO_PICK, key, it) } }
        app.dayiplayer.data.EventLog.note("Player", "Audio picked: ${option.label}")
        applyAudio(option)
    }

    /** The sound track picked on each channel, put back when it plays again, after a restart too. */
    private val audioPicks = HashMap<String, TextPick>().apply {
        pickStore.all.forEach { (k, v) -> if (k.firstOrNull() == AUDIO_PICK) TextPick.decode(v as? String)?.let { put(k.drop(1), it) } }
    }
    private var audioChecked = false

    /**
     * A live stream lists its tracks anew now and then (a new period), and Media3 drops a choice made on the old list: the
     * subtitles picked went back seconds later (upstream report 410). Once the channel's pick was put back, it is put back
     * again on a new list that lost it. Not the sound with tunnelling on, where a sound change restarts the stream.
     */
    private fun keepPicks() {
        val key = request?.channelKey ?: return
        if (subtitlesChecked) textPicks[key]?.let { pick -> matchPick(pick, options(C.TRACK_TYPE_TEXT))?.takeIf { !it.selected }?.let(::applyText) }
        if (audioChecked && !settings.useTunneling) audioPicks[key]?.let { pick ->
            matchPick(pick, options(C.TRACK_TYPE_AUDIO))?.takeIf { !it.selected }?.let(::applyAudio)
        }
    }

    /** The track a pick stands for: the same format, else the same language and name, else the same language. */
    private fun matchPick(pick: TextPick, options: List<TrackOption>): TrackOption? =
        options.firstOrNull { pick.formatKey.isNotEmpty() && it.formatKey == pick.formatKey }
            ?: options.firstOrNull { it.language == pick.language && it.label == pick.label }
            // A language-less pick (closed captions) waits for its own track, not another undetermined one listed first.
            ?: options.firstOrNull { pick.language != null && it.language == pick.language }

    /** The channel's own sound choice, if it has one; false lets the defaults (surround first, language) decide. */
    private fun restoreAudio(): Boolean {
        val pick = request?.channelKey?.let { audioPicks[it] } ?: return false
        val options = options(C.TRACK_TYPE_AUDIO)
        if (options.isEmpty()) return true // its tracks aren't listed yet: again when they are
        audioChecked = true
        val match = matchPick(pick, options)
        if (match != null && !match.selected) applyAudio(match)
        return true
    }

    private fun applyAudio(option: TrackOption) {
        val (group, index) = findTrack(option, C.TRACK_TYPE_AUDIO) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
        restartIfTunneled()
    }

    /**
     * Tunneled playback can't swap one track in place on many TV chips: playback broke until the channel was changed
     * (Reddit). The stream restarts where it was, keeping the track just chosen (a channel change is what clears it).
     */
    private fun restartIfTunneled() {
        if (settings.useTunneling && request != null) main.post { startCurrent(keepPlace = true) }
    }

    override fun selectText(option: TrackOption?) {
        request?.channelKey?.let { key -> option?.let { o -> TextPick(o.language, o.label, o.formatKey) }.let { textPicks[key] = it; savePick(TEXT_PICK, key, it) } }
        // A manual pick wins: the automatic choice must not replace it as more tracks arrive.
        subtitlesChecked = true
        applyText(option)
    }

    /** The subtitles picked on each channel (null = off), put back when it plays again, after a restart too. */
    private val textPicks = HashMap<String, TextPick?>().apply {
        pickStore.all.forEach { (k, v) -> if (k.firstOrNull() == TEXT_PICK) put(k.drop(1), TextPick.decode(v as? String)) }
    }

    /** A track picked by hand; stored as one line (an empty line: subtitles off). */
    internal data class TextPick(val language: String?, val label: String, val formatKey: String = "") {
        fun encode() = listOf(language.orEmpty(), label, formatKey).joinToString(SEP)

        companion object {
            private const val SEP = "\u001F"
            fun decode(line: String?): TextPick? = line?.takeIf { it.isNotEmpty() }?.split(SEP)?.takeIf { it.size == 3 }
                ?.let { (language, label, format) -> TextPick(language.ifEmpty { null }, label, format) }
        }
    }

    /** The channel's own subtitle choice, if it has one; false lets the defaults decide. */
    private fun restoreSubtitles(): Boolean {
        val key = request?.channelKey ?: return false
        if (!textPicks.containsKey(key)) return false
        val pick = textPicks[key]
        if (pick == null) {
            subtitlesChecked = true
            applyText(null)
            return true
        }
        // Its tracks may be listed a moment after the video's (a TS stream starts with a synthetic CC
        // track): wait for the picked one instead of giving up on the first list that has any text.
        val match = matchPick(pick, options(C.TRACK_TYPE_TEXT)) ?: return true
        subtitlesChecked = true
        applyText(match)
        return true
    }

    private fun applyText(option: TrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
        if (option == null) {
            // Off is Off: a leftover override would come back the next time text is turned on.
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        } else {
            val (group, index) = findTrack(option, C.TRACK_TYPE_TEXT) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
        }
        player.trackSelectionParameters = builder.build()
    }

    override fun bindView(view: PlayerView) {
        boundView = view
        view.player = player
    }

    private fun options(type: Int): List<TrackOption> {
        val out = ArrayList<TrackOption>()
        player.currentTracks.groups.forEachIndexed { gi, group ->
            if (group.type != type) return@forEachIndexed
            for (ti in 0 until group.length) {
                if (!group.isTrackSupported(ti)) continue
                val f = group.getTrackFormat(ti)
                val name = f.label ?: if (isClosedCaptions(f)) "CC" else f.language?.let { Locale.forLanguageTag(it).getDisplayLanguage(app.dayiplayer.ui.I18n.locale).takeIf(String::isNotBlank) } ?: "Track ${out.size + 1}"
                val label = when (type) {
                    C.TRACK_TYPE_AUDIO -> listOfNotNull(name, audioBadge(f)).joinToString(" · ")
                    C.TRACK_TYPE_VIDEO -> listOfNotNull(
                        "${f.width} × ${f.height}".takeIf { f.width > 0 && f.height > 0 },
                        f.bitrate.takeIf { it > 0 }?.let { "%.1f Mbps".format(Locale.ROOT, it / 1_000_000f) },
                    ).joinToString(" · ").ifBlank { "Track ${out.size + 1}" }
                    else -> name
                }
                out += TrackOption(gi, ti, label, group.isTrackSelected(ti), f.language, trackKey(f))
            }
        }
        return out
    }

    /**
     * Resolve a picker entry against the *current* tracks. The entry may be old
     * (the list was read when the dialog opened, and tracks come and go as a
     * live stream is parsed), so the positional index is only trusted when it
     * still points at the same format; otherwise the format is searched for.
     */
    private fun findTrack(option: TrackOption, type: Int): Pair<Tracks.Group, Int>? {
        val groups = player.currentTracks.groups
        val direct = groups.getOrNull(option.groupIndex)
        if (direct != null && direct.type == type && option.trackIndex < direct.length &&
            trackKey(direct.getTrackFormat(option.trackIndex)) == option.formatKey
        ) {
            return direct to option.trackIndex
        }
        for (group in groups) {
            if (group.type != type) continue
            for (index in 0 until group.length) {
                if (trackKey(group.getTrackFormat(index)) == option.formatKey) return group to index
            }
        }
        return null
    }

    private fun Tracks.selectedFormat(type: Int): Format? {
        for (group in groups) {
            if (group.type != type) continue
            for (i in 0 until group.length) if (group.isTrackSelected(i)) return group.getTrackFormat(i)
        }
        return null
    }


    companion object {
        private const val LIVE_REJOIN_MS = 30_000L
        /** Live channels get a seek bar only when the provider keeps at least this much to rewind. */
        private const val MIN_REWIND_MS = 2 * 60_000L
        private const val LIVE_EDGE_MS = 10_000L
        private const val NOT_STARTED_MS = 5_000L
        private const val FRESH_PLAYER_WAIT_MS = 1_500L
        private const val BUSY_NOTICE = "Your account is busy on another device — waiting for it to free up…"

        private const val WEEK_MS = 7 * 86_400_000L
        private const val TS_FLAGS = DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
        // Closed captions ride inside the video, and IPTV streams seldom announce them: offer them anyway, as
        // ExoPlayer once did (Reddit, 5 Dec 2026). A channel without any shows nothing when they are chosen.
        private val TS_SUBTITLES = listOf(Format.Builder().setSampleMimeType(MimeTypes.APPLICATION_CEA608).build())

        private val EXTRACTORS = DefaultExtractorsFactory()
            .setTsExtractorFlags(TS_FLAGS)
            .setConstantBitrateSeekingEnabled(true)
            .setTsSubtitleFormats(TS_SUBTITLES)

        /** "Compatible video mode": the library's own TS reading (no non-IDR keyframes, no access-unit detection). */
        private val EXTRACTORS_COMPAT = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setTsSubtitleFormats(TS_SUBTITLES)

        private const val SAMSUNG_CODEC = "c2.sec."
        private val FFMPEG_MP2: Boolean by lazy {
            runCatching { androidx.media3.decoder.ffmpeg.FfmpegLibrary.supportsFormat(MimeTypes.AUDIO_MPEG_L2) }.getOrDefault(false)
        }

        private val SOFTWARE_FIRST = MediaCodecSelector { mimeType, secure, tunneling ->
            MediaCodecUtil.getDecoderInfos(mimeType, secure, tunneling).sortedBy { it.hardwareAccelerated }
        }

        fun videoBadge(f: Format): String? = when (f.sampleMimeType) {
            null -> null
            MimeTypes.VIDEO_H264 -> "H.264"
            MimeTypes.VIDEO_H265 -> "H.265"
            MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
            else -> f.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT)
        }

        fun audioBadge(f: Format): String? = listOfNotNull(audioCodec(f), audioChannels(f)).joinToString(" ").ifEmpty { null }

        fun audioCodec(f: Format): String? = when (f.sampleMimeType) {
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_AC3 -> "Dolby Digital"
            MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital+"
            MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD -> "DTS"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_MPEG_L2 -> "MP2"
            MimeTypes.AUDIO_OPUS -> "Opus"
            else -> null
        }

        fun audioChannels(f: Format): String? = when (f.channelCount) {
            1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; Format.NO_VALUE -> null; else -> "${f.channelCount}ch"
        }
    }
}

/**
 * Audio sync: the picture follows the audio clock, so reporting the clock [offsetUs] ahead shows
 * pictures sooner, which makes the sound come later. Unknown positions pass through.
 */
/** The HLS playlist named tracks the stream doesn't carry (report #166): Media3 can't bind them. */
internal fun hlsTracksMismatch(error: PlaybackException): Boolean =
    generateSequence<Throwable>(error) { it.cause }.any { it.message?.contains("Unable to bind a sample queue to TrackGroup") == true }

/** A decoder of the sound (not the picture) failed to start or to decode (GitHub #88). */
internal fun audioDecoderFailed(error: PlaybackException): Boolean =
    error is androidx.media3.exoplayer.ExoPlaybackException && error.type == androidx.media3.exoplayer.ExoPlaybackException.TYPE_RENDERER &&
        error.rendererFormat?.sampleMimeType?.let(MimeTypes::isAudio) == true

internal fun shiftAudioClock(positionUs: Long, offsetUs: Long): Long =
    if (positionUs == AudioSink.CURRENT_POSITION_NOT_SET) positionUs else (positionUs + offsetUs).coerceAtLeast(0)

private fun isEnglish(language: String?) = language?.lowercase()?.let { it == "en" || it == "eng" || it.startsWith("en-") } == true

/** Of an archive's forms for a new start, the one in the place of the form playing now ([remaining] forms are still to try after it). */
internal fun sameArchiveForm(links: List<String>, remaining: Int): String? = links.getOrNull(links.size - 1 - remaining)

/** Xtream's archive links (/timeshift/…/Y-m-d:H-M/…, timeshift.php) start on whole minutes. */
private val MINUTE_ARCHIVE = Regex("""/timeshift/[^/?]+/[^/?]+/\d+/\d{4}-\d{2}-\d{2}:\d{2}-\d{2}/|/timeshift\.php\?""")

/** How long a jump in an archive that can't seek waits for the next one (a held arrow) before the archive reopens. */
private const val REOPEN_WAIT_MS = 700L

/**
 * Where a reopened archive starts (epoch ms), [targetMs] into the programme from [spanStart] to [spanEnd]: inside it, and on
 * a whole minute for links that name no seconds ([minutes]). A jump forward from [forwardFromMs] that a whole minute would
 * send back to or before that place goes on to the next minute.
 */
internal fun archiveReopenStart(spanStart: Long, spanEnd: Long, targetMs: Long, minutes: Boolean, forwardFromMs: Long?): Long {
    val last = maxOf(spanStart, spanEnd - 60_000)
    var start = (spanStart + targetMs.coerceAtLeast(0)).coerceIn(spanStart, last)
    if (minutes) {
        start = start / 60_000 * 60_000
        if (forwardFromMs != null && start <= spanStart + forwardFromMs) start += 60_000
    }
    return start.coerceIn(spanStart, last)
}

/** Subtitles on by default? Only for English sound, when the setting is on and "for all channels" is not deciding. */
/**
 * A server that ignores an archive's query (?utc=, playseek=) answers with its live window, so what plays is "now", not the
 * programme (GitHub #31, Markíza). Only the live link plus a query is judged: dedicated archive paths (timeshift_abs,
 * /timeshift/) can look live and are real archives. A growing list from the programme's start (EDEM) is long enough; a
 * sealed playseek answer comes as a "recording", then a fraction of the programme's length gives it away.
 */
internal fun archiveIgnored(
    formUrl: String, liveUrl: String?, isLive: Boolean, windowMs: Long, windowStartMs: Long, programmeStartMs: Long, programmeEndMs: Long, nowMs: Long,
): Boolean {
    if (liveUrl == null || formUrl == liveUrl || formUrl.substringBefore('?') != liveUrl.substringBefore('?')) return false
    val age = nowMs - programmeStartMs
    if (age < 10 * 60_000 || windowMs <= 0) return false
    // A list with a clock (EXT-X-PROGRAM-DATE-TIME, DASH): live TV when it starts nearer now than the programme. A
    // timeshift (Flussonic ?utc=) or a growing list (EDEM) starts at the programme, however short or live-style it is.
    if (isLive && windowStartMs != C.TIME_UNSET) return windowStartMs > programmeStartMs + age / 2
    if (isLive) return windowMs < age / 2
    // A recording much shorter than the programme: live TV only when Dayi Player sealed the list (a playseek link,
    // SealCatchupInterceptor); any other short recording is a short archive and plays.
    val sealed = formUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true) && Regex("""[?&]playseek=""").containsMatchIn(formUrl)
    // A programme still on air has only been recorded up to now.
    return sealed && windowMs < (minOf(programmeEndMs, nowMs) - programmeStartMs) / 4
}

/** For the log (D#99): what the archive link answered, "live-style list, 1 min, starts 4 min ago (the programme 277 min ago)". */
internal fun archiveListNote(isLive: Boolean, windowMs: Long, windowStartMs: Long, programmeStartMs: Long, nowMs: Long): String {
    fun min(ms: Long) = if (ms < 120_000) "${ms / 1000} s" else "${ms / 60_000} min"
    val kind = if (isLive) "live-style list" else "recording"
    val start = if (windowStartMs == C.TIME_UNSET) "no clock" else "starts ${min(nowMs - windowStartMs)} ago"
    return "$kind, ${min(windowMs)}, $start; the programme began ${min(nowMs - programmeStartMs)} ago"
}

/** A segment list's file names, without their queries (tokens change from one list to the next). */
internal fun segmentNames(urls: List<String>): Set<String> = urls.map { it.substringBefore('?').substringAfterLast('/') }.filter { it.isNotEmpty() }.toSet()

/** The segment names of the channel's live HLS list (its first variant when [url] is a master list); null when it isn't HLS. */
internal fun liveSegmentNames(http: OkHttpClient, url: String, headers: Map<String, String>): Set<String>? {
    val client = http.newBuilder().callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build()
    fun get(u: String): String = client.newCall(okhttp3.Request.Builder().url(u).apply { headers.forEach { (k, v) -> header(k, v) } }.build()).execute().use { it.body?.string().orEmpty() }
    fun lines(text: String) = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
    var text = get(url)
    if (!text.trimStart().startsWith("#EXTM3U")) return null
    if ("#EXT-X-STREAM-INF" in text) {
        val variant = lines(text).firstOrNull() ?: return null
        text = get(java.net.URI(url).resolve(variant).toString())
    }
    return segmentNames(lines(text))
}

/**
 * Report 319 (Pluto TV from a public list, stalling after a minute): such lists carry a fixed sid and deviceId that
 * everyone using the list shares, and Pluto builds each session's stream (with its adverts) by them. Each playback gets
 * its own sid, and this app run its own deviceId. Other hosts' links are left as they are.
 */
internal fun withOwnPlutoSession(url: String, sid: String, deviceId: String = PLUTO_DEVICE): String {
    val host = url.substringAfter("://", "").substringBefore('/').substringBefore(':').lowercase()
    if (!(host == "pluto.tv" || host.endsWith(".pluto.tv")) || '?' !in url) return url
    return url.replace(Regex("([?&]sid=)[^&#]*"), "\$1$sid").replace(Regex("([?&]deviceId=)[^&#]*"), "\$1$deviceId")
}

private val PLUTO_DEVICE = java.util.UUID.randomUUID().toString()

private const val AUDIO_PICK = 'a'
private const val TEXT_PICK = 't'

/** The player's buffer limit for a heap of [heapMax] bytes: a quarter of it, between 16 MB and Media3's own ~144 MB. */
internal fun bufferLimitBytes(heapMax: Long): Int = (heapMax / 4).coerceIn(16L shl 20, 144L shl 20).toInt()

/** The HTTP status behind a playback error, if the server gave one. */
internal fun httpStatus(error: Throwable): Int? {
    var t: Throwable? = error
    while (t != null) {
        if (t is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) return t.responseCode
        // OkHttp turns a panel's 407 (its connection limit) into an error before there's a response: it read as "Can't
        // reach the stream" in 11 reports. As the code it is, it's "account in use elsewhere", with its longer retries.
        if (t is java.net.ProtocolException && t.message?.contains("HTTP_PROXY_AUTH (407)") == true) return 407
        t = t.cause
    }
    return null
}

/**
 * One log line on a channel's tracks: "*" on the ones playing, "(can't play)" on those this device can't decode. A report
 * then shows why a channel is silent or keeps one language (TOX3 reports, 5-6 Dec 2026).
 */
internal fun describeTracks(tracks: Tracks): String {
    fun of(type: Int): List<String> = tracks.groups.filter { it.type == type }.flatMap { g ->
        (0 until g.length).map { i ->
            val f = g.getTrackFormat(i)
            val mime = f.sampleMimeType?.substringAfter('/')?.uppercase(Locale.ROOT) ?: "?"
            val about = when (type) {
                C.TRACK_TYPE_VIDEO -> listOfNotNull(
                    mime, "${f.width}×${f.height}".takeIf { f.width > 0 && f.height > 0 },
                    // Profile and level (e.g. avc1.640028) and the frame rate, for reports about choppy video (report #47).
                    f.codecs?.takeIf { it.isNotBlank() && it != f.sampleMimeType },
                    "${f.frameRate.let { if (it % 1f == 0f) it.toInt().toString() else "%.2f".format(Locale.US, it) }} fps".takeIf { f.frameRate > 0f },
                )
                C.TRACK_TYPE_AUDIO -> listOfNotNull(Media3Engine.audioCodec(f) ?: mime, Media3Engine.audioChannels(f), f.language)
                else -> listOf(f.language ?: mime)
            }
            // "Beyond specs": past what the decoder declares (level, size), yet it usually plays; Fire TV's HEVC said "can't play"
            // in every report while it played (reports 255–295).
            val support = when { g.isTrackSupported(i) -> null; g.isTrackSupported(i, true) -> "(beyond specs)"; else -> "(can't play)" }
            (about + listOfNotNull("*".takeIf { g.isTrackSelected(i) }, support)).joinToString(" ")
        }
    }
    val subtitles = of(C.TRACK_TYPE_TEXT)
    return listOfNotNull(
        "video " + of(C.TRACK_TYPE_VIDEO).joinToString(", ").ifEmpty { "none" },
        "audio " + of(C.TRACK_TYPE_AUDIO).joinToString(", ").ifEmpty { "none" },
        subtitles.takeIf { it.isNotEmpty() }?.let { "subtitles " + it.joinToString(", ") },
    ).joinToString("; ")
}

internal fun autoSubtitles(audioLanguage: String?, enabled: Boolean, forAll: Boolean): Boolean =
    enabled && !forAll && isEnglish(audioLanguage)

internal fun androidx.media3.common.Tracks.formats(type: Int): List<Format> =
    groups.filter { it.type == type }.flatMap { g -> (0 until g.length).filter(g::isTrackSupported).map(g::getTrackFormat) }

internal fun isClosedCaptions(f: Format): Boolean =
    listOf(f.sampleMimeType, f.codecs).any { it == MimeTypes.APPLICATION_CEA608 || it == MimeTypes.APPLICATION_CEA708 }

/**
 * Identity of a track format, used to re-find it after the track list changed. id (the TS PID for DVB)
 * and roleFlags tell apart two tracks of the same language (e.g. normal + hearing-impaired).
 */
internal fun trackKey(f: Format): String =
    listOf(f.sampleMimeType, f.codecs, f.language, f.label, f.id, f.roleFlags.toString()).joinToString("|") { it ?: "" }

/** Which subtitle track: English first, then one without a language; none otherwise. */
internal fun pickSubtitle(languages: List<String?>): Int? =
    languages.indexOfFirst(::isEnglish).takeIf { it >= 0 } ?: languages.indexOfFirst { it == null || it == "und" }.takeIf { it >= 0 }

/**
 * Media3 reads an HLS segment for only the codecs its playlist names: AAC sound in a playlist that names only the video is
 * left out (Raima's TOX3, reports #152 #153). For the second try on such a link, the segments are read for what they hold.
 */
private class HlsIgnoringPlaylistCodecs(private val base: androidx.media3.exoplayer.hls.HlsExtractorFactory) : androidx.media3.exoplayer.hls.HlsExtractorFactory by base {
    override fun createExtractor(
        uri: android.net.Uri, format: androidx.media3.common.Format, muxedCaptionFormats: List<androidx.media3.common.Format>?,
        timestampAdjuster: androidx.media3.common.util.TimestampAdjuster, responseHeaders: Map<String, List<String>>,
        sniffingExtractorInput: androidx.media3.extractor.ExtractorInput, playerId: androidx.media3.exoplayer.analytics.PlayerId,
    ) = base.createExtractor(
        uri, format.buildUpon().setCodecs(null).build(), muxedCaptionFormats, timestampAdjuster, responseHeaders, sniffingExtractorInput, playerId,
    )
}

/**
 * A live stream opened as it comes, its length unknown (report #234). With a length, Media3's TS reader jumps to the stream's
 * "end" to measure it: a second connection, which a live server answers with the stream from its start, and Media3 skips
 * through that until the watchdog starts over, every 20 s, with no error. VLC never asks for the end.
 */
@OptIn(UnstableApi::class)
internal class LengthUnknown(private val upstream: androidx.media3.datasource.DataSource) : androidx.media3.datasource.DataSource by upstream {
    override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
        upstream.open(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    /**
     * Passed on by hand: it is a Java default method (an empty map), which Kotlin's `by` does not forward. Without it the player never
     * sees the response's ICY headers (icy-metaint), so a radio's song titles were never read: no song, no cover. Dayı Radyo has no
     * such wrapper, which is why the same stations show their songs there.
     */
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
}
