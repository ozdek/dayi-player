package app.dayiplayer.ui.settings

// The long lists of the settings pages, each a screen of its own behind one row.

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.core.xtream.XtreamUrls
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.GuideHighlight
import app.dayiplayer.data.NasPrefs
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.record.NasConfig
import app.dayiplayer.data.record.NetworkFolder
import app.dayiplayer.data.sync.SyncScheduler
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.organise.ManagerFrame
import app.dayiplayer.ui.organise.TextInputDialog
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
private fun SubPage(title: String, hint: String, tag: String, content: @Composable () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    ManagerFrame(title, hint, tag) {
        Box(Modifier.fillMaxSize().focusRequester(first).focusGroup()) { SectionColumn(content) }
    }
}

/** Settings → TV guide → Guide sources: every guide with its switch, offset, name and order, and a new link. */
@Composable
internal fun GuideSourcesPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val sources by graph.playlists.epgSources.collectAsStateWithLifecycle(emptyList())
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    var url by remember { mutableStateOf("") }
    val manualSources = sources.count { it.origin == EpgOrigin.MANUAL }
    SubPage(t("TV guide sources"), t("The guide from your playlist is added automatically. Add more XMLTV links (plain, .gz or .xz) to fill gaps."), "guide_sources") {
        // Design A: one panel per guide. Its switch turns it on or off (GitHub #54: the playlist's own guide can step
        // aside for one the viewer added); the rows under it adjust, rename, remove and order it.
        sources.forEach { s ->
            val updated = s.lastSyncAt?.let { tf("Updated %s", DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, app.dayiplayer.ui.I18n.locale).format(Date(it))) } ?: t("Not updated yet")
            ToggleRow(
                s.name + if (s.origin == EpgOrigin.AUTO) "  (from playlist)" else "",
                s.enabled,
                { scope.launch { graph.playlists.setEpgSourceEnabled(s.id, !s.enabled, settings.looseGuideMatch, settings.guideIdOnly) } },
                tag = "epg_enabled_${s.id}",
                // A playlist's guide can be a list of many links: the first, and how many more (all of them filled a phone's screen).
                caption = if (s.url.startsWith(app.dayiplayer.data.sync.EpgSyncer.PORTAL_GUIDE)) t("Stalker portal") + "\n" + updated
                else s.url.split(',').map { it.trim() }.filter { it.isNotEmpty() }.let { links ->
                    XtreamUrls.redact(links.firstOrNull() ?: s.url) + if (links.size > 1) "  +${links.size - 1}" else ""
                } + "\n" + updated,
                captionInRow = true,
            )
            s.lastError?.let { InfoRow(t(it), color = Tokens.Danger) } // known errors are translated
            // A guide in the wrong time zone: move all its programmes by an hour at a time.
            StepperRow(
                tf("Time offset: %s", offsetLabel(s.timeOffsetMin)), "epg_offset_${s.id}",
                "−1 h", "epg_offset_minus_${s.id}", { scope.launch { graph.channels.setEpgOffset(s.id, s.timeOffsetMin - 60) } },
                "+1 h", "epg_offset_plus_${s.id}", { scope.launch { graph.channels.setEpgOffset(s.id, s.timeOffsetMin + 60) } },
            )
            var renaming by remember(s.id) { mutableStateOf(false) }
            var newName by remember(s.id, s.name) { mutableStateOf(s.name) }
            if (renaming) {
                TvTextField(t("Source name"), newName, { newName = it }, tag = "epg_name_${s.id}")
                ActionButton(t("Save name"), { renaming = false; scope.launch { graph.playlists.renameEpgSource(s.id, newName) } }, tag = "epg_name_save_${s.id}")
            } else {
                NavRow(t("Rename"), { renaming = true }, tag = "epg_rename_${s.id}")
            }
            if (s.origin == EpgOrigin.MANUAL) NavRow(t("Remove"), { scope.launch { graph.playlists.deleteEpgSource(s.id) } }, tag = "epg_remove_${s.id}", danger = true)
            if (s.origin == EpgOrigin.MANUAL && manualSources > 1) {
                NavRow(t("Move up"), { scope.launch { graph.playlists.moveEpgSource(s.id, up = true) } }, tag = "epg_up_${s.id}")
                NavRow(t("Move down"), { scope.launch { graph.playlists.moveEpgSource(s.id, up = false) } }, tag = "epg_down_${s.id}")
            }
            Box(Modifier) // ends this guide's panel: the next guide gets its own
        }
        if (manualSources > 1) Caption(t("When two guide links have the same channel, the higher one wins (from the next guide update)."))
        app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.GUIDE_LINK) { f -> f["value"]?.let { url = it } }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvTextField(t("Add a guide link"), url, { url = it }, Modifier.weight(1f), tag = "epg_url", hint = "http://…/guide.xml.gz")
            ActionButton(t("Add"), {
                val link = url.trim()
                if (link.startsWith("http", ignoreCase = true)) scope.launch { graph.playlists.addEpgSource(link); url = "" }
            }, Modifier.padding(bottom = 4.dp), tag = "epg_add")
        }
        GuideRefreshRow(settings, url) { url = "" }
    }
}

