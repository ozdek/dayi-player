package app.dayiplayer.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/** Enum names shown on screen, in the viewer's language. */
interface Labelled {
    val english: String
    val label: String get() = app.dayiplayer.ui.t(english)
}

/** GitHub #165: subtitle size as a share of the picture's height; null = the TV's caption setting. */
enum class SubtitleSize(override val english: String, val fraction: Float?) : Labelled {
    TV("TV setting", null), SMALL("Small", 0.042f), MEDIUM("Medium", 0.0533f), LARGE("Large", 0.068f), EXTRA_LARGE("Extra large", 0.085f),
}

/** GitHub #165: the share of the picture kept free below subtitles (Media3's own is 0.08): higher clears the info bar. */
enum class SubtitlePosition(override val english: String, val bottomFraction: Float) : Labelled {
    // #169: "A little higher" was too high on some channels: a step half as high before it.
    BOTTOM("At the bottom", 0.08f), SLIGHTLY_HIGHER("Just above the bottom", 0.12f), A_LITTLE_HIGHER("A little higher", 0.16f), HIGHER("Higher", 0.26f),
}

/** GitHub #165: the box behind subtitles; TV = the TV's caption setting (and the channel's own box, when it sends one). */
enum class SubtitleBackground(override val english: String) : Labelled { TV("TV setting"), NONE("None"), BLACK("Black"), SEE_THROUGH("See-through") }

/** Buffer size: minimum/maximum buffer and how much must be buffered to start / restart after a stall. */
enum class BufferPreset(override val english: String, val minMs: Int, val maxMs: Int, val startMs: Int, val restartMs: Int) : Labelled {
    SMALL("Small (fastest start)", 5_000, 20_000, 750, 2_000),
    MEDIUM("Medium", 15_000, 40_000, 1_500, 3_000),
    LARGE("Large", 30_000, 90_000, 2_500, 5_000),
    VERY_LARGE("Very large (weak connections)", 60_000, 180_000, 4_000, 8_000),
    ;

    companion object {
        /** Reads a stored name, including the names older versions saved. */
        fun fromStored(name: String?): BufferPreset = when (name) {
            null -> MEDIUM
            "FAST" -> SMALL
            "NORMAL" -> MEDIUM
            "STABLE" -> LARGE
            else -> runCatching { valueOf(name) }.getOrDefault(MEDIUM)
        }
    }
}

enum class StereoUpmixMode(override val english: String) : Labelled {
    OFF("Off"), SURROUND("Surround"), FULL_STEREO("Full stereo"),
}

const val DEFAULT_REAR_PERCENT = 85
val REAR_PERCENT_RANGE = 50..100

/** Order of channels inside a group. */
enum class ChannelSort(override val english: String) : Labelled {
    PLAYLIST("Playlist order"), NAME("Name"), NUMBER("Number"), NEWEST("Newest first"), MOST_WATCHED("Most watched"), MANUAL("My order"),
}

/** What a playlist opens on when you switch to it. */
enum class OpenOn(override val english: String) : Labelled { ALL("All channels"), FAVORITES("Favorites") }

/** [THEME] takes the colour that belongs to the theme; its [argb] is not used. */
enum class AccentColor(override val english: String, val argb: Long) : Labelled {
    THEME("Theme's colour", 0),
    WHITE("White", 0xFFF2F5FA), SILVER("Silver", 0xFFB4BECD), SKY("Sky blue", 0xFF7CC8FF), CYAN("Cyan", 0xFF2EC5E8), BLUE("Blue", 0xFF3B8BFF),
    INDIGO("Indigo", 0xFF6C7BFF), LAVENDER("Lavender", 0xFFB9A8FF), PURPLE("Purple", 0xFFB06CFF), MAGENTA("Magenta", 0xFFE455D8),
    PINK("Pink", 0xFFFF5FA2), CORAL("Coral", 0xFFFF7F66), RED("Red", 0xFFFF5A5A), ORANGE("Orange", 0xFFFF9A3C), AMBER("Amber", 0xFFFFC23D),
    YELLOW("Yellow", 0xFFE8E04A), LIME("Lime", 0xFFA6E04A), GREEN("Green", 0xFF45D483), MINT("Mint", 0xFF7CE8C3), TEAL("Teal", 0xFF2BC2A8),
}

/**
 * The app's colours (see ui/theme/Palettes.kt). The first three were the "Background" setting and are stored under its
 * key, so earlier installs, backups and synced devices keep what they had; a name an older version doesn't know is its default.
 */
enum class AppTheme(override val english: String) : Labelled {
    DARK("Dark"), BLACK("Black"), BLUE_GREY("Blue grey"),
    NIGHT_BLUE("Night blue"), FOREST("Forest"), BURGUNDY("Burgundy"), PURPLE("Purple"), GRAPHITE("Graphite"),
    FROSTED_GLASS("Frosted glass"), TELETEXT("Teletext"), LIQUID_GLASS("Liquid glass"),
}

/** What stands behind the pages, in any theme: the theme's own, one colour, a picture that comes with the app ([asset]) or the viewer's photo. */
enum class BackgroundKind(override val english: String, val asset: String? = null) : Labelled {
    THEME("The theme's own"), COLOUR("Colour"), PHOTO("Your photo"),
    HILLS("Dusk hills", "dusk_hills"), LAKE("Misty lake", "misty_lake"), FOREST("Forest at dawn", "forest_dawn"), EMBERS("Embers", "fireplace_embers"),
}

/** How a background colour is painted. */
enum class BackgroundStyle(override val english: String) : Labelled { PLAIN("One colour"), GRADIENT("Colour gradient"), LIGHTS("Coloured lights") }

/** Which part of a photo shows when it has another shape than the screen. */
enum class BackgroundPlacement(override val english: String) : Labelled { CENTRE("Fill, middle"), TOP("Fill, top part"), BOTTOM("Fill, bottom part"), WHOLE("Whole photo") }

enum class FontSize(override val english: String, val scale: Float) : Labelled { SMALL("Small", 0.9f), MEDIUM("Medium", 1.0f), LARGE("Large", 1.15f), XLARGE("Extra large", 1.3f), LARGEST("Largest", 1.6f) }

/** Colour of the clock's digits over the video; [argb] 0 = the theme's text colour. */
enum class ClockTextColor(override val english: String, val argb: Long) : Labelled {
    DEFAULT("Default", 0), WHITE("White", 0xFFFFFFFF), YELLOW("Yellow", 0xFFFFE066), GREEN("Green", 0xFF45D483),
    CYAN("Cyan", 0xFF2EC5E8), ORANGE("Orange", 0xFFFF9A3C), RED("Red", 0xFFFF5A5A),
}

/** Plate behind the clock over the video; [argb] 0 = the theme's panel scrim, [NONE] draws nothing. */
enum class ClockBackground(override val english: String, val argb: Long) : Labelled {
    DEFAULT("Default", 0), NONE("None", 0x00000000), BLACK("Black", 0xFF000000), GREY("Dark grey", 0xCC2B2F36),
    BLUE("Blue", 0xCC1E3A6E), RED("Red", 0xCC7A1F1F), GREEN("Green", 0xCC1E5A3A),
}

enum class ClockSize(override val english: String) : Labelled { SMALL("Small"), MEDIUM("Medium"), LARGE("Large") }

/** A clock shown over the video in fullscreen. */
enum class ClockCorner(override val english: String) : Labelled { OFF("Off"), TOP_LEFT("Top left"), TOP_RIGHT("Top right"), BOTTOM_LEFT("Bottom left"), BOTTOM_RIGHT("Bottom right") }

enum class LogoStyle(override val english: String) : Labelled { ROUNDED("Rounded"), SQUARE("Square"), CIRCLE("Circle") }

/** The options over the picture, in their default order: the first ones that a channel has are in the bar, the others under "More". */
val DEFAULT_OPTION_CARDS = listOf(
    "option_playpause", "option_from_start", "option_speed", "option_sources", "option_sound", "option_record", "option_multiview", "option_this_game", "option_previous", "option_favorite",
    "option_archive", "option_channel", "option_reload", "option_external", "option_display", "option_zoom", "option_quality", "option_pip", "option_stats", "option_sleep", "option_screen_off",
    "option_channels", "option_guide", "option_library", "option_series", "option_recordings", "option_search", "option_assistant", "option_settings", "option_exit",
)

/** The order until 0.9.83, when all options were in one long row: tells which of a saved order the viewer had chosen. */
private val LONG_ROW_CARDS = listOf(
    "option_channels", "option_guide", "option_exit", "option_library", "option_series", "option_recordings", "option_archive", "option_playpause", "option_from_start", "option_reload", "option_previous", "option_audio", "option_speed", "option_subtitles", "option_display", "option_zoom",
    "option_quality", "option_audio_sync", "option_subtitle_sync", "option_stats", "option_sleep", "option_screen_off", "option_record", "option_multiview", "option_favorite", "option_channel", "option_pip",
    "option_external", "option_search", "option_assistant", "option_settings", "option_sources", "option_this_game",
)

/** How the TV guide marks programmes on air. */
enum class GuideHighlight(override val english: String) : Labelled { ON_AIR("On-air programmes"), PROGRESS("Progress only"), NONE("None") }

/** Sports, spoiler-free: whose scores the board hides until the viewer asks (Settings → Sports). */
enum class ScoreSpoilers(override val english: String) : Labelled { OFF("Off"), ALL("All games"), FOLLOWED("Teams you follow") }

/** What D-pad Up/Down do while a channel plays fullscreen. */
enum class UpDownMode { UP_NEXT_DOWN_OPTIONS, ZAP }

/** The only choices for "Update the guide every" (hours). */
val GUIDE_UPDATE_HOURS = listOf(2, 4, 8, 16, 24, 48, 72, 96, 120, 144, 168)

/**
 * When playlists (channels and groups) update: every time Dayi Player starts, or every [hours] hours; "Update now"
 * always works. The guide has its own interval. Values stored by older versions (DAILY, WEEKLY, MONTHLY) move to the
 * nearest option, see [fromStored].
 */
enum class PlaylistUpdate(override val english: String, val hours: Int) : Labelled {
    ON_START("When Dayı Player starts", 0),
    H2("%d hours", 2), H4("%d hours", 4), H8("%d hours", 8), H16("%d hours", 16), H24("%d hours", 24),
    H48("%d hours", 48), H72("%d hours", 72), H96("%d hours", 96), H120("%d hours", 120), H144("%d hours", 144),
    H168("%d hours", 168);

    override val label: String get() = if (hours == 0) app.dayiplayer.ui.t(english) else app.dayiplayer.ui.tf(english, hours)

    companion object {
        /** The option for a stored name; older "Every day / week / month" settings move to 24 / 168 / 168 hours. */
        fun fromStored(name: String?): PlaylistUpdate = when (name) {
            null -> H24
            "DAILY" -> H24
            "WEEKLY", "MONTHLY" -> H168
            else -> entries.firstOrNull { it.name == name } ?: H24
        }
    }
}

/** How the picture fills the screen; applies to all channels. */
enum class DisplayMode(override val english: String) : Labelled {
    FIT("Fit"),
    FILL("Stretch"),
    ZOOM("Fill screen"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3"),
}

/** How many recent searches Search keeps. */
const val MAX_RECENT_SEARCHES = 8

/** "Stay unlocked": the PIN is asked every time (Settings, a locked channel). */
const val UNLOCK_EVERY_TIME = -1

/** [query] first in the recent searches (once, whatever its case); the oldest past [MAX_RECENT_SEARCHES] go. */
fun rememberSearch(recent: List<String>, query: String): List<String> {
    val q = query.trim()
    if (q.isEmpty()) return recent
    return (listOf(q) + recent.filterNot { it.equals(q, ignoreCase = true) }).take(MAX_RECENT_SEARCHES)
}

/** Settings → Player → Player engine. */
enum class PlayerEngineChoice {
    /** ExoPlayer (Media3); the default. */
    EXOPLAYER,
    /** ExoPlayer first; libVLC takes over a channel ExoPlayer gave up on. */
    AUTO,
    /** libVLC for everything it can play (not DRM channels, not Multi-view). */
    VLC,
    ;

