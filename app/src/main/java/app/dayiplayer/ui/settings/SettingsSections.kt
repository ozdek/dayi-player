package app.dayiplayer.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLabel
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.ui.graphics.vector.ImageVector
import app.dayiplayer.ui.t

/** Settings' categories: the columns of its first screen, by what the settings are about (owner, 29 Dec 2026). */
internal enum class Category(val english: String) {
    LIVE("Channels and guide"),
    PLAYBACK("Player"),
    MEDIA("Films, sports and radio"),
    LOOK("Look and start-up"),
    PERSONAL("Personal and system");

    val label: String get() = t(english)
}

/**
 * Settings' pages, each a card in its category. [hints]: what is on the page, in words Dayi Player already has in every
 * language; the card shows them under its name. A new setting goes on the page it is about; run
 * tools/ai/settings_catalogue.py after, so that the settings search and the assistant know it.
 */
internal enum class Section(val category: Category, val tag: String, val english: String, val icon: ImageVector, vararg val hints: String) {
    PLAYLISTS(Category.LIVE, "section_playlists", "Playlists", Icons.AutoMirrored.Rounded.PlaylistPlay, "Add playlist", "Edit", "Update now"),
    GROUPS(Category.LIVE, "section_groups", "Groups", Icons.Rounded.Folder, "Groups list", "Manage groups"),
    CHANNEL_LIST(Category.LIVE, "section_channel_list", "Channel list", Icons.AutoMirrored.Rounded.ViewList, "Programmes", "Programme descriptions"),
    CHANNELS(Category.LIVE, "section_channels", "Channels and favorites", Icons.Rounded.Star, "Sort channels", "Show channel numbers"),
    LOGOS(Category.LIVE, "section_logos", "Logos and names", Icons.Rounded.Image, "Logo style", "Plain channel names"),
    GUIDE(Category.LIVE, "section_guide", "TV guide", Icons.Rounded.CalendarMonth, "TV guide sources", "Reminders"),

    PLAYER(Category.PLAYBACK, "section_player", "Picture", Icons.Rounded.PlayCircle, "Quality", "Display mode", "Multi-view"),
    AUDIO(Category.PLAYBACK, "section_audio", "Audio", Icons.AutoMirrored.Rounded.VolumeUp, "Preferred audio 1", "Surround", "Audio sync"),
    SUBTITLES(Category.PLAYBACK, "section_subtitles", "Subtitles", Icons.Rounded.Subtitles, "Subtitle size", "Subtitle sync", "OpenSubtitles"),
    INFO_BAR(Category.PLAYBACK, "section_info_bar", "On-screen info", Icons.Rounded.VideoLabel, "Player layout", "Clock"),
    REMOTE(Category.PLAYBACK, "section_remote", "Remote and touch", Icons.Rounded.SettingsRemote, "Remote buttons", "Player buttons"),
    ADVANCED(Category.PLAYBACK, "section_advanced", "Troubleshooting and connection", Icons.Rounded.Build, "Buffer", "Decoder", "User-Agent"),

    ARCHIVE(Category.MEDIA, "section_archive", "Rewind and catch-up", Icons.Rounded.Replay, "Rewind live TV", "Catch-up"),
    FILMS(Category.MEDIA, "section_films", "Films and series", Icons.Rounded.Movie, "Skip intro", "Sources"),
    SPORTS(Category.MEDIA, "section_sports", "Sports", Icons.Rounded.SportsSoccer, "Leagues", "My teams", "Hide scores"),
    RADIO(Category.MEDIA, "section_radio", "Radio", Icons.Rounded.Radio, "Radio scenery", "Background"),
    RECORDING(Category.MEDIA, "section_recording", "Recording and downloads", Icons.Rounded.FiberManualRecord, "Recordings", "Download"),

    THEME(Category.LOOK, "section_theme", "Theme and colours", Icons.Rounded.Palette, "Theme", "Accent colour", "Font size"),
    BACKGROUND(Category.LOOK, "section_background", "Background and transparency", Icons.Rounded.Wallpaper, "Colour", "Photo", "Transparency"),
    MENUS(Category.LOOK, "section_menus", "Menus", Icons.Rounded.GridView, "Sections in the menu", "Home page sections", "Weather"),
    GENERAL(Category.LOOK, "section_general", "Language and start-up", Icons.Rounded.Tune, "Language", "When Dayı Player starts"),
    SEARCH(Category.LOOK, "section_search", "Search and history", Icons.Rounded.Search, "Recent searches", "Clear history"),

    PROFILES(Category.PERSONAL, "section_profiles", "Profiles", Icons.Rounded.People, "Add profile", "Kids"),
    PARENTAL(Category.PERSONAL, "section_parental", "Parental control", Icons.Rounded.Lock, "PIN", "Lock Settings too"),
    SYNC(Category.PERSONAL, "section_sync", "Sync and backup", Icons.Rounded.Sync, "Sync now", "Back up now", "Restore a backup"),
    API_KEYS(Category.PERSONAL, "section_api_keys", "Connected services", Icons.Rounded.Key, "TMDB", "OMDb", "OpenSubtitles", "Simkl"),
    AI(Category.PERSONAL, "section_ai", "AI assistant", Icons.Rounded.AutoAwesome, "AI service", "Model"),
    ABOUT(Category.PERSONAL, "section_about", "About and help", Icons.Rounded.Info, "Check for updates", "Send a report");

    /** Looked up each time, so a language change shows at once. */
    val label: String get() = t(english)
    val hint: String get() = hints.filterNot { this == API_KEYS && it == "OpenSubtitles" && app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey.isNotEmpty() }
        .joinToString(" · ") { t(it) }

    companion object {
        /** The pages in the viewer's saved order (within their category); one added by a later version sits where it does by default. */
        fun ordered(saved: List<String>): List<Section> {
            val pages = entries.associateBy { it.tag }
            return app.dayiplayer.data.mergeCardOrder(saved, pages.keys.toList()).mapNotNull { pages[it] }.sortedBy { it.category }
        }

        fun named(english: String): Section? = entries.firstOrNull { it.english == english }
    }
}

/** The category the page [english] is in, for "Settings › Viewing › Subtitles". */
internal fun settingsCategory(english: String): String? = Section.named(english)?.category?.english
