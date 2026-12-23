package app.dayiplayer.ui.phone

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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.SearchText
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.guide.GroupEntry
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground

enum class PhoneTab { LIVE, HOME, GUIDE, RADIO, LIBRARY, SERIES, SEARCH, SETTINGS }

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
 * Live, Guide, Radio, Movies, Series, Search and Settings, at the bottom of the screens of phones and tablets
 * ([BottomMenu]; the bar scrolls sideways when they don't fit). [upright]: the Live screen has its list under the video.
 */
@Composable
internal fun PhoneBottomBar(selected: PhoneTab, upright: Boolean) {
    val nav = LocalNavigator.current
    // On the upright Live screen, Live and TV guide only switch what is below the video.
    val onHome = upright && nav.current == Screen.Player
    // Without a playlist ("set up later") there is no Live screen to go back to.
    fun toRoot() = nav.replaceAll(if (nav.entries.first() == Screen.NoPlaylist) Screen.NoPlaylist else Screen.Player)
    val graph = app.dayiplayer.ui.LocalGraph.current
    // The guide opens below the video, which keeps playing; Settings → Language and start-up → Show the TV guide off: no tab (discussion #42).
    val guideOn by graph.settings.screenSettings.map { it.guideScreen }.collectAsState(initial = true)
    // Movies & Series: Xtream accounts that have them.
    val pid by graph.settings.screenSettings.map { it.activePlaylistId }.collectAsState(initial = null)
    val library by remember(pid) { graph.library.showsEntry(pid) }.collectAsState(initial = false)
    // Series beside Movies (report #159, sofiane): the same Movies & Series screen, on its Series tab.
    val series by remember(pid) { graph.library.shownSeriesCount(pid) }.collectAsState(initial = 0)
    // Radio was only in the TV side menu, so phones with a playlist had no way in; not for kids profiles.
    val kids by graph.profiles.kidsOn.collectAsState(initial = false)
    val showGuide = guideOn || selected == PhoneTab.GUIDE
    val homeOn by graph.settings.screenSettings.map { it.showHome }.collectAsState(initial = true)
    val showHome = homeOn || selected == PhoneTab.HOME
    val home = if (showHome) 1 else 0
    // Settings → Menus and groups: sections the viewer hides; the one on screen keeps its tab until it is left.
    val radioOn by graph.settings.screenSettings.map { it.showRadio }.collectAsState(initial = graph.settings.latest.showRadio)
    val libraryOn by graph.settings.screenSettings.map { it.showLibrary }.collectAsState(initial = graph.settings.latest.showLibrary)
    val showRadio = !kids && (radioOn || selected == PhoneTab.RADIO)
    val showLibrary = (library && libraryOn) || selected == PhoneTab.LIBRARY
    val showSeries = (series > 0 && libraryOn) || selected == PhoneTab.SERIES
    val count = 3 + home + listOf(showGuide, showLibrary, showSeries, showRadio).count { it }
    // Equal shares when they fit; otherwise at least 72 dp each and the bar scrolls, the selected tab brought into view.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().background(Tokens.Surface).testTag("phone_bottom_bar")) {
        val itemWidth = maxOf(72.dp, (maxWidth - 16.dp) / count)
        val scroll = androidx.compose.foundation.rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val selectedIndex = when (selected) {
            PhoneTab.LIVE -> 0
            PhoneTab.HOME -> 1
            PhoneTab.GUIDE -> 1 + home
            PhoneTab.RADIO -> 1 + home + (if (showGuide) 1 else 0)
            PhoneTab.LIBRARY -> 1 + home + (if (showGuide) 1 else 0) + (if (showRadio) 1 else 0)
            PhoneTab.SERIES -> 1 + home + (if (showGuide) 1 else 0) + (if (showRadio) 1 else 0) + (if (showLibrary) 1 else 0)
            PhoneTab.SEARCH -> count - 2
            PhoneTab.SETTINGS -> count - 1
        }
        LaunchedEffect(selectedIndex, itemWidth) {
            val px = with(density) { itemWidth.toPx() }
            scroll.scrollTo(maxOf(0f, (selectedIndex + 1) * px - with(density) { maxWidth.toPx() } + px / 2).toInt())
        }
        Row(Modifier.horizontalScroll(scroll).padding(horizontal = 8.dp, vertical = 6.dp)) {
            BarItem(itemWidth, Icons.Rounded.LiveTv, t("Live"), selected == PhoneTab.LIVE, "tab_live") {
                PhoneHomeView.current = PhoneView.CHANNELS
                if (!onHome) toRoot()
            }
            if (showHome) BarItem(itemWidth, Icons.Rounded.Home, t("Home"), selected == PhoneTab.HOME, "tab_home") {
                if (nav.current != Screen.Home) { toRoot(); nav.push(Screen.Home) }
            }
            if (showGuide) {
                BarItem(itemWidth, Icons.Rounded.CalendarMonth, t("TV guide"), selected == PhoneTab.GUIDE, "tab_guide") {
                    PhoneHomeView.current = PhoneView.GUIDE
                    if (!onHome && nav.current != Screen.Guide) {
                        toRoot()
                        // Held sideways the Live screen is the video alone: the guide is a screen of its own.
                        if (!upright && nav.current == Screen.Player) nav.push(Screen.Guide)
                    }
                }
            }
            if (showRadio) BarItem(itemWidth, Icons.Rounded.Radio, t("Radio"), selected == PhoneTab.RADIO, "tab_radio") {
                if (nav.current != Screen.Radio) { toRoot(); nav.push(Screen.Radio) }
            }
            if (showLibrary) {
                BarItem(itemWidth, Icons.Rounded.Movie, t("Movies"), selected == PhoneTab.LIBRARY, "tab_library") {
                    app.dayiplayer.ui.library.LibraryTab.pick(false)
                    if (nav.current != Screen.Library) { toRoot(); nav.push(Screen.Library) }
                }
            }
            if (showSeries) {
                BarItem(itemWidth, Icons.Rounded.Tv, t("Series"), selected == PhoneTab.SERIES, "tab_series") {
                    app.dayiplayer.ui.library.LibraryTab.pick(true)
                    if (nav.current != Screen.Library) { toRoot(); nav.push(Screen.Library) }
                }
            }
            // Tabs like the others (upstream 0.9.2: the bar stays on Search and Settings): lit there, and Back goes to Live.
            BarItem(itemWidth, Icons.Rounded.Search, t("Search"), selected == PhoneTab.SEARCH, "tab_search") {
                if (nav.current != Screen.Search) { toRoot(); nav.push(Screen.Search) }
            }
            BarItem(itemWidth, Icons.Rounded.Settings, t("Settings"), selected == PhoneTab.SETTINGS, "tab_settings") {
                if (nav.current != Screen.Settings) { toRoot(); nav.push(Screen.Settings) } else app.dayiplayer.ui.settings.SettingsPlace.close()
            }
        }
    }
}

