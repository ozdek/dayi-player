package app.dayiplayer.ui.phone

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.onFocusChanged
import app.dayiplayer.ui.MenuShown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Lock
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.SearchText
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.guide.GroupEntry
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.glassEdge
import app.dayiplayer.ui.theme.pageBackground

/** In the order the bottom menu has them until the viewer picks another (Settings → Menus and groups). */
enum class PhoneTab { LIVE, HOME, GUIDE, SEARCH, SPORTS, RADAR, RADIO, LIBRARY, SERIES, RECORDINGS, ASSISTANT, SETTINGS, ACCOUNT }

/** Each tab's name in the saved order of the menu ([app.dayiplayer.ui.guide.railOrder]). */
private val RAIL_OF_TAB = mapOf(
    PhoneTab.LIVE to "rail_tv", PhoneTab.HOME to "rail_home", PhoneTab.GUIDE to "rail_guide", PhoneTab.SEARCH to "rail_search",
    PhoneTab.SPORTS to "rail_sports", PhoneTab.RADAR to "rail_radar", PhoneTab.RADIO to "rail_radio", PhoneTab.LIBRARY to "rail_library",
    PhoneTab.SERIES to "rail_series", PhoneTab.RECORDINGS to "rail_recordings", PhoneTab.ASSISTANT to "rail_assistant",
    PhoneTab.SETTINGS to "rail_settings", PhoneTab.ACCOUNT to "rail_account",
)

/** What a phone has at the top of its home page until the viewer chooses otherwise; the rest is in the bottom bar. */
private val USUAL_TOP = setOf(PhoneTab.SEARCH, PhoneTab.SETTINGS, PhoneTab.ACCOUNT, PhoneTab.ASSISTANT)

/** The sections a phone has at the top. Home never: the top buttons are on the home page. */
internal fun phoneTop(settings: app.dayiplayer.data.AppSettings): Set<PhoneTab> =
    (settings.menu.phoneTop?.let { names -> PhoneTab.entries.filter { it.name.lowercase() in names }.toSet() } ?: USUAL_TOP) - PhoneTab.HOME

/** [settings] with [tab] moved to the top of a phone's home page, or back to its bottom bar. */
internal fun withPhonePlace(settings: app.dayiplayer.data.AppSettings, tab: PhoneTab, top: Boolean): app.dayiplayer.data.AppSettings {
    val moved = if (top) phoneTop(settings) + tab else phoneTop(settings) - tab
    return settings.copy(menu = settings.menu.copy(phoneTop = moved.map { it.name.lowercase() }.toSet()))
}

/** The header's own buttons on TVs and tablets; in the bottom bar they are entries like the others. */
internal val HEADER_BUTTONS = setOf(PhoneTab.SEARCH, PhoneTab.SETTINGS, PhoneTab.ACCOUNT)

/** The header's round buttons in the viewer's order (Settings → Menus and groups → Button order). */
internal fun headerButtons(saved: List<String>): List<PhoneTab> =
    listOf(PhoneTab.SETTINGS, PhoneTab.SEARCH, PhoneTab.ACCOUNT).sortedBy { tab -> saved.indexOf(RAIL_OF_TAB[tab]).let { if (it < 0) Int.MAX_VALUE else it } }

/** What a TV or tablet has in its bottom bar instead of the header: nothing until the viewer moves it there. */
internal fun tvBottom(settings: app.dayiplayer.data.AppSettings): Set<PhoneTab> =
    settings.menu.tvBottom?.let { names -> PhoneTab.entries.filter { it.name.lowercase() in names }.toSet() }.orEmpty()

/** [settings] with [tab] moved to the bottom bar of a TV or tablet, or back to the header. */
internal fun withTvPlace(settings: app.dayiplayer.data.AppSettings, tab: PhoneTab, bottom: Boolean): app.dayiplayer.data.AppSettings {
    val moved = if (bottom) tvBottom(settings) + tab else tvBottom(settings) - tab
    return settings.copy(menu = settings.menu.copy(tvBottom = moved.map { it.name.lowercase() }.toSet()))
}

/**
 * The entries of the menus, in the viewer's order. [current]: the tab of the page on view, which stays even when hidden.
 * A phone has them all, split between its bottom bar and its top buttons ([phoneTop]). [top]: the header's bar of TVs and
 * tablets, where Search, Settings and the account are buttons of the header, not entries, except those in [entries].
 */
