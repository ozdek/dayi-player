package app.dayiplayer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.guide.railOrder
import app.dayiplayer.ui.phone.PhoneTab
import app.dayiplayer.ui.phone.menuTabs
import app.dayiplayer.ui.phone.phoneTop
import app.dayiplayer.ui.phone.HEADER_BUTTONS
import app.dayiplayer.ui.phone.headerButtons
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

/**
 * Settings → Menus and groups → Button order: the buttons of each bar, as it shows them now, in an order of their own. A
 * phone has its top buttons and its bottom bar; a TV or tablet the header's menu, the header's round buttons and the bar
 * at the bottom.
 */
@Composable
fun RailOrderScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val kids by graph.profiles.kidsOn.collectAsStateWithLifecycle(false)
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val below = tvBottom(settings)
    val above = phoneTop(settings)
    val all = menuTabs(settings, top = !phone, current = null, entries = below)
    fun rows(tabs: List<PhoneTab>) = tabs.mapNotNull { tab -> railTag(tab)?.let { it to tabLabel(tab, settings.libraryTogether) } }
    val bars = if (phone) listOf(
        OrderBar("top_buttons", t("Top buttons"), rows(all.filter { it in above })),
        OrderBar("bottom", t("Bottom bar"), rows(all.filter { it !in above })),
    ) else listOf(
        OrderBar("top_menu", t("Top menu"), rows(all.filter { it !in below })),
        OrderBar("top_buttons", t("Top buttons"), rows(headerButtons(settings.menu.headerOrder).filter { it !in below && (it != PhoneTab.ACCOUNT || !kids || settings.profiles) })),
        OrderBar("bottom", t("Bottom bar"), rows(all.filter { it in below })),
    )
    val filled = bars.filter { it.rows.isNotEmpty() }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val bar = filled.firstOrNull { it.id == picked } ?: filled.firstOrNull() ?: bars.first()
    var generation by remember { mutableStateOf(0) }
    app.dayiplayer.ui.organise.ManagerFrame(
        t("Button order"), orderHint(), "rail_order",
        actions = {
            if (filled.size > 1) filled.forEach { ActionButton(it.name, { picked = it.id }, tag = "order_bar_${it.id}", primary = it.id == bar.id) }
            ActionButton(t("Back to the default order"), {
                scope.launch {
                    graph.settings.update { it.copy(railOrder = emptyList(), menu = it.menu.copy(headerOrder = emptyList())) }
                    generation++
                }
            }, tag = "rail_order_reset")
        },
    ) {
        androidx.compose.runtime.key(bar.id) {
            // Another bar picked: the focus stays on its button.
            OrderList(bar.rows, generation, takeFocus = picked == null) { order ->
                graph.settings.update {
                    if (!phone && bar.id == "top_buttons") it.copy(menu = it.menu.copy(headerOrder = order))
                    // The other bars' entries, and those not shown now (turned off, or not in this playlist), keep their places.
                    else it.copy(railOrder = reordered(railOrder(it.railOrder, !phone), order))
                }
            }
        }
    }
}

/** One bar of [RailOrderScreen]: its entries as (rail tag, label). */
private class OrderBar(val id: String, val name: String, val rows: List<Pair<String, String>>)

/** [full] with the entries of [order] in that order, each in a place one of them had. */
internal fun reordered(full: List<String>, order: List<String>): List<String> {
    val next = order.filter { it in full }.iterator()
    val moved = order.toSet()
    return full.map { if (it in moved) next.next() else it }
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
    var generation by remember { mutableStateOf(0) }
    app.dayiplayer.ui.organise.ManagerFrame(
        title, orderHint(), tag,
        actions = { ActionButton(t("Back to the default order"), { scope.launch { onSave(emptyList()); generation++ } }, tag = "${tag}_reset") },
    ) {
        OrderList(current, generation, onSave = onSave)
    }
}

private fun orderHint() = t("OK picks an item; Up/Down move it; Left/Right send it to the start or end; OK again puts it down.")

/** The rows of an order screen; listed again when the saved order or the sections change under it, or [generation] does. */
@Composable
private fun OrderList(current: List<Pair<String, String>>, generation: Int, takeFocus: Boolean = true, onSave: suspend (List<String>) -> Unit) {
    val scope = rememberCoroutineScope()
    val list = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String>>() }
    LaunchedEffect(current, generation) { list.clear(); list.addAll(current) }
    app.dayiplayer.ui.organise.ReorderList(list, onDrop = { ordered -> scope.launch { onSave(ordered.map { p -> p.first }) } }, takeFocus = takeFocus)
}

/** One page's rows. */
@Composable
internal fun SectionContent(section: Section) {
    when (section) {
        Section.PLAYLISTS -> PlaylistsSection()
        Section.GROUPS -> MergedPage(t("Groups"), { GroupsPage() }, t("Channel list"), { ChannelListPage() })
        Section.CHANNELS -> MergedPage(t("Channels and favorites"), { ChannelsPage() }, t("Logos and names"), { LogosPage() })
        Section.GUIDE -> GuideSection()
        Section.PLAYER -> PlayerPage()
        Section.AUDIO -> MergedPage(t("Audio"), { AudioPage() }, t("Subtitles"), { SubtitlesPage() })
        Section.INFO_BAR -> InfoBarPage()
        Section.REMOTE -> RemoteSection()
        Section.ADVANCED -> AdvancedPage()
        Section.ARCHIVE -> MergedPage(t("Rewind and catch-up"), { ArchivePage() }, t("Recording and downloads"), { RecordingSection() })
        Section.FILMS -> FilmsPage()
        Section.SPORTS -> SportsSection()
        Section.RADIO -> RadioPage()
        Section.THEME -> MergedPage(t("Theme and colours"), { ThemePage() }, t("Background and transparency"), { BackgroundPage() })
        Section.MENUS -> MergedPage(t("Menus"), { MenusPage() }, t("Search and history"), { SearchPage() })
        Section.GENERAL -> GeneralSection()
        Section.PROFILES -> ProfilesSection()
        Section.PARENTAL -> ParentalSection()
        Section.SYNC -> SyncSection()
        Section.API_KEYS -> MergedPage(t("Connected services"), { ApiKeysSection() }, t("AI assistant"), { AiSection() })
        Section.ABOUT -> AboutSection()
    }
}