// Each entry has the same width (equal shares when they fit, 72 dp minimum otherwise); a long label ends in "…".
@Composable
private fun BarItem(width: androidx.compose.ui.unit.Dp, icon: ImageVector, label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.width(width).testTag(tag), container = Color.Transparent, shape = Tokens.SmallShape, scale = 1f) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = if (selected) Tokens.Cyan else Tokens.TextSecondary, modifier = Modifier.size(24.dp))
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
        }
    }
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
) {
    val entries = if (onPlaylists != null || playlistsElsewhere) all.filter { it !is GroupEntry.SwitchPlaylist } else all
    val sheet = remember(all, sections, playlists, activeId) { if (sections) app.dayiplayer.ui.guide.groupTree(all, playlists, activeId) else all }
    val counts = app.dayiplayer.ui.player.groupCountsShown()
    val state = rememberLazyListState()
    val selectedIndex = entries.indexOfFirst { it is GroupEntry.Pick && it.category == selected }
    // Report #156: Compose can throw "entered drag with non-zero pending scroll" here; the row just stays where it is.
    LaunchedEffect(selectedIndex) { if (selectedIndex > 0) runCatching { state.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0)) } }
    var listOpen by remember { mutableStateOf(false) }
    // Beside the row, not in it: the phone's sheet is drawn in the layout, and inside the row it would be squeezed to nothing.
    val nav = LocalNavigator.current
    if (listOpen) GroupsSheet(
        sheet, selected, counts, { listOpen = false; onPick(it) }, { listOpen = false; onSwitch(it) },
        // Reddit (opolanin26): rearranging them is a tap away (Manage groups → Reorder groups).
        onManage = activeId?.let { id -> { listOpen = false; nav.push(Screen.ManageGroups(id)) } },
    ) { listOpen = false }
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
                    is GroupEntry.Pick -> e.label + (e.count?.takeIf { counts }?.let { "  $it" } ?: "")
                    is GroupEntry.SwitchPlaylist -> tf("Playlist: %s", e.playlist.name)
                    is GroupEntry.Header -> e.playlist?.name ?: t("All playlists") // sections are only in the sheet
                }
                Pill(label, isSelected) { when (e) { is GroupEntry.Pick -> onPick(e.category); is GroupEntry.SwitchPlaylist -> onSwitch(e.playlist); is GroupEntry.Header -> Unit } }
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
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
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
    onPick: (Category) -> Unit, onSwitch: (PlaylistEntity) -> Unit, onManage: (() -> Unit)? = null, onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    // Playlists as sections: a tap on the open one closes it, and opens it again.
    val tree = entries.any { it is GroupEntry.Header }
    var open by remember { mutableStateOf(true) }
    fun label(e: GroupEntry) = when (e) {
        is GroupEntry.Pick -> e.label
        is GroupEntry.SwitchPlaylist -> if (tree) e.playlist.name else tf("Playlist: %s", e.playlist.name)
        is GroupEntry.Header -> e.playlist?.name ?: t("All playlists")
    }
    // A search looks through every group, without the section titles.
    val shown = remember(entries, query, open) {
        if (query.isBlank()) (if (open) entries else app.dayiplayer.ui.guide.closeSection(entries))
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
            app.dayiplayer.ui.components.TvTextField(
                t("Search"), query, { query = it }, tag = "phone_groups_search",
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
                    FocusSurface(
                        onClick = {
                            when (e) {
                                is GroupEntry.Pick -> onPick(e.category)
                                is GroupEntry.SwitchPlaylist -> onSwitch(e.playlist)
                                is GroupEntry.Header -> open = !open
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
