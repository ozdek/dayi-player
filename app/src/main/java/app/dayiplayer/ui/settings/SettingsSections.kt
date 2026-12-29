package app.dayiplayer.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PhoneAndroid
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

/** Settings' categories: the columns of its first screen (owner, 23 Dec 2026: "too many settings to find one"). */
internal enum class Category(val english: String) {
    APPEARANCE("Appearance"),
    VIEWING("Viewing"),
    CONTENT("Content"),
    PERSONAL("Personal"),
    SYSTEM("System");

    val label: String get() = t(english)
}

/**
 * Settings' pages, each a card in its category. [hints]: what is on the page, in words Dayi Player already has in every
 * language; the card shows them under its name. A new setting goes on the page it is about; run
 * tools/ai/settings_catalogue.py after, so that the settings search and the assistant know it.
 */
internal enum class Section(val category: Category, val tag: String, val english: String, val icon: ImageVector, vararg val hints: String) {
    THEME(Category.APPEARANCE, "section_theme", "Theme and colours", Icons.Rounded.Palette, "Theme", "Accent colour", "Font size"),
    BACKGROUND(Category.APPEARANCE, "section_background", "Background and transparency", Icons.Rounded.Wallpaper, "Colour", "Photo", "Transparency"),
    CHANNEL_LIST(Category.APPEARANCE, "section_channel_list", "Channel list", Icons.AutoMirrored.Rounded.ViewList, "Programmes", "Programme descriptions"),
    LOGOS(Category.APPEARANCE, "section_logos", "Logos and names", Icons.Rounded.Image, "Logo style", "Show channel numbers"),
    INFO_BAR(Category.APPEARANCE, "section_info_bar", "Info bar and clock", Icons.Rounded.VideoLabel, "Quality", "Clock", "Show the date"),
    MENUS(Category.APPEARANCE, "section_menus", "Menus and groups", Icons.Rounded.GridView, "Groups", "Manage groups"),

    PLAYER(Category.VIEWING, "section_player", "Player", Icons.Rounded.PlayCircle, "Quality", "Buffer", "Display mode"),
    AUDIO(Category.VIEWING, "section_audio", "Audio", Icons.AutoMirrored.Rounded.VolumeUp, "Preferred audio 1", "Surround", "Audio sync"),
    SUBTITLES(Category.VIEWING, "section_subtitles", "Subtitles", Icons.Rounded.Subtitles, "Subtitle size", "Subtitle sync", "OpenSubtitles"),
    ARCHIVE(Category.VIEWING, "section_archive", "Rewind, films and series", Icons.Rounded.Replay, "Rewind live TV", "Catch-up", "Skip intro"),
    ADVANCED(Category.VIEWING, "section_advanced", "Advanced", Icons.Rounded.Memory, "Decoder", "Connection", "User-Agent"),

    PLAYLISTS(Category.CONTENT, "section_playlists", "Playlists", Icons.AutoMirrored.Rounded.PlaylistPlay, "Add playlist", "Edit", "Update now"),
    CHANNELS(Category.CONTENT, "section_channels", "Channels and favorites", Icons.Rounded.Star, "Sort channels", "Sort favorites"),
    GUIDE(Category.CONTENT, "section_guide", "TV guide", Icons.Rounded.CalendarMonth, "TV guide sources", "Reminders"),
    RECORDING(Category.CONTENT, "section_recording", "Recording and downloads", Icons.Rounded.FiberManualRecord, "Recordings", "Download"),
    SPORTS(Category.CONTENT, "section_sports", "Sports", Icons.Rounded.SportsSoccer, "Leagues", "My teams", "Hide scores"),
    RADIO(Category.CONTENT, "section_radio", "Radio", Icons.Rounded.Radio, "Radio scenery", "Background"),

    PROFILES(Category.PERSONAL, "section_profiles", "Profiles", Icons.Rounded.People, "Add profile", "Kids"),
    PARENTAL(Category.PERSONAL, "section_parental", "Parental control", Icons.Rounded.Lock, "PIN", "Lock Settings too"),
    SYNC(Category.PERSONAL, "section_sync", "Sync between devices", Icons.Rounded.Sync, "Way to sync", "Sync now"),
    AI(Category.PERSONAL, "section_ai", "AI assistant", Icons.Rounded.AutoAwesome, "AI service", "Model"),
    API_KEYS(Category.PERSONAL, "section_api_keys", "API keys", Icons.Rounded.Key, "TMDB", "OMDb", "OpenSubtitles", "Trakt", "Simkl"),

    GENERAL(Category.SYSTEM, "section_general", "Language and start-up", Icons.Rounded.Tune, "Language", "When Dayı Player starts"),
    REMOTE(Category.SYSTEM, "section_remote", "Remote control", Icons.Rounded.SettingsRemote, "Remote buttons", "Player buttons"),
    SEARCH(Category.SYSTEM, "section_search", "Search and history", Icons.Rounded.Search, "Recent searches", "Clear history"),
    BACKUP(Category.SYSTEM, "section_backup", "Backup", Icons.Rounded.Backup, "Back up now", "Cloud backup", "Restore a backup"),
    ABOUT(Category.SYSTEM, "section_about", "About and help", Icons.Rounded.Info, "Check for updates", "Send a report"),
    PHONE(Category.SYSTEM, "section_phone", "Phone", Icons.Rounded.PhoneAndroid, "Brightness and volume gestures");

    /** Looked up each time, so a language change shows at once. */
    val label: String get() = t(english)
    val hint: String get() = hints.filterNot { this == API_KEYS && it == "OpenSubtitles" && app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey.isNotEmpty() }
        .joinToString(" · ") { t(it) }

    companion object {
        /** The pages in the viewer's saved order (within their category); one added by a later version sits where it does by default. */
        fun ordered(saved: List<String>, tv: Boolean): List<Section> {
            val pages = entries.filter { it != PHONE || !tv }.associateBy { it.tag }
            return app.dayiplayer.data.mergeCardOrder(saved, pages.keys.toList()).mapNotNull { pages[it] }.sortedBy { it.category }
        }

        fun named(english: String): Section? = entries.firstOrNull { it.english == english }
    }
}

/** The category the page [english] is in, for "Settings › Viewing › Subtitles". */
internal fun settingsCategory(english: String): String? = Section.named(english)?.category?.english