    companion object {
        fun fromStored(name: String?): PlayerEngineChoice = entries.firstOrNull { it.name == name } ?: EXOPLAYER
    }
}

/** Volume boost steps in dB (Settings → Playback). */
val BOOST_STEPS = listOf(0, 3, 6, 9, 12)
const val MAX_BOOST_DB = 12

/** What [AppSettings.playback] holds: its own class for the same limit as [MenuSections]. */
data class PlaybackExtras(
    /** Beta: put DVB subtitle pages on the stream's own clock (see SubtitleClock.kt). Off keeps main's extractors. */
    val syncDvbSubtitles: Boolean = false,
    /** Live HLS channels of plain TS segments read as one stream, so every sound track shows (HlsAsTsDataSource). */
    val hlsAllAudio: Boolean = false,
    /** Volume boost in dB (0 = off), for decoded sound. */
    val volumeBoostDb: Int = 0,
    /** Night mode: loud parts quieter, quiet speech louder (decoded sound). */
    val nightMode: Boolean = false,
    /** Subtitle delay against the picture, ms (+ = subtitles later, - = earlier). */
    val subtitleOffsetMs: Int = 0,
    /** Subtitle delay (ms) chosen for single channels ("<playlistId>:<stableKey>"), overriding [subtitleOffsetMs]. */
    val channelSubtitleOffsets: Map<String, Int> = emptyMap(),
    /** Skip intro / recap and Next episode at the credits from IntroDB's times (introdb.app; off until the viewer turns it on). */
    val introDb: Boolean = false,
    /** Plain .ts links hand the decoder each picture in one piece (WholePictures.kt). Off reads them as before. */
    val wholePictures: Boolean = true,
) {
    /** Only what the engine is built with: these three apply without starting the stream again. */
    fun forEngine() = copy(subtitleOffsetMs = 0, channelSubtitleOffsets = emptyMap(), introDb = false)
}

/** What [AppSettings.multiView] holds (its own class for the same limit as [MenuSections]): two switches for the first layouts, [layout] names the newer ones. */
data class MultiViewLook(val big: Boolean = false, val two: Boolean = false, val layout: String = "")

/** What [AppSettings.sports] holds: its own class for the same limit as [MenuSections]. */
data class SportsExtras(
    /** Sports leaves out games none of the viewer's channels shows; results stay (off by default). */
    val sportsWithChannelOnly: Boolean = false,
    /** Resting on a live game for a moment plays its channel beside the scores. */
    val preview: Boolean = false,
    /** The leagues in the viewer's order (live ones still come first); the rest after, as listed. */
    val leagueOrder: List<String> = emptyList(),
    /** Choose a channel's remembered picks, each as [SportsPicks] keeps it. */
    val picks: Set<String> = emptySet(),
    /** Countries ("US", "GB") whose channels a game's list puts first; empty: none. */
    val countries: Set<String> = emptySet(),
    /** The playlist games are looked for in; null: the one in use. */
    val playlistId: Long? = null,
    /** Followed teams' games are recorded when a channel is found for them (off by default). */
    val recordTeams: Boolean = false,
    /** Dayı Player opens on Sports (off by default). */
    val mode: Boolean = false,
    /** Kick-offs, goals and results of followed teams as notifications while Dayı Player is closed (off by default). */
    val alertsClosed: Boolean = false,
    /** What those notifications last told, as [app.dayiplayer.core.sports.SportsAlerts] keeps it. */
    val alertState: String = "",
)

/** What [AppSettings.pin] holds: its own class for the same limit as [MenuSections]. */
data class PinExtras(
    /** Five wrong PINs in a row pause the PIN pad for a minute. */
    val lockout: Boolean = true,
    /** With a PIN: films and series TMDB rates for this age or older ask for it; 0 = off. */
    val ageLimit: Int = 0,
    /** Playlists (ids) that ask for the PIN: switching to them, playing their channels and films, and changing them in Settings. */
    val lockedPlaylists: Set<String> = emptySet(),
)

/** What [AppSettings.nas] holds, the network folder finished recordings are copied to: its own class for the same limit as [MenuSections]. */
data class NasPrefs(
    /** Finished recordings are copied to a network folder (SMB) and leave the device ([app.dayiplayer.data.record.NasConfig]). */
    val nasEnabled: Boolean = false,
    val nasHost: String? = null,
    val nasShare: String? = null,
    val nasFolder: String? = null,
    val nasUser: String? = null,
    /** Kept on this device only (never in a backup or a synced setup). */
    val nasPass: String? = null,
)

/** What [AppSettings.library] holds, how Movies & Series are put together: its own class for the same limit as [MenuSections]. */
data class LibraryPrefs(
    /** Movies and Series share one menu entry, with a tab for each. */
    val together: Boolean = false,
    /** Movies & Series show every enabled playlist's titles together. */
    val allPlaylists: Boolean = false,
    /** Or these playlists' (ids); none = one playlist at a time, the one in use. */
    val playlists: Set<String> = emptySet(),
    /** Copies of a film or series (4K and normal, several playlists) are one card. */
    val mergeCopies: Boolean = false,
)

/** What [AppSettings.openSubtitles] holds: the viewer's own API key and their opensubtitles.com sign-in. */
data class OpenSubtitlesPrefs(
    val key: String? = null,
    val user: String? = null,
    /** Kept on this device only, with [user] (never in a backup or a synced setup). */
    val pass: String? = null,
)

/**
 * What [AppSettings.online] holds: how films and series are looked up online. Its own class for the same reason as
 * [MenuSections].
 */
data class OnlinePrefs(
    /** The viewer's own OMDb key (IMDb, Rotten Tomatoes and Metacritic); null = not used. */
    val omdbKey: String? = null,
    /** The viewer's own MDBList key (audience scores, Letterboxd, Trakt); null = not used. */
    val mdblistKey: String? = null,
    /** The language of film and series information from TMDB; null = the app's. */
    val infoLanguage: String? = null,
)

/** What [AppSettings.menu] shows. Its own class because AppSettings is at the JVM's limit of 255 constructor arguments. */
data class MenuSections(
    /** Radar in the side menus, and its button in a phone's Search (Reddit, WillingObscurity: some never use it). */
    val radar: Boolean = true,
    val radio: Boolean = true,
    /** Movies & Series. */
    val library: Boolean = true,
    val recordings: Boolean = true,
    /** Ask the provider for films' genres, film by film, in the background (off: many requests). */
    val filmGenres: Boolean = false,
    /** The assistant's buttons (side menus, options, Search, the phone's bar), once an AI service is chosen. */
    val assistant: Boolean = true,
    /** A few lines about the new version, once, the first time it opens (WhatsNew). */
    val whatsNew: Boolean = true,
    /** Phones and tablets: the fullscreen button fills the upright screen instead of turning it. */
    val fullscreenUpright: Boolean = false,
    /** The rows of buttons above the Live screen's channel list, and the guide's "TV guide · This channel" tabs. */
    val listButtons: Boolean = true,
    /** Series with "Notify me" on, as [Follows.encode] writes them (JSON). Each device keeps its own: they name its playlists. */
    val followedSeries: String? = null,
    /** The town of the home page's weather ("latitude,longitude,name"); null: no weather. */
    val weatherPlace: String? = null,
    val live: LivePrefs = LivePrefs(),
    /** Each channel name carries its playlist's short mark, while two or more playlists are on. */
    val listNames: Boolean = true,
    /** The TV guide's entry in the top and bottom menu bars; off only hides the entry ([AppSettings.guideScreen] turns the screen off). */
    val guide: Boolean = true,
    /** Phones: the buttons at the top of the home page instead of the bottom bar, by their name ("search"); null: the usual four. */
    val phoneTop: Set<String>? = null,
    /** Phones: where the top buttons sit; null: where they were before there was a choice. */
    val phoneTopSide: BarSide? = null,
    /** TVs and tablets: the entries and header buttons moved to a bar at the bottom, by their name; null: none. */
    val tvBottom: Set<String>? = null,
    /** TVs and tablets: the header's menu and buttons kept together on one side; null: the menu in the middle, the buttons after it. */
    val tvTopSide: BarSide? = null,
    /** TVs and tablets: the header's round buttons in the viewer's order, as rail tags; empty: the usual one. */
    val headerOrder: List<String> = emptyList(),
    /** The weather and date (on TVs and tablets the clock too) under the page instead of at its top. */
    val dayBottom: Boolean = false,
    /** The side of the weather and date, LEFT or RIGHT; null: the right, on a phone the side away from the top buttons. */
    val daySide: BarSide? = null,
    /** The home page's sections: which show and in what order. */
    val home: HomeSections = HomeSections(),
)

/** Where the viewer put the top bar. */
enum class BarSide { LEFT, CENTER, RIGHT }

/** Whose groups Live TV lists together; inside [MenuSections] for the same limit. */
data class LivePrefs(
    /** Every enabled playlist's groups, each under its playlist. */
    val allPlaylists: Boolean = false,
    /** Or these playlists' (ids) beside the one in use; none = the one in use only. */
    val playlists: Set<String> = emptySet(),
    /** Playlists (ids) whose groups are folded away under their name. */
    val closed: Set<String> = emptySet(),
)

/** When a newer version was last looked for, and the one the viewer said "Later" to, with the time (asked again after a day). */
data class UpdateState(val lastCheck: Long = 0, val later: String? = null, val laterAt: Long = 0)

/** How many preferred languages there are, for sound and for subtitles. */
const val LANGUAGE_SLOTS = 3

/** [languages] as stored: at most [LANGUAGE_SLOTS], without empty places at the end. */
private fun languageSlots(languages: List<String>): List<String> = languages.take(LANGUAGE_SLOTS).dropLastWhile { it.isEmpty() }

/** [language] (null: none) in place [slot], counted from 0. A language that had another place swaps with it. */
private fun List<String>.with(slot: Int, language: String?): List<String> {
    val places = MutableList(LANGUAGE_SLOTS) { getOrElse(it) { "" } }
    val had = if (language == null) -1 else places.indexOf(language)
    if (had >= 0) places[had] = places[slot]
    places[slot] = language.orEmpty()
    return languageSlots(places)
}

/** The first preferred languages: the ones the player's "for all channels" switches set. */
val AppSettings.preferredAudioLanguage: String? get() = audioLanguages.firstOrNull()?.ifEmpty { null }
val AppSettings.preferredTextLanguage: String? get() = subtitleLanguages.firstOrNull()?.ifEmpty { null }

/** The preferred languages in order, empty places left out. */
val AppSettings.soundLanguages: List<String> get() = audioLanguages.filter { it.isNotEmpty() }.distinct()
val AppSettings.textLanguages: List<String> get() = subtitleLanguages.filter { it.isNotEmpty() }.distinct()

fun AppSettings.withAudioLanguage(slot: Int, language: String?): AppSettings = copy(audioLanguages = audioLanguages.with(slot, language))
fun AppSettings.withSubtitleLanguage(slot: Int, language: String?): AppSettings = copy(subtitleLanguages = subtitleLanguages.with(slot, language))

data class AppSettings(
    val activePlaylistId: Long? = null,
    val bufferPreset: BufferPreset = BufferPreset.MEDIUM,
    val preferSoftwareDecoder: Boolean = false,
    val tunneling: Boolean = false,
    /** Always play the best quality the TV supports; off = automatic (adapts to the connection). */
    val highestQuality: Boolean = true,
    val matchRefreshRate: Boolean = false,
    val defaultUserAgent: String? = null,
    val showChannelNumbers: Boolean = true,
    val showClock: Boolean = true,
    /** The info bar's picture badge shows the real size (1920×1080) instead of 720p / 1080p / 4K. */
    val showPixelResolution: Boolean = false,
    /** Network use in Mb/s while playing (films and series, and the live info bar). */
    val showNetworkSpeed: Boolean = true,
    val bannerTimeoutMs: Int = 4_000,
    val lastChannelKey: String? = null,
    /** The playlist the last channel came from: a favourite from another playlist resumes too (GitHub #70); null = the active one. */
    val lastChannelPlaylistId: Long? = null,
    /** Last opened category (group, Favorites, Recent or a custom group), see [Category.remember]. */
    val lastGroup: String? = null,
    /** Open straight into the last channel fullscreen; off = start on the TV guide with the preview. */
    val startFullscreen: Boolean = false,
    /** Settings → Playlists → Sort favorites: My order (as added or moved), Name or Number (Reddit, r/Dayi Player). */
    val favoritesSort: ChannelSort = ChannelSort.MANUAL,
    /** Favorites counted 1, 2, 3… in their list, and the number keys pick from them there (Reddit, r/Dayi Player). */
    val numberFavorites: Boolean = false,
    /** Every group counts its channels from 1, and a number picks that place in the group (GitHub discussion #56). */
    val numberEachGroup: Boolean = false,
    /** Phones upright: the last channel plays on start below the list, without going fullscreen (GitHub discussion #42). */
    val resumeOnPhone: Boolean = false,
    /** Back on the guide asks for a second press before leaving. */
    val confirmExit: Boolean = true,
    /** Back in the TV guide goes to the playing channel instead of leaving Dayi Player (GitHub #63, trmdi). */
    val guideBackToVideo: Boolean = false,
    val upDownMode: UpDownMode = UpDownMode.ZAP,
    /** Left/Right in fullscreen switch to the previous/next channel (instead of groups / TV guide). */
    val leftRightZap: Boolean = false,
    /** Up / CH+ go to the previous channel and Down / CH- to the next (as some remotes and players have it). */
    val invertChannelKeys: Boolean = false,
    /** OK while watching opens the channel list instead of the options (GitHub issue #10); long OK and Menu still open them. */
    val okOpensChannelList: Boolean = false,
    /** OK while watching shows the info bar, which hides by itself (a viewer's email); off: the options (or the list, above). */
    val okShowsInfo: Boolean = false,
    /** A single press past the last channel, programme row or option card goes round to the first and back (Reddit, email). */
    val wrapLists: Boolean = true,
    /** Headphone, Bluetooth and car steering-wheel Next/Previous change channel (GitHub #76): Dayi Player offers a media session. */
    val mediaButtons: Boolean = false,
    /** Phones held upright: the status bar (clock, battery) stays visible (GitHub #73). Fullscreen still hides it. */
    val statusBarUpright: Boolean = true,
    /** Channels of hidden groups aren't loaded at all (no guide either): for very big playlists. */
    val skipHiddenGroups: Boolean = false,
    /** A channel listed several times (multi-source) keeps one number when the list has no tvg-chno. */
    val oneNumberForRepeats: Boolean = false,
    /** Movies & Series: when an episode ends, the next one plays. */
    val autoNextEpisode: Boolean = true,
    /** The viewer's own keys for online extras (Settings → API keys); null = not used. */
    val tmdbKey: String? = null,
    val online: OnlinePrefs = OnlinePrefs(),
    val openSubtitles: OpenSubtitlesPrefs = OpenSubtitlesPrefs(),
    /** The viewer's own free Pexels key (Radio → Scenery pulls fireplace and nature pictures and videos with it); null = not used. */
    val pexelsKey: String? = null,
    /** The viewer's own free Pixabay key (the main source for Radio → Scenery); null = not used. */
    val pixabayKey: String? = null,
    /** Words searched on Pexels (Turkish or English); null = the built-in ones, see Pexels.defaultKeywords. */
    val sceneryKeywords: List<String>? = null,
    /** What the Scenery tab shows from Pixabay, Pexels and the viewer's links: "both", "photos" or "videos". */
    val sceneryMedia: String = "both",
    /** TV guide, channels with an archive: Left on what's on now goes back to what aired; a long Left opens the groups. */
    val leftToArchive: Boolean = false,
    /** Off: no TV guide screen; Dayi Player opens fullscreen and Back leaves the app. */
    val guideScreen: Boolean = true,
    /** Audio language picked "for all channels" (ISO 639 code from the stream). */
    /** The preferred sound (dubbing) languages 1, 2 and 3 (Settings → Audio); "" as in [subtitleLanguages]. */
    val audioLanguages: List<String> = emptyList(),
    val subtitlesForAll: Boolean = false,
    /** The preferred subtitle languages 1, 2 and 3 (Settings → Subtitles); "" is a place left empty before a later one. */
    val subtitleLanguages: List<String> = emptyList(),
    val displayMode: DisplayMode = DisplayMode.FIT,
    val zoomPercent: Int = 100,
    val autoStartOnBoot: Boolean = false,
    val epgPastDays: Int = 1,
    val updateOnStart: Boolean = true,
    val updateIntervalHours: Int = 12,
    /** How many channels the Recent list keeps, and how long a channel must play to be added. */
    val recentCount: Int = 50,
    val recentDelaySec: Int = 5,
    /** Channel list: the programme on now under each name; the description in the details card. */
    val listShowProgramme: Boolean = true,
    val listShowDescription: Boolean = true,
    /** TV: the focused channel's programmes beside the channel list, Right goes into them (GitHub #83, #84). */
    val programmesBesideList: Boolean = true,
    val guideHighlight: GuideHighlight = GuideHighlight.ON_AIR,
    /** Channel list and options close after this many idle seconds; 0 = stay until closed (10 by default: owner, discussion #42). */
    val panelTimeoutSec: Int = 10,
    /** Display mode chosen for single channels ("<playlistId>:<stableKey>"), overriding [displayMode]. */
    val channelDisplayModes: Map<String, DisplayMode> = emptyMap(),
    // --- B2: organising
    val channelSort: ChannelSort = ChannelSort.PLAYLIST,
    val playlistUpdate: PlaylistUpdate = PlaylistUpdate.H24,
    val openPlaylistOn: OpenOn = OpenOn.ALL,
    // --- B2: screens
    /** TV guide drawn over the full-screen video (instead of the preview window). */
    val guideOverlay: Boolean = false,
    /** A smaller video preview at the top of the TV guide, so more of the guide fits (Reddit, 5 Dec 2026). */
    val guideSmallPreview: Boolean = false,
    /** Channel list with the video in a small window (instead of over the full-screen video). */
    val listPreview: Boolean = false,
    val stayOnList: Boolean = false,
    /** Tune the focused channel after this many seconds of browsing the list; 0 = off. */
    val autoplayDelaySec: Int = 0,
    // --- B2: player
    val optionCards: List<String> = DEFAULT_OPTION_CARDS,
    val hiddenOptionCards: Set<String> = emptySet(),
    /** Settings' left menu: section tags in the viewer's order; empty = the default order. Sections added later are merged in by [mergeCardOrder]. */
    val settingsSectionOrder: List<String> = emptyList(),
    /** The home screen's side menu: entry tags in the viewer's order; empty = the default order. */
    val railOrder: List<String> = emptyList(),
    /** Subtitles on by default when the channel's sound is English (Hindi and other channels stay off). */
    val englishSubtitles: Boolean = true,
    /** Look for a new Dayi Player on GitHub Releases when it comes to the front, at most every three hours. */
    val checkUpdates: Boolean = true,
    /** "Test builds": pre-releases with the newest fixes are offered too (a report's fix early). */
    val testBuilds: Boolean = false,
    // --- Parental control
    /** Hash of the parental PIN (see [Parental]); null = no PIN. */
    val pinHash: String? = null,
    /** A word that opens the parental lock when the PIN is forgotten (an imd-tv idea, 0.7.4); stored hashed, like the PIN. */
    val pinRecoveryHash: String? = null,
    /** Locked channels as "playlistId:stableKey" and groups as "playlistId|group": they need the PIN to play. */
    val lockedChannels: Set<String> = emptySet(),
    val lockedGroups: Set<String> = emptySet(),
    /** Grown-up profiles (ids) that ask for the PIN before someone switches to them. */
    val lockedProfiles: Set<String> = emptySet(),
    /** Record series rules ([app.dayiplayer.data.record.SeriesRecordings.Rule.stored]). */
    val seriesRecordings: Set<String> = emptySet(),
    /** Record by keyword: the words, one entry per rule ([app.dayiplayer.data.record.KeywordRecordings]). */
    val recordKeywords: Set<String> = emptySet(),
    /** Probe catch-up on channels whose playlist says nothing about it (many servers keep one anyway). */
    val catchupGuess: Boolean = false,
    /** Settings open only with the PIN. */
    val lockSettings: Boolean = false,
    /** Programme reminders, as [Reminders.encode] writes them. */
    val reminders: Set<String> = emptySet(),
    /** Where recordings go (a folder from [app.dayiplayer.data.record.Recordings.folders]); null = the device. */
    val recordingFolder: String? = null,
    /** The network folder finished recordings go to. */
    val nas: NasPrefs = NasPrefs(),
    val update: UpdateState = UpdateState(),
    // Sync between devices (Settings → Sync). Kept on this device only: never in backups or synced setups ("sync_" keys).
    /** off, cloud, wifi, drive, webdav or folder. */
    val syncMode: String = "off",
    val syncAuto: Boolean = true,
    /** The code that pairs this device with the others on the sync server ([app.dayiplayer.data.backup.SyncCode]), and the server when it isn't ours. */
    val syncCloudCode: String? = null,
    val syncCloudServer: String? = null,
    /** The cloud backup this device made last ([app.dayiplayer.data.backup.CloudBackup]): its code, and when the server deletes it. */
    val cloudBackupCode: String? = null,
    val cloudBackupUntil: Long = 0,
    val syncWebdavUrl: String? = null,
    val syncWebdavUser: String? = null,
    val syncWebdavPass: String? = null,
    /** The viewer's own Google Cloud OAuth client ("TVs and Limited Input devices"), and the sign-in it gave. */
    val syncDriveClientId: String? = null,
    val syncDriveClientSecret: String? = null,
    val syncDriveRefresh: String? = null,
    /** A folder the viewer picked (a content:// tree): Syncthing, Dropbox, OneDrive, a USB drive… */
    val syncFolder: String? = null,
    /** Per store: the fingerprints of this device's setup and the store's after the last sync (JSON). */
    val syncBases: String? = null,
    val syncLastAt: Long = 0,
    val syncLastResult: String? = null,
    /** The app version that last ran here; a different one at start means the app was updated. */
    val seenVersion: String? = null,
    val preferSurround: Boolean = false,
    /** Audio delay against the picture, ms (+ = sound later). */
    val audioOffsetMs: Int = 0,
    val pipOnHome: Boolean = false,
    /** Phones and tablets: leaving Dayi Player or turning the screen off keeps the sound playing (notification controls). */
    val backgroundPlayback: Boolean = false,
    /** Settings → Remote buttons: key code → its own action in fullscreen (see RemoteButtons); absent = as always. */
    val buttonActions: Map<Int, String> = emptyMap(),
    /** The same for a double press and for a hold (unset: the button does what it always did). */
    val buttonDoubleActions: Map<Int, String> = emptyMap(),
    val buttonLongActions: Map<Int, String> = emptyMap(),
    /** Remote buttons' advanced mode: OK, the arrows and CH± can be given actions too (holding Back turns it off). */
    val remoteAdvanced: Boolean = false,
    /** The spinning wheel while a channel opens or changes (a Reddit request to turn it off). */
    val loadingSpinner: Boolean = true,
    /** Off: Record disappears everywhere, so nobody fills the storage by mistake (a Reddit request). */
    val recordingAllowed: Boolean = true,
    /** A scheduled recording starts this many minutes before the programme… */
    val recordEarlyMin: Int = 1,
    /** …and runs this many minutes past the guide's end. */
    val recordLateMin: Int = 2,
    /** Films and episodes get a Speed button, 0.5× to 2×. */
    val filmSpeed: Boolean = true,
    /** Multi-view's layout; 2 × 2 by default. */
    val multiView: MultiViewLook = MultiViewLook(),
    /** Films and episodes get a Download button; downloads list with the recordings. */
    val downloads: Boolean = true,
    /** Rewind live TV (off by default): live channels play from Dayi Player's own buffer on the device, this many minutes long. */
    val liveRewind: Boolean = false,
    val liveRewindMinutes: Int = 30,
    /** Which player plays channels: ExoPlayer (default), libVLC, or ExoPlayer with libVLC as the fallback. DRM channels always use ExoPlayer. */
    val playerEngine: PlayerEngineChoice = PlayerEngineChoice.EXOPLAYER,
    /** TV: the channel's details card beside the channel list; off with [programmesBesideList] off = the list alone. */
    val detailsBesideList: Boolean = true,
    /** The "Catch-up" badge in the corner while the archive plays. */
    val catchupBadge: Boolean = true,
    /** Subtitle look (upstream #165): each over the TV's caption setting, which stays the default. ExoPlayer only. */
    val subtitleSize: SubtitleSize = SubtitleSize.TV,
    val subtitlePosition: SubtitlePosition = SubtitlePosition.BOTTOM,
    val subtitleBackground: SubtitleBackground = SubtitleBackground.TV,
    /** Parental control: films and series marked for adults stay out of every list. */
    val hideAdult: Boolean = false,
    /** How far Left/Right (and the remote's rewind and fast-forward keys) skip in the archive, in seconds (GitHub #53). */
    val archiveSkipSec: Int = 10,
    /** A crash is sent to the developer by itself at the next start (Settings → About; off until the viewer turns it on). */
    /** Automatic crash and problem reports: on by default since 0.9.19 (a new install, and earlier ones once, see [turnOnNewDefaults]). */
    val autoCrashReports: Boolean = true,
    /** "Count me in the daily user number" (Settings → About): one anonymous ping a day. On by default, in every build; the viewer can turn it off. */
    val dailyCount: Boolean = true,
    /** "Set up later" was chosen on the first-run screen: with no playlist, Dayi Player opens on its home (Radio, Settings) instead of asking again. */
    val setupSkipped: Boolean = false,
    /** Household profiles (Settings → Profiles, off by default) and the one watching now. */
    val profiles: Boolean = false,
    val activeProfileId: Long? = null,
    /** How many minutes before a programme starts its reminder comes. */
    val reminderLeadMinutes: Int = 1,
    /** GitHub #94: a reminder left unanswered switches to its channel when the programme starts. */
    val reminderAutoSwitch: Boolean = false,
    /** Reddit (dberthia): the TV guide's own text size; null follows [fontSize]. */
    val guideFontSize: FontSize? = null,
    /** GitHub #89: the minutes across the phone guide (twice that on wide screens); fewer make the tiles wider. */
    val phoneGuideMinutes: Int = 60,
    /** Search: favourite channels above the others. */
    val searchFavoritesFirst: Boolean = true,
    /** Search: the last searches show under the empty field. */
    val searchHistoryOn: Boolean = true,
    /** Newest first, at most [MAX_RECENT_SEARCHES]. */
    val recentSearches: List<String> = emptyList(),
    /** Radio → Scenery: the viewer's own picture and video-loop links (https), shown with the built-in scenery. */
    val sceneryUrls: List<String> = emptyList(),
    /** The app's own (FFmpeg) audio decoder first, the device's only as a fallback. */
    val preferSoftwareAudio: Boolean = false,
    /** Off: the guide keeps titles and times only (saves space on small devices). */
    val guideDescriptions: Boolean = true,
    /** Reload a playlist when switching to it (Settings → Playlists). */
    val updateOnSwitch: Boolean = false,
    /** "Show Favorites only": the groups list offers Favorites alone and every playlist opens on it. */
    val favoritesOnly: Boolean = false,
    /** Search also lists films and series whose name matches. */
    val searchLibrary: Boolean = true,
    /** Search also looks in programme descriptions and in series' cast, director, genre and plot (slower on big guides). */
    val searchDetails: Boolean = false,
    /** Series "Recently added" row: only series the provider updated in the last N days; 0 = all. */
    val seriesRecentDays: Int = 0,
    /** After the PIN: 0 = locked again when Dayi Player leaves the screen, [UNLOCK_EVERY_TIME] = asked each time, else unlocked for this many minutes. */
    val unlockMinutes: Int = 0,
    val pin: PinExtras = PinExtras(),
    /** udpxy-style proxy for udp:// and rtp:// channels ("192.168.1.1:4022"); null = play them directly. */
    val udpProxy: String? = null,
    /** Dolby / DTS go to the TV or receiver as they are when it can take them; off = Dayi Player decodes them. */
    val audioPassthrough: Boolean = true,
    /** Channel logos: the guide's icon before the playlist's logo. */
    val guideLogosFirst: Boolean = false,
    /** "Logos folder": a picked folder (document tree link) whose pictures replace channel logos. */
    val logoFolder: String? = null,
    /** Programmes watched for a minute or more ([WatchedProgramme] entries), newest first. */
    val programmeHistory: List<String> = emptyList(),
    val programmeHistoryOn: Boolean = true,
    /** Live TV keeps playing while Settings is open (a small picture on TVs and tablets). */
    val playInSettings: Boolean = false,
    /** Channel logos a fifth bigger, for reading from the sofa (GitHub discussion #20). */
    val bigLogos: Boolean = false,
    /** The PIN screen closes by itself after this many seconds without a key (0 = never; at least 30 when on). */
    val pinTimeoutSec: Int = 0,
    val alwaysExternalPlayer: Boolean = false,
    val blackOnSwitch: Boolean = false,
    /** Phones/tablets: vertical swipes in the screen's outer quarters change brightness (left) / volume (right); the middle still zaps. */
    val touchSideGestures: Boolean = true,
    /** Phones/tablets: the screen turns with the device even with auto-rotate off (discussion #69). */
    val followTilt: Boolean = false,
    /** A channel that can't play is played from the same channel in another playlist (another provider account). */
    val failoverToOtherPlaylists: Boolean = true,
    /** The video renders through a TextureView instead of a SurfaceView: switching keeps the last picture, at the cost of HDR/overlay on some TVs. */
    val videoTextureView: Boolean = false,
    /** "Compatible video mode": plain TS reading, no fixed-size surface, no frame listener (a picture that freezes while the sound goes on). */
    val compatVideo: Boolean = false,
    /** Newer playback settings, grouped: see [PlaybackExtras]. */
    val playback: PlaybackExtras = PlaybackExtras(),
    /** The AI assistant (owner, 21 Dec 2026): the viewer's own AI service and key; off until the viewer picks one. */
    val aiService: app.dayiplayer.data.ai.AiService = app.dayiplayer.data.ai.AiService.OFF,
    val aiKey: String? = null,
    /** null: the service's default ([app.dayiplayer.data.ai.AiService.defaultModel]); else the one picked from its list. */
    val aiModel: String? = null,
    /** null: the service's own address; set for Ollama, another service, or a service that moved. */
    val aiAddress: String? = null,
    /** The assistant may change settings (each change shows Undo); off: it only says where they are. */
    val aiChangesSettings: Boolean = true,
    /** AI subtitles (owner, 21 Dec): text subtitles translated by the AI service as they appear; off until turned on. */
    val aiSubtitles: Boolean = false,
    /** The language they're translated into; null = the app's language. */
    val aiSubtitleLanguage: String? = null,
    /** The original line above the translation (discussion #175); off: the translation only. */
    val aiSubtitlesBilingual: Boolean = false,
    /** Live subtitles from the sound (a test, off by default): the channel's sound goes to the service's speech-to-text. */
    val aiLiveSubtitles: Boolean = false,
    /** Its speech-to-text model; null = the service's well-known one (OpenAI, Groq). */
    val aiSpeechModel: String? = null,
    /** A channel that can't play first tries the same channel's other streams inside its own playlist (multi-source lists). */
    val failoverWithinPlaylist: Boolean = true,
    /** A channel listed several times (multi-source lists) plays as one row, with its repeats as its sources. */
    val repeatsAsSources: Boolean = false,
    /** Settings → Playlists: a channel's HD, FHD and 4K copies show as one, the best plays, the others are its sources. Off by default. */
    val mergeQualities: Boolean = false,
    // --- Sports
    /** Scores and fixtures from ESPN (Settings → Sports); off = nothing is asked of it. */
    val sportsScores: Boolean = false,
    /** Sports in the menus and the empty Search (Settings → Sports); off hides it for viewers who don't watch any. */
    val showSports: Boolean = true,
    /** Sections the viewer can take out of the menus, apart from Home and Sports. */
    val menu: MenuSections = MenuSections(),
    /** Simkl (Settings → API keys). This device only. */
    val watchSync: WatchSync = WatchSync(),
    /** Settings → General: the home page (what's on now, soon and tonight on the viewer's channels) in the menus, and Dayi Player opening on it. */
    val showHome: Boolean = true,
    /** Movies & Series: one entry or two, whose titles they show, copies merged. */
    val library: LibraryPrefs = LibraryPrefs(),
    val startOnHome: Boolean = false,
    /** A channel still loading after this long starts again (Reddit, azione1992: 5–30 s like another player); 20 s before. */
    val stuckRestartSec: Int = 20,
    /** The number of channels beside each group (Reddit, flchamp89: some want them gone). */
    val groupCounts: Boolean = true,
    /** Several playlists: "All playlists" and each playlist as a section in the groups (owner 11 Dec, LAUNCHdano); off = one list. */
    val playlistSections: Boolean = true,
    /** The leagues picked (ids from [app.dayiplayer.core.sports.Leagues]); null = the device country's, empty = none. */
    val sportsLeagues: Set<String>? = null,
    /** Followed teams, each "league␟teamId␟name" (␟ = \u001F). */
    val sportsTeams: Set<String> = emptySet(),
    /** A game's channels list 4K first, then FHD, HD, the untagged and SD, as their names say. */
    val sportsBestQuality: Boolean = true,
    /** Spoiler-free: scores hidden until asked. */
    val sportsHideScores: ScoreSpoilers = ScoreSpoilers.OFF,
    val sports: SportsExtras = SportsExtras(),
    /** Sports → "Live events only" (Reddit, flchamp89): what is on now and the provider's event channels, not what starts later. */
    val sportsLiveOnly: Boolean = false,
    /** A goal of a followed team (football, hockey) pops up over any screen while Dayi Player is open. */
    val goalAlerts: Boolean = true,
    // --- B2: appearance
    val accent: AccentColor = AccentColor.THEME,
    /** Liquid glass since 0.9.76, before that Dark in cyan (see [SettingsStore.turnOnNewDefaults]). */
    val theme: AppTheme = AppTheme.LIQUID_GLASS,
    val fontSize: FontSize = FontSize.MEDIUM,
    /** Panel transparency, 0 (solid) to 60 %. */
    val panelTransparency: Int = 0,
    /** The viewer's own background, in any theme (see ui/theme/CustomBackground.kt). */
    val backgroundKind: BackgroundKind = BackgroundKind.THEME,
    val backgroundColour: Int = 0xFF10275C.toInt(),
    val backgroundStyle: BackgroundStyle = BackgroundStyle.GRADIENT,
    /** When this device's photo was saved (see [BackgroundPhoto]), 0 = there is none. */
    val backgroundPhoto: Long = 0,
    val backgroundPlacement: BackgroundPlacement = BackgroundPlacement.CENTRE,
    /** How much black lies over a picture, in %; -1 = as much as the texts need. */
    val backgroundDarkness: Int = -1,
    /** 0 (none) to 3 (strong). */
    val backgroundBlur: Int = 0,
    /** How see-through cards and rows on a page are, in %; -1 = as the theme has them. */
    val cardTransparency: Int = -1,
    val clockSize: ClockSize = ClockSize.MEDIUM,
    val clockShowDate: Boolean = false,
    val clockOnVod: Boolean = false,
    val clockTextColor: ClockTextColor = ClockTextColor.DEFAULT,
    val clockBackground: ClockBackground = ClockBackground.DEFAULT,
    /** The resolution, frame rate and sound format in the info bar (upstream, Reddit Fickle_Orange_1787). */
    val showStreamBadges: Boolean = true,
    /** The info bar on solid black instead of a fade over the picture (Reddit, Academic-Chance4660). */
    val solidInfoBar: Boolean = false,
    val clockCorner: ClockCorner = ClockCorner.OFF,
    val logoStyle: LogoStyle = LogoStyle.ROUNDED,
    /** Long channel names: on a second line; when off, the selected one scrolls. The same for groups below. */
    val twoLineNames: Boolean = false,
    val twoLineGroups: Boolean = false,
    val twoLineTitles: Boolean = false,
    /** TV guide: a coloured edge on each show by genre (movies, sport, news…). */
    val genreColours: Boolean = false,
    val infoBar: InfoBarPrefs = InfoBarPrefs(),
    val showAllChannels: Boolean = true,
    /** One group with every enabled playlist's channels; off by default, as big playlists make it very long. */
    val allPlaylistsChannels: Boolean = false,
    val showFavoritesGroup: Boolean = true,
    val showRecentGroup: Boolean = true,
    /** A Catch-up group with every channel that has an archive (an imd-tv idea). */
    val showCatchupGroup: Boolean = true,
    /** Tidier channel names (an imd-tv idea): plain letters for styled ones, separator rows hidden. */
    val plainChannelNames: Boolean = true,
    /** Guide matching that finds more (an imd-tv idea): "&" = "and", one letter apart, a copy's guide. */
    val looseGuideMatch: Boolean = true,
    /** Guides only by `tvg-id`, never by name (GitHub discussion #19). */
    val guideIdOnly: Boolean = false,
    /** Films and episodes not finished in the Android TV home screen's Watch Next row (an imd-tv idea). */
    val homeWatchNext: Boolean = true,
    /** Guide time per guide channel (an imd-tv idea): "sourceId:xmltvId␟minutes" (␟ = ). */
    val guideOffsets: Set<String> = emptySet(),
    val animations: Boolean = true,
    /** Silent scenery video behind the radio while it plays. */
    val radioBackgroundVideo: Boolean = true,
    /** Album covers of the radio songs (looked up on iTunes by the song text). */
    val radioCovers: Boolean = true,
    /** UI language tag, null = the TV's language. */
    val language: String? = null,
    val stereoUpmixMode: StereoUpmixMode = StereoUpmixMode.OFF,
    val rearSpeakerPercent: Int = DEFAULT_REAR_PERCENT,
) {
    val libraryTogether: Boolean get() = library.together

    val showRadar: Boolean get() = menu.radar
    val showRadio: Boolean get() = menu.radio
    val showLibrary: Boolean get() = menu.library
    val showRecordings: Boolean get() = menu.recordings

    val stereoUpmix: Boolean get() = stereoUpmixMode != StereoUpmixMode.OFF

    /** Another theme brings its own accent, unless the viewer picked one: cyan is what every install before 0.9.76 started with. */
    fun withTheme(next: AppTheme): AppSettings = copy(theme = next, accent = if (accent == AccentColor.CYAN) AccentColor.THEME else accent)

    fun displayModeFor(channelKey: String?): DisplayMode = channelKey?.let { channelDisplayModes[it] } ?: displayMode

    val subtitleOffsetMs: Int get() = playback.subtitleOffsetMs
    val channelSubtitleOffsets: Map<String, Int> get() = playback.channelSubtitleOffsets

    fun withSubtitleOffsets(ms: Int = subtitleOffsetMs, channels: Map<String, Int> = channelSubtitleOffsets): AppSettings =
        copy(playback = playback.copy(subtitleOffsetMs = ms, channelSubtitleOffsets = channels))

    fun subtitleOffsetFor(channelKey: String?): Int = channelKey?.let { channelSubtitleOffsets[it] } ?: subtitleOffsetMs
}

class SettingsStore private constructor(private val store: DataStore<Preferences>, phone: Boolean) {