@Composable
internal fun menuTabs(settings: app.dayiplayer.data.AppSettings, top: Boolean, current: PhoneTab?, entries: Set<PhoneTab> = emptySet()): List<PhoneTab> {
    val graph = app.dayiplayer.ui.LocalGraph.current
    val pid = settings.activePlaylistId
    val hasGuide by remember(pid) { pid?.let { graph.db.channels().hasGuide(it) } ?: kotlinx.coroutines.flow.flowOf(false) }.collectAsState(initial = false)
    // Movies & Series: Xtream accounts that have them.
    val library by remember(pid) { graph.library.showsEntry(pid) }.collectAsState(initial = false)
    // Series beside Movies (report #159, sofiane): the same Movies & Series screen, on its Series tab.
    val kinds by remember(pid) { graph.library.shownKinds(pid, graph.playlists.libraryProblems.map { it.keys }) }.collectAsState(initial = app.dayiplayer.data.LibraryKinds())
    val kids by graph.profiles.kidsOn.collectAsState(initial = false)
    val menu = MenuShown(settings, hasGuide, library, kids)
    val together = settings.libraryTogether
    val buttons = if (top) HEADER_BUTTONS - entries else emptySet()
    val shown = PhoneTab.entries.filter { it !in buttons }.filter {
        // Settings → Menus and groups: sections the viewer hides; the one on screen keeps its tab until it is left.
        it == current || when (it) {
            PhoneTab.LIVE -> true
            PhoneTab.SEARCH, PhoneTab.SETTINGS -> true
            PhoneTab.ACCOUNT -> !kids || settings.profiles
            PhoneTab.HOME -> menu.home
            // The guide opens below the video, which keeps playing; Settings → Menus and groups → Show the TV guide off: no tab.
            // With the guide screen turned off altogether (discussion #42), no tab either.
            PhoneTab.GUIDE -> settings.guideScreen && settings.menu.guide
            PhoneTab.SPORTS -> menu.sports
            PhoneTab.RADAR -> menu.radar
            PhoneTab.RADIO -> menu.radio
            PhoneTab.LIBRARY -> menu.library && (together || kinds.movies)
            PhoneTab.SERIES -> menu.library && !together && kinds.series
            PhoneTab.RECORDINGS -> menu.recordings
            PhoneTab.ASSISTANT -> menu.assistant
        }
    }
    val order = app.dayiplayer.ui.guide.railOrder(settings.railOrder, top)
    return shown.sortedBy { order.indexOf(RAIL_OF_TAB[it]) }
}

/** A tab's name; with Movies & Series in one entry ([together]), that one's. */
internal fun tabLabel(tab: PhoneTab, together: Boolean): String = when (tab) {
    PhoneTab.LIVE -> t("Live")
    PhoneTab.HOME -> t("Home")
    PhoneTab.GUIDE -> t("TV guide")
    PhoneTab.SEARCH -> t("Search")
    PhoneTab.SPORTS -> t("Sports")
    PhoneTab.RADAR -> t("Radar")
    PhoneTab.RADIO -> t("Radio")
    PhoneTab.LIBRARY -> t(if (together) "Movies & Series" else "Movies")
    PhoneTab.SERIES -> t("Series")
    PhoneTab.RECORDINGS -> t("Recordings")
    PhoneTab.ASSISTANT -> t("Ask Dayı Player")
    PhoneTab.SETTINGS -> t("Settings")
    PhoneTab.ACCOUNT -> t("Account details")
}

internal fun tabIcon(tab: PhoneTab): ImageVector = when (tab) {
    PhoneTab.LIVE -> Icons.Rounded.LiveTv
    PhoneTab.HOME -> Icons.Rounded.Home
    PhoneTab.GUIDE -> Icons.Rounded.CalendarMonth
    PhoneTab.SEARCH -> Icons.Rounded.Search
    PhoneTab.SPORTS -> Icons.Rounded.SportsSoccer
    PhoneTab.RADAR -> Icons.Rounded.Radar
    PhoneTab.RADIO -> Icons.Rounded.Radio
    PhoneTab.LIBRARY -> Icons.Rounded.Movie
    PhoneTab.SERIES -> Icons.Rounded.Tv
    PhoneTab.RECORDINGS -> Icons.Rounded.FiberManualRecord
    PhoneTab.ASSISTANT -> Icons.Rounded.AutoAwesome
    PhoneTab.SETTINGS -> Icons.Rounded.Settings
    PhoneTab.ACCOUNT -> app.dayiplayer.ui.components.AccountListIcon
}

/** The test tag of [tab]'s button, in whichever bar it is. */
internal fun tabTag(tab: PhoneTab): String = if (tab == PhoneTab.ACCOUNT) "home_account" else "tab_" + tab.name.lowercase()

