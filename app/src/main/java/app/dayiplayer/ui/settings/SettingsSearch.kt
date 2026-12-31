package app.dayiplayer.ui.settings

import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.SearchText
import app.dayiplayer.data.ai.CATALOGUE
import app.dayiplayer.data.ai.Change
import app.dayiplayer.data.ai.SettingInfo
import app.dayiplayer.ui.t

/** One thing the settings search finds: a row ([row] is its test tag) or, without one, a whole page. [half] is one of
 *  the two parts of a page, found by its own name and opened at its first row. */
internal data class SettingHit(val section: Section, val label: String, val row: String? = null, val info: SettingInfo? = null, val half: Boolean = false) {
    val key: String get() = row?.takeUnless { half } ?: "${section.tag}:$label"

    /** Its value now, for a row that has one the list can say in words (a bare number would lack its unit). */
    fun value(settings: AppSettings): String? = when (val change = info?.change) {
        is Change.Switch -> if (change.get(settings)) t("On") else t("Off")
        is Change.Choice -> change.get(settings).let { now -> change.choices.firstOrNull { it.first == now }?.second }?.takeIf { v -> v.any { it.isLetter() } && v.none { it.isDigit() } }?.let(::t)
        null -> null
    }
}

/** Rows the catalogue can't read, as their name changes with their state or they are a field: page, tag, English name. */
private val MORE_ROWS: List<Triple<Section, String?, String>> = listOf(
    Triple(Section.THEME, null, "App icon"),
    Triple(Section.CHANNELS, "setting_logo_folder", "Choose a logos folder"),
    Triple(Section.CHANNELS, "setting_clear_images", "Clear picture cache"),
    Triple(Section.ADVANCED, null, "Default User-Agent (optional)"),
    Triple(Section.ADVANCED, null, "UDP proxy (optional)"),
    Triple(Section.PLAYLISTS, "add_m3u", "Add another playlist"),
    Triple(Section.PLAYLISTS, "setting_organise_phone", "Organise from your phone"),
    Triple(Section.GUIDE, "setting_guide_sources", "Add a guide link"),
    Triple(Section.GUIDE, "setting_guide_sources", "Guide sources"),
    Triple(Section.GUIDE, "epg_refresh", "Update guide now"),
    Triple(Section.GUIDE, "epg_unguided", "Channels without a guide"),
    Triple(Section.SPORTS, "setting_sports_leagues", "Leagues"),
    Triple(Section.SPORTS, "setting_sports_leagues", "Order of the leagues"),
    Triple(Section.SPORTS, "setting_sports_teams", "Teams you follow"),
    Triple(Section.SPORTS, "setting_sports_teams", "Find a team"),
    Triple(Section.RADIO, "setting_radio_scenery", "Radio scenery"),
    Triple(Section.API_KEYS, "apikeys_guide", "How to get the keys"),
    Triple(Section.API_KEYS, null, "TMDB"),
    Triple(Section.API_KEYS, null, "OMDb"),
    Triple(Section.API_KEYS, null, "OpenSubtitles"),
    Triple(Section.SYNC, null, "Sync now"),
    Triple(Section.MENUS, "clear_history", "Clear history"),
    Triple(Section.ABOUT, "about_check_updates", "Check for updates"),
)

/** The pages that now share one with another, by their own names (MergedPage's headings): each finds its first row. */
private val HALVES: List<Triple<Section, String?, String>> = listOf(
    Triple(Section.GROUPS, "setting_show_all", "Groups"),
    Triple(Section.GROUPS, "setting_list_buttons", "Channel list"),
    Triple(Section.CHANNELS, "setting_channel_sort", "Channels and favorites"),
    Triple(Section.CHANNELS, "setting_plain_names", "Logos and names"),
    Triple(Section.AUDIO, "setting_audio_lang", "Audio"),
    Triple(Section.AUDIO, "setting_subs_all", "Subtitles"),
    Triple(Section.ARCHIVE, "setting_live_rewind", "Rewind and catch-up"),
    Triple(Section.ARCHIVE, "setting_recording_allowed", "Recording and downloads"),
    Triple(Section.THEME, "setting_theme", "Theme and colours"),
    Triple(Section.THEME, "setting_background", "Background and transparency"),
    Triple(Section.MENUS, "setting_show_home", "Menus"),
    Triple(Section.MENUS, "setting_search_favorites_first", "Search and history"),
    Triple(Section.API_KEYS, "apikeys_guide", "Connected services"),
    Triple(Section.API_KEYS, "setting_ai_service", "AI assistant"),
)

/** Rows that only phones and tablets have, and only TVs. */
private val TOUCH_ROWS = setOf(
    "setting_resume_phone", "setting_phone_guide_minutes", "setting_background_playback",
    "setting_touch_gestures", "setting_follow_tilt", "setting_fullscreen_upright", "setting_status_bar",
)
private val TV_ROWS = setOf("setting_programmes_beside_list", "setting_details_beside_list")

/**
 * The settings for [query], in the words the screen shows: those whose name has every word first (starting with them
 * before the rest), then those where the page, the heading or the help line has the missing ones. Turkish letters and
 * case don't matter (see [SearchText]).
 */
internal fun searchSettings(query: String, tv: Boolean): List<SettingHit> {
    val whole = SearchText.fold(query.trim())
    val words = whole.split(' ', '-', '/').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val pages = Section.entries
    val skip = (if (tv) TOUCH_ROWS else TV_ROWS) + listOfNotNull("setting_pip_home".takeIf { !app.dayiplayer.pipSupported })

    fun rank(name: String, around: String): Int? {
        val n = SearchText.fold(name)
        return when {
            n.startsWith(whole) -> 0
            words.all { w -> n.split(' ', '-', '/', '(', '"', '“').any { it.startsWith(w) } } -> 1
            words.all { it in n } -> 2
            SearchText.fold("$name $around").let { all -> words.all { it in all } } -> 3
            else -> null
        }
    }
    val hits = pages.map { it to SettingHit(it, it.label) }.mapNotNull { (s, hit) -> rank(hit.label, s.hint)?.let { it to hit } } +
        // Before the rows: these are names of places, as a page's is.
        HALVES.mapNotNull { (section, tag, english) -> rank(t(english), section.label)?.let { it to SettingHit(section, t(english), tag, half = true) } } +
        CATALOGUE.mapNotNull { info ->
            val section = Section.named(info.section)?.takeIf { it in pages && info.id !in skip } ?: return@mapNotNull null
            val around = listOfNotNull(section.label, info.heading?.let(::t), info.caption?.let(::t)).joinToString(" ")
            // Some names end with a value ("Move everything to %s").
            val label = t(info.label).replace("%s", "…")
            rank(label, around)?.let { it to SettingHit(section, label, info.id, info) }
        } +
        MORE_ROWS.mapNotNull { (section, tag, english) ->
            // With the app's own key, OpenSubtitles isn't on the API keys page.
            if (section == Section.API_KEYS && english == "OpenSubtitles" && app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey.isNotEmpty()) return@mapNotNull null
            rank(t(english), section.label)?.let { it to SettingHit(section, t(english), tag) }
        }
    return hits.sortedBy { it.first }.map { it.second }.distinctBy { it.key }
}