    /** The radio's background video is a setting of its own on phones and tablets, off there unless chosen: it drains the battery. */
    private val radioVideoKey = if (phone) RADIO_BG_VIDEO_PHONE else RADIO_BG_VIDEO
    private val radioVideoDefault = !phone

    val settings: Flow<AppSettings> = store.data.map(::read).onEach { latest = it }

    /**
     * The settings as last read (AppRoot reads them all the time): a screen's first frame starts from these, not from
     * the defaults, so switches don't flip as it opens (Reddit, Cool_Preference4053, 7 Dec 2026).
     */
    @Volatile var latest: AppSettings = AppSettings()
        private set

    /**
     * What screens draw from. The "where the viewer was" fields (saved on every tune and group change)
     * are left out, so saving them doesn't redraw every screen.
     */
    val screenSettings: Flow<AppSettings> = settings
        .map { it.copy(lastChannelKey = null, lastChannelPlaylistId = null, lastGroup = null, update = UpdateState()) }
        .distinctUntilChanged()

    /** Every stored setting, by key name (for backups). */
    suspend fun exportRaw(): Map<String, Any> = store.data.first().asMap().mapKeys { it.key.name }

    /** Replaces all settings with [values] (a restored backup). */
    suspend fun importRaw(values: Map<String, Any>) = changeRaw(values) { false }