/** The tag of [tab] in the saved order. */
internal fun railTag(tab: PhoneTab): String? = RAIL_OF_TAB[tab]

/** What the Live screen shows below the video (GitHub issue #5: watching while browsing). */
enum class PhoneView { CHANNELS, PROGRAMMES, GUIDE }

object PhoneHomeView {
    var current by mutableStateOf(PhoneView.CHANNELS)
    /** Whose programmes "This channel" lists (GitHub issue #6); null: the channel playing. */
    var programmesOf by mutableStateOf<app.dayiplayer.data.db.ChannelEntity?>(null)

    fun showProgrammes(channel: app.dayiplayer.data.db.ChannelEntity?) {
        programmesOf = channel
        current = PhoneView.PROGRAMMES
    }
}

/**
 * The menu at the bottom of the screens of phones ([BottomMenu]): a floating rounded bar with the sections ([MenuShown]) and
 * the guide; it scrolls sideways when they don't fit. [upright]: the Live screen has its list under the video.
 *
 * TVs and tablets have it in their header instead, and a section opened from it goes back to the home page. [item] is added
 * to each entry by its tag, [onOpen] told which one was pressed.
 */
@Composable
internal fun PhoneBottomBar(selected: PhoneTab, upright: Boolean, item: (String) -> Modifier = { Modifier }, onOpen: (String) -> Unit = {},
    /** TVs and tablets: a rounded bar in the header instead, Home first; icons, and the name of one of them. */
    top: Boolean = false,
    /** TVs and tablets: the same kind of bar at the bottom of the page, with what the viewer moved there ([tvBottom]). */
    footer: Boolean = false,
    /** The header's pill takes only its own width, to stand next to the buttons. */
    wrap: Boolean = false,
) {
    val open = tabOpener(upright)
    val graph = app.dayiplayer.ui.LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    val together = settings.libraryTogether
    val current = if (together && selected == PhoneTab.SERIES) PhoneTab.LIBRARY else selected
    val below = if (top) tvBottom(settings) else emptySet()
    val all = menuTabs(settings, top, current, entries = below)
    val tabs = if (top) all.filter { (it in below) == footer }
    else phoneTop(settings).let { above -> all.filter { it !in above } }
    // A newer version to install: before the tabs, where a menu that scrolls shows it too. In the header it is in the
    // accounts panel instead.
    val update = if (top) null else app.dayiplayer.ui.components.newVersion()
    val before = if (update != null) 1 else 0
    // Everything moved to the top and no home page: no empty pill.
    if (tabs.isEmpty() && before == 0) return
    fun labelOf(tab: PhoneTab) = tabLabel(tab, together)
    // Equal shares when they fit; otherwise at least 60 dp each and the bar scrolls, the selected tab brought into view.
    androidx.compose.foundation.layout.BoxWithConstraints(
        (if (wrap) Modifier else Modifier.fillMaxWidth()).then(
            if (top) Modifier.testTag(if (footer) "home_bottom_menu" else "home_top_menu")
            // A pane of glass floating over the page, like the TV's header pill. No blur (slow phones): the page shows
            // through faintly, dark enough behind the names to read them.
            else Modifier.padding(8.dp).clip(Tokens.PillShape).background(Tokens.Surface.copy(alpha = 0.86f)).background(Tokens.Cell)
                .then(
                    if (app.dayiplayer.ui.theme.ThemeState.palette.edge != null) Modifier.glassEdge(Tokens.PillShape)
                    else Modifier.border(1.dp, Tokens.Raised, Tokens.PillShape),
                )
                // A tap between the entries doesn't reach the page behind.
                .pointerInput(Unit) { detectTapGestures { } }.testTag("phone_bottom_bar"),
        ),
        contentAlignment = Alignment.Center,
    ) {
        // In the header the pill keeps room at its ends for a name wider than its icon.
        val inset = if (top) 28.dp else 8.dp
        val share = (maxWidth - inset * 2) / (tabs.size + before)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val itemWidth = if (!top) maxOf(60.dp, share) else share.coerceIn(40.dp, 56.dp)
        // The header shows one name: of the entry the remote is on, else of the page on view. Its line is always
        // there, so the bar is as tall and each icon in the same place on every page.
        var focusedTag by remember { mutableStateOf<String?>(null) }
        val scroll = androidx.compose.foundation.rememberScrollState()
        val selectedIndex = tabs.indexOf(current) + before
        LaunchedEffect(selectedIndex, itemWidth) {
            val px = with(density) { itemWidth.toPx() }
            scroll.scrollTo(maxOf(0f, (selectedIndex + 1) * px - with(density) { maxWidth.toPx() } + px / 2).toInt())
        }
        // The account button of the header lights up for a newer version: so does its entry.
        val newer = top && app.dayiplayer.ui.components.newVersion() != null
        @Composable
        fun Item(tab: PhoneTab, icon: ImageVector, label: String, tag: String, onClick: () -> Unit) =
            if (top) TopItem(
                itemWidth, icon, label, focusedTag?.let { it == tag } ?: (current == tab), tag,
                item(tag).onFocusChanged { if (it.isFocused) focusedTag = tag else if (focusedTag == tag) focusedTag = null },
                lit = newer && tab == PhoneTab.ACCOUNT,
            ) { onOpen(tag); onClick() }
            else BarItem(itemWidth, icon, label, current == tab, tag, item(tag)) { onOpen(tag); onClick() }
        // The header keeps the height it had with a taller pill, so only the pill shrinks: the logo, the buttons, the clock
        // and the page under them stay where they are. Sized by two lines of text, which follow the font size.
        if (top && !footer) Column(Modifier.padding(vertical = 20.dp).clearAndSetSemantics { }) {
            repeat(2) { Text(" ", maxLines = 1, style = barStyle(false)) }
        }
        // The header's pill is made like the round buttons beside it, so it follows the theme (glass with its edge).
        Row(
            (if (top) Modifier.background(Tokens.Cell, Tokens.PillShape).glassEdge(Tokens.PillShape) else Modifier)
                .horizontalScroll(scroll).padding(horizontal = inset, vertical = if (top) 2.dp else 6.dp),
        ) {
            update?.let { release -> BarItem(itemWidth, Icons.Rounded.SystemUpdate, t("New version"), true, "tab_update", item("tab_update")) { app.dayiplayer.ui.components.UpdatePrompt.release = release } }
            tabs.forEach { tab ->
                androidx.compose.runtime.key(tab) {
                    Item(tab, tabIcon(tab), labelOf(tab), tabTag(tab)) { open(tab) }
                }
            }
        }
    }
}

