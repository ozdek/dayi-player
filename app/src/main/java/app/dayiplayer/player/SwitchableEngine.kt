package app.dayiplayer.player

import android.content.Context
import androidx.media3.ui.PlayerView
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.PlayerEngineChoice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import okhttp3.OkHttpClient

/**
 * The one player the screens see. It holds ExoPlayer ([Media3Engine]) and, when the viewer chose it and the device can run it,
 * libVLC ([VlcEngine]), and sends each new stream to the right one (Settings → Player → Player engine). Protected (DRM)
 * channels always go to ExoPlayer. Must be used from the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SwitchableEngine(private val context: Context, http: OkHttpClient, private var settings: AppSettings) : PlaybackEngine {

    val media3 = Media3Engine(context, http, settings)
    private var vlcOrNull: VlcEngine? = null
    private val active = MutableStateFlow<PlaybackEngine>(media3)
    /** The engine playing now: AI subtitles draw over ExoPlayer's picture only (libVLC draws its own subtitles into it). */
    val inUse: StateFlow<PlaybackEngine> get() = active
    private var boundView: PlayerView? = null

    /** What the current stream was asked with, to play it again on the other engine. */
    private class Asked(
        val url: String, val headers: Map<String, String>, val userAgent: String, val channelKey: String, val startAtMs: Long,
        val drm: DrmSpec?, val manifestMime: String?, val alternatives: List<String>, val subtitle: ExternalSubtitle?, val quick: Boolean,
    )
    private var asked: Asked? = null
    /** Auto: ExoPlayer gave up on this stream and libVLC has it now (one try per stream). */
    private var fellBack = false

    var onEnded: (() -> Boolean)? = null
        set(value) { field = value; media3.onEnded = value; vlcOrNull?.onEnded = value }
    var onGiveUp: ((PlaybackIssue, String?) -> Boolean)? = null
        set(value) { field = value; vlcOrNull?.onGiveUp = value }
    var onArchiveIgnored: (() -> Unit)? = null
        set(value) { field = value; media3.onArchiveIgnored = value; vlcOrNull?.onArchiveIgnored = value }

    init {
        // ExoPlayer's give-up goes through here first: in Auto, libVLC gets a try before the failover to other links.
        media3.onGiveUp = { issue, detail -> tryVlcInstead(issue, detail) || onGiveUp?.invoke(issue, detail) == true }
    }

    /** A state that always reads the engine in use, and follows it across a switch. */
    override val state: StateFlow<PlaybackState> = object : StateFlow<PlaybackState> {
        override val value: PlaybackState get() = active.value.state.value
        override val replayCache: List<PlaybackState> get() = listOf(value)
        override suspend fun collect(collector: FlowCollector<PlaybackState>): Nothing {
            active.flatMapLatest { it.state }.distinctUntilChanged().collect(collector)
            throw IllegalStateException("A state flow never completes")
        }
    }

    private fun vlc(): VlcEngine? {
        vlcOrNull?.let { return it }
        if (!VlcSupport.available(context)) return null
        return runCatching { VlcEngine(context, settings) }.onFailure {
            app.dayiplayer.data.EventLog.problem("Player", "libVLC would not start: ${it.message}")
        }.getOrNull()?.also {
            it.onEnded = onEnded; it.onGiveUp = onGiveUp; it.onArchiveIgnored = onArchiveIgnored
            it.archiveSpan = media3.archiveSpan; it.archiveLive = media3.archiveLive
            it.setSubtitleOffsetMs(media3.subtitleOffsetMs)
            vlcOrNull = it
        }
    }

    private fun wantsVlc(drm: DrmSpec?): Boolean = settings.playerEngine == PlayerEngineChoice.VLC && drm == null

    override fun play(
        url: String, headers: Map<String, String>, userAgent: String, channelKey: String, startAtMs: Long, drm: DrmSpec?, manifestMime: String?,
        alternatives: List<String>, subtitle: ExternalSubtitle?, quick: Boolean,
    ) {
        asked = Asked(url, headers, userAgent, channelKey, startAtMs, drm, manifestMime, alternatives, subtitle, quick)
        fellBack = false
        val target: PlaybackEngine = if (wantsVlc(drm)) vlc() ?: media3 else media3
        switchTo(target)
        target.play(url, headers, userAgent, channelKey, startAtMs, drm, manifestMime, alternatives, subtitle, quick)
    }

    /** Auto: ExoPlayer failed on something libVLC may read (a format or stream it can't take); true = libVLC has the stream now. */
    private fun tryVlcInstead(issue: PlaybackIssue, detail: String?): Boolean {
        val a = asked ?: return false
        if (settings.playerEngine != PlayerEngineChoice.AUTO || fellBack || a.drm != null || a.quick) return false
        if (active.value !== media3 || issue !in FALLBACK_ISSUES) return false
        val v = vlc() ?: return false
        fellBack = true
        app.dayiplayer.data.EventLog.note("Player", "ExoPlayer gave up (${issue.name}${detail?.let { ": $it" } ?: ""}): trying libVLC")
        val url = linkFor(a)
        switchTo(v)
        v.play(url, a.headers, a.userAgent, a.channelKey, a.startAtMs, null, a.manifestMime, a.alternatives, a.subtitle, quick = false)
        return true
    }

    /** The link that got furthest on ExoPlayer; an archive it reopened part way starts again from its own link, so the bar stays right. */
    private fun linkFor(a: Asked): String = media3.currentUrl?.takeUnless { media3.archiveReopened } ?: a.url

    private fun switchTo(target: PlaybackEngine) {
        val from = active.value
        if (from === target) return
        from.stop()
        if (from is VlcEngine) from.unbind()
        active.value = target
        // The screen's view follows: ExoPlayer binds its player to it, libVLC takes its surface.
        boundView?.let { target.bindView(it) }
    }

    override fun bindView(view: PlayerView) {
        boundView = view
        active.value.bindView(view)
    }

    override fun togglePause() = active.value.togglePause()
    override fun retryNow() {
        // "Try again" starts over on the engine the viewer chose.
        val a = asked
        if (a != null && state.value.error != null) {
            val wanted: PlaybackEngine = if (wantsVlc(a.drm)) vlc() ?: media3 else media3
            if (wanted !== active.value) {
                fellBack = false
                switchTo(wanted)
                wanted.play(linkFor(a), a.headers, a.userAgent, a.channelKey, a.startAtMs, a.drm, a.manifestMime, a.alternatives, a.subtitle, a.quick)
                return
            }
        }
        active.value.retryNow()
    }
    override fun stop() = active.value.stop()
    override fun release() {
        media3.release()
        vlcOrNull?.release()
    }

    override fun audioTracks() = active.value.audioTracks()
    override fun textTracks() = active.value.textTracks()
    override fun videoTracks() = active.value.videoTracks()
    override fun selectVideo(option: TrackOption?) = active.value.selectVideo(option)
    override fun selectAudio(option: TrackOption) = active.value.selectAudio(option)
    override fun selectText(option: TrackOption?) = active.value.selectText(option)
    override fun stats() = active.value.stats()
    override fun networkBytes() = active.value.networkBytes()
    override fun seekInfo() = active.value.seekInfo()
    override fun seekTo(positionMs: Long) = active.value.seekTo(positionMs)
    override fun seekBy(deltaMs: Long) = active.value.seekBy(deltaMs)
    override fun setSpeed(speed: Float) = active.value.setSpeed(speed)
    override val speed: Float get() = active.value.speed
    override fun setSubtitleOffsetMs(offsetMs: Int) {
        media3.setSubtitleOffsetMs(offsetMs)
        vlcOrNull?.setSubtitleOffsetMs(offsetMs)
    }
    override val subtitleOffsetMs: Int get() = media3.subtitleOffsetMs

    // What the controller and the screens use beyond the interface.
    var archiveSpan: Pair<Long, Long>?
        get() = media3.archiveSpan
        set(value) { media3.archiveSpan = value; vlcOrNull?.archiveSpan = value }
    /** The archive's links from a later start: ExoPlayer reopens there when the archive can't seek (libVLC seeks by itself). */
    var archiveFrom: ((startMs: Long) -> List<String>)?
        get() = media3.archiveFrom
        set(value) { media3.archiveFrom = value }
    fun startArchiveAt(offsetMs: Long) = media3.startArchiveAt(offsetMs)
    fun archiveLinkFromStart(): String? = if (active.value === media3) media3.archiveLinkFromStart() else null
    var onArchivePlayed: ((String) -> Unit)?
        get() = media3.onArchivePlayed
        set(value) { media3.onArchivePlayed = value }
    var onNotice: ((String) -> Unit)?
        get() = media3.onNotice
        set(value) { media3.onNotice = value }
    var archiveLive: String?
        get() = media3.archiveLive
        set(value) { media3.archiveLive = value; vlcOrNull?.archiveLive = value }
    val currentUrl: String? get() = (active.value as? VlcEngine)?.currentUrl ?: media3.currentUrl
    val startCount: Int get() = media3.startCount + (vlcOrNull?.startCount ?: 0)
    fun isAutoQuality(): Boolean = (active.value as? VlcEngine)?.isAutoQuality() ?: media3.isAutoQuality()
    fun goLive() { (active.value as? VlcEngine)?.goLive() ?: media3.goLive() }
    fun updateUrl(channelKey: String, url: String) { media3.updateUrl(channelKey, url); vlcOrNull?.updateUrl(channelKey, url) }
    fun showIssue(issue: PlaybackIssue, detail: String?) { (active.value as? VlcEngine)?.showIssue(issue, detail) ?: media3.showIssue(issue, detail) }
    internal fun gaveUp(issue: PlaybackIssue, detail: String?) { (active.value as? VlcEngine)?.gaveUp(issue, detail) ?: media3.gaveUp(issue, detail) }

    fun reconfigure(newSettings: AppSettings) {
        val engineChanged = newSettings.playerEngine != settings.playerEngine
        settings = newSettings
        media3.reconfigure(newSettings)
        vlcOrNull?.reconfigure(newSettings)
        if (engineChanged) moveToChosenEngine()
    }

    /** The engine was changed while a channel plays (Settings with the channel in view): live TV moves over at once. */
    private fun moveToChosenEngine() {
        val a = asked ?: return
        val now = state.value
        if (now.channelKey == null || now.isPaused || archiveSpan != null || !movesOnEngineChange(settings.playerEngine, active.value === media3, a.drm != null)) return
        if (seekInfo()?.live == false) return // a film or an archived programme keeps its engine, and its place
        val url = currentUrl ?: a.url
        play(url, a.headers, a.userAgent, a.channelKey, 0, a.drm, a.manifestMime, a.alternatives, a.subtitle, a.quick)
    }

    private companion object {
        /** What another engine may fix: not a busy account, a refusal, a dead link or a protected channel. */
        val FALLBACK_ISSUES = setOf(PlaybackIssue.UNSUPPORTED_FORMAT, PlaybackIssue.UNKNOWN, PlaybackIssue.NO_CONNECTION)
    }
}

/** Whether a playing live channel has to change engine after the setting did: Automatic keeps whichever is playing it. */
internal fun movesOnEngineChange(choice: PlayerEngineChoice, onMedia3: Boolean, drm: Boolean): Boolean = when (choice) {
    PlayerEngineChoice.VLC -> onMedia3 && !drm
    PlayerEngineChoice.EXOPLAYER -> !onMedia3
    PlayerEngineChoice.AUTO -> false
}