    /** Replaces all settings with [values] but those [keep] says (a synced setup leaves this device's own). */
    @Suppress("UNCHECKED_CAST")
    suspend fun changeRaw(values: Map<String, Any>, keep: (String) -> Boolean) {
        store.edit { p ->
            for (k in p.asMap().keys.toList()) if (k.name !in values && !keep(k.name)) p.remove(k)
            for ((k, v) in values) {
                when (v) {
                    is Boolean -> p[androidx.datastore.preferences.core.booleanPreferencesKey(k)] = v
                    is Int -> p[androidx.datastore.preferences.core.intPreferencesKey(k)] = v
                    is Long -> p[androidx.datastore.preferences.core.longPreferencesKey(k)] = v
                    is Float -> p[androidx.datastore.preferences.core.floatPreferencesKey(k)] = v
                    is Double -> p[androidx.datastore.preferences.core.doublePreferencesKey(k)] = v
                    is String -> p[androidx.datastore.preferences.core.stringPreferencesKey(k)] = v
                    is Set<*> -> p[androidx.datastore.preferences.core.stringSetPreferencesKey(k)] = v as Set<String>
                }
            }
        }
    }

    /**
     * Owner (0.7.7): useful features most viewers never find in Settings are on by default. An earlier install saved them
     * as off with every other setting, so they are turned on there once; one the viewer turns off again stays off.
     */
    suspend fun turnOnNewDefaults() {
        store.edit { p ->
            val version = p[DEFAULTS_VERSION] ?: 0
            if (version >= 3) return@edit
            if (version < 1) for (key in listOf(SEARCH_FAVORITES_FIRST, SHOW_CATCHUP, PLAIN_NAMES, LOOSE_GUIDE, SPORTS_BEST_QUALITY, HOME_WATCH_NEXT, FILM_SPEED, DOWNLOADS)) p[key] = true
            // Version 2 (0.9.19): automatic crash and problem reports on. An earlier install saved it as off with every other
            // setting, so it can't be told from a deliberate "off"; it is turned on once, and an "off" after this stays off.
            if (version < 2) p[AUTO_CRASH_REPORTS] = true
            // Version 3 (0.9.76), owner: Liquid glass is everyone's theme. An earlier install saved the old default, Dark, with
            // every other setting. Dark picked under "Theme" (0.9.73 on) brought the theme's own accent, so that one stays; Dark
            // with any other accent can't be told from the default and moves once, with an accent the viewer picked kept.
            if (p[THEME] == AppTheme.DARK.name && p[ACCENT] != AccentColor.THEME.name) {
                p[THEME] = AppTheme.LIQUID_GLASS.name
                if (p[ACCENT] == AccentColor.CYAN.name) p[ACCENT] = AccentColor.THEME.name
            }
            p[DEFAULTS_VERSION] = 3
        }
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        // A full device can't save (ENOSPC, crash report on an H96 box): the change is lost, not the app.
        try { edit(transform) } catch (e: java.io.IOException) { EventLog.note("Settings", "couldn't save: ${e.message}") }
    }