/**
 * What a press on a menu entry does, in either bar. [upright]: the Live screen has its list under the video.
 */
@Composable
internal fun tabOpener(upright: Boolean): (PhoneTab) -> Unit {
    val nav = LocalNavigator.current
    val tv = LocalFormFactor.current == FormFactor.TV
    val accounts = LocalPhoneAccounts.current
    val graph = app.dayiplayer.ui.LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsState(initial = graph.settings.latest)
    return { tab ->
        // On the upright Live screen, Live and TV guide only switch what is below the video.
        val onHome = upright && nav.current == Screen.Player
        // Without a playlist ("set up later") there is no Live screen to go back to.
        fun toRoot() = nav.replaceAll(if (nav.entries.first() == Screen.NoPlaylist) Screen.NoPlaylist else Screen.Player)
        fun open(screen: Screen) = openSection(nav, screen)
        when (tab) {
            PhoneTab.LIVE -> {
                PhoneHomeView.current = PhoneView.CHANNELS
                if (!onHome) toRoot()
            }
            PhoneTab.HOME -> open(Screen.Home)
            PhoneTab.GUIDE -> {
                // Which view the phone's Live screen shows: the TV has no such screen.
                if (!tv) PhoneHomeView.current = PhoneView.GUIDE
                if (tv) open(Screen.Guide) else if (!onHome && nav.current != Screen.Guide) {
                    toRoot()
                    // Held sideways the Live screen is the video alone: the guide is a screen of its own.
                    if (!upright && nav.current == Screen.Player) nav.push(Screen.Guide)
                }
            }
            PhoneTab.SEARCH -> open(Screen.Search)
            PhoneTab.SPORTS -> open(Screen.Sports)
            PhoneTab.RADAR -> open(Screen.Radar)
            PhoneTab.RADIO -> open(Screen.Radio)
            PhoneTab.LIBRARY -> {
                app.dayiplayer.ui.library.LibraryTab.pick(if (settings.libraryTogether) null else false)
                open(Screen.Library)
            }
            PhoneTab.SERIES -> {
                app.dayiplayer.ui.library.LibraryTab.pick(true)
                open(Screen.Library)
            }
            PhoneTab.RECORDINGS -> open(Screen.Recordings)
            PhoneTab.ASSISTANT -> open(Screen.Assistant)
            PhoneTab.SETTINGS -> open(Screen.Settings)
            PhoneTab.ACCOUNT -> accounts()
        }
    }
}

