package app.dayiplayer.player

import android.content.Context
import androidx.media3.ui.PlayerView
import app.dayiplayer.data.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The lite build has no libVLC. This stand-in keeps [SwitchableEngine] identical in both builds; it is never created,
 * because [VlcSupport.available] is false, so every channel stays with ExoPlayer.
 */
class VlcEngine(@Suppress("UNUSED_PARAMETER") context: Context, @Suppress("UNUSED_PARAMETER") settings: AppSettings) : PlaybackEngine {
    override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
    var onEnded: (() -> Boolean)? = null
    var onGiveUp: ((PlaybackIssue, String?) -> Boolean)? = null
    var onArchiveIgnored: (() -> Unit)? = null
    @Volatile var archiveSpan: Pair<Long, Long>? = null
    @Volatile var archiveLive: String? = null
    val currentUrl: String? get() = null
    var startCount: Int = 0

    override fun play(
        url: String, headers: Map<String, String>, userAgent: String, channelKey: String, startAtMs: Long,
        drm: DrmSpec?, manifestMime: String?, alternatives: List<String>, subtitle: ExternalSubtitle?, quick: Boolean,
    ) {}
    override fun togglePause() {}
    override fun retryNow() {}
    override fun stop() {}
    override fun release() {}
    override fun audioTracks(): List<TrackOption> = emptyList()
    override fun textTracks(): List<TrackOption> = emptyList()
    override fun videoTracks(): List<TrackOption> = emptyList()
    override fun selectVideo(option: TrackOption?) {}
    override fun stats(): PlaybackStats = PlaybackStats()
    override fun selectAudio(option: TrackOption) {}
    override fun selectText(option: TrackOption?) {}
    override fun bindView(view: PlayerView) {}
    override fun seekInfo(): SeekInfo? = null
    override fun seekTo(positionMs: Long) {}
    override fun seekBy(deltaMs: Long) {}
    override fun setSpeed(speed: Float) {}
    override val speed: Float get() = 1f
    override fun setSubtitleOffsetMs(offsetMs: Int) {}
    override val subtitleOffsetMs: Int get() = 0
    fun isAutoQuality(): Boolean = true
    fun goLive() {}
    fun updateUrl(channelKey: String, url: String) {}
    fun showIssue(issue: PlaybackIssue, detail: String?) {}
    internal fun gaveUp(issue: PlaybackIssue, detail: String?) {}
    fun reconfigure(newSettings: AppSettings) {}
    fun unbind() {}
}

/** No libVLC in this build. */
object VlcSupport {
    fun available(context: Context): Boolean = false
}
