package app.dayiplayer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.mergeCardOrder
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.guide.railOrder
import app.dayiplayer.ui.phone.PhoneTab
import app.dayiplayer.ui.phone.menuTabs
import app.dayiplayer.ui.phone.phoneTop
import app.dayiplayer.ui.phone.HEADER_BUTTONS
import app.dayiplayer.ui.phone.tvBottom
import app.dayiplayer.ui.phone.withTvPlace
import app.dayiplayer.ui.phone.withPhonePlace
import app.dayiplayer.ui.phone.railTag
import app.dayiplayer.ui.phone.tabLabel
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
        t("Order of the settings menu"), "settings_order", Section.ordered(settings.settingsSectionOrder).map { it.tag to "${it.category.label} › ${it.label}" },
        onSave = { order -> graph.settings.update { it.copy(settingsSectionOrder = order) } },
    )
}

/** A phone has its menu at the bottom of the screen, so it isn't named after the top bar there. */
internal fun orderTitle(phone: Boolean) = if (phone) t("Menu order") else t("Order of the top bar")

/** Settings → Menus and groups → [orderTitle]: the tabs of the bar, as it shows them now. */
@Composable
fun RailOrderScreen() {
    val graph = LocalGraph.current
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val top = LocalFormFactor.current != FormFactor.PHONE
    val shown = menuTabs(settings, top, current = null, entries = tvBottom(settings)).mapNotNull { tab -> railTag(tab)?.let { it to tabLabel(tab, settings.libraryTogether) } }
    OrderScreen(
        orderTitle(phone = !top), "rail_order", shown,
        // Sections not in the bar now (turned off, or not in this playlist) keep their places.
        onSave = { order ->
            graph.settings.update {
                it.copy(railOrder = if (order.isEmpty()) order else mergeCardOrder(order, railOrder(it.railOrder, top)))
            }
        },
    )
}

/**
 * Settings → Menus and groups: for each button, the top or the bottom. A phone's top is the top of its home page; a TV's
 * or tablet's is the header, and its bottom bar is there only with something in it.
 */
@Composable
fun BarPlacesScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val above = phoneTop(settings)
    val below = tvBottom(settings)
    // A phone's Home stays in the bottom bar: the top buttons are on it.
    val tabs = if (phone) menuTabs(settings, top = false, current = null).filter { it != PhoneTab.HOME }
    else menuTabs(settings, top = true, current = null, entries = HEADER_BUTTONS)
    app.dayiplayer.ui.organise.ManagerFrame(
        t("Top and bottom bar buttons"),
        if (phone) t("Tap a button to move it. The top ones are on the home page (without it, on live TV). Home stays at the bottom.")
        else t("Choose a button to move it between the bar at the top and a bar at the bottom."),
        "bar_places",
        actions = {
            ActionButton(t("Back to the default"), {
                scope.launch { graph.settings.update { it.copy(menu = if (phone) it.menu.copy(phoneTop = null) else it.menu.copy(tvBottom = null)) } }
            }, tag = "bar_places_reset")
        },
    ) {
        SectionColumn {
            tabs.forEach { tab ->
                androidx.compose.runtime.key(tab) {
                    val top = if (phone) tab in above else tab !in below
                    ValueRow(tabLabel(tab, settings.libraryTogether), if (top) t("Top") else t("Bottom"), "place_${tab.name.lowercase()}") {
                        scope.launch { graph.settings.update { if (phone) withPhonePlace(it, tab, !top) else withTvPlace(it, tab, top) } }
                    }
                }
            }
        }
    }
}

/** A list of (tag, label) to put in order with the remote or by touch; an empty saved order is the default one. */
@Composable
private fun OrderScreen(title: String, tag: String, current: List<Pair<String, String>>, onSave: suspend (List<String>) -> Unit) {
    val scope = rememberCoroutineScope()
    val list = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>() }
    var generation by remember { mutableStateOf(0) }
    // Listed again when the saved order or the sections change under the screen.
    LaunchedEffect(current, generation) { list.clear(); list.addAll(current) }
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
        Section.FILMS -> FilmsPage()
        Section.ADVANCED -> AdvancedPage()
        Section.PLAYLISTS -> PlaylistsSection()
        Section.CHANNELS -> ChannelsPage()
        Section.GROUPS -> GroupsPage()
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
        Section.ABOUT -> AboutSection()
    }
}