// Each entry has the same width (equal shares when they fit, 60 dp minimum otherwise); a long label ends in "…".
@Composable
private fun BarItem(width: androidx.compose.ui.unit.Dp, icon: ImageVector, label: String, selected: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.width(width).testTag(tag), container = Color.Transparent, shape = Tokens.SmallShape, scale = 1f) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = if (selected) Tokens.Cyan else Tokens.TextSecondary, modifier = Modifier.size(24.dp))
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = barStyle(selected))
        }
    }
}

/**
 * One entry of the header's bar: its icon in the middle, or, when [named], the icon and its name under it. A name wider
 * than [width] widens its own entry and moves the others aside.
 *
 * No fill and no frame: the [named] entry alone takes the accent's colour (the one the remote is on, else the page
 * on view).
 */
@Composable
private fun TopItem(width: androidx.compose.ui.unit.Dp, icon: ImageVector, label: String, named: Boolean, tag: String, modifier: Modifier, lit: Boolean = false, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick, modifier = modifier.widthIn(min = width).testTag(tag), shape = Tokens.SmallShape, scale = 1f, ring = false,
        container = Color.Transparent, focusedContainer = Color.Transparent,
    ) {
        Column(Modifier.widthIn(min = width).padding(horizontal = 8.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val art = @Composable {
                Icon(icon, contentDescription = label.takeUnless { named }, tint = if (named || lit) Tokens.Cyan else Tokens.TextSecondary, modifier = Modifier.size(24.dp))
            }
            Box(contentAlignment = Alignment.Center) {
                // Always the room of an icon and a name, so the bar is as tall on every page.
                Column(Modifier.clearAndSetSemantics { }) {
                    Spacer(Modifier.size(24.dp))
                    Text(" ", maxLines = 1, style = barStyle(false))
                }
                // An icon with no name is in the middle of the bar; the named one moves up to make room under it.
                if (!named) art() else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    art()
                    Text(label, maxLines = 1, softWrap = false, style = barStyle(named), modifier = Modifier.testTag("top_name"))
                }
            }
        }
    }
}

@Composable
private fun barStyle(selected: Boolean) = TextStyle(color = if (selected) Tokens.Cyan else Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold)

/** Several playlists on the Live screen: the button's [label] and the folded titles (in [settings]). */
data class LiveGroups(val label: String, val settings: app.dayiplayer.data.AppSettings) {
    val closed: Set<String> get() = settings.menu.live.closed
}

/**
 * The groups as a row of chips to swipe through; the selected one is filled. With several playlists the row starts with
 * the active one's name, a tap lists them all ([onPlaylists], GitHub #70), and the "Playlist: …" chips at the end go.
 */