/** "Update the guide now", on the guide's page and its sources screen. [typed]: a link typed there and not yet added. */
@Composable
internal fun GuideRefreshRow(settings: AppSettings, typed: String = "", added: () -> Unit = {}) {
    val graph = LocalGraph.current
    // The update runs app-wide: coming back shows it going on instead of offering another (GitHub #44).
    val guide by graph.playlists.guideProgress.collectAsStateWithLifecycle()
    val updating = guide != null
    NavRow(guide?.let { g -> g.percent?.let { tf("Updating guide… %d%%", it) } ?: tf("Updating guide… %d programmes", g.programmes) } ?: t("Update guide now"), {
        val pid = settings.activePlaylistId ?: return@NavRow
        // GitHub #106: a link typed but not added was left out of the update, and nowhere in the list.
        val link = typed.trim().takeIf { it.startsWith("http", ignoreCase = true) }
        if (link != null) added()
        if (!updating) graph.appScope.launch {
            link?.let { graph.playlists.addEpgSource(it) }
            runCatching { graph.playlists.refreshGuide(pid) }
        }
    }, tag = "epg_refresh")
}

/** Settings → Sports → Leagues. The first change keeps the country's leagues as the viewer's own list, with that one changed. */
@Composable
internal fun SportsLeaguesPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    val country = remember { java.util.Locale.getDefault().country }
    SubPage(t("Leagues"), t("Which leagues show, and in what order."), "sports_leagues") {
        val nav = LocalNavigator.current
        NavRow(t("Order of the leagues"), { nav.push(Screen.LeagueOrder) }, tag = "setting_league_order", caption = t("Leagues with a game on now still come first."))
        val picked = app.dayiplayer.data.SportsScores.leagues(settings, country)
        app.dayiplayer.core.sports.Leagues.ALL.groupBy { it.group }.forEach { (group, leagues) ->
            Caption(t(group))
            leagues.forEach { l ->
                ToggleRow(t(l.name), l.id in picked, {
                    update { s -> app.dayiplayer.data.SportsScores.leagues(s, country).let { now -> s.copy(sportsLeagues = if (l.id in now) now - l.id else now + l.id) } }
                }, tag = "setting_league_${l.id}")
            }
        }
    }
}

/** Settings → Sports → Teams you follow. */
@Composable
internal fun SportsTeamsPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    val follows = app.dayiplayer.data.SportsScores.followed(settings)
    // A team stays listed (shown off) until the screen closes: OK on it doesn't take the focus away with the row.
    var shownTeams by remember { mutableStateOf(emptyList<app.dayiplayer.data.FollowedTeam>()) }
    LaunchedEffect(follows) { shownTeams = (shownTeams + follows).distinct() }
    SubPage(t("Teams you follow"), t("Their games show first, and alerts are for them."), "sports_teams") {
        val nav = LocalNavigator.current
        NavRow(t("Find a team"), { nav.push(Screen.TeamSearch) }, tag = "setting_find_team", caption = t("Search by name or browse a league, to follow a team or stop."))
        if (shownTeams.isEmpty()) Caption(t("None yet: find a team above, or hold OK on a game in Sports."))
        shownTeams.forEach { team ->
            val league = app.dayiplayer.core.sports.Leagues.byId(team.league)?.name?.let(::t) ?: team.league
            ToggleRow("${team.name} · $league", team in follows, {
                update { s -> s.copy(sportsTeams = if (team.stored in s.sportsTeams) s.sportsTeams - team.stored else s.sportsTeams + team.stored) }
            }, tag = "setting_team_${team.league}:${team.teamId}")
        }
    }
}

@Composable
internal fun RadioSceneryPage() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    fun update(transform: (AppSettings) -> AppSettings) = scope.launch { graph.settings.update(transform) }
    SubPage(t("Radio scenery"), t("Pictures and videos for the Scenery tab."), "radio_scenery") {
        SceneryLinks(settings.sceneryUrls, settings.pixabayKey, settings.pexelsKey, settings.sceneryKeywords, settings.sceneryMedia, { m -> update { it.copy(sceneryMedia = m) } }, { k -> update { it.copy(pixabayKey = k) } }, { k -> update { it.copy(pexelsKey = k) } }, { w -> update { it.copy(sceneryKeywords = w) } }) { list -> update { it.copy(sceneryUrls = list) } }
    }
}

