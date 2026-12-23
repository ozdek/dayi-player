package app.dayiplayer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.t
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Settings → Menus and groups → "Order of the settings menu": pick a section, move it with Up/Down (or ▲ ▼ on touch), OK drops it. */
@Composable
fun SettingsOrderScreen() {
    val graph = LocalGraph.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    OrderScreen(
        t("Order of the settings menu"), "settings_order", Section.ordered(settings.settingsSectionOrder, LocalFormFactor.current == FormFactor.TV).map { it.tag to "${it.category.label} › ${it.label}" },
        onSave = { order -> graph.settings.update { it.copy(settingsSectionOrder = order) } },
    )
}

/** Settings → Menus and groups → "Order of the home screen menu": TV, Sports, Radio… in the side menu of the main screen. */
@Composable
fun RailOrderScreen() {
    val graph = LocalGraph.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    OrderScreen(
        t("Order of the home screen menu"), "rail_order", app.dayiplayer.ui.guide.orderedRailEntries(settings.railOrder, settings.libraryTogether).map { it.first to it.second },
        onSave = { order -> graph.settings.update { it.copy(railOrder = order) } },
    )
}

/** A list of (tag, label) to put in order with the remote or by touch; an empty saved order is the default one. */
@Composable
private fun OrderScreen(title: String, tag: String, current: List<Pair<String, String>>, onSave: suspend (List<String>) -> Unit) {
    val scope = rememberCoroutineScope()
    val list = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>() }
    var generation by remember { mutableStateOf(0) }
    LaunchedEffect(generation) { list.clear(); list.addAll(current) }
    app.dayiplayer.ui.organise.ManagerFrame(
        title,
        t("OK picks an item; Up/Down move it; Left/Right send it to the start or end; OK again puts it down."),
        tag,
        actions = { ActionButton(t("Back to the default order"), { scope.launch { onSave(emptyList()); generation++ } }, tag = "${tag}_reset") },
    ) {
        app.dayiplayer.ui.organise.ReorderList(list, onDrop = { ordered -> scope.launch { onSave(ordered.map { p -> p.first }) } })
    }
}

/** One page's rows. */
@Composable
internal fun SectionContent(section: Section) {
    when (section) {
        Section.THEME -> ThemePage()
        Section.BACKGROUND -> BackgroundPage()
        Section.CHANNEL_LIST -> ChannelListPage()
        Section.LOGOS -> LogosPage()
        Section.INFO_BAR -> InfoBarPage()
        Section.MENUS -> MenusPage()
        Section.PLAYER -> PlayerPage()
        Section.AUDIO -> AudioPage()
        Section.SUBTITLES -> SubtitlesPage()
        Section.ARCHIVE -> ArchivePage()
        Section.ADVANCED -> AdvancedPage()
        Section.PLAYLISTS -> PlaylistsSection()
        Section.CHANNELS -> ChannelsPage()
        Section.GUIDE -> GuideSection()
        Section.RECORDING -> RecordingSection()
        Section.SPORTS -> SportsSection()
        Section.RADIO -> RadioPage()
        Section.PROFILES -> ProfilesSection()
        Section.PARENTAL -> ParentalSection()
        Section.SYNC -> SyncSection()
        Section.AI -> AiSection()
        Section.API_KEYS -> ApiKeysSection()
        Section.GENERAL -> GeneralSection()
        Section.REMOTE -> RemoteSection()
        Section.SEARCH -> SearchPage()
        Section.BACKUP -> BackupPage()
        Section.ABOUT -> AboutSection()
        Section.PHONE -> PhonePage()
    }
}