@Composable
fun GroupChips(
    all: List<GroupEntry>, selected: Category, onPick: (Category) -> Unit, onSwitch: (PlaylistEntity) -> Unit,
    playlistName: String? = null, onPlaylists: (() -> Unit)? = null,
    /** Settings → Menus and groups → "Playlists as sections": the Groups sheet lists them as sections ([app.dayiplayer.ui.guide.groupTree]). */
    sections: Boolean = false, playlists: List<PlaylistEntity> = emptyList(), activeId: Long? = null,
    /** The playlists are switched above (the Live screen's [PlaylistSwitcher]): no playlist chips in this row. */
    playlistsElsewhere: Boolean = false,
    /** The Groups sheet, open or not; hoisted for a button outside the row. */
    sheetOpen: MutableState<Boolean> = remember { mutableStateOf(false) },
    /** False with "Buttons above the channel list" off: only the sheet, when asked for. */
    row: Boolean = true,
    /** Several playlists: the sheet's button that chooses whose groups are listed, and the playlists' folded titles. */
    live: LiveGroups? = null,
) {
    val graph = app.dayiplayer.ui.LocalGraph.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val closed = live?.closed.orEmpty()
    // Several playlists listed together (`combinedEntries`): the chips are the open lists' groups, another list's by name.
    val combined = all.any { it is GroupEntry.ListHeader }
    fun listOf(e: GroupEntry.Pick) = (e.category as? Category.Group)?.let { it.playlistId ?: activeId }
    val entries = when {
        combined -> all.filter { it is GroupEntry.Pick && (it.category == selected || listOf(it)?.toString().let { id -> id == null || id !in closed }) }
        onPlaylists != null || playlistsElsewhere -> all.filter { it !is GroupEntry.SwitchPlaylist }
        else -> all
    }
    var pickingLists by remember { mutableStateOf(false) }
    val pin by graph.player.pinRequest.collectAsStateWithLifecycle()
    // In a window of its own, as the Groups sheet; the PIN pad is drawn under windows, so it waits while that is up.
    if (pickingLists && live != null && pin == null) {
        androidx.compose.ui.window.Dialog({ pickingLists = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            app.dayiplayer.ui.guide.LivePlaylistDialog(live.settings) { pickingLists = false }
        }
    }
    val sheet = remember(all, sections, playlists, activeId) { if (sections) app.dayiplayer.ui.guide.groupTree(all, playlists, activeId) else all }
    val counts = app.dayiplayer.ui.player.groupCountsShown()
    val state = rememberLazyListState()
    val selectedIndex = entries.indexOfFirst { it is GroupEntry.Pick && it.category == selected }
    // Report #156: Compose can throw "entered drag with non-zero pending scroll" here; the row just stays where it is.
    LaunchedEffect(selectedIndex) { if (selectedIndex > 0) runCatching { state.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0)) } }
    var listOpen by sheetOpen
    // Beside the row, not in it: the phone's sheet is drawn in the layout, and inside the row it would be squeezed to nothing.
    val nav = LocalNavigator.current
    if (listOpen) GroupsSheet(
        sheet, selected, counts, { listOpen = false; onPick(it) }, { listOpen = false; onSwitch(it) },
        // Reddit (opolanin26): rearranging them is a tap away (Manage groups → Reorder groups).
        onManage = activeId?.let { id -> { listOpen = false; nav.push(Screen.ManageGroups(id)) } },
        listsLabel = live?.label,
        onLists = { listOpen = false; pickingLists = true },
        closed = closed,
        onToggleList = { p -> scope.launch { graph.settings.update { it.copy(menu = it.menu.copy(live = it.menu.live.copy(closed = app.dayiplayer.ui.guide.toggledList(it.menu.live.closed, p.id)))) } } },
        onUnlockList = { p -> listOpen = false; graph.player.needsPlaylistPin(p.id) { listOpen = true } },
    ) { listOpen = false }
    if (!row) return
    Row(Modifier.fillMaxWidth().pageBackground(), verticalAlignment = Alignment.CenterVertically) {
        // Pinned before the groups: scrolling them to the open group never hides it.
        if (onPlaylists != null) {
            val name = playlistName ?: t("Playlists")
            Pill((if (name.length > 16) name.take(15) + "…" else name) + "  ▾", false, Modifier.padding(start = 12.dp).testTag("phone_playlist_chip"), onPlaylists)
        }
        // Report #151, owner 11 Dec: with 200+ groups swiping is a chore; Groups lists them all, with a search.
        FocusSurface(
            onClick = { listOpen = true },
            modifier = Modifier.padding(start = 12.dp).height(48.dp).border(1.dp, Tokens.Raised, Tokens.PillShape).testTag("phone_groups_list"),
            container = Color.Transparent, shape = Tokens.PillShape, scale = 1f,
        ) {
            Row(Modifier.align(Alignment.Center).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(20.dp))
                Text(t("Groups"), maxLines = 1, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
            }
        }
        LazyRow(
            state = state,
            modifier = Modifier.weight(1f).testTag("phone_group_chips"),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(entries) { i, e ->
                val isSelected = i == selectedIndex
                val label = when (e) {
                    is GroupEntry.Pick -> e.label +
                        (if (combined && listOf(e) != activeId) playlists.firstOrNull { it.id == listOf(e) }?.let { " · ${it.name}" }.orEmpty() else "") +
                        (e.count?.takeIf { counts }?.let { "  $it" } ?: "")
                    is GroupEntry.SwitchPlaylist -> tf("Playlist: %s", e.playlist.name)
                    is GroupEntry.Header -> e.playlist?.name ?: t("All playlists") // sections are only in the sheet
                    is GroupEntry.ListHeader -> e.playlist.name // only in the sheet, as is Find
                    is GroupEntry.Find -> ""
                }
                Pill(label, isSelected) { when (e) { is GroupEntry.Pick -> onPick(e.category); is GroupEntry.SwitchPlaylist -> onSwitch(e.playlist); else -> Unit } }
            }
        }
    }
}

/**
 * The Live screen's playlist, between the video and Channels · This channel · TV guide (owner, 15 Dec: it hid among
 * the groups, and only on Channels): its name; a tap lists the playlists.
 */