    private suspend fun edit(transform: (AppSettings) -> AppSettings) {
        store.edit { p ->
            val current = read(p)
            val next = transform(current)
            p.setOrRemove(ACTIVE_PLAYLIST, next.activePlaylistId)
            p[BUFFER] = next.bufferPreset.name
            p[SOFTWARE_DECODER] = next.preferSoftwareDecoder
            p[TUNNELING] = next.tunneling
            p[HIGHEST_QUALITY] = next.highestQuality
            p[MATCH_REFRESH] = next.matchRefreshRate
            p.setOrRemove(USER_AGENT, next.defaultUserAgent)
            p[SHOW_NUMBERS] = next.showChannelNumbers
            p[SHOW_CLOCK] = next.showClock
            p[SHOW_PIXEL_RES] = next.showPixelResolution
            p[SHOW_NET_SPEED] = next.showNetworkSpeed
            p[BANNER_TIMEOUT] = next.bannerTimeoutMs
            p.setOrRemove(LAST_CHANNEL, next.lastChannelKey)
            p.setOrRemove(LAST_CHANNEL_PLAYLIST, next.lastChannelPlaylistId)
            p.setOrRemove(LAST_GROUP, next.lastGroup)
            p[START_FULLSCREEN] = next.startFullscreen
            p[FAVORITES_SORT] = next.favoritesSort.name
            p[NUMBER_FAVORITES] = next.numberFavorites
            p[NUMBER_EACH_GROUP] = next.numberEachGroup
            p[RESUME_ON_PHONE] = next.resumeOnPhone
            p[CONFIRM_EXIT] = next.confirmExit
            p[GUIDE_BACK_TO_VIDEO] = next.guideBackToVideo
            p[UP_DOWN] = next.upDownMode.name
            p[LEFT_RIGHT_ZAP] = next.leftRightZap
            p[INVERT_CHANNEL_KEYS] = next.invertChannelKeys
            p[OK_OPENS_LIST] = next.okOpensChannelList
            p[OK_SHOWS_INFO] = next.okShowsInfo
            p[WRAP_LISTS] = next.wrapLists
            p[MEDIA_BUTTONS] = next.mediaButtons
            p[STATUS_BAR_UPRIGHT] = next.statusBarUpright
            p[SKIP_HIDDEN_GROUPS] = next.skipHiddenGroups
            p[ONE_NUMBER_REPEATS] = next.oneNumberForRepeats
            p[AUTO_NEXT_EPISODE] = next.autoNextEpisode
            p.setOrRemove(TMDB_KEY, next.tmdbKey)
            p.setOrRemove(OMDB_KEY, next.online.omdbKey)
            p.setOrRemove(MDBLIST_KEY, next.online.mdblistKey)
            p.setOrRemove(INFO_LANGUAGE, next.online.infoLanguage)
            p.setOrRemove(OPENSUBTITLES_KEY, next.openSubtitles.key)
            p.setOrRemove(OPENSUBTITLES_USER, next.openSubtitles.user)
            p.setOrRemove(OPENSUBTITLES_PASS, next.openSubtitles.pass)
            // Sign-ins left by versions that had Trakt.
            p.remove(TRAKT_CLIENT_ID)
            p.remove(TRAKT_ACCOUNT)
            p.setOrRemove(SIMKL_CLIENT_ID, next.watchSync.simklClientId)
            p.setOrRemove(SIMKL_ACCOUNT, next.watchSync.simklAccount)
            p.setOrRemove(PEXELS_KEY, next.pexelsKey)
            p.setOrRemove(PIXABAY_KEY, next.pixabayKey)
            p.setOrRemove(SCENERY_WORDS, next.sceneryKeywords?.joinToString("\n"))
            p[SCENERY_MEDIA] = next.sceneryMedia
            p[LEFT_TO_ARCHIVE] = next.leftToArchive
            p[GUIDE_SCREEN] = next.guideScreen
            p.setOrRemove(AUDIO_LANG, next.preferredAudioLanguage)
            p.setOrRemove(AUDIO_LANGS_MORE, next.audioLanguages.drop(1).joinToString(",").ifEmpty { null })
            p[SUBS_FOR_ALL] = next.subtitlesForAll
            p.setOrRemove(TEXT_LANG, next.preferredTextLanguage)
            p.setOrRemove(TEXT_LANGS_MORE, next.subtitleLanguages.drop(1).joinToString(",").ifEmpty { null })
            p[DISPLAY_MODE] = next.displayMode.name
            p[ZOOM] = next.zoomPercent
            p[AUTO_START] = next.autoStartOnBoot
            p[EPG_PAST_DAYS] = next.epgPastDays
            p[UPDATE_ON_START] = next.updateOnStart
            p[UPDATE_INTERVAL] = next.updateIntervalHours
            p[RECENT_COUNT] = next.recentCount
            p[RECENT_DELAY] = next.recentDelaySec
            p[LIST_SHOW_PROGRAMME] = next.listShowProgramme
            p[LIST_SHOW_DESCRIPTION] = next.listShowDescription
            p[PROGRAMMES_BESIDE_LIST] = next.programmesBesideList
            p[GUIDE_HIGHLIGHT] = next.guideHighlight.name
            p[PANEL_TIMEOUT] = next.panelTimeoutSec
            p[CHANNEL_DISPLAY] = next.channelDisplayModes.map { (k, v) -> "${v.name}=$k" }.toSet()
            p[CHANNEL_SUBTITLE_OFFSETS] = next.channelSubtitleOffsets.map { (k, v) -> "$v=$k" }.toSet()
            p[CHANNEL_SORT] = next.channelSort.name
            p[PLAYLIST_UPDATE] = next.playlistUpdate.name
            p[OPEN_ON] = next.openPlaylistOn.name
            p[GUIDE_OVERLAY] = next.guideOverlay
            p[GUIDE_SMALL_PREVIEW] = next.guideSmallPreview
            p[LIST_PREVIEW] = next.listPreview
            p[STAY_ON_LIST] = next.stayOnList
            p[AUTOPLAY] = next.autoplayDelaySec
            p[OPTION_CARDS] = next.optionCards.joinToString(",")
            p[HIDDEN_CARDS] = next.hiddenOptionCards
            p[SETTINGS_SECTION_ORDER] = next.settingsSectionOrder.joinToString(",")
            p[RAIL_ORDER] = next.railOrder.joinToString(",")
            p[PREFER_SURROUND] = next.preferSurround
            p[ENGLISH_SUBTITLES] = next.englishSubtitles
            p[CHECK_UPDATES] = next.checkUpdates
            p[TEST_BUILDS] = next.testBuilds
            p.setOrRemove(PIN_HASH, next.pinHash)
            p.setOrRemove(PIN_RECOVERY, next.pinRecoveryHash)
            p[LOCKED_CHANNELS] = next.lockedChannels
            p[LOCKED_GROUPS] = next.lockedGroups
            p[LOCKED_PROFILES] = next.lockedProfiles
            p[SERIES_RECORDINGS] = next.seriesRecordings
            p[RECORD_KEYWORDS] = next.recordKeywords
            p[CATCHUP_GUESS] = next.catchupGuess
            p[LOCK_SETTINGS] = next.lockSettings
            p[REMINDERS] = next.reminders
            p.setOrRemove(RECORDING_FOLDER, next.recordingFolder)
            p[NAS_ENABLED] = next.nas.nasEnabled
            p.setOrRemove(NAS_HOST, next.nas.nasHost)
            p.setOrRemove(NAS_SHARE, next.nas.nasShare)
            p.setOrRemove(NAS_FOLDER, next.nas.nasFolder)
            p.setOrRemove(NAS_USER, next.nas.nasUser)
            p.setOrRemove(NAS_PASS, next.nas.nasPass)
            p[LAST_UPDATE_CHECK] = next.update.lastCheck
            p[SYNC_MODE] = next.syncMode
            p[SYNC_AUTO] = next.syncAuto
            p.setOrRemove(SYNC_CLOUD_CODE, next.syncCloudCode)
            p.setOrRemove(SYNC_CLOUD_SERVER, next.syncCloudServer)
            p.setOrRemove(CLOUD_BACKUP_CODE, next.cloudBackupCode)
            p[CLOUD_BACKUP_UNTIL] = next.cloudBackupUntil
            p.setOrRemove(SYNC_WEBDAV_URL, next.syncWebdavUrl)
            p.setOrRemove(SYNC_WEBDAV_USER, next.syncWebdavUser)
            p.setOrRemove(SYNC_WEBDAV_PASS, next.syncWebdavPass)
            p.setOrRemove(SYNC_DRIVE_CLIENT_ID, next.syncDriveClientId)
            p.setOrRemove(SYNC_DRIVE_CLIENT_SECRET, next.syncDriveClientSecret)
            p.setOrRemove(SYNC_DRIVE_REFRESH, next.syncDriveRefresh)
            p.setOrRemove(SYNC_FOLDER, next.syncFolder)
            p.setOrRemove(SYNC_BASES, next.syncBases)
            p[SYNC_LAST_AT] = next.syncLastAt
            p.setOrRemove(SYNC_LAST_RESULT, next.syncLastResult)
            p.setOrRemove(SKIPPED_UPDATE, next.update.later)
            p[SKIPPED_UPDATE_AT] = next.update.laterAt
            p.setOrRemove(SEEN_VERSION, next.seenVersion)
            p[AUDIO_OFFSET] = next.audioOffsetMs
            p[SUBTITLE_OFFSET] = next.subtitleOffsetMs
            p[INTRO_DB] = next.playback.introDb
            p[PIP_ON_HOME] = next.pipOnHome
            p[BACKGROUND_PLAYBACK] = next.backgroundPlayback
            p[BUTTON_ACTIONS] = app.dayiplayer.ui.player.RemoteButtons.encode(next.buttonActions)
            p[BUTTON_DOUBLE_ACTIONS] = app.dayiplayer.ui.player.RemoteButtons.encode(next.buttonDoubleActions)
            p[BUTTON_LONG_ACTIONS] = app.dayiplayer.ui.player.RemoteButtons.encode(next.buttonLongActions)
            p[REMOTE_ADVANCED] = next.remoteAdvanced
            p[LOADING_SPINNER] = next.loadingSpinner
            p[RECORDING_ALLOWED] = next.recordingAllowed
            p[RECORD_EARLY] = next.recordEarlyMin
            p[RECORD_LATE] = next.recordLateMin
            p[FILM_SPEED] = next.filmSpeed
            p[MULTIVIEW_BIG] = next.multiView.big
            p[MULTIVIEW_TWO] = next.multiView.two
            p[MULTIVIEW_LAYOUT] = next.multiView.layout
            p[DOWNLOADS] = next.downloads
            p[LIVE_REWIND] = next.liveRewind
            p[LIVE_REWIND_MIN] = next.liveRewindMinutes
            p[PLAYER_ENGINE] = next.playerEngine.name
            p[DETAILS_BESIDE_LIST] = next.detailsBesideList
            p[CATCHUP_BADGE] = next.catchupBadge
            p[SUBTITLE_SIZE] = next.subtitleSize.name
            p[SUBTITLE_POSITION] = next.subtitlePosition.name
            p[SUBTITLE_BACKGROUND] = next.subtitleBackground.name
            p[HIDE_ADULT] = next.hideAdult
            p[ARCHIVE_SKIP] = next.archiveSkipSec
            p[AUTO_CRASH_REPORTS] = next.autoCrashReports
            p[DAILY_COUNT] = next.dailyCount
            p[SETUP_SKIPPED] = next.setupSkipped
            p[PROFILES] = next.profiles
            p.setOrRemove(ACTIVE_PROFILE, next.activeProfileId)
            p[REMINDER_LEAD] = next.reminderLeadMinutes
            p[REMINDER_AUTO_SWITCH] = next.reminderAutoSwitch
            p.setOrRemove(GUIDE_FONT_SIZE, next.guideFontSize?.name)
            p[PHONE_GUIDE_MINUTES] = next.phoneGuideMinutes
            p[SEARCH_FAVORITES_FIRST] = next.searchFavoritesFirst
            p[SEARCH_HISTORY_ON] = next.searchHistoryOn
            p[RECENT_SEARCHES] = next.recentSearches.joinToString("")
            p[PREFER_SOFTWARE_AUDIO] = next.preferSoftwareAudio
            p[GUIDE_DESCRIPTIONS] = next.guideDescriptions
            p[UPDATE_ON_SWITCH] = next.updateOnSwitch
            p[FAVORITES_ONLY] = next.favoritesOnly
            p[SEARCH_LIBRARY] = next.searchLibrary
            p[SEARCH_DETAILS] = next.searchDetails
            p[SERIES_RECENT_DAYS] = next.seriesRecentDays
            p[UNLOCK_MINUTES] = next.unlockMinutes
            p[PIN_LOCKOUT] = next.pin.lockout
            p[PIN_AGE_LIMIT] = next.pin.ageLimit
            p[LOCKED_PLAYLISTS] = next.pin.lockedPlaylists
            p.setOrRemove(UDP_PROXY, next.udpProxy)
            p[AUDIO_PASSTHROUGH] = next.audioPassthrough
            p[STEREO_UPMIX_MODE] = next.stereoUpmixMode.name
            p.remove(STEREO_UPMIX)
            p[REAR_SPEAKER_PERCENT] = next.rearSpeakerPercent.coerceIn(REAR_PERCENT_RANGE)
            p[GUIDE_LOGOS_FIRST] = next.guideLogosFirst
            p.setOrRemove(LOGO_FOLDER, next.logoFolder)
            p[PROGRAMME_HISTORY] = next.programmeHistory.joinToString("")
            p[PROGRAMME_HISTORY_ON] = next.programmeHistoryOn
            p[PLAY_IN_SETTINGS] = next.playInSettings
            p[BIG_LOGOS] = next.bigLogos
            p[PIN_TIMEOUT] = next.pinTimeoutSec
            p[ALWAYS_EXTERNAL] = next.alwaysExternalPlayer
            p[BLACK_ON_SWITCH] = next.blackOnSwitch
            p[TOUCH_SIDE_GESTURES] = next.touchSideGestures
            p[FOLLOW_TILT] = next.followTilt
            p[VIDEO_TEXTURE] = next.videoTextureView
            p[COMPAT_VIDEO] = next.compatVideo
            p[SYNC_DVB_SUBS] = next.playback.syncDvbSubtitles
            p[HLS_ALL_AUDIO] = next.playback.hlsAllAudio
            p[WHOLE_PICTURES] = next.playback.wholePictures
            p[VOLUME_BOOST] = next.playback.volumeBoostDb
            p[NIGHT_MODE] = next.playback.nightMode
            p[AI_SERVICE] = next.aiService.name
            p.setOrRemove(AI_KEY, next.aiKey)
            p.setOrRemove(AI_MODEL, next.aiModel)
            p.setOrRemove(AI_ADDRESS, next.aiAddress)
            p[AI_CHANGES] = next.aiChangesSettings
            p[AI_SUBTITLES] = next.aiSubtitles
            p.setOrRemove(AI_SUBTITLE_LANGUAGE, next.aiSubtitleLanguage)
            p[AI_SUBTITLES_BILINGUAL] = next.aiSubtitlesBilingual
            p[AI_LIVE_SUBTITLES] = next.aiLiveSubtitles
            p.setOrRemove(AI_SPEECH_MODEL, next.aiSpeechModel)
            p[REPEATS_AS_SOURCES] = next.repeatsAsSources
            p[MERGE_QUALITIES] = next.mergeQualities
            p[FAILOVER] = next.failoverToOtherPlaylists
            p[FAILOVER_SIBLINGS] = next.failoverWithinPlaylist
            p[SPORTS_SCORES] = next.sportsScores
            p[SHOW_SPORTS] = next.showSports
            p[SHOW_RADAR] = next.menu.radar
            p[SHOW_RADIO] = next.menu.radio
            p[SHOW_LIBRARY] = next.menu.library
            p[SHOW_RECORDINGS] = next.menu.recordings
            p[FILM_GENRES] = next.menu.filmGenres
            p[ASSISTANT_SHOWN] = next.menu.assistant
            p[WHATS_NEW] = next.menu.whatsNew
            p[LIST_BUTTONS] = next.menu.listButtons
            p[LIST_NAMES] = next.menu.listNames
            p[MENU_GUIDE] = next.menu.guide
            p.setOrRemove(PHONE_TOP, next.menu.phoneTop)
            p.setOrRemove(PHONE_TOP_SIDE, next.menu.phoneTopSide?.name)
            p.setOrRemove(TV_BOTTOM, next.menu.tvBottom)
            p.setOrRemove(TV_TOP_SIDE, next.menu.tvTopSide?.name)
            p[HEADER_ORDER] = next.menu.headerOrder.joinToString(",")
            p[DAY_BOTTOM] = next.menu.dayBottom
            p.setOrRemove(DAY_SIDE, next.menu.daySide?.name)
            p[FULLSCREEN_UPRIGHT] = next.menu.fullscreenUpright
            p.setOrRemove(FOLLOWED_SERIES, next.menu.followedSeries)
            p[LIVE_ALL] = next.menu.live.allPlaylists
            p[LIVE_LISTS] = next.menu.live.playlists
            p[LIVE_CLOSED] = next.menu.live.closed
            p.setOrRemove(WEATHER_PLACE, next.menu.weatherPlace)
            p.setOrRemove(HOME_ORDER, next.menu.home.order.joinToString(",").ifEmpty { null })
            p[HOME_OFF] = next.menu.home.off
            p[HOME_ON] = next.menu.home.on
            p.setOrRemove(HOME_LISTS, HomeSections.encodeLists(next.menu.home.lists))
            p[SHOW_HOME] = next.showHome
            p[LIBRARY_TOGETHER] = next.library.together
            p[LIBRARY_ALL] = next.library.allPlaylists
            p[LIBRARY_LISTS] = next.library.playlists
            p[LIBRARY_MERGE] = next.library.mergeCopies
            p[START_ON_HOME] = next.startOnHome
            p[STUCK_RESTART] = next.stuckRestartSec
            p[GROUP_COUNTS] = next.groupCounts
            p[PLAYLIST_SECTIONS] = next.playlistSections
            p.setOrRemove(SPORTS_LEAGUES, next.sportsLeagues)
            p[SPORTS_TEAMS] = next.sportsTeams
            p[SPORTS_BEST_QUALITY] = next.sportsBestQuality
            p[SPORTS_HIDE_SCORES] = next.sportsHideScores.name
            p[SPORTS_PREVIEW] = next.sports.preview
            p[SPORTS_WITH_CHANNEL_ONLY] = next.sports.sportsWithChannelOnly
            p[SPORTS_LEAGUE_ORDER] = next.sports.leagueOrder.joinToString(",")
            p[SPORTS_LIVE_ONLY] = next.sportsLiveOnly
            p[GOAL_ALERTS] = next.goalAlerts
            p[SPORTS_PICKS] = next.sports.picks
            p[SPORTS_COUNTRIES] = next.sports.countries
            p.setOrRemove(SPORTS_PLAYLIST, next.sports.playlistId)
            p[SPORTS_RECORD_TEAMS] = next.sports.recordTeams
            p[SPORTS_MODE] = next.sports.mode
            p[SPORTS_ALERTS_CLOSED] = next.sports.alertsClosed
            p[SPORTS_ALERT_STATE] = next.sports.alertState
            p[ACCENT] = next.accent.name
            p[THEME] = next.theme.name
            p[FONT_SIZE] = next.fontSize.name
            p[TRANSPARENCY] = next.panelTransparency
            p[BACKGROUND_KIND] = next.backgroundKind.name
            p[BACKGROUND_COLOUR] = next.backgroundColour
            p[BACKGROUND_STYLE] = next.backgroundStyle.name
            p[BACKGROUND_PHOTO] = next.backgroundPhoto
            p[BACKGROUND_PLACEMENT] = next.backgroundPlacement.name
            p[BACKGROUND_DARKNESS] = next.backgroundDarkness
            p[BACKGROUND_BLUR] = next.backgroundBlur
            p[CARD_TRANSPARENCY] = next.cardTransparency
            p[CLOCK_SIZE] = next.clockSize.name
            p[CLOCK_DATE] = next.clockShowDate
            p[CLOCK_ON_VOD] = next.clockOnVod
            p[CLOCK_TEXT_COLOR] = next.clockTextColor.name
            p[CLOCK_BG] = next.clockBackground.name
            p[STREAM_BADGES] = next.showStreamBadges
            p[SOLID_INFO_BAR] = next.solidInfoBar
            p[CLOCK_CORNER] = next.clockCorner.name
            p[LOGO_STYLE] = next.logoStyle.name
            p[TWO_LINE_NAMES] = next.twoLineNames
            p[TWO_LINE_GROUPS] = next.twoLineGroups
            p[TWO_LINE_TITLES] = next.twoLineTitles
            p[GENRE_COLOURS] = next.genreColours
            p[SHOW_PLAYLIST_GROUP] = next.infoBar.showSource
            p[INFO_BAR_LAYOUT] = next.infoBar.encodeLayout()
            p[VOD_BAR_LAYOUT] = next.infoBar.encodeVodLayout()
            p[SHOW_ALL] = next.showAllChannels
            p[ALL_PLAYLISTS_CHANNELS] = next.allPlaylistsChannels
            p[SHOW_FAVORITES] = next.showFavoritesGroup
            p[SHOW_RECENT] = next.showRecentGroup
            p[SHOW_CATCHUP] = next.showCatchupGroup
            p[PLAIN_NAMES] = next.plainChannelNames
            p[LOOSE_GUIDE] = next.looseGuideMatch
            p[GUIDE_ID_ONLY] = next.guideIdOnly
            p[HOME_WATCH_NEXT] = next.homeWatchNext
            p[GUIDE_OFFSETS] = next.guideOffsets
            p[ANIMATIONS] = next.animations
            p[radioVideoKey] = next.radioBackgroundVideo
            p[RADIO_COVERS] = next.radioCovers
            p.setOrRemove(LANGUAGE, next.language)
        }
    }