/** Settings → Radio → Radio scenery: the viewer's own https links to pictures or short video loops for Radio's Scenery tab. */
@Composable
private fun SceneryLinks(urls: List<String>, pixabayKey: String?, pexelsKey: String?, keywords: List<String>?, media: String, saveMedia: (String) -> Unit, savePixabay: (String?) -> Unit, savePexels: (String?) -> Unit, saveWords: (List<String>?) -> Unit, save: (List<String>) -> Unit) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    // What the Scenery tab shows from the keys and links below.
    Caption(t("Show in Scenery"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("both" to t("Photos and videos"), "photos" to t("Photos only"), "videos" to t("Videos only")).forEach { (v, label) ->
            app.dayiplayer.ui.components.FocusSurface(onClick = { saveMedia(v) }, container = if (media == v) Tokens.Selected else Tokens.Cell, modifier = Modifier.testTag("scenery_media_$v")) {
                Text(label, color = Tokens.Text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
    var pixKey by remember(pixabayKey) { mutableStateOf(pixabayKey.orEmpty()) }
    var key by remember(pexelsKey) { mutableStateOf(pexelsKey.orEmpty()) }
    // Both keys can be sent from a phone (QR code); they are saved at once.
    app.dayiplayer.ui.components.PhoneKeyEntry(app.dayiplayer.data.PhoneLink.Form.SCENERY_KEYS) { f ->
        f["pixabay"]?.let { pixKey = it; savePixabay(it) }
        f["pexels"]?.let { key = it; savePexels(it) }
    }
    TvTextField("Pixabay API", pixKey, { pixKey = it }, tag = "scenery_pixabay_key", hint = t("Paste or type the key"), password = true)
    Caption(t("Optional. With your own free key from pixabay.com/api/docs, the Scenery tab also shows fireplace and nature videos and photos from Pixabay, with credit on screen. Turkish search words are also searched in English. Without a key, or offline, the built-in pictures are shown."))
    ActionButton(t("Save"), { savePixabay(pixKey.trim().ifEmpty { null }) }, tag = "scenery_pixabay_save")
    TvTextField("Pexels API", key, { key = it }, tag = "scenery_pexels_key", hint = t("Paste or type the key"), password = true)
    Caption(t("Optional. With your own free key from pexels.com/api, the Scenery tab also shows fireplace and nature videos and photos from Pexels, with credit on screen. Without a key, or offline, the built-in pictures are shown."))
    ActionButton(t("Save"), { savePexels(key.trim().ifEmpty { null }) }, tag = "scenery_pexels_save")
    // The words searched on Pixabay and Pexels (Turkish words are also searched in English).
    val words = keywords ?: app.dayiplayer.core.scenery.Pexels.defaultKeywords
    var word by remember { mutableStateOf("") }
    Caption(t("Search words (Turkish or English); Turkish ones are also searched in English. Pictures and videos for each are mixed."))
    TvTextField(t("Search word"), word, { word = it }, tag = "scenery_word", keyboardType = androidx.compose.ui.text.input.KeyboardType.Text)
    ActionButton(t("Add word"), {
        app.dayiplayer.core.scenery.Pexels.addKeyword(words, word)?.let { saveWords(it); word = "" }
    }, tag = "scenery_word_add")
    words.forEachIndexed { i, w -> ValueRow(w, t("Remove"), "scenery_word_remove_$i") { saveWords(words.filterIndexed { j, _ -> j != i }) } }
    if (keywords != null) ActionButton(t("Use the built-in words"), { saveWords(null) }, tag = "scenery_words_reset")
    Caption(t("Your own pictures or short video loops (https links) for the Scenery tab in Radio. They show before the built-in ones. Choose calm videos with no flashing."))
    TvTextField(t("Picture or video link"), text, { text = it; invalid = false }, tag = "scenery_url", hint = "https://…")
    if (invalid) Text(t("Use a full https:// link."), modifier = Modifier.testTag("scenery_invalid"), style = TextStyle(color = Tokens.Danger, fontSize = Tokens.CaptionSize))
    ActionButton(t("Add link"), {
        val next = app.dayiplayer.ui.radio.scenery.Scenery.add(urls, text)
        if (next == null) invalid = true else { save(next); text = "" }
    }, tag = "scenery_add")
    urls.forEachIndexed { i, u ->
        ValueRow(if (u.length > 56) u.take(55) + "…" else u, t("Remove"), "scenery_remove_$i") { save(urls.filterIndexed { j, _ -> j != i }) }
    }
}
