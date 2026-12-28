package app.dayiplayer.player

import androidx.media3.ui.PlayerView
import kotlinx.coroutines.flow.StateFlow

/** A subtitle file (.srt or .vtt) to show with a film; [label] names it in the subtitles list. */
data class ExternalSubtitle(val path: String, val language: String?, val label: String)

/**
 * One selectable track. [groupIndex]/[trackIndex] are a snapshot of the player's
 * current tracks; [formatKey] identifies the format itself so a pick made after
 * the track list changed still resolves to the same track (or none).
 */
data class TrackOption(val groupIndex: Int, val trackIndex: Int, val label: String, val selected: Boolean, val language: String? = null, val formatKey: String = "")

/** What the Stats overlay shows; null/0 where the stream doesn't say. */
data class PlaybackStats(
    val videoCodec: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float? = null,
    val videoBitrate: Int? = null,
    val audioCodec: String? = null,
    val audioChannels: Int = 0,
    val sampleRate: Int = 0,
    val bufferedMs: Long = 0,
    val droppedFrames: Int = 0,
    val bandwidthKbps: Long = 0,
    /** The video decoder in use (its name tells hardware from software). */
    val decoder: String? = null,
)

data class PlaybackState(
    val channelKey: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isPaused: Boolean = false,
    /** Set when playback has given up; [error] is its title for simple checks. */
    val issue: PlaybackIssue? = null,
    val issueDetail: String? = null,
    val error: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val frameRate: Float? = null,
    val audioLabel: String? = null,
    /** The picture's codec as viewers know it ("H.264"). */
    val videoCodecLabel: String? = null,
    /** The languages of the sound tracks and of the subtitles the channel really sends; null: not said. */
    val audioLanguages: List<String?> = emptyList(),
    val subtitleLanguages: List<String?> = emptyList(),
    /** Counts track list changes: the pickers re-read the tracks instead of a snapshot from when they opened. */
    val tracksVersion: Int = 0,
    val retrying: Int = 0,
    /** Short status shown under the spinner while recovering (e.g. provider busy). */
    val notice: String? = null,
    /** The song a radio stream names (its ICY title); null where the stream names none. */
    val song: String? = null,
    /** What the stream says about song titles ("ICY metaint=16000", "no ICY header"), null while unknown: it tells why no song shows. */
    val songInfo: String? = null,
    /** The picture is HDR and the screen takes no HDR: its colours may look wrong. */
    val hdrOnPlainScreen: Boolean = false,
)

/** The song to show for a stream's title: null when it is empty or only the station's own name (no song information). */
fun songOf(raw: CharSequence?, stationName: String?): String? {
    val s = raw?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return if (s.equals(stationName?.trim(), ignoreCase = true)) null else s
}

/** Where playback is in a stream that can be moved through (films, or live with a rewind window). */
/** [rewound]: live TV the viewer paused or moved back in (a live stream also plays a little behind its end by itself). */
data class SeekInfo(val positionMs: Long, val durationMs: Long, val live: Boolean, val rewound: Boolean = false)

/**
 * The small surface the UI needs from a player. Media3 is the implementation today; another
 * engine (e.g. libVLC) can be added later without touching screens.
 */
interface PlaybackEngine {
    val state: StateFlow<PlaybackState>
    /** [startAtMs]: where a film starts (resume); 0 = the start, or the live edge. */
    fun play(
        url: String, headers: Map<String, String>, userAgent: String, channelKey: String, startAtMs: Long = 0,
        /** A protected channel's DRM; [manifestMime]: the stream type its playlist states. */
        drm: DrmSpec? = null, manifestMime: String? = null,
        /** Other links for the same thing, tried in turn while none has opened (archive links vary by server). */
        alternatives: List<String> = emptyList(),
        /** A subtitle file shown with a film (downloaded from the internet). */
        subtitle: ExternalSubtitle? = null,
        /** A stand-in link from another playlist: no reconnects until it has played once. */
        quick: Boolean = false,
    )
    fun togglePause()
    fun retryNow()
    fun stop()
    fun release()
    fun audioTracks(): List<TrackOption>
    fun textTracks(): List<TrackOption>
    fun videoTracks(): List<TrackOption>
    /** Null = automatic quality. */
    fun selectVideo(option: TrackOption?)
    fun stats(): PlaybackStats
    /** Bytes the player has loaded from the network since it started; the speed readout samples this. */
    fun networkBytes(): Long = 0L
    fun selectAudio(option: TrackOption)
    /** Null turns subtitles off. */
    fun selectText(option: TrackOption?)
    fun bindView(view: PlayerView)
    /** Null for ordinary live channels, which can't be moved through. */
    fun seekInfo(): SeekInfo?
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    /** Films' Speed button (Settings → Rewind, films and series); every new stream starts at normal speed. */
    fun setSpeed(speed: Float)
    val speed: Float
    /** Subtitles against picture, ms (+ = later, - = earlier); applied live without reconnecting. */
    fun setSubtitleOffsetMs(offsetMs: Int)
    val subtitleOffsetMs: Int
}