@Composable
fun PlaylistSwitcher(name: String, onClick: () -> Unit) {
    // First in the row of views (owner, 15 Dec): a chip like them, the name kept short.
    FocusSurface(
        onClick = onClick,
        modifier = Modifier.height(48.dp).widthIn(max = 150.dp).testTag("phone_playlist_chip"),
        container = Tokens.Cell, shape = Tokens.PillShape, scale = 1f,
    ) {
        Row(Modifier.align(Alignment.Center).padding(start = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(18.dp))
            Text(name, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
            Icon(Icons.Rounded.ExpandMore, contentDescription = t("Playlists"), tint = Tokens.TextSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

/** The phone's playlist chooser (GitHub #70): every enabled playlist, the active one ticked. */
@Composable
fun PlaylistPicker(playlists: List<PlaylistEntity>, activeId: Long?, onPick: (PlaylistEntity) -> Unit, onDismiss: () -> Unit) {
    app.dayiplayer.ui.player.ChoiceDialog(
        t("Playlists"),
        playlists.filter { it.enabled }.map { p -> app.dayiplayer.ui.player.Choice(p.name, p.id == activeId) { onDismiss(); if (p.id != activeId) onPick(p) } },
        tag = "playlist_picker", onDismiss = onDismiss,
    )
}

/** A chip; the selected one is filled. */
@Composable
private fun Pill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick,
        modifier = modifier.height(48.dp).then(if (selected) Modifier else Modifier.border(1.dp, Tokens.Raised, Tokens.PillShape)), // 48 dp: the touch-target minimum
        container = if (selected) Tokens.Cyan else Color.Transparent,
        shape = Tokens.PillShape,
        scale = 1f,
    ) {
        Text(
            label, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
            style = TextStyle(color = if (selected) Tokens.Background else Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
        )
    }
}

/** Channels · This channel · TV guide: what the Live screen shows below the video. */
@Composable
fun ViewChips(selected: PhoneView, guide: Boolean = true, leading: (@Composable () -> Unit)? = null, onSearch: (() -> Unit)? = null) {
    // Owner, 15 Dec: the playlist first, then the views, then search. The ends stay put; the views between them
    // slide sideways when a language's words (or a small phone) don't leave room for all three.
    Row(Modifier.fillMaxWidth().pageBackground().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        leading?.invoke()
        Row(Modifier.weight(1f).horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((view, label, tag) in listOf(
                Triple(PhoneView.CHANNELS, t("Channels"), "phone_view_channels"),
                Triple(PhoneView.PROGRAMMES, t("This channel"), "phone_view_programmes"),
                Triple(PhoneView.GUIDE, t("TV guide"), "phone_view_guide").takeIf { guide || selected == PhoneView.GUIDE },
            ).filterNotNull()) {
                // The view on screen slides into sight: TV guide, picked, sat past the edge where nobody saw it.
                val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                if (view == selected) androidx.compose.runtime.LaunchedEffect(selected) { runCatching { bring.bringIntoView() } }
                Pill(label, view == selected, Modifier.testTag(tag).then(if (view == selected) Modifier.bringIntoViewRequester(bring) else Modifier)) {
                    if (view == PhoneView.PROGRAMMES) PhoneHomeView.showProgrammes(null) else PhoneHomeView.current = view
                }
            }
        }
        // Owner, 15 Dec: finding a channel right here, the video still playing above.
        if (onSearch != null) RoundIcon(Icons.Rounded.Search, t("Search"), "phone_channel_search", onSearch)
    }
}

/** A round 48 dp button with an icon (the touch-target minimum), outlined like the chips beside it. */
@Composable
internal fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick, modifier = Modifier.size(48.dp).border(1.dp, Tokens.Raised, CircleShape).testTag(tag),
        container = Color.Transparent, shape = CircleShape, scale = 1f,
    ) { Icon(icon, contentDescription = label, tint = Tokens.Text, modifier = Modifier.align(Alignment.Center).size(22.dp)) }
}

/** The Live screen's channel search, in place of Channels · This channel · TV guide: the field, and ✕ to close it. */
@Composable
fun ChannelSearchBar(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { app.dayiplayer.ui.player.focusSoon(field) }
    Row(Modifier.fillMaxWidth().pageBackground().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            app.dayiplayer.ui.components.TvTextField(
                "", query, onQuery, Modifier.fillMaxWidth().focusRequester(field), tag = "phone_channel_search_field", hint = t("Channel name"),
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, clearable = true, pill = true, leadingIcon = Icons.Rounded.Search,
            )
        }
        RoundIcon(Icons.Rounded.Close, t("Close"), "phone_channel_search_close", onClose)
    }
}

/** Every group one under the other, with a search at the top, in a sheet over most of the screen (report #151). */
@Composable
private fun GroupsSheet(
    entries: List<GroupEntry>, selected: Category, counts: Boolean,
    onPick: (Category) -> Unit, onSwitch: (PlaylistEntity) -> Unit, onManage: (() -> Unit)? = null,
    listsLabel: String? = null, onLists: () -> Unit = {}, closed: Set<String> = emptySet(),
    onToggleList: (PlaylistEntity) -> Unit = {}, onUnlockList: (PlaylistEntity) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    // Playlists as sections: a tap on the open one closes it, and opens it again.
    val tree = entries.any { it is GroupEntry.Header }
    var open by remember { mutableStateOf(true) }
    fun label(e: GroupEntry) = when (e) {
        is GroupEntry.Pick -> e.label
        is GroupEntry.SwitchPlaylist -> if (tree) e.playlist.name else tf("Playlist: %s", e.playlist.name)
        is GroupEntry.Header -> e.playlist?.name ?: t("All playlists")
        is GroupEntry.ListHeader -> e.playlist.name
        is GroupEntry.Find -> ""
    }
    val combined = entries.any { it is GroupEntry.ListHeader }
    // A search looks through every group, without the section titles.
    val shown = remember(entries, query, open, closed) {
        if (combined) app.dayiplayer.ui.guide.shownEntries(entries, closed, query)
        else if (query.isBlank()) (if (open) entries else app.dayiplayer.ui.guide.closeSection(entries))
        else entries.filter { it !is GroupEntry.Header && SearchText.contains(label(it), query) }
    }
    // Its own window over the whole screen: drawn in the list below the video, it covered only half the screen.
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    app.dayiplayer.ui.components.BottomSheet(onDismiss, "phone_groups_dialog") {
        Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(t("Groups"), modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
                onManage?.let { manage ->
                    FocusSurface(onClick = manage, container = Color.Transparent, shape = Tokens.SmallShape, scale = 1f, modifier = Modifier.testTag("phone_groups_manage")) {
                        Text(t("Manage groups"), modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                    }
                }
            }
            if (listsLabel != null) app.dayiplayer.ui.guide.ListsChip(listsLabel, null, "phone_lists_chip", onClick = onLists)
            app.dayiplayer.ui.components.TvTextField(
                if (combined) t("Search groups") else t("Search"), query, { query = it }, tag = "phone_groups_search",
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, imeAction = androidx.compose.ui.text.input.ImeAction.Search, clearable = true,
            )
            if (shown.isEmpty()) Text(tf("Nothing found for “%s”", query.trim()), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(shown.size) { i ->
                    val e = shown[i]
                    if (e is GroupEntry.Header && e.playlist == null) {
                        Text(label(e), modifier = Modifier.padding(start = 16.dp, top = 6.dp).testTag("phone_groups_header_all"),
                            style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                        return@items
                    }
                    val isSelected = e is GroupEntry.Pick && e.category == selected
                    val count = (e as? GroupEntry.Pick)?.count?.takeIf { counts }
                    val section = tree && query.isBlank() && e !is GroupEntry.Pick
                    if (e is GroupEntry.ListHeader) {
                        FocusSurface(
                            onClick = { if (e.locked) onUnlockList(e.playlist) else onToggleList(e.playlist) },
                            modifier = Modifier.fillMaxWidth().testTag("phone_groups_list_${e.playlist.id}"), scale = 1f,
                        ) { Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { app.dayiplayer.ui.guide.ListHeaderContent(e) } }
                        return@items
                    }
                    FocusSurface(
                        onClick = {
                            when (e) {
                                is GroupEntry.Pick -> onPick(e.category)
                                is GroupEntry.SwitchPlaylist -> onSwitch(e.playlist)
                                is GroupEntry.Header -> open = !open
                                is GroupEntry.ListHeader, is GroupEntry.Find -> Unit
                            }
                        },
                        // A section's groups sit a little in from its title.
                        modifier = Modifier.padding(start = if (tree && query.isBlank() && e is GroupEntry.Pick) 16.dp else 0.dp).fillMaxWidth()
                            .testTag(if (e is GroupEntry.Header) "phone_groups_header_${e.playlist?.id}" else "choice_${label(e)}"),
                        scale = 1f,
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label(e), modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(color = if (isSelected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.BodySize, fontWeight = if (isSelected || section) FontWeight.SemiBold else FontWeight.Normal))
                            if ((e as? GroupEntry.Pick)?.locked == true) Icon(Icons.Rounded.Lock, contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.padding(end = 8.dp).size(16.dp))
                            count?.let { Text("$it", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
                            if (isSelected) Text("  ✓", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
                            // ^ open, v closed (the others open by switching to them).
                            if (section) Icon(
                                if (e is GroupEntry.Header && open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null, tint = Tokens.TextSecondary, modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