    private fun read(p: Preferences) = AppSettings(
        activePlaylistId = p[ACTIVE_PLAYLIST],
        bufferPreset = BufferPreset.fromStored(p[BUFFER]),
        preferSoftwareDecoder = p[SOFTWARE_DECODER] ?: false,
        tunneling = p[TUNNELING] ?: false,
        highestQuality = p[HIGHEST_QUALITY] ?: true,
        matchRefreshRate = p[MATCH_REFRESH] ?: false,
        defaultUserAgent = p[USER_AGENT],
        showChannelNumbers = p[SHOW_NUMBERS] ?: true,
        showClock = p[SHOW_CLOCK] ?: true,
        showPixelResolution = p[SHOW_PIXEL_RES] ?: false,
        showNetworkSpeed = p[SHOW_NET_SPEED] ?: true,
        bannerTimeoutMs = p[BANNER_TIMEOUT] ?: 4_000,
        lastChannelKey = p[LAST_CHANNEL],
        lastChannelPlaylistId = p[LAST_CHANNEL_PLAYLIST],
        lastGroup = p[LAST_GROUP],
        startFullscreen = p[START_FULLSCREEN] ?: false,
        favoritesSort = p[FAVORITES_SORT]?.let { s -> ChannelSort.entries.firstOrNull { it.name == s } } ?: ChannelSort.MANUAL,
        numberFavorites = p[NUMBER_FAVORITES] ?: false,
        numberEachGroup = p[NUMBER_EACH_GROUP] ?: false,
        resumeOnPhone = p[RESUME_ON_PHONE] ?: false,
        confirmExit = p[CONFIRM_EXIT] ?: true,
        guideBackToVideo = p[GUIDE_BACK_TO_VIDEO] ?: false,
        upDownMode = p[UP_DOWN]?.let { runCatching { UpDownMode.valueOf(it) }.getOrNull() } ?: UpDownMode.ZAP,
        leftRightZap = p[LEFT_RIGHT_ZAP] ?: false,
        invertChannelKeys = p[INVERT_CHANNEL_KEYS] ?: false,
        okOpensChannelList = p[OK_OPENS_LIST] ?: false,
        okShowsInfo = p[OK_SHOWS_INFO] ?: false,
        wrapLists = p[WRAP_LISTS] ?: true,
        mediaButtons = p[MEDIA_BUTTONS] ?: false,
        statusBarUpright = p[STATUS_BAR_UPRIGHT] ?: true,
        skipHiddenGroups = p[SKIP_HIDDEN_GROUPS] ?: false,
        oneNumberForRepeats = p[ONE_NUMBER_REPEATS] ?: false,
        autoNextEpisode = p[AUTO_NEXT_EPISODE] ?: true,
        tmdbKey = p[TMDB_KEY],
        online = OnlinePrefs(p[OMDB_KEY], p[MDBLIST_KEY], p[INFO_LANGUAGE]),
        openSubtitles = OpenSubtitlesPrefs(p[OPENSUBTITLES_KEY], p[OPENSUBTITLES_USER], p[OPENSUBTITLES_PASS]),
        pexelsKey = p[PEXELS_KEY],
        pixabayKey = p[PIXABAY_KEY],
        sceneryKeywords = p[SCENERY_WORDS]?.split('\n')?.filter { it.isNotBlank() },
        sceneryMedia = p[SCENERY_MEDIA]?.takeIf { it in listOf("both", "photos", "videos") } ?: "both",
        leftToArchive = p[LEFT_TO_ARCHIVE] ?: false,
        guideScreen = p[GUIDE_SCREEN] ?: true,
        audioLanguages = languageSlots(listOf(p[AUDIO_LANG].orEmpty()) + p[AUDIO_LANGS_MORE]?.split(",").orEmpty()),
        subtitlesForAll = p[SUBS_FOR_ALL] ?: false,
        subtitleLanguages = languageSlots(listOf(p[TEXT_LANG].orEmpty()) + p[TEXT_LANGS_MORE]?.split(",").orEmpty()),
        displayMode = p[DISPLAY_MODE]?.let { runCatching { DisplayMode.valueOf(it) }.getOrNull() } ?: DisplayMode.FIT,
        zoomPercent = p[ZOOM] ?: 100,
        autoStartOnBoot = p[AUTO_START] ?: false,
        epgPastDays = p[EPG_PAST_DAYS] ?: 1,
        updateOnStart = p[UPDATE_ON_START] ?: true,
        updateIntervalHours = p[UPDATE_INTERVAL] ?: 12,
        recentCount = p[RECENT_COUNT] ?: 50,
        recentDelaySec = p[RECENT_DELAY] ?: 5,
        listShowProgramme = p[LIST_SHOW_PROGRAMME] ?: true,
        listShowDescription = p[LIST_SHOW_DESCRIPTION] ?: true,
        programmesBesideList = p[PROGRAMMES_BESIDE_LIST] ?: true,
        guideHighlight = p[GUIDE_HIGHLIGHT]?.let { runCatching { GuideHighlight.valueOf(it) }.getOrNull() } ?: GuideHighlight.ON_AIR,
        panelTimeoutSec = p[PANEL_TIMEOUT] ?: 10,
        channelDisplayModes = p[CHANNEL_DISPLAY].orEmpty().mapNotNull { entry ->
            val mode = runCatching { DisplayMode.valueOf(entry.substringBefore('=')) }.getOrNull() ?: return@mapNotNull null
            entry.substringAfter('=') to mode
        }.toMap(),
        channelSort = enumOr(p[CHANNEL_SORT], ChannelSort.PLAYLIST),
        playlistUpdate = PlaylistUpdate.fromStored(p[PLAYLIST_UPDATE]),
        openPlaylistOn = enumOr(p[OPEN_ON], OpenOn.ALL),
        guideOverlay = p[GUIDE_OVERLAY] ?: false,
        guideSmallPreview = p[GUIDE_SMALL_PREVIEW] ?: false,
        listPreview = p[LIST_PREVIEW] ?: false,
        stayOnList = p[STAY_ON_LIST] ?: false,
        autoplayDelaySec = p[AUTOPLAY] ?: 0,
        optionCards = p[OPTION_CARDS]?.split(',')?.filter { it.isNotBlank() }?.let(::savedCardOrder) ?: DEFAULT_OPTION_CARDS,
        hiddenOptionCards = hiddenCards(p[HIDDEN_CARDS] ?: emptySet()),
        settingsSectionOrder = p[SETTINGS_SECTION_ORDER]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
        railOrder = p[RAIL_ORDER]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
        preferSurround = p[PREFER_SURROUND] ?: false,
        englishSubtitles = p[ENGLISH_SUBTITLES] ?: true,
        checkUpdates = p[CHECK_UPDATES] ?: true,
        testBuilds = p[TEST_BUILDS] ?: false,
        pinHash = p[PIN_HASH],
        pinRecoveryHash = p[PIN_RECOVERY],
        lockedChannels = p[LOCKED_CHANNELS] ?: emptySet(),
        lockedGroups = p[LOCKED_GROUPS] ?: emptySet(),
        lockedProfiles = p[LOCKED_PROFILES] ?: emptySet(),
        seriesRecordings = p[SERIES_RECORDINGS] ?: emptySet(),
        recordKeywords = p[RECORD_KEYWORDS] ?: emptySet(),
        catchupGuess = p[CATCHUP_GUESS] ?: false,
        lockSettings = p[LOCK_SETTINGS] ?: false,
        reminders = p[REMINDERS] ?: emptySet(),
        recordingFolder = p[RECORDING_FOLDER],
        nas = NasPrefs(
            nasEnabled = p[NAS_ENABLED] ?: false,
            nasHost = p[NAS_HOST],
            nasShare = p[NAS_SHARE],
            nasFolder = p[NAS_FOLDER],
            nasUser = p[NAS_USER],
            nasPass = p[NAS_PASS],
        ),
        update = UpdateState(p[LAST_UPDATE_CHECK] ?: 0L, p[SKIPPED_UPDATE], p[SKIPPED_UPDATE_AT] ?: 0L),
        syncMode = p[SYNC_MODE] ?: "off",
        syncAuto = p[SYNC_AUTO] ?: true,
        syncCloudCode = p[SYNC_CLOUD_CODE],
        syncCloudServer = p[SYNC_CLOUD_SERVER],
        cloudBackupCode = p[CLOUD_BACKUP_CODE],
        cloudBackupUntil = p[CLOUD_BACKUP_UNTIL] ?: 0L,
        syncWebdavUrl = p[SYNC_WEBDAV_URL],
        syncWebdavUser = p[SYNC_WEBDAV_USER],
        syncWebdavPass = p[SYNC_WEBDAV_PASS],
        syncDriveClientId = p[SYNC_DRIVE_CLIENT_ID],
        syncDriveClientSecret = p[SYNC_DRIVE_CLIENT_SECRET],
        syncDriveRefresh = p[SYNC_DRIVE_REFRESH],
        syncFolder = p[SYNC_FOLDER],
        syncBases = p[SYNC_BASES],
        syncLastAt = p[SYNC_LAST_AT] ?: 0L,
        syncLastResult = p[SYNC_LAST_RESULT],
        seenVersion = p[SEEN_VERSION],
        audioOffsetMs = p[AUDIO_OFFSET] ?: 0,
        pipOnHome = p[PIP_ON_HOME] ?: false,
        backgroundPlayback = p[BACKGROUND_PLAYBACK] ?: false,
        buttonActions = app.dayiplayer.ui.player.RemoteButtons.decode(p[BUTTON_ACTIONS].orEmpty()),
        buttonDoubleActions = app.dayiplayer.ui.player.RemoteButtons.decode(p[BUTTON_DOUBLE_ACTIONS].orEmpty()),
        buttonLongActions = app.dayiplayer.ui.player.RemoteButtons.decode(p[BUTTON_LONG_ACTIONS].orEmpty()),
        remoteAdvanced = p[REMOTE_ADVANCED] ?: false,
        loadingSpinner = p[LOADING_SPINNER] ?: true,
        recordingAllowed = p[RECORDING_ALLOWED] ?: true,
        recordEarlyMin = p[RECORD_EARLY] ?: 1,
        recordLateMin = p[RECORD_LATE] ?: 2,
        filmSpeed = p[FILM_SPEED] ?: true,
        multiView = MultiViewLook(p[MULTIVIEW_BIG] ?: false, p[MULTIVIEW_TWO] ?: false, p[MULTIVIEW_LAYOUT] ?: ""),
        downloads = p[DOWNLOADS] ?: true,
        liveRewind = p[LIVE_REWIND] ?: false,
        liveRewindMinutes = p[LIVE_REWIND_MIN] ?: 30,
        playerEngine = PlayerEngineChoice.fromStored(p[PLAYER_ENGINE]),
        detailsBesideList = p[DETAILS_BESIDE_LIST] ?: true,
        catchupBadge = p[CATCHUP_BADGE] ?: true,
        subtitleSize = p[SUBTITLE_SIZE]?.let { runCatching { SubtitleSize.valueOf(it) }.getOrNull() } ?: SubtitleSize.TV,
        subtitlePosition = p[SUBTITLE_POSITION]?.let { runCatching { SubtitlePosition.valueOf(it) }.getOrNull() } ?: SubtitlePosition.BOTTOM,
        subtitleBackground = p[SUBTITLE_BACKGROUND]?.let { runCatching { SubtitleBackground.valueOf(it) }.getOrNull() } ?: SubtitleBackground.TV,
        hideAdult = p[HIDE_ADULT] ?: false,
        archiveSkipSec = p[ARCHIVE_SKIP] ?: 10,
        autoCrashReports = p[AUTO_CRASH_REPORTS] ?: true,
        dailyCount = p[DAILY_COUNT] ?: true,
        setupSkipped = p[SETUP_SKIPPED] ?: false,
        profiles = p[PROFILES] ?: false,
        activeProfileId = p[ACTIVE_PROFILE],
        reminderLeadMinutes = p[REMINDER_LEAD] ?: 1,
        reminderAutoSwitch = p[REMINDER_AUTO_SWITCH] ?: false,
        guideFontSize = p[GUIDE_FONT_SIZE]?.let { n -> FontSize.entries.firstOrNull { it.name == n } },
        phoneGuideMinutes = p[PHONE_GUIDE_MINUTES] ?: 60,
        searchFavoritesFirst = p[SEARCH_FAVORITES_FIRST] ?: true,
        searchHistoryOn = p[SEARCH_HISTORY_ON] ?: true,
        recentSearches = p[RECENT_SEARCHES]?.split('')?.filter { it.isNotBlank() }.orEmpty(),
        preferSoftwareAudio = p[PREFER_SOFTWARE_AUDIO] ?: false,
        guideDescriptions = p[GUIDE_DESCRIPTIONS] ?: true,
        updateOnSwitch = p[UPDATE_ON_SWITCH] ?: false,
        favoritesOnly = p[FAVORITES_ONLY] ?: false,
        searchLibrary = p[SEARCH_LIBRARY] ?: true,
        searchDetails = p[SEARCH_DETAILS] ?: false,
        seriesRecentDays = p[SERIES_RECENT_DAYS] ?: 0,
        unlockMinutes = p[UNLOCK_MINUTES] ?: 0,
        pin = PinExtras(p[PIN_LOCKOUT] ?: true, p[PIN_AGE_LIMIT] ?: 0, p[LOCKED_PLAYLISTS] ?: emptySet()),
        udpProxy = p[UDP_PROXY],
        audioPassthrough = p[AUDIO_PASSTHROUGH] ?: true,
        // Older installations and backups only have the on/off switch.
        stereoUpmixMode = enumOr(p[STEREO_UPMIX_MODE], if (p[STEREO_UPMIX] == true) StereoUpmixMode.SURROUND else StereoUpmixMode.OFF),
        rearSpeakerPercent = (p[REAR_SPEAKER_PERCENT] ?: DEFAULT_REAR_PERCENT).coerceIn(REAR_PERCENT_RANGE),
        guideLogosFirst = p[GUIDE_LOGOS_FIRST] ?: false,
        logoFolder = p[LOGO_FOLDER],
        programmeHistory = p[PROGRAMME_HISTORY]?.split('')?.filter { it.isNotBlank() }.orEmpty(),
        programmeHistoryOn = p[PROGRAMME_HISTORY_ON] ?: true,
        playInSettings = p[PLAY_IN_SETTINGS] ?: false,
        bigLogos = p[BIG_LOGOS] ?: false,
        pinTimeoutSec = p[PIN_TIMEOUT]?.let { if (it in 1 until 30) 30 else it } ?: 0,
        alwaysExternalPlayer = p[ALWAYS_EXTERNAL] ?: false,
        blackOnSwitch = p[BLACK_ON_SWITCH] ?: false,
        touchSideGestures = p[TOUCH_SIDE_GESTURES] ?: true, // on by default since 0.8.5 (reports #137 #139 #143)
        followTilt = p[FOLLOW_TILT] ?: false,
        videoTextureView = p[VIDEO_TEXTURE] ?: false,
        compatVideo = p[COMPAT_VIDEO] ?: false,
        playback = PlaybackExtras(
            p[SYNC_DVB_SUBS] ?: false, p[HLS_ALL_AUDIO] ?: false,
            (p[VOLUME_BOOST] ?: 0).coerceIn(0, MAX_BOOST_DB), p[NIGHT_MODE] ?: false,
            introDb = p[INTRO_DB] ?: false,
            subtitleOffsetMs = p[SUBTITLE_OFFSET] ?: 0,
            channelSubtitleOffsets = p[CHANNEL_SUBTITLE_OFFSETS].orEmpty().mapNotNull { entry ->
                val ms = entry.substringBefore('=').toIntOrNull() ?: return@mapNotNull null
                val k = entry.substringAfter('=', "")
                if (k.isEmpty()) null else k to ms
            }.toMap(),
            wholePictures = p[WHOLE_PICTURES] ?: true,
        ),
        aiService = enumOr(p[AI_SERVICE], app.dayiplayer.data.ai.AiService.OFF),
        aiKey = p[AI_KEY],
        aiModel = p[AI_MODEL],
        aiAddress = p[AI_ADDRESS],
        aiChangesSettings = p[AI_CHANGES] ?: true,
        aiSubtitles = p[AI_SUBTITLES] ?: false,
        aiSubtitleLanguage = p[AI_SUBTITLE_LANGUAGE],
        aiSubtitlesBilingual = p[AI_SUBTITLES_BILINGUAL] ?: false,
        aiLiveSubtitles = p[AI_LIVE_SUBTITLES] ?: false,
        aiSpeechModel = p[AI_SPEECH_MODEL],
        failoverToOtherPlaylists = p[FAILOVER] ?: true,
        failoverWithinPlaylist = p[FAILOVER_SIBLINGS] ?: true,
        repeatsAsSources = p[REPEATS_AS_SOURCES] ?: false,
        mergeQualities = p[MERGE_QUALITIES] ?: false,
        sportsScores = p[SPORTS_SCORES] ?: false,
        showSports = p[SHOW_SPORTS] ?: true,
        watchSync = WatchSync(p[SIMKL_CLIENT_ID], p[SIMKL_ACCOUNT]),
        menu = MenuSections(p[SHOW_RADAR] ?: true, p[SHOW_RADIO] ?: true, p[SHOW_LIBRARY] ?: true, p[SHOW_RECORDINGS] ?: true, p[FILM_GENRES] ?: false, p[ASSISTANT_SHOWN] ?: true, p[WHATS_NEW] ?: true, p[FULLSCREEN_UPRIGHT] ?: false, p[LIST_BUTTONS] ?: true, p[FOLLOWED_SERIES], p[WEATHER_PLACE],
            LivePrefs(p[LIVE_ALL] ?: false, p[LIVE_LISTS] ?: emptySet(), p[LIVE_CLOSED] ?: emptySet()),
            listNames = p[LIST_NAMES] ?: true,
            guide = p[MENU_GUIDE] ?: true,
            phoneTop = p[PHONE_TOP],
            phoneTopSide = BarSide.entries.firstOrNull { it.name == p[PHONE_TOP_SIDE] },
            tvBottom = p[TV_BOTTOM],
            tvTopSide = BarSide.entries.firstOrNull { it.name == p[TV_TOP_SIDE] },
            headerOrder = p[HEADER_ORDER]?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
            dayBottom = p[DAY_BOTTOM] ?: false,
            daySide = BarSide.entries.firstOrNull { it.name == p[DAY_SIDE] },
            home = HomeSections(p[HOME_ORDER]?.split(',')?.filter { it.isNotEmpty() }.orEmpty(), p[HOME_OFF] ?: emptySet(), p[HOME_ON] ?: emptySet(), HomeSections.decodeLists(p[HOME_LISTS]))),
        showHome = p[SHOW_HOME] ?: true,
        library = LibraryPrefs(
            together = p[LIBRARY_TOGETHER] ?: false,
            allPlaylists = p[LIBRARY_ALL] ?: false,
            playlists = p[LIBRARY_LISTS].orEmpty(),
            mergeCopies = p[LIBRARY_MERGE] ?: false,
        ),
        startOnHome = p[START_ON_HOME] ?: false,
        stuckRestartSec = p[STUCK_RESTART] ?: 20,
        groupCounts = p[GROUP_COUNTS] ?: true,
        playlistSections = p[PLAYLIST_SECTIONS] ?: true,
        sportsLeagues = p[SPORTS_LEAGUES],
        sportsTeams = p[SPORTS_TEAMS] ?: emptySet(),
        sportsBestQuality = p[SPORTS_BEST_QUALITY] ?: true,
        sportsHideScores = enumOr(p[SPORTS_HIDE_SCORES], ScoreSpoilers.OFF),
        sports = SportsExtras(
            preview = p[SPORTS_PREVIEW] ?: false,
            sportsWithChannelOnly = p[SPORTS_WITH_CHANNEL_ONLY] ?: false,
            leagueOrder = p[SPORTS_LEAGUE_ORDER]?.split(',')?.filter { it.isNotBlank() } ?: emptyList(),
            picks = p[SPORTS_PICKS] ?: emptySet(),
            countries = p[SPORTS_COUNTRIES] ?: emptySet(),
            playlistId = p[SPORTS_PLAYLIST],
            recordTeams = p[SPORTS_RECORD_TEAMS] ?: false,
            mode = p[SPORTS_MODE] ?: false,
            alertsClosed = p[SPORTS_ALERTS_CLOSED] ?: false,
            alertState = p[SPORTS_ALERT_STATE] ?: "",
        ),
        sportsLiveOnly = p[SPORTS_LIVE_ONLY] ?: false,
        goalAlerts = p[GOAL_ALERTS] ?: true,
        accent = enumOr(p[ACCENT], AccentColor.THEME),
        theme = enumOr(p[THEME], AppTheme.LIQUID_GLASS),
        fontSize = enumOr(p[FONT_SIZE], FontSize.MEDIUM),
        panelTransparency = p[TRANSPARENCY] ?: 0,
        backgroundKind = enumOr(p[BACKGROUND_KIND], BackgroundKind.THEME),
        backgroundColour = p[BACKGROUND_COLOUR] ?: AppSettings().backgroundColour,
        backgroundStyle = enumOr(p[BACKGROUND_STYLE], BackgroundStyle.GRADIENT),
        backgroundPhoto = p[BACKGROUND_PHOTO] ?: 0L,
        backgroundPlacement = enumOr(p[BACKGROUND_PLACEMENT], BackgroundPlacement.CENTRE),
        backgroundDarkness = p[BACKGROUND_DARKNESS] ?: -1,
        backgroundBlur = p[BACKGROUND_BLUR] ?: 0,
        cardTransparency = p[CARD_TRANSPARENCY] ?: -1,
        clockSize = enumOr(p[CLOCK_SIZE], ClockSize.MEDIUM),
        clockShowDate = p[CLOCK_DATE] ?: false,
        clockOnVod = p[CLOCK_ON_VOD] ?: false,
        clockTextColor = enumOr(p[CLOCK_TEXT_COLOR], ClockTextColor.DEFAULT),
        clockBackground = enumOr(p[CLOCK_BG], ClockBackground.DEFAULT),
        showStreamBadges = p[STREAM_BADGES] ?: true,
        solidInfoBar = p[SOLID_INFO_BAR] ?: false,
        clockCorner = enumOr(p[CLOCK_CORNER], ClockCorner.OFF),
        logoStyle = enumOr(p[LOGO_STYLE], LogoStyle.ROUNDED),
        twoLineNames = p[TWO_LINE_NAMES] ?: false,
        twoLineGroups = p[TWO_LINE_GROUPS] ?: false,
        twoLineTitles = p[TWO_LINE_TITLES] ?: false,
        genreColours = p[GENRE_COLOURS] ?: false,
        infoBar = InfoBarPrefs.decode(p[INFO_BAR_LAYOUT], p[SHOW_PLAYLIST_GROUP] ?: false, p[VOD_BAR_LAYOUT]),
        showAllChannels = p[SHOW_ALL] ?: true,
        allPlaylistsChannels = p[ALL_PLAYLISTS_CHANNELS] ?: false,
        showFavoritesGroup = p[SHOW_FAVORITES] ?: true,
        showRecentGroup = p[SHOW_RECENT] ?: true,
        showCatchupGroup = p[SHOW_CATCHUP] ?: true,
        plainChannelNames = p[PLAIN_NAMES] ?: true,
        looseGuideMatch = p[LOOSE_GUIDE] ?: true,
        guideIdOnly = p[GUIDE_ID_ONLY] ?: false,
        homeWatchNext = p[HOME_WATCH_NEXT] ?: true,
        guideOffsets = p[GUIDE_OFFSETS] ?: emptySet(),
        animations = p[ANIMATIONS] ?: true,
        radioBackgroundVideo = p[radioVideoKey] ?: radioVideoDefault,
        radioCovers = p[RADIO_COVERS] ?: true,
        language = p[LANGUAGE],
    )

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default

