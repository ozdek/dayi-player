package app.dayiplayer.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLabel
import androidx.compose.ui.graphics.vector.ImageVector
import app.dayiplayer.ui.t

/** Settings' categories: the columns of its first screen, by what the settings are about (owner, 29 Dec 2026). */
internal enum class Category(val english: String, val icon: ImageVector) {
    LIVE("Channels and guide", Icons.Rounded.LiveTv),
    PLAYBACK("Player", Icons.Rounded.PlayCircle),
    MEDIA("Films, sports and radio", Icons.Rounded.Movie),
    LOOK("Look and start-up", Icons.Rounded.Palette),
    PERSONAL("Personal and system", Icons.Rounded.Person);

    val label: String get() = t(english)
}

/**
 * Settings' pages, each in its category. [hints]: what is on the page, in words Dayi Player already has in every
 * language; shown under its name. [primary]: an everyday page, shown large on the first screen; the others are one
 * line each under it. A new setting goes on the page it is about; run tools/ai/settings_catalogue.py after, so that
 * the settings search and the assistant know it.
 */
internal enum class Section(val category: Category, val tag: String, val english: String, val icon: ImageVector, vararg val hints: String, val primary: Boolean = true) {
    PLAYLISTS(Category.LIVE, "section_playlists", "Playlists", Icons.AutoMirrored.Rounded.PlaylistPlay, "Add playlist", "Edit", "Update now"),
    GROUPS(Category.LIVE, "section_groups", "Groups and channel list", Icons.Rounded.Folder, "Groups list", "Manage groups", "Programme descriptions", primary = false),
    CHANNELS(Category.LIVE, "section_channels", "Channels, logos and numbers", Icons.Rounded.Star, "Sort channels", "Show channel numbers", "Logo style", primary = false),
    GUIDE(Category.LIVE, "section_guide", "TV guide", Icons.Rounded.CalendarMonth, "TV guide sources", "Reminders"),

    PLAYER(Category.PLAYBACK, "section_player", "Picture", Icons.Rounded.PlayCircle, "Quality", "Display mode", "Multi-view"),
    AUDIO(Category.PLAYBACK, "section_audio", "Audio and subtitles", Icons.AutoMirrored.Rounded.VolumeUp, "Preferred audio 1", "Subtitle size", "OpenSubtitles"),
    INFO_BAR(Category.PLAYBACK, "section_info_bar", "On-screen info", Icons.Rounded.VideoLabel, "Player layout", "Clock", primary = false),
    REMOTE(Category.PLAYBACK, "section_remote", "Remote and touch", Icons.Rounded.SettingsRemote, "Remote buttons", "Player buttons", primary = false),
    ADVANCED(Category.PLAYBACK, "section_advanced", "Troubleshooting and connection", Icons.Rounded.Build, "Buffer", "Decoder", "User-Agent", primary = false),

    ARCHIVE(Category.MEDIA, "section_archive", "Catch-up and recordings", Icons.Rounded.Replay, "Rewind live TV", "Recordings", "Download", primary = false),
    FILMS(Category.MEDIA, "section_films", "Films and series", Icons.Rounded.Movie, "Skip intro", "Sources"),
    SPORTS(Category.MEDIA, "section_sports", "Sports", Icons.Rounded.SportsSoccer, "Leagues", "My teams", "Hide scores"),
    RADIO(Category.MEDIA, "section_radio", "Radio", Icons.Rounded.Radio, "Radio scenery", "Background"),

    THEME(Category.LOOK, "section_theme", "Theme and background", Icons.Rounded.Palette, "Theme", "Accent colour", "Photo"),
    MENUS(Category.LOOK, "section_menus", "Menus and search", Icons.Rounded.GridView, "Sections in the menu", "Home page sections", "Recent searches", primary = false),
    GENERAL(Category.LOOK, "section_general", "Language and start-up", Icons.Rounded.Tune, "Language", "When Dayı Player starts"),

    PROFILES(Category.PERSONAL, "section_profiles", "Profiles", Icons.Rounded.People, "Add profile", "Kids"),
    PARENTAL(Category.PERSONAL, "section_parental", "Parental control", Icons.Rounded.Lock, "PIN", "Lock Settings too"),
    SYNC(Category.PERSONAL, "section_sync", "Sync and backup", Icons.Rounded.Sync, "Sync now", "Back up now", "Restore a backup", primary = false),
    API_KEYS(Category.PERSONAL, "section_api_keys", "Connected services and AI", Icons.Rounded.Key, "TMDB", "OpenSubtitles", "Simkl", "AI service", primary = false),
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