    private fun <T> androidx.datastore.preferences.core.MutablePreferences.setOrRemove(key: Preferences.Key<T>, value: T?) {
        if (value == null) remove(key) else this[key] = value
    }

    companion object {
        private val ACTIVE_PLAYLIST = longPreferencesKey("active_playlist")
        private val BUFFER = stringPreferencesKey("buffer_preset")
        private val SOFTWARE_DECODER = booleanPreferencesKey("prefer_software_decoder")
        private val TUNNELING = booleanPreferencesKey("tunneling")
        private val HIGHEST_QUALITY = booleanPreferencesKey("highest_quality")
        private val MATCH_REFRESH = booleanPreferencesKey("match_refresh_rate")
        private val USER_AGENT = stringPreferencesKey("default_user_agent")
        private val SHOW_NUMBERS = booleanPreferencesKey("show_channel_numbers")
        private val SHOW_CLOCK = booleanPreferencesKey("show_clock")
        private val SHOW_PIXEL_RES = booleanPreferencesKey("show_pixel_resolution")
        private val SHOW_NET_SPEED = booleanPreferencesKey("show_network_speed")
        private val BANNER_TIMEOUT = intPreferencesKey("banner_timeout_ms")
        private val LAST_CHANNEL = stringPreferencesKey("last_channel_key")
        private val LAST_CHANNEL_PLAYLIST = longPreferencesKey("last_channel_playlist")
        private val LAST_GROUP = stringPreferencesKey("last_group")
        private val START_FULLSCREEN = booleanPreferencesKey("start_fullscreen")
        private val FAVORITES_SORT = stringPreferencesKey("favorites_sort")
        private val NUMBER_FAVORITES = booleanPreferencesKey("number_favorites")
        private val NUMBER_EACH_GROUP = booleanPreferencesKey("number_each_group")
        private val RESUME_ON_PHONE = booleanPreferencesKey("resume_on_phone")
        private val CONFIRM_EXIT = booleanPreferencesKey("confirm_exit")
        private val GUIDE_BACK_TO_VIDEO = booleanPreferencesKey("guide_back_to_video")
        private val UP_DOWN = stringPreferencesKey("up_down_mode")
        private val LEFT_RIGHT_ZAP = booleanPreferencesKey("left_right_zap")
        private val INVERT_CHANNEL_KEYS = booleanPreferencesKey("invert_channel_keys")
        private val OK_OPENS_LIST = booleanPreferencesKey("ok_opens_channel_list")
        private val OK_SHOWS_INFO = booleanPreferencesKey("ok_shows_info")
        private val WRAP_LISTS = booleanPreferencesKey("wrap_lists")
        private val MEDIA_BUTTONS = booleanPreferencesKey("media_buttons")
        private val STATUS_BAR_UPRIGHT = booleanPreferencesKey("status_bar_upright")
        private val SKIP_HIDDEN_GROUPS = booleanPreferencesKey("skip_hidden_groups")
        private val ONE_NUMBER_REPEATS = booleanPreferencesKey("one_number_for_repeats")
        private val AUTO_NEXT_EPISODE = booleanPreferencesKey("auto_next_episode")
        private val TMDB_KEY = stringPreferencesKey("tmdb_key")
        private val OMDB_KEY = stringPreferencesKey("omdb_key")
        private val MDBLIST_KEY = stringPreferencesKey("mdblist_key")
        private val INFO_LANGUAGE = stringPreferencesKey("info_language")
        private val OPENSUBTITLES_KEY = stringPreferencesKey("opensubtitles_key")
        private val OPENSUBTITLES_USER = stringPreferencesKey("opensubtitles_user")
        private val OPENSUBTITLES_PASS = stringPreferencesKey("opensubtitles_pass")
        private val PEXELS_KEY = stringPreferencesKey("pexels_key")
        private val PIXABAY_KEY = stringPreferencesKey("pixabay_key")
        private val SCENERY_WORDS = stringPreferencesKey("scenery_words")
        private val SCENERY_MEDIA = stringPreferencesKey("scenery_media")
        private val LEFT_TO_ARCHIVE = booleanPreferencesKey("left_to_archive")
        private val GUIDE_SCREEN = booleanPreferencesKey("guide_screen")
        private val AUDIO_LANG = stringPreferencesKey("preferred_audio_language")
        private val SUBS_FOR_ALL = booleanPreferencesKey("subtitles_for_all")
        private val AUDIO_LANGS_MORE = stringPreferencesKey("preferred_audio_languages_more")
        private val TEXT_LANG = stringPreferencesKey("preferred_text_language")
        private val TEXT_LANGS_MORE = stringPreferencesKey("preferred_text_languages_more")
        private val DISPLAY_MODE = stringPreferencesKey("display_mode")
        private val ZOOM = intPreferencesKey("zoom_percent")
        private val AUTO_START = booleanPreferencesKey("auto_start_on_boot")
        private val EPG_PAST_DAYS = intPreferencesKey("epg_past_days")
        private val UPDATE_ON_START = booleanPreferencesKey("update_on_start")
        private val UPDATE_INTERVAL = intPreferencesKey("update_interval_hours")
        private val RECENT_COUNT = intPreferencesKey("recent_count")
        private val RECENT_DELAY = intPreferencesKey("recent_delay_sec")
        private val LIST_SHOW_PROGRAMME = booleanPreferencesKey("list_show_programme")
        private val LIST_SHOW_DESCRIPTION = booleanPreferencesKey("list_show_description")
        private val PROGRAMMES_BESIDE_LIST = booleanPreferencesKey("programmes_beside_list")
        private val GUIDE_HIGHLIGHT = stringPreferencesKey("guide_highlight")
        private val PANEL_TIMEOUT = intPreferencesKey("panel_timeout_sec")
        private val CHANNEL_DISPLAY = stringSetPreferencesKey("channel_display_modes")
        private val CHANNEL_SUBTITLE_OFFSETS = stringSetPreferencesKey("channel_subtitle_offsets")
        private val CHANNEL_SORT = stringPreferencesKey("channel_sort")
        private val PLAYLIST_UPDATE = stringPreferencesKey("playlist_update")
        private val OPEN_ON = stringPreferencesKey("open_playlist_on")
        private val GUIDE_OVERLAY = booleanPreferencesKey("guide_overlay")
        private val GUIDE_SMALL_PREVIEW = booleanPreferencesKey("guide_small_preview")
        private val LIST_PREVIEW = booleanPreferencesKey("list_preview")
        private val STAY_ON_LIST = booleanPreferencesKey("stay_on_list")
        private val AUTOPLAY = intPreferencesKey("autoplay_delay_sec")
        private val OPTION_CARDS = stringPreferencesKey("option_cards")
        private val HIDDEN_CARDS = stringSetPreferencesKey("hidden_option_cards")
        private val SETTINGS_SECTION_ORDER = stringPreferencesKey("settings_section_order")
        private val RAIL_ORDER = stringPreferencesKey("rail_order")
        private val PREFER_SURROUND = booleanPreferencesKey("prefer_surround")
        private val ENGLISH_SUBTITLES = booleanPreferencesKey("english_subtitles")
        private val CHECK_UPDATES = booleanPreferencesKey("check_updates")
        private val TEST_BUILDS = booleanPreferencesKey("test_builds")
        private val PIN_HASH = stringPreferencesKey("parental_pin_hash")
        private val PIN_RECOVERY = stringPreferencesKey("parental_recovery_hash")
        private val LOCKED_CHANNELS = stringSetPreferencesKey("locked_channels")
        private val LOCKED_GROUPS = stringSetPreferencesKey("locked_groups")
        private val LOCKED_PLAYLISTS = stringSetPreferencesKey("locked_playlists")
        private val LOCKED_PROFILES = stringSetPreferencesKey("locked_profiles")
        private val SERIES_RECORDINGS = stringSetPreferencesKey("series_recordings")
        private val RECORD_KEYWORDS = stringSetPreferencesKey("record_keywords")
        private val CATCHUP_GUESS = booleanPreferencesKey("catchup_guess")
        private val LOCK_SETTINGS = booleanPreferencesKey("lock_settings")
        private val REMINDERS = stringSetPreferencesKey("reminders")
        private val RECORDING_FOLDER = stringPreferencesKey("recording_folder")
        private val NAS_ENABLED = booleanPreferencesKey("nas_enabled")
        private val NAS_HOST = stringPreferencesKey("nas_host")
        private val NAS_SHARE = stringPreferencesKey("nas_share")
        private val NAS_FOLDER = stringPreferencesKey("nas_folder")
        private val NAS_USER = stringPreferencesKey("nas_user")
        private val NAS_PASS = stringPreferencesKey("nas_pass")
        private val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        private val SYNC_MODE = stringPreferencesKey("sync_mode")
        private val SYNC_AUTO = booleanPreferencesKey("sync_auto")
        private val SYNC_CLOUD_CODE = stringPreferencesKey("sync_cloud_code")
        private val SYNC_CLOUD_SERVER = stringPreferencesKey("sync_cloud_server")
        // "sync_": kept on this device only, as the code opens a backup with every login.
        private val CLOUD_BACKUP_CODE = stringPreferencesKey("sync_backup_code")
        private val CLOUD_BACKUP_UNTIL = longPreferencesKey("sync_backup_until")
        private val SYNC_WEBDAV_URL = stringPreferencesKey("sync_webdav_url")
        private val SYNC_WEBDAV_USER = stringPreferencesKey("sync_webdav_user")
        private val SYNC_WEBDAV_PASS = stringPreferencesKey("sync_webdav_pass")
        private val SYNC_DRIVE_CLIENT_ID = stringPreferencesKey("sync_drive_client_id")
        private val SYNC_DRIVE_CLIENT_SECRET = stringPreferencesKey("sync_drive_client_secret")
        private val SYNC_DRIVE_REFRESH = stringPreferencesKey("sync_drive_refresh")
        private val SYNC_FOLDER = stringPreferencesKey("sync_folder")
        private val SYNC_BASES = stringPreferencesKey("sync_bases")
        private val SYNC_LAST_AT = longPreferencesKey("sync_last_at")
        private val SYNC_LAST_RESULT = stringPreferencesKey("sync_last_result")
        private val TRAKT_CLIENT_ID = stringPreferencesKey("trakt_client_id")
        private val TRAKT_ACCOUNT = stringPreferencesKey("trakt_account")
        private val SIMKL_CLIENT_ID = stringPreferencesKey("simkl_client_id")
        private val SIMKL_ACCOUNT = stringPreferencesKey("simkl_account")
        /** Settings this device keeps to itself: never in a backup or a synced setup. */
        fun deviceOnly(key: String) = key.startsWith("sync_") || key == "last_update_check" || key == "seen_version" ||
            key == "background_photo" || // names a file of this device
            key.startsWith("trakt_") || key.startsWith("simkl_") || // sign-ins of Simkl (and of Trakt, in older versions)
            key == "sports_alert_state" || // what this device's sports notifications already told
            key == "ai_key" || // the AI key costs money if it leaks
            key == "nas_pass" || // the login of the viewer's network folder
            key == "opensubtitles_user" || key == "opensubtitles_pass" // the viewer's OpenSubtitles sign-in
        /**
         * Also left out of a synced setup (a backup keeps them): where this device is, its profile and folders, its upgrade
         * step, and what suits its hardware and screen (a TV box's decoder is no use to a phone).
         */
        fun syncLocal(key: String) = deviceOnly(key) || key in SYNC_LOCAL
        private val SYNC_LOCAL = setOf(
            "last_channel_key", "last_channel_playlist", "last_group", "active_profile", "recording_folder", "logo_folder",
            "nas_enabled", "nas_host", "nas_share", "nas_folder", "nas_user",
            "defaults_version", "skipped_update", "skipped_update_at", "followed_series",
            "buffer_preset", "prefer_software_decoder", "prefer_software_audio", "player_engine", "tunneling", "match_refresh_rate",
            "video_texture_view", "compat_video", "audio_passthrough", "prefer_surround", "stereo_upmix", "stereo_upmix_mode",
            "rear_speaker_percent", "audio_offset_ms", "volume_boost_db", "night_mode", "font_size", "guide_font_size", "auto_start_on_boot",
            // Notifications while closed are each device's own choice (a phone wants them, the TV it syncs with may not).
            "sports_alerts_closed",
        )
        private val SKIPPED_UPDATE = stringPreferencesKey("skipped_update")
        private val SKIPPED_UPDATE_AT = longPreferencesKey("skipped_update_at")
        private val SEEN_VERSION = stringPreferencesKey("seen_version")
        private val AUDIO_OFFSET = intPreferencesKey("audio_offset_ms")
        private val SUBTITLE_OFFSET = intPreferencesKey("subtitle_offset_ms")
        private val INTRO_DB = booleanPreferencesKey("intro_db")
        private val PIP_ON_HOME = booleanPreferencesKey("pip_on_home")
        private val BACKGROUND_PLAYBACK = booleanPreferencesKey("background_playback")
        private val BUTTON_ACTIONS = stringSetPreferencesKey("button_actions")
        private val BUTTON_DOUBLE_ACTIONS = stringSetPreferencesKey("button_actions_double")
        private val BUTTON_LONG_ACTIONS = stringSetPreferencesKey("button_actions_long")
        private val REMOTE_ADVANCED = booleanPreferencesKey("remote_advanced")
        private val LOADING_SPINNER = booleanPreferencesKey("loading_spinner")
        private val RECORDING_ALLOWED = booleanPreferencesKey("recording_allowed")
        private val RECORD_EARLY = intPreferencesKey("record_early_min")
        private val RECORD_LATE = intPreferencesKey("record_late_min")
        private val FILM_SPEED = booleanPreferencesKey("film_speed")
        private val MULTIVIEW_BIG = booleanPreferencesKey("multiview_big")
        private val MULTIVIEW_TWO = booleanPreferencesKey("multiview_two")
        private val MULTIVIEW_LAYOUT = stringPreferencesKey("multiview_layout")
        private val DOWNLOADS = booleanPreferencesKey("downloads")
        private val DEFAULTS_VERSION = intPreferencesKey("defaults_version")
        private val LIVE_REWIND = booleanPreferencesKey("live_rewind")
        private val LIVE_REWIND_MIN = intPreferencesKey("live_rewind_minutes")
        private val PLAYER_ENGINE = stringPreferencesKey("player_engine")
        private val DETAILS_BESIDE_LIST = booleanPreferencesKey("details_beside_list")
        private val CATCHUP_BADGE = booleanPreferencesKey("catchup_badge")
        private val SUBTITLE_SIZE = stringPreferencesKey("subtitle_size")
        private val SUBTITLE_POSITION = stringPreferencesKey("subtitle_position")
        private val SUBTITLE_BACKGROUND = stringPreferencesKey("subtitle_background")
        private val HIDE_ADULT = booleanPreferencesKey("hide_adult")
        private val ARCHIVE_SKIP = intPreferencesKey("archive_skip_sec")
        private val AUTO_CRASH_REPORTS = booleanPreferencesKey("auto_crash_reports")
        private val DAILY_COUNT = booleanPreferencesKey("daily_count")
        private val SETUP_SKIPPED = booleanPreferencesKey("setup_skipped")
        private val PROFILES = booleanPreferencesKey("profiles")
        private val ACTIVE_PROFILE = longPreferencesKey("active_profile")
        private val REMINDER_LEAD = intPreferencesKey("reminder_lead_minutes")
        private val REMINDER_AUTO_SWITCH = booleanPreferencesKey("reminder_auto_switch")
        private val GUIDE_FONT_SIZE = stringPreferencesKey("guide_font_size")
        private val PHONE_GUIDE_MINUTES = intPreferencesKey("phone_guide_minutes")
        private val SEARCH_FAVORITES_FIRST = booleanPreferencesKey("search_favorites_first")
        private val SEARCH_HISTORY_ON = booleanPreferencesKey("search_history_on")
        private val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        private val SCENERY_URLS = stringPreferencesKey("scenery_urls")
        private val PREFER_SOFTWARE_AUDIO = booleanPreferencesKey("prefer_software_audio")
        private val GUIDE_DESCRIPTIONS = booleanPreferencesKey("guide_descriptions")
        private val UPDATE_ON_SWITCH = booleanPreferencesKey("update_on_switch")
        private val FAVORITES_ONLY = booleanPreferencesKey("favorites_only")
        private val SEARCH_LIBRARY = booleanPreferencesKey("search_library")
        private val SEARCH_DETAILS = booleanPreferencesKey("search_details")
        private val SERIES_RECENT_DAYS = intPreferencesKey("series_recent_days")
        private val UNLOCK_MINUTES = intPreferencesKey("unlock_minutes")
        private val PIN_LOCKOUT = booleanPreferencesKey("pin_lockout")
        private val PIN_AGE_LIMIT = intPreferencesKey("pin_age_limit")
        private val UDP_PROXY = stringPreferencesKey("udp_proxy")
        private val AUDIO_PASSTHROUGH = booleanPreferencesKey("audio_passthrough")
        private val STEREO_UPMIX = booleanPreferencesKey("stereo_upmix")
        private val STEREO_UPMIX_MODE = stringPreferencesKey("stereo_upmix_mode")
        private val REAR_SPEAKER_PERCENT = intPreferencesKey("rear_speaker_percent")
        private val GUIDE_LOGOS_FIRST = booleanPreferencesKey("guide_logos_first")
        private val LOGO_FOLDER = stringPreferencesKey("logo_folder")
        private val PROGRAMME_HISTORY = stringPreferencesKey("programme_history")
        private val PROGRAMME_HISTORY_ON = booleanPreferencesKey("programme_history_on")
        private val PLAY_IN_SETTINGS = booleanPreferencesKey("play_in_settings")
        private val BIG_LOGOS = booleanPreferencesKey("big_logos")
        private val PIN_TIMEOUT = intPreferencesKey("pin_timeout_sec")
        private val ALWAYS_EXTERNAL = booleanPreferencesKey("always_external_player")
        private val BLACK_ON_SWITCH = booleanPreferencesKey("black_on_switch")
        private val TOUCH_SIDE_GESTURES = booleanPreferencesKey("touch_side_gestures")
        private val FOLLOW_TILT = booleanPreferencesKey("follow_tilt")
        private val SHOW_SPORTS = booleanPreferencesKey("show_sports")
        private val SHOW_HOME = booleanPreferencesKey("show_home")
        private val LIBRARY_TOGETHER = booleanPreferencesKey("library_together")
        private val LIBRARY_ALL = booleanPreferencesKey("library_all_playlists")
        private val LIBRARY_LISTS = stringSetPreferencesKey("library_playlists")
        private val LIVE_ALL = booleanPreferencesKey("live_playlists_all")
        private val LIVE_LISTS = stringSetPreferencesKey("live_playlists")
        private val LIVE_CLOSED = stringSetPreferencesKey("live_closed")
        private val PHONE_TOP = stringSetPreferencesKey("phone_top_buttons")
        private val PHONE_TOP_SIDE = stringPreferencesKey("phone_top_side")
        private val TV_BOTTOM = stringSetPreferencesKey("tv_bottom_buttons")
        private val TV_TOP_SIDE = stringPreferencesKey("tv_top_side")
        private val HEADER_ORDER = stringPreferencesKey("header_order")
        private val DAY_BOTTOM = booleanPreferencesKey("day_bottom")
        private val DAY_SIDE = stringPreferencesKey("day_side")
        private val LIBRARY_MERGE = booleanPreferencesKey("library_merge_copies")
        private val FILM_GENRES = booleanPreferencesKey("film_genres")
        private val ASSISTANT_SHOWN = booleanPreferencesKey("assistant_shown")
        private val WHATS_NEW = booleanPreferencesKey("whats_new")
        private val LIST_BUTTONS = booleanPreferencesKey("list_buttons")
        private val LIST_NAMES = booleanPreferencesKey("list_names")
        private val FULLSCREEN_UPRIGHT = booleanPreferencesKey("fullscreen_upright")
        private val FOLLOWED_SERIES = stringPreferencesKey("followed_series")
        private val WEATHER_PLACE = stringPreferencesKey("weather_place")
        private val START_ON_HOME = booleanPreferencesKey("start_on_home")
        private val SHOW_RADAR = booleanPreferencesKey("show_radar")
        private val SHOW_RECORDINGS = booleanPreferencesKey("show_recordings")
        private val SHOW_RADIO = booleanPreferencesKey("show_radio")
        private val MENU_GUIDE = booleanPreferencesKey("menu_guide")
        private val HOME_ORDER = stringPreferencesKey("home_order")
        private val HOME_OFF = stringSetPreferencesKey("home_off")
        private val HOME_ON = stringSetPreferencesKey("home_on")
        private val HOME_LISTS = stringPreferencesKey("home_lists")
        private val SHOW_LIBRARY = booleanPreferencesKey("show_library")
        private val STUCK_RESTART = intPreferencesKey("stuck_restart_sec")
        private val GROUP_COUNTS = booleanPreferencesKey("group_counts")
        private val PLAYLIST_SECTIONS = booleanPreferencesKey("playlist_sections")
        private val VIDEO_TEXTURE = booleanPreferencesKey("video_texture_view")
        private val COMPAT_VIDEO = booleanPreferencesKey("compat_video")
        private val SYNC_DVB_SUBS = booleanPreferencesKey("sync_dvb_subtitles")
        private val WHOLE_PICTURES = booleanPreferencesKey("whole_pictures")
        private val HLS_ALL_AUDIO = booleanPreferencesKey("hls_all_audio")
        private val VOLUME_BOOST = intPreferencesKey("volume_boost_db")
        private val NIGHT_MODE = booleanPreferencesKey("night_mode")
        private val AI_SERVICE = stringPreferencesKey("ai_service")
        private val AI_KEY = stringPreferencesKey("ai_key")
        private val AI_MODEL = stringPreferencesKey("ai_model")
        private val AI_ADDRESS = stringPreferencesKey("ai_address")
        private val AI_CHANGES = booleanPreferencesKey("ai_changes_settings")
        private val AI_SUBTITLES = booleanPreferencesKey("ai_subtitles")
        private val AI_SUBTITLE_LANGUAGE = stringPreferencesKey("ai_subtitle_language")
        private val AI_SUBTITLES_BILINGUAL = booleanPreferencesKey("ai_subtitles_bilingual")
        private val AI_LIVE_SUBTITLES = booleanPreferencesKey("ai_live_subtitles")
        private val AI_SPEECH_MODEL = stringPreferencesKey("ai_speech_model")
        private val FAILOVER = booleanPreferencesKey("failover_to_other_playlists")
        private val FAILOVER_SIBLINGS = booleanPreferencesKey("failover_within_playlist")
        private val MERGE_QUALITIES = booleanPreferencesKey("merge_qualities")
        private val REPEATS_AS_SOURCES = booleanPreferencesKey("repeats_as_sources")
        private val SPORTS_SCORES = booleanPreferencesKey("sports_scores")
        private val SPORTS_LEAGUES = stringSetPreferencesKey("sports_leagues")
        private val SPORTS_TEAMS = stringSetPreferencesKey("sports_teams")
        private val SPORTS_BEST_QUALITY = booleanPreferencesKey("sports_best_quality")
        private val SPORTS_HIDE_SCORES = stringPreferencesKey("sports_hide_scores")
        private val SPORTS_PREVIEW = booleanPreferencesKey("sports_preview")
        private val SPORTS_LEAGUE_ORDER = stringPreferencesKey("sports_league_order")
        private val SPORTS_LIVE_ONLY = booleanPreferencesKey("sports_live_only")
        private val GOAL_ALERTS = booleanPreferencesKey("goal_alerts")
        private val SPORTS_PICKS = stringSetPreferencesKey("sports_picks")
        private val SPORTS_COUNTRIES = stringSetPreferencesKey("sports_countries")
        private val SPORTS_PLAYLIST = longPreferencesKey("sports_playlist")
        private val SPORTS_RECORD_TEAMS = booleanPreferencesKey("sports_record_teams")
        private val SPORTS_MODE = booleanPreferencesKey("sports_mode")
        private val SPORTS_WITH_CHANNEL_ONLY = booleanPreferencesKey("sports_with_channel_only")
        private val SPORTS_ALERTS_CLOSED = booleanPreferencesKey("sports_alerts_closed")
        private val SPORTS_ALERT_STATE = stringPreferencesKey("sports_alert_state")
        private val ACCENT = stringPreferencesKey("accent")
        private val BACKGROUND_KIND = stringPreferencesKey("background_kind")
        private val BACKGROUND_COLOUR = intPreferencesKey("background_colour")
        private val BACKGROUND_STYLE = stringPreferencesKey("background_style")
        private val BACKGROUND_PHOTO = longPreferencesKey("background_photo")
        private val BACKGROUND_PLACEMENT = stringPreferencesKey("background_placement")
        private val BACKGROUND_DARKNESS = intPreferencesKey("background_darkness")
        private val BACKGROUND_BLUR = intPreferencesKey("background_blur")
        private val CARD_TRANSPARENCY = intPreferencesKey("card_transparency")
        private val THEME = stringPreferencesKey("background_theme") // the key it had as "Background"
        private val FONT_SIZE = stringPreferencesKey("font_size")
        private val TRANSPARENCY = intPreferencesKey("panel_transparency")
        private val CLOCK_SIZE = stringPreferencesKey("clock_size")
        private val CLOCK_DATE = booleanPreferencesKey("clock_show_date")
        private val CLOCK_ON_VOD = booleanPreferencesKey("clock_on_vod")
        private val CLOCK_TEXT_COLOR = stringPreferencesKey("clock_text_color")
        private val CLOCK_BG = stringPreferencesKey("clock_background")
        private val STREAM_BADGES = booleanPreferencesKey("show_stream_badges")
        private val SOLID_INFO_BAR = booleanPreferencesKey("solid_info_bar")
        private val CLOCK_CORNER = stringPreferencesKey("clock_corner")
        private val LOGO_STYLE = stringPreferencesKey("logo_style")
        private val TWO_LINE_NAMES = booleanPreferencesKey("two_line_names")
        private val TWO_LINE_GROUPS = booleanPreferencesKey("two_line_groups")
        private val TWO_LINE_TITLES = booleanPreferencesKey("two_line_titles")
        private val GENRE_COLOURS = booleanPreferencesKey("genre_colours")
        private val SHOW_PLAYLIST_GROUP = booleanPreferencesKey("show_playlist_and_group")
        private val INFO_BAR_LAYOUT = stringPreferencesKey("info_bar_layout")
        private val VOD_BAR_LAYOUT = stringPreferencesKey("vod_bar_layout")
        private val SHOW_ALL = booleanPreferencesKey("show_all_channels")
        private val ALL_PLAYLISTS_CHANNELS = booleanPreferencesKey("all_playlists_channels")
        private val SHOW_FAVORITES = booleanPreferencesKey("show_favorites_group")
        private val SHOW_RECENT = booleanPreferencesKey("show_recent_group")
        private val SHOW_CATCHUP = booleanPreferencesKey("show_catchup_group")
        private val PLAIN_NAMES = booleanPreferencesKey("plain_channel_names")
        private val LOOSE_GUIDE = booleanPreferencesKey("loose_guide_match")
        private val GUIDE_ID_ONLY = booleanPreferencesKey("guide_id_only")
        private val HOME_WATCH_NEXT = booleanPreferencesKey("home_watch_next")
        private val GUIDE_OFFSETS = stringSetPreferencesKey("guide_channel_offsets")
        private val ANIMATIONS = booleanPreferencesKey("animations")
        private val RADIO_BG_VIDEO = booleanPreferencesKey("radio_background_video")
        private val RADIO_BG_VIDEO_PHONE = booleanPreferencesKey("radio_background_video_phone")
        private val RADIO_COVERS = booleanPreferencesKey("radio_covers")
        private val LANGUAGE = stringPreferencesKey("language")

        fun create(context: Context): SettingsStore = forFile(context.preferencesDataStoreFile("settings"), phone = !app.dayiplayer.ui.isTvDevice(context))

        fun forFile(file: File, phone: Boolean = false): SettingsStore = SettingsStore(PreferenceDataStoreFactory.create(produceFile = { file }), phone)
    }
}

/** The viewer's card order, with cards added in an update slotted in at their default position. */
fun mergeCardOrder(saved: List<String>, defaults: List<String>): List<String> {
    val out = saved.filter { it in defaults }.toMutableList()
    defaults.forEachIndexed { i, card -> if (card !in out) out.add(i.coerceAtMost(out.size), card) }
    return out
}

/** Sound track, subtitles and their sync were four cards before they became one panel. */
private val SOUND_CARDS = setOf("option_audio", "option_subtitles", "option_audio_sync", "option_subtitle_sync")

/**
 * The viewer's card order as saved. One from before the short bar keeps what the viewer had moved to the front (the default
 * order was saved with any other setting, so the rest of it says nothing), followed by the default order of today.
 */
internal fun savedCardOrder(saved: List<String>): List<String> {
    // Cards chosen for the bar (PlayerButtons.kt): cards added in an update go behind "More".
    if (MORE_MARK in saved) {
        val known = saved.distinct().filter { it == MORE_MARK || it in DEFAULT_OPTION_CARDS }
        return known + DEFAULT_OPTION_CARDS.filterNot { it in known }
    }
    if ("option_sound" in saved) return mergeCardOrder(saved, DEFAULT_OPTION_CARDS) // new cards appear where they sit by default
    val chosen = mergeCardOrder(saved, LONG_ROW_CARDS).take(7) - LONG_ROW_CARDS.take(7).toSet()
    return (chosen.map { if (it in SOUND_CARDS) "option_sound" else it } + DEFAULT_OPTION_CARDS).distinct()
}

/** The hidden cards as saved: the sound panel is hidden when both the sound track and the subtitles were. */
internal fun hiddenCards(saved: Set<String>): Set<String> =
    saved - SOUND_CARDS + (if ("option_audio" in saved && "option_subtitles" in saved) setOf("option_sound") else emptySet())
