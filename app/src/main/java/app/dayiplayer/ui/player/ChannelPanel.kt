package app.dayiplayer.ui.player

import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.RoundedCornerShape
import app.dayiplayer.ui.components.ListFocusRoom
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.History
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.data.Category
import app.dayiplayer.data.NowNext
import app.dayiplayer.data.db.CategoryRow
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.HoldStepper
import app.dayiplayer.ui.components.ProgressLine
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.progressOf
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.components.RemoteImage
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf

sealed interface RailEntry {
    data object Search : RailEntry
    data object Sports : RailEntry
    data class Pick(val category: Category, val label: String, val count: Int?, val locked: Boolean = false) : RailEntry
    /** The button on top that chooses whose playlists' groups are listed. */
    data class Lists(val label: String) : RailEntry
    /** A playlist's title among several listed together ([railCombined]): OK folds it, or asks for the PIN. */
    data class ListHeader(val header: app.dayiplayer.ui.guide.GroupEntry.ListHeader) : RailEntry
    data class SwitchPlaylist(val playlist: PlaylistEntity) : RailEntry
    /** A section's title in [railTree]: "All playlists" (null), or the playlist in use, which OK closes and opens again. */
    data class Header(val playlist: PlaylistEntity?) : RailEntry
    data object Settings : RailEntry
}

fun railEntries(
    groups: List<CategoryRow>,
    playlists: List<PlaylistEntity>,
    activeId: Long?,
    custom: List<app.dayiplayer.data.db.CustomGroupEntity> = emptyList(),
    showAll: Boolean = true,
    showFavorites: Boolean = true,
    showRecent: Boolean = true,
    /** The playlist has a guide, or scores are on: Sports is offered. */
    sports: Boolean = false,
    favoritesOnly: Boolean = false,
    showCatchup: Boolean = false,
    allPlaylistsChannels: Boolean = false,
): List<RailEntry> = buildList {
    add(RailEntry.Search)
    if (sports) add(RailEntry.Sports)
    if (showAll && !favoritesOnly) add(RailEntry.Pick(Category.All, t("All channels"), groups.sumOf { it.count }.takeIf { it > 0 }))
    if (allPlaylistsChannels && !favoritesOnly && playlists.count { it.enabled } > 1) add(RailEntry.Pick(Category.AllChannels, t("All channels in all playlists"), null))
    if (showFavorites || favoritesOnly) add(RailEntry.Pick(Category.Favorites, t("Favorites"), null))
    if ((showFavorites || favoritesOnly) && playlists.count { it.enabled } > 1) add(RailEntry.Pick(Category.AllFavorites, t("Global favorites"), null))
    if (!favoritesOnly) {
        if (showRecent) add(RailEntry.Pick(Category.Recent, t("Recent"), null))
        if (showRecent && playlists.count { it.enabled } > 1) add(RailEntry.Pick(Category.AllRecent, t("Recent from all playlists"), null))
        if (showCatchup) add(RailEntry.Pick(Category.CatchUp, t("Catch-up"), null))
        custom.forEach { add(RailEntry.Pick(Category.Custom(it.id, it.name), it.name, null)) }
        groups.forEach { g -> g.name?.let { add(RailEntry.Pick(Category.Group(it), g.shownName ?: it, g.count)) } }
    }
    playlists.filter { it.id != activeId && it.enabled }.forEach { add(RailEntry.SwitchPlaylist(it)) }
    add(RailEntry.Settings)
}

/** The player's list as playlist sections ([app.dayiplayer.ui.guide.groupTree]): Search and Sports first, Settings last. */
fun railTree(flat: List<RailEntry>, playlists: List<PlaylistEntity>, activeId: Long?): List<RailEntry> {
    val middle = flat.filter { it is RailEntry.Pick || it is RailEntry.SwitchPlaylist }
    val sections = app.dayiplayer.ui.guide.playlistSections(
        middle, playlists, activeId,
        shared = { it is RailEntry.Pick && app.dayiplayer.ui.guide.isAllPlaylists(it.category) },
        own = { it is RailEntry.Pick && !app.dayiplayer.ui.guide.isAllPlaylists(it.category) },
        header = { RailEntry.Header(it) }, other = { RailEntry.SwitchPlaylist(it) },
    )
    if (sections === middle) return flat
    return flat.filter { it == RailEntry.Search || it == RailEntry.Sports } + sections + flat.filter { it == RailEntry.Settings }
}

/** Several playlists' groups in one list, as [app.dayiplayer.ui.guide.combinedEntries] makes it for the guide. */
fun railCombined(flat: List<RailEntry>, lists: List<app.dayiplayer.ui.guide.LiveList>, activeId: Long?, lockedGroups: Set<String> = emptySet()): List<RailEntry> {
    val groups = app.dayiplayer.ui.guide.combinedEntries(emptyList(), lists, activeId, lockedGroups).map { e ->
        when (e) {
            is app.dayiplayer.ui.guide.GroupEntry.ListHeader -> RailEntry.ListHeader(e)
            else -> (e as app.dayiplayer.ui.guide.GroupEntry.Pick).let { RailEntry.Pick(it.category, it.label, it.count, it.locked) }
        }
    }
    val own = flat.filter { it != RailEntry.Settings && it !is RailEntry.SwitchPlaylist && !(it is RailEntry.Pick && it.category is Category.Group) }
    val others = flat.filter { e -> e is RailEntry.SwitchPlaylist && lists.none { it.playlist.id == e.playlist.id } }
    return own + groups + others + flat.filter { it == RailEntry.Settings }
}

/** [entries] as listed: a closed playlist's groups are left out, and each title says whether it is open. */
fun shownRail(entries: List<RailEntry>, closed: Set<String>): List<RailEntry> {
    var open = true
    return entries.mapNotNull { e ->
        when {
            e is RailEntry.ListHeader -> {
                open = !e.header.locked && e.header.playlist.id.toString() !in closed
                RailEntry.ListHeader(e.header.copy(open = open))
            }
            e is RailEntry.Pick && e.category is Category.Group -> e.takeIf { open }
            else -> { open = true; e }
        }
    }
}

fun closeRailSection(entries: List<RailEntry>): List<RailEntry> =
    app.dayiplayer.ui.guide.closedSection(entries, { it is RailEntry.Header && it.playlist != null }, { it is RailEntry.Pick })

fun categoryLabel(c: Category) = when (c) {
    Category.All -> t("All channels")
    Category.Favorites -> t("Favorites")
    Category.AllFavorites -> t("Global favorites")
    Category.AllChannels -> t("All channels in all playlists")
    Category.AllRecent -> t("Recent from all playlists")
    Category.Recent -> t("Recent")
    Category.CatchUp -> t("Catch-up")
    is Category.Group -> c.name
    is Category.Custom -> c.name
}

/**
 * Channel list over the left of the video, with an optional categories rail and a details card
 * for the focused channel (programme image, times, description and what's next).
 */
@OptIn(FlowPreview::class)
@Composable
fun ChannelPanel(
    channels: LazyPagingItems<ChannelEntity>,
    category: Category,
    current: ChannelEntity?,
    categoriesFocused: Boolean,
    railEntries: List<RailEntry>,
    favorites: Set<String>,
    nowNext: Map<String, NowNext>,
    showNumbers: Boolean,
    /** Number the rows 1, 2, 3… instead of the channels' own numbers ("Number favorites", in Favorites). */
    numberFromOne: Boolean = false,
    showProgramme: Boolean,
    showDescription: Boolean,
    initialIndex: Int,
    requestNowNext: (Collection<String>) -> Unit,
    onTune: (ChannelEntity) -> Unit,
    onRowMenu: (ChannelEntity) -> Unit = {},
    /** Hold OK on a group in the categories (GitHub #14: its rename / hide / lock menu). */
    onGroupMenu: (Category) -> Unit = {},
    autoplayDelaySec: Int = 0,
    onAutoplay: (ChannelEntity) -> Unit = {},
    onRail: (RailEntry) -> Unit,
    onOpenRail: () -> Unit,
    onCloseRail: () -> Unit,
    onBrowse: (Category) -> Unit = {},
    /** Raised by one when the channel menu closes: the row highlighted last (the one held) gets the focus back. */
    refocus: Int = 0,
    /** Raised by one when the playlists' choice closes: the categories' top button gets the focus back. */
    railRefocus: Int = 0,
    /** "Loop lists": a single Down on the last row goes to the first, Up on the first to the last. */
    wrap: Boolean = false,
    /** "Left goes back to aired programmes": on such a channel Left opens [onArchive], a held Left the groups. */
    hasArchive: (ChannelEntity) -> Boolean = { false },
    onArchive: (ChannelEntity) -> Unit = {},
    /** GitHub #83, #84 (TV): the focused channel's programmes beside the list; Right goes into them, OK [onProgramme]. */
    programmes: Boolean = false,
    /** Discussion #131: the focused channel's details card beside the list; off with [programmes] off = the list alone. */
    details: Boolean = true,
    /** An aired programme the channel's archive still has. */
    playable: (ChannelEntity, app.dayiplayer.data.db.ProgrammeEntity) -> Boolean = { _, _ -> false },
    onProgramme: (ChannelEntity, app.dayiplayer.data.db.ProgrammeEntity) -> Unit = { _, _ -> },
    /** "Preview in the channel list" (the video in a window at the top right): the programme's description goes under it. */
    descriptionUnderVideo: Boolean = false,
    /** Playlist id → its tag, in lists that mix playlists. */
) {
    val programmeFocus = remember { FocusRequester() }
    // The programme the programmes column describes, for the space under the video window (discussion #121).
    var about by remember { mutableStateOf<app.dayiplayer.data.db.ProgrammeEntity?>(null) }
    val leftPress = remember { app.dayiplayer.ui.components.LongPressDetector() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (initialIndex - 3).coerceAtLeast(0))
    val rowFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf<ChannelEntity?>(current) }
    // Phones and tablets under a finger: the channel whose programmes were asked for, without tuning to it.
    var picked by remember(category) { mutableStateOf<ChannelEntity?>(null) }
    val formFactor = app.dayiplayer.ui.LocalFormFactor.current
    val touch = formFactor != app.dayiplayer.ui.FormFactor.TV &&
        androidx.compose.ui.platform.LocalInputModeManager.current.inputMode == androidx.compose.ui.input.InputMode.Touch
    // Each row's focus handle, to give the focus back to the row the channel menu was opened on.
    val rowHandles = remember(category) { HashMap<Long, FocusRequester>() }
    val now = rememberNow()
    val focusManager = LocalFocusManager.current
    // Autoplay: the channel you rest on starts playing after a short pause.
    LaunchedEffect(focused?.stableKey, autoplayDelaySec) {
        val f = focused ?: return@LaunchedEffect
        if (autoplayDelaySec <= 0 || categoriesFocused) return@LaunchedEffect
        delay(autoplayDelaySec * 1_000L)
        onAutoplay(f)
    }
    fun pageRows() = (listState.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)

    // Holding Up/Down steps on its own (faster the longer it is held): the remote's own repeats
    // arrive unevenly and every one restarts the focus scroll, which reads as stuttering.
    val holdScope = rememberCoroutineScope()
    // Loop lists (Reddit, a viewer's email): only the press itself wraps; a hold stops at the end as before.
    var focusedIndex by remember { mutableStateOf(-1) }
    val firstStep = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    /** The row that has the focus this moment; -1 while none has. */
    var rowInFocus by remember { mutableStateOf(-1) }
    val wrapping = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    // Reddit (Djjubee), Up on the first channel: the last rows load late, and once they are in, the list builds the row again
    // and its focus falls to the video behind (requestFocus() says neither, Compose 1.11). Asked until the row keeps it, or
    // the viewer presses the next key.
    fun wrapTo(index: Int) {
        wrapping[0]?.cancel()
        wrapping[0] = holdScope.launch {
            listState.scrollToItem(index)
            var kept = 0
            repeat(180) {
                // The list can reload meanwhile (report 452: 40 rows left of 9 671); peek past its end throws.
                if (index >= channels.itemCount) return@launch
                if (rowInFocus == index) {
                    if (++kept >= 40) return@launch
                } else {
                    kept = 0
                    channels.peek(index)?.id?.let { id -> runCatching { rowHandles.getOrPut(id) { FocusRequester() }.requestFocus() } }
                }
                delay(16)
            }
        }
    }
    LaunchedEffect(refocus) {
        if (refocus <= 0) return@LaunchedEffect
        val held = focused
        val at = focusedIndex
        focusSoon(held?.let { rowHandles[it.id] } ?: rowFocus)
        // The held row may have just left the list (Hide channel; Reddit, Tokyotree: Up/Down then started at the top): the
        // channel now in its place takes the focus.
        if (held == null || at < 0) return@LaunchedEffect
        val gone = kotlinx.coroutines.withTimeoutOrNull(2_000) {
            androidx.compose.runtime.snapshotFlow { channels.itemCount > 0 && channels.peek(at.coerceAtMost(channels.itemCount - 1))?.id.let { it != null && it != held.id } }
                .first { it }
        }
        if (gone == true) wrapTo(at.coerceAtMost(channels.itemCount - 1))
    }
    val hold = remember(wrap, channels, rowHandles) { HoldStepper { delta ->
        val first = firstStep.getAndSet(false)
        val last = channels.itemCount - 1
        when {
            last > 0 && delta > 0 && focusedIndex == last -> if (wrap && first) wrapTo(0)
            last > 0 && delta < 0 && focusedIndex == 0 -> if (wrap && first) wrapTo(last)
            else -> focusManager.moveFocus(if (delta < 0) FocusDirection.Up else FocusDirection.Down)
        }
    } }
    androidx.compose.runtime.DisposableEffect(hold) { onDispose { hold.stop() } }

    LaunchedEffect(listState, channels) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.index } }
            .debounce(120)
            // The list may have shrunk (category switch) since these indices were measured.
            .collect { indices -> requestNowNext(indices.filter { it < channels.itemCount }.mapNotNull { i -> channels.peek(i)?.epgRef }) }
    }
    // Deep in a long category the target row is a placeholder at first: focus it once it has loaded.
    val targetLoaded by remember(channels, initialIndex) {
        derivedStateOf { initialIndex < channels.itemCount && channels.peek(initialIndex) != null }
    }
    // Another group (or the start row moved): bring the start row on screen so it can take the focus.
    LaunchedEffect(category, initialIndex) {
        listState.scrollToItem((initialIndex - 3).coerceAtLeast(0))
    }
    // An empty group (Catch-up without archives, Favorites before the first one) has no row to focus: its message takes
    // the focus so Left and OK still lead back to the groups (Reddit: an empty group kept the remote stuck).
    val emptyFocus = remember { FocusRequester() }
    // DeepListTest: the list opens before its rows load. Taken for an empty group, the message got the focus, and when the
    // rows came it fell to the first one on screen, 4 above the playing channel. The message waits until loading is over,
    // and the start row is asked again (requestFocus() doesn't throw for a row not laid out yet, Compose 1.11) until a row
    // has the focus; then it stops, so a viewer already moving isn't pulled back.
    LaunchedEffect(categoriesFocused, initialIndex, channels) {
        if (categoriesFocused) return@LaunchedEffect
        repeat(120) {
            val loading = channels.loadState.refresh is androidx.paging.LoadState.Loading
            when {
                channels.itemCount > 0 -> runCatching { rowFocus.requestFocus() }
                !loading -> { runCatching { emptyFocus.requestFocus() }; return@LaunchedEffect }
            }
            delay(16)
            if (focusedIndex >= 0) return@LaunchedEffect
        }
    }

    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val screenWidth = screen.screenWidthDp.dp
    // A phone held sideways (and a small tablet): narrower columns, and too low for a description under the programmes.
    val narrow = formFactor != app.dayiplayer.ui.FormFactor.TV && screenWidth < 900.dp
    val low = formFactor != app.dayiplayer.ui.FormFactor.TV && screen.screenHeightDp < 480
    val listWidth = if (descriptionUnderVideo || narrow) PreviewLayout.channelsWidth(screenWidth) else 400.dp
    val programmesWidth = when {
        descriptionUnderVideo -> PreviewLayout.programmesWidth(screenWidth)
        // Too narrow for a description beside them: the programmes take what the channels leave.
        narrow -> (screenWidth * 0.36f).coerceIn(240.dp, 360.dp).let { if (screenWidth - listWidth - it < 200.dp) minOf(screenWidth - listWidth, 360.dp) else it }
        else -> 360.dp
    }
    Row(Modifier.fillMaxSize()) {
        if (categoriesFocused) CategoriesRail(railEntries, category, onRail, onCloseRail, onBrowse, onGroupMenu, railRefocus)
        Column(
            Modifier
                .width(listWidth)
                .fillMaxHeight()
                .background(panelBackground())
                .padding(top = 24.dp, start = 16.dp, end = 12.dp)
                .testTag("channel_panel"),
        ) {
            // GitHub #79: a car screen gets this layout without a remote; tapping the group's name opens the groups, as Left does.
            Row(
                Modifier.padding(start = 4.dp, bottom = 10.dp).testTag("channel_panel_title")
                    .pointerInput(onOpenRail) { detectTapGestures { onOpenRail() } },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (formFactor != app.dayiplayer.ui.FormFactor.TV) {
                    androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = t("Groups"), tint = Tokens.Cyan, modifier = Modifier.size(24.dp))
                }
                Box(Modifier.size(38.dp).background(Tokens.Cyan.copy(alpha = 0.16f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    androidx.tv.material3.Icon(app.dayiplayer.ui.guide.groupIcon(category), contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(20.dp))
                }
                NameText(
                    categoryLabel(category), twoLines = app.dayiplayer.ui.theme.ThemeState.twoLineGroups, scroll = true, modifier = Modifier.weight(1f, fill = false),
                    style = TextStyle(color = Tokens.Text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp),
                )
                if (channels.itemCount > 0 && groupCountsShown()) Text(
                    "${channels.itemCount}", modifier = Modifier.background(Tokens.Raised, Tokens.PillShape).padding(horizontal = 9.dp, vertical = 2.dp),
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold),
                )
            }
            if (channels.itemCount == 0) {
                var emptyFocused by remember { mutableStateOf(false) }
                Column(
                    Modifier.padding(4.dp).fillMaxWidth()
                        .background(Tokens.Surface, RoundedCornerShape(16.dp))
                        .then(if (emptyFocused) Modifier.border(2.dp, Tokens.Cyan, RoundedCornerShape(16.dp)) else Modifier)
                        .padding(16.dp)
                        .testTag("channel_panel_empty").focusRequester(emptyFocus)
                        .onFocusChanged { emptyFocused = it.isFocused }
                        .onPreviewKeyEvent { e ->
                            val back = e.key == Key.DirectionLeft || e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                            if (back && e.type == KeyEventType.KeyDown) onOpenRail()
                            back
                        }
                        .focusable(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(t("No channels here yet"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                    // How a group like this fills up.
                    if (category == Category.Favorites || category == Category.AllFavorites) {
                        Text(t("Hold OK on a channel and choose Add to Favorites."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    }
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) wrapping[0]?.cancel()
                        val archived = focused?.takeIf { e.key == Key.DirectionLeft && hasArchive(it) }
                        if (archived != null) {
                            when (leftPress.onKey(e.nativeKeyEvent)) {
                                app.dayiplayer.ui.components.KeyAction.Short -> onArchive(archived)
                                app.dayiplayer.ui.components.KeyAction.Long -> onOpenRail()
                                app.dayiplayer.ui.components.KeyAction.None -> Unit
                            }
                            return@onPreviewKeyEvent true
                        }
                        when (e.type) {
                            // Release stops the hold (the hold below is what moves the focus).
                            KeyEventType.KeyUp -> when (e.key) {
                                Key.DirectionUp, Key.DirectionDown -> { hold.stop(); true }
                                else -> false
                            }
                            KeyEventType.KeyDown -> when (e.key) {
                                Key.DirectionLeft -> { onOpenRail(); true }
                                // Into the focused channel's programmes (as soon as they're listed); a channel without a guide: Right goes on as before.
                                Key.DirectionRight -> (programmes && focused?.epgRef != null).also { if (it) holdScope.launch { focusSoon(programmeFocus) } }
                                Key.DirectionUp, Key.DirectionDown -> {
                                    val delta = if (e.key == Key.DirectionUp) -1 else 1
                                    if (e.nativeKeyEvent.repeatCount == 0) { firstStep.set(true); hold.start(delta, holdScope) }
                                    true
                                }
                                // A page at a time: CH±, Pg± and RW/FF move the focus by one screen of rows.
                                Key.PageDown, Key.ChannelDown, Key.MediaFastForward -> { repeat(pageRows()) { focusManager.moveFocus(FocusDirection.Down) }; true }
                                Key.PageUp, Key.ChannelUp, Key.MediaRewind -> { repeat(pageRows()) { focusManager.moveFocus(FocusDirection.Up) }; true }
                                else -> false
                            }
                            else -> false
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 8.dp, bottom = 40.dp), // top: room for the first row's ring
            ) {
                items(count = channels.itemCount, key = channels.itemKey { it.id }, contentType = { "channel" }) { index ->
                    val channel = channels[index]
                    // The row the list starts on: the playing channel's place in this group, or the first row.
                    // (Keyed on the playing channel only, a group without it had no focusable row at all.)
                    val isTarget = index == initialIndex
                    val playingThis = channel != null && channel.stableKey == current?.stableKey && channel.playlistId == current?.playlistId
                    ChannelRow(
                        channel = channel,
                        isPlaying = playingThis,
                        isFavorite = channel != null && channel.stableKey in favorites,
                        info = if (showProgramme) channel?.epgRef?.let(nowNext::get) else null,
                        now = now,
                        showNumber = showNumbers,
                        number = if (numberFromOne) index + 1 else null,
                        // Under a finger no focus follows the rows: the › (or the logo) chooses whose programmes are shown.
                        onLogoClick = if (touch && programmes && channel != null) ({ picked = channel }) else null,
                        compact = touch && programmes && listWidth < 320.dp,
                        modifier = (if (isTarget) Modifier.focusRequester(rowFocus) else Modifier)
                            .then(if (touch && channel != null && picked?.id == channel.id && !playingThis) Modifier.border(1.dp, Tokens.Outline, RoundedCornerShape(14.dp)) else Modifier)
                            .then(if (channel != null) Modifier.focusRequester(rowHandles.getOrPut(channel.id) { FocusRequester() }) else Modifier)
                            .onFocusChanged {
                                if (it.isFocused) rowInFocus = index else if (rowInFocus == index) rowInFocus = -1
                                if (it.isFocused && channel != null) { focused = channel; picked = null; focusedIndex = index }
                            },
                        onClick = { channel?.let { if (touch) picked = it; onTune(it) } },
                        onLongClick = { channel?.let(onRowMenu) },
                    )
                }
            }
        }
        if (!categoriesFocused) (picked.takeIf { touch } ?: focused)?.let { ch ->
            if (programmes && ch.epgRef != null) {
                ProgrammeColumn(
                    ch, now, programmeFocus, showDescription && !descriptionUnderVideo && !low, { playable(ch, it) }, { onProgramme(ch, it) },
                    onLeft = { runCatching { rowHandles[ch.id]?.requestFocus() } },
                    onAbout = { about = it },
                    width = programmesWidth,
                    touch = touch,
                )
                // On a low screen the description goes beside the programmes, where there's room for it.
                val beside = low && screenWidth - listWidth - programmesWidth >= 200.dp
                if (showDescription && (descriptionUnderVideo || beside)) DescriptionUnderVideo(about, video = descriptionUnderVideo)
            } else if (details) DetailsCard(ch, ch.epgRef?.let(nowNext::get), now, showDescription, Modifier.weight(1f))
        }
    }
}

/**
 * The channel list with the preview window, as shares of the screen's width (discussion #121's sketch, GitHub #127): the
 * channels, the programmes, then the whole video window with the description under it, both as wide as that third column.
 * With fixed widths a 960 dp TV left the third column 200 dp: the programmes hid most of the video, the description was a strip.
 */
/** A popup laid from the window's corner, whatever it was opened from. */
private object WholeScreen : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize,
    ) = androidx.compose.ui.unit.IntOffset.Zero
}

internal object PreviewLayout {
    const val CHANNELS = 0.31f
    const val PROGRAMMES = 0.28f

    /**
     * The channels' share of the screen, but never too narrow to read a name: a phone held sideways (640 dp) gave the
     * list 198 dp, 90 of them left for the name. A 960 dp TV's share is about this much already.
     */
    fun channelsWidth(screenWidth: androidx.compose.ui.unit.Dp) = maxOf(screenWidth * CHANNELS, 296.dp)

    /** A small phone has no room for two lists and the window: there the video stays full screen behind them. */
    fun fits(screenWidth: androidx.compose.ui.unit.Dp, programmes: Boolean) = !programmes || screenWidth >= 720.dp

    /** Upright (fullscreen that stays upright) a phone has no room for programmes beside the channels at all. */
    fun roomForProgrammes(screenWidth: androidx.compose.ui.unit.Dp) = screenWidth >= 496.dp

    /** The programmes' share, but on a phone wide enough for a time and a title. */
    fun programmesWidth(screenWidth: androidx.compose.ui.unit.Dp) = maxOf(screenWidth * PROGRAMMES, 200.dp)

    /** The video window (16:9) and the description under it: what the two lists leave, less a margin each side. */
    fun videoWidth(screenWidth: androidx.compose.ui.unit.Dp) =
        screenWidth - channelsWidth(screenWidth) - programmesWidth(screenWidth) - Tokens.SafeMargin * 2
}

/**
 * Discussion #121 (puxxi2003): with the video in its window at the top right, the space under it was empty while the
 * description had four lines at the bottom of the programmes. Window and description are [PreviewLayout.videoWidth] wide.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.DescriptionUnderVideo(p: app.dayiplayer.data.db.ProgrammeEntity?, video: Boolean = true) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
        val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
        // Without the video window: at the bottom right, over the video.
        val width = if (video) PreviewLayout.videoWidth(screenWidth) else 360.dp
        val top = if (video) Tokens.SafeMargin + width * 9f / 16f + 16.dp else Tokens.SafeMargin
        val text = p?.description ?: return@BoxWithConstraints
        Column(
            Modifier.align(if (video) Alignment.TopEnd else Alignment.BottomEnd).padding(top = top, end = Tokens.SafeMargin, bottom = Tokens.SafeMargin)
                .width(minOf(maxWidth - Tokens.SafeMargin, width))
                .background(panelBackground(), RoundedCornerShape(16.dp)).padding(18.dp).testTag("channel_programme_about_wide"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(p.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
            Text("${formatTime(p.startMs)} – ${formatTime(p.stopMs)}" + (p.episode?.let { "  ·  $it" } ?: ""), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            Text(text, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, lineHeight = 18.sp))
        }
    }
}

/**
 * GitHub #83 (just this channel's programmes) and #84 (selivanoff2009: the archive beside the list, no extra screen): the
 * focused channel's programmes, the aired ones its archive still has above the one on now, the day's later ones below.
 * Left or Back returns to the channel; the focused programme's description shows at the bottom.
 */
@Composable
private fun ProgrammeColumn(
    channel: ChannelEntity, now: Long, entry: FocusRequester, showDescription: Boolean,
    playable: (app.dayiplayer.data.db.ProgrammeEntity) -> Boolean, onPick: (app.dayiplayer.data.db.ProgrammeEntity) -> Unit, onLeft: () -> Unit,
    /** The programme described (the focused one, else the one on now), for a description shown elsewhere. */
    onAbout: (app.dayiplayer.data.db.ProgrammeEntity?) -> Unit = {},
    width: androidx.compose.ui.unit.Dp = 360.dp,
    /** Under a finger: holding a programme shows its whole description, as Right does on a remote. */
    touch: Boolean = false,
) {
    val graph = app.dayiplayer.ui.LocalGraph.current
    val archive = app.dayiplayer.core.catchup.Catchup.supported(channel.catchupType, channel.catchupSource)
    // Emptied only for another channel: the reload every 5 minutes keeps the rows (and the focus on one of them).
    var list by remember(channel.epgRef) { mutableStateOf(emptyList<app.dayiplayer.data.db.ProgrammeEntity>()) }
    LaunchedEffect(channel.epgRef, now / 300_000) {
        val ref = channel.epgRef ?: return@LaunchedEffect
        delay(250) // held Up/Down in the channels: only the row the focus rests on asks the guide
        val back = if (archive) (channel.catchupDays?.takeIf { it > 0 } ?: app.dayiplayer.core.catchup.Catchup.DEFAULT_DAYS).coerceAtMost(7) * 86_400_000L else 0L
        list = graph.db.epg().programmesFor(listOf(ref), now - back, now + 24 * 3_600_000L)
    }
    // GitHub #153: while an archived programme of this channel plays, the list starts on it, not on what's live.
    val playing by graph.player.current.collectAsState()
    val catchup by graph.player.catchup.collectAsState()
    val from = catchup?.startMs?.takeIf { playing?.playlistId == channel.playlistId && playing?.stableKey == channel.stableKey } ?: now
    val nowIndex = list.indexOfFirst { it.stopMs > from }.coerceAtLeast(0)
    val state = rememberLazyListState()
    // Brought to what's on now once per channel, not at every reload (the viewer may have scrolled).
    LaunchedEffect(channel.epgRef, list.isNotEmpty()) { if (list.isNotEmpty()) state.scrollToItem((nowIndex - 2).coerceAtLeast(0)) }
    var shown by remember(channel.id) { mutableStateOf<app.dayiplayer.data.db.ProgrammeEntity?>(null) }
    var details by remember(channel.id) { mutableStateOf<app.dayiplayer.data.db.ProgrammeEntity?>(null) }
    // Its own window over the whole screen: Back closes it, and the programme keeps the focus for when it does.
    details?.let { p ->
        androidx.compose.ui.window.Popup(
            popupPositionProvider = WholeScreen, onDismissRequest = { details = null },
            properties = androidx.compose.ui.window.PopupProperties(focusable = true),
        ) { app.dayiplayer.ui.guide.ProgrammeDetailsDialog(p, p.startMs, p.stopMs) { details = null } }
    }
    // Back returns to the channel. (The system takes the Back key before the screen sees it, so a key handler can't.)
    var focusedHere by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = focusedHere) { onLeft() }
    Column(
        Modifier.width(width).fillMaxHeight().background(panelBackground())
            // A thin line between the channels and this channel's programmes.
            .drawBehind { drawLine(Tokens.Outline, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(0f, size.height), 1.dp.toPx()) }
            .padding(top = 24.dp, start = 12.dp, end = 16.dp, bottom = 16.dp)
            .onFocusChanged { focusedHere = it.hasFocus }
            // A tap between the rows isn't a tap on the video, which closes the list.
            .pointerInput(Unit) { detectTapGestures { } }
            .testTag("channel_programmes"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.padding(start = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            app.dayiplayer.ui.components.ChannelLogo(channel, 38.dp)
            app.dayiplayer.ui.components.MarkedName(channel.playlistId) { m -> NameText(channel.name, twoLines = app.dayiplayer.ui.theme.ThemeState.twoLineNames, scroll = true, modifier = m, style = TextStyle(color = Tokens.Text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)) }
        }
        if (list.isEmpty()) Text(t("No programme information"), modifier = Modifier.padding(start = 8.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        LazyColumn(
            state = state,
            modifier = Modifier.weight(1f).onPreviewKeyEvent { e ->
                when {
                    e.key == Key.DirectionLeft -> { if (e.type == KeyEventType.KeyDown) onLeft(); true }
                    // GitHub #127 (selivanoff2009): Right shows the programme's whole description.
                    e.key == Key.DirectionRight -> { if (e.type == KeyEventType.KeyDown) shown?.let { details = it }; true }
                    else -> false
                }
            },
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = ListFocusRoom,
        ) {
            itemsIndexed(list, key = { _, p -> p.id }) { i, p ->
                val aired = p.stopMs <= now
                val onNow = p.startMs <= now && now < p.stopMs
                val canPlay = aired && playable(p)
                // A new day starts a little heading.
                val day = app.dayiplayer.ui.guide.dayLabel(p.startMs, now)
                if (i == 0 || app.dayiplayer.ui.guide.dayLabel(list[i - 1].startMs, now) != day) {
                    Text(day, modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
                }
                FocusSurface(
                    onClick = { onPick(p) },
                    onLongClick = if (touch) ({ details = p }) else null,
                    modifier = (if (i == nowIndex) Modifier.focusRequester(entry) else Modifier).fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) shown = p }
                        .testTag(if (onNow) "channel_programme_now" else if (canPlay) "channel_programme_archive" else "channel_programme"),
                    // The one on now stands out even without the focus.
                    container = if (onNow) Tokens.Cyan.copy(alpha = 0.12f).compositeOver(Tokens.Background) else androidx.compose.ui.graphics.Color.Transparent,
                    shape = RoundedCornerShape(12.dp), scale = 1.02f,
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(formatTime(p.startMs), modifier = Modifier.widthIn(min = 58.dp), maxLines = 1, style = TextStyle(color = if (onNow) Tokens.Cyan else Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                            Text(
                                p.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(color = when { onNow -> Tokens.Cyan; aired && !canPlay -> Tokens.TextSecondary; else -> Tokens.Text }, fontSize = Tokens.BodySize, fontWeight = if (onNow) FontWeight.SemiBold else FontWeight.Normal),
                            )
                            if (p.isNew) app.dayiplayer.ui.components.NewBadge()
                            // The archive has it: OK plays it.
                            if (canPlay) androidx.tv.material3.Icon(androidx.compose.material.icons.Icons.Rounded.History, contentDescription = t("Catch-up"), tint = Tokens.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                        if (onNow) ProgressLine(progressOf(p.startMs, p.stopMs, now), height = 2.dp)
                    }
                }
            }
        }
        // What the focused programme is about (or the one on now's, until the focus comes here).
        val about = shown ?: list.getOrNull(nowIndex)
        LaunchedEffect(about) { onAbout(about) }
        val aboutText = about?.description
        if (showDescription && about != null && aboutText != null) aboutText.let {
            Column(Modifier.fillMaxWidth().background(Tokens.Surface, RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(about.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
                Text(it, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("channel_programme_about"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, lineHeight = 17.sp))
            }
        }
    }
}

@Composable
internal fun ChannelRow(
    channel: ChannelEntity?,
    isPlaying: Boolean,
    isFavorite: Boolean,
    info: NowNext?,
    now: Long,
    showNumber: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    /** Shown instead of the channel's own number (favourites counted from 1). */
    number: Int? = null,
    onLongClick: () -> Unit = {},
    /** Touch screens: a tap on the logo (instead of the row) shows the channel's programmes. */
    onLogoClick: (() -> Unit)? = null,
    /** The narrow list beside the programmes: less room for the number and the ›, more for the name. */
    compact: Boolean = false,
    /** Which playlist the channel is of, where several are listed together. */
) {
    // Phones and tablets (GitHub #145, trmdi): the playing row is tinted instead of outlined, other rows' progress is grey,
    // and a › at the end opens the programmes as the logo does.
    val touch = onLogoClick != null
    FocusSurface(
        onClick = onClick, onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().height(64.dp).then(if (isPlaying && !touch) Modifier.border(1.5.dp, Tokens.LiveSoft, RoundedCornerShape(14.dp)) else Modifier),
        container = if (isPlaying && touch) Tokens.Selected else androidx.compose.ui.graphics.Color.Transparent, shape = RoundedCornerShape(14.dp), scale = 1.02f,
    ) {
        if (channel == null) return@FocusSurface
        Row(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp)) {
            if (showNumber) {
                Text("${number ?: channel.number}", modifier = Modifier.width(if (compact) 30.dp else 40.dp), style = TextStyle(color = if (isPlaying) Tokens.Cyan else Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            }
            if (onLogoClick == null) {
                ChannelLogo(channel, 48.dp)
            } else {
                androidx.compose.foundation.layout.Box(
                    Modifier.clickable(onClickLabel = t("Programmes"), role = androidx.compose.ui.semantics.Role.Button, onClick = onLogoClick)
                        .testTag("phone_channel_logo"),
                ) { ChannelLogo(channel, 48.dp) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NameText(
                        (if (isFavorite) "★ " else "") + channel.name,
                        twoLines = app.dayiplayer.ui.theme.ThemeState.twoLineNames,
                        // A touched list has no focus: there the playing channel's name moves.
                        scroll = app.dayiplayer.ui.components.LocalSurfaceFocused.current.value || (touch && isPlaying),
                        modifier = Modifier.weight(1f, fill = false),
                        style = TextStyle(color = if (isPlaying) Tokens.Cyan else Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold),
                    )
                    ArchiveMark(channel)
                    app.dayiplayer.ui.components.ListMark(channel.playlistId)
                    if (isPlaying) app.dayiplayer.ui.guide.PlayingBars("channel_playing")
                }
                val p = info?.now
                if (p != null) {
                    Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    ProgressLine(progressOf(p.startMs, p.stopMs, now), height = 2.dp, color = if (touch && !isPlaying) Tokens.TextSecondary.copy(alpha = 0.55f) else Tokens.Cyan)
                }
            }
            if (onLogoClick != null) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(width = if (compact) 28.dp else 48.dp, height = 48.dp).clickable(onClickLabel = t("Programmes"), role = androidx.compose.ui.semantics.Role.Button, onClick = onLogoClick)
                        .testTag("phone_channel_programmes"),
                    contentAlignment = Alignment.Center,
                ) {
                    androidx.tv.material3.Icon(
                        androidx.compose.material.icons.Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = t("Programmes"),
                        tint = Tokens.TextSecondary, modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailsCard(channel: ChannelEntity, info: NowNext?, now: Long, showDescription: Boolean, modifier: Modifier) {
    Box(modifier.fillMaxHeight().padding(Tokens.SafeMargin).testTag("channel_details"), contentAlignment = Alignment.BottomEnd) {
        Column(
            Modifier.width(440.dp).background(panelBackground(), RoundedCornerShape(22.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val p = info?.now
            p?.iconUrl?.let { url ->
                RemoteImage(url, contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(200.dp).background(Tokens.Raised, Tokens.SmallShape)) // whole (#97)
            }
            app.dayiplayer.ui.components.MarkedName(channel.playlistId) { m -> Text(channel.name, modifier = m, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            if (p != null) {
                Text(p.title, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatTime(p.startMs)} – ${formatTime(p.stopMs)}", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    if (p.isNew) app.dayiplayer.ui.components.NewBadge()
                }
                ProgressLine(progressOf(p.startMs, p.stopMs, now))
                if (showDescription) p.description?.let { Text(it, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize), maxLines = 4, overflow = TextOverflow.Ellipsis) }
                info.next?.let { Text(tf("Next  %s  %s", formatTime(it.startMs), it.title), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                // A viewer's email: what's on later (the evening), under now and next.
                val graph = app.dayiplayer.ui.LocalGraph.current
                val later by androidx.compose.runtime.produceState(emptyList<app.dayiplayer.data.db.ProgrammeEntity>(), channel.epgRef, now / 300_000) {
                    val ref = channel.epgRef ?: return@produceState
                    delay(250) // held Up/Down: only the row the focus rests on asks the guide
                    value = graph.db.epg().programmesFor(listOf(ref), now, now + 12 * 3_600_000L).filter { it.startMs > now }.drop(1).take(5)
                }
                later.forEach {
                    Text("${formatTime(it.startMs)}  ${it.title}", modifier = Modifier.testTag("channel_later"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text(t("No programme information"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
            }
        }
    }
}

/**
 * Browsing groups with the focus: a group's channels load once the focus has rested on it a moment. Holding Up/Down
 * through many groups loaded every one on the way and felt heavy (owner, on his TV). Leaving the groups (Right, OK)
 * loads the waiting one at once; when the groups close, nothing loads late.
 */
internal class SettledBrowse(private val scope: kotlinx.coroutines.CoroutineScope, private val browse: () -> (Category) -> Unit) {
    private var job: kotlinx.coroutines.Job? = null
    private var pending: Category? = null

    fun focus(category: Category) {
        pending = category
        job?.cancel()
        job = scope.launch { delay(SETTLE_MS); take()?.let(browse()) }
    }

    fun flush() {
        job?.cancel()
        take()?.let(browse())
    }

    private fun take(): Category? = pending.also { pending = null }

    companion object {
        const val SETTLE_MS = 300L
    }
}

@Composable
internal fun rememberSettledBrowse(onBrowse: (Category) -> Unit): SettledBrowse {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latest by androidx.compose.runtime.rememberUpdatedState(onBrowse)
    return remember { SettledBrowse(scope) { latest } }
}

@Composable
private fun CategoriesRail(
    entries: List<RailEntry>, selected: Category, onRail: (RailEntry) -> Unit, onClose: () -> Unit, onBrowse: (Category) -> Unit,
    onHold: (Category) -> Unit,
    refocus: Int = 0,
) {
    val counts = groupCountsShown()
    // Playlists as sections ([railTree]): OK on the open one closes it, and opens it again.
    val tree = entries.any { it is RailEntry.Header }
    var open by remember { androidx.compose.runtime.mutableStateOf(true) }
    val shown = if (open) entries else closeRailSection(entries)
    val first = remember { FocusRequester() }
    // Focus starts on the group the rail opened on; moving through the groups shows their channels.
    val openedOn = remember { selected }
    val selectedIndex = shown.indexOfFirst { it is RailEntry.Pick && it.category == openedOn }.coerceAtLeast(0)
    // Opens a few rows above its group; near the top it starts at the top (the "All playlists" title showed half cut off).
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 3).let { if (it <= 3) 0 else it })
    // Left keeps going (Reddit, Tokyotree): channel list, groups, then the other playlists at the end of the rail.
    // A long Left goes to the very top of the list (its first row you can focus; the "All playlists" title is only text).
    val topAt = shown.indexOfFirst { !(it is RailEntry.Header && it.playlist == null) }
    val topFocus = remember { FocusRequester() }
    // Reddit (Djjubee): the groups loop as the channel list does ("Loop lists"): Up on the first goes to the last, Down on
    // the last to the first. The press itself only; a hold stops at the end.
    val graph = app.dayiplayer.ui.LocalGraph.current
    val bottomIndex = shown.lastIndex
    val bottomFocus = remember { FocusRequester() }
    var focusedAt by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val browse = rememberSettledBrowse(onBrowse)
    val leftPress = remember { app.dayiplayer.ui.components.LongPressDetector() }
    LaunchedEffect(Unit) {
        repeat(10) {
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(16)
        }
    }
    LaunchedEffect(refocus) {
        if (refocus > 0 && topAt >= 0) { state.scrollToItem(0); focusSoon(topFocus) }
    }
    LazyColumn(
        state = state,
        modifier = Modifier
            .width(300.dp)
            .fillMaxHeight()
            // Full height, the right-hand corners rounded, a shade lighter than the channels beside it (as in the guide).
            .background(Tokens.Raised.copy(alpha = 0.98f * (1f - app.dayiplayer.ui.theme.ThemeState.transparency / 100f)), Tokens.corners(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)))
            .padding(start = 12.dp, end = 12.dp) // its top space is inside the list, below: outside it cut the first ring flat
            .testTag("categories_rail")
            .onPreviewKeyEvent { e ->
                when {
                    // Short Left does nothing: the groups are as far in as it goes. A long Left jumps to the top of the
                    // rail, as in the guide. The held Left that opened the rail did neither (its press began on the channel list).
                    e.key == Key.DirectionLeft -> {
                        when (leftPress.onKey(e.nativeKeyEvent)) {
                            app.dayiplayer.ui.components.KeyAction.Short -> Unit
                            app.dayiplayer.ui.components.KeyAction.Long -> if (topAt >= 0) scope.launch { state.scrollToItem(0); focusSoon(topFocus) }
                            app.dayiplayer.ui.components.KeyAction.None -> Unit
                        }
                        true
                    }
                    e.type != KeyEventType.KeyDown -> false
                    e.key == Key.DirectionRight -> { browse.flush(); onClose(); true }
                    e.key == Key.DirectionUp && focusedAt == topAt && bottomIndex > topAt && topAt >= 0 && e.nativeKeyEvent.repeatCount == 0 && graph.settings.latest.wrapLists -> {
                        scope.launch { state.scrollToItem(bottomIndex); focusSoon(bottomFocus) }
                        true
                    }
                    e.key == Key.DirectionDown && focusedAt == bottomIndex && bottomIndex > topAt && topAt >= 0 && e.nativeKeyEvent.repeatCount == 0 && graph.settings.latest.wrapLists -> {
                        scope.launch { state.scrollToItem(topAt); focusSoon(topFocus) }
                        true
                    }
                    else -> false
                }
            },
        verticalArrangement = Arrangement.spacedBy(3.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 24.dp, bottom = 8.dp),
    ) {
        // A playlist's title keeps its key as it folds, so the focus stays on it.
        itemsIndexed(shown, key = { i, e -> if (e is RailEntry.ListHeader) "list-${e.header.playlist.id}" else "$i-${if (e is RailEntry.Pick) e.category.hashCode() else e.hashCode()}" }) { i, entry ->
            if (entry is RailEntry.Lists || entry is RailEntry.ListHeader) {
                val modifier = (if (i == topAt) Modifier.focusRequester(topFocus) else Modifier)
                    .then(if (i == bottomIndex) Modifier.focusRequester(bottomFocus) else Modifier)
                    .onFocusChanged { if (it.hasFocus) focusedAt = i }
                    .fillMaxWidth()
                if (entry is RailEntry.Lists) {
                    app.dayiplayer.ui.guide.ListsChip(entry.label, null, "rail_lists_chip", modifier) { browse.flush(); onRail(entry) }
                } else if (entry is RailEntry.ListHeader) {
                    FocusSurface(
                        onClick = { browse.flush(); onRail(entry) },
                        modifier = modifier.testTag("rail_list_${entry.header.playlist.id}"),
                        shape = Tokens.PillShape, scale = 1.02f,
                    ) { app.dayiplayer.ui.guide.ListHeaderContent(entry.header) }
                }
                return@itemsIndexed
            }
            if (entry is RailEntry.Header && entry.playlist == null) {
                Text(
                    t("All playlists"), modifier = Modifier.padding(start = 12.dp, top = 4.dp).testTag("rail_header_all"),
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
                )
                return@itemsIndexed
            }
            val label = when (entry) {
                RailEntry.Search -> t("Search")
                RailEntry.Sports -> t("Sports")
                RailEntry.Settings -> t("Settings")
                is RailEntry.SwitchPlaylist -> if (tree) entry.playlist.name else tf("Playlist: %s", entry.playlist.name)
                is RailEntry.Header -> entry.playlist!!.name
                is RailEntry.Pick -> entry.label
                is RailEntry.Lists, is RailEntry.ListHeader -> "" // drawn above
            }
            val icon = when (entry) {
                RailEntry.Search -> androidx.compose.material.icons.Icons.Rounded.Search
                RailEntry.Sports -> androidx.compose.material.icons.Icons.Rounded.SportsSoccer
                RailEntry.Settings -> androidx.compose.material.icons.Icons.Rounded.Settings
                is RailEntry.SwitchPlaylist, is RailEntry.Header -> androidx.compose.material.icons.Icons.Rounded.PlaylistPlay
                is RailEntry.Pick -> app.dayiplayer.ui.guide.groupIcon(entry.category)
                is RailEntry.Lists, is RailEntry.ListHeader -> androidx.compose.material.icons.Icons.Rounded.PlaylistPlay
            }
            val highlight = entry is RailEntry.Pick && entry.category == selected
            val count = (entry as? RailEntry.Pick)?.count?.takeIf { counts }
            // A section: ^ open, v closed (the others open by switching to them).
            val expand = when (entry) {
                is RailEntry.Header -> open
                is RailEntry.SwitchPlaylist -> if (tree) false else null
                else -> null
            }
            // A thin line before your own lists (Favorites, All channels, Recent…) end and the provider's groups begin, and before Settings.
            val firstProviderGroup = entry is RailEntry.Pick && entry.category is Category.Group &&
                (shown.getOrNull(i - 1) as? RailEntry.Pick)?.category?.let { it !is Category.Group } == true
            if (firstProviderGroup || entry == RailEntry.Settings) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(1.dp).background(Tokens.Outline.copy(alpha = 0.6f)))
            FocusSurface(
                onClick = { browse.flush(); if (entry is RailEntry.Header) open = !open else onRail(entry) },
                onLongClick = (entry as? RailEntry.Pick)?.let { p -> { onHold(p.category) } },
                modifier = (if (i == selectedIndex) Modifier.focusRequester(first) else Modifier)
                    .then(if (i == topAt) Modifier.focusRequester(topFocus) else Modifier)
                    .then(if (i == bottomIndex) Modifier.focusRequester(bottomFocus) else Modifier)
                    .then(if (entry is RailEntry.SwitchPlaylist) Modifier.testTag("rail_playlist_${entry.playlist.id}") else Modifier)
                    .then(if (entry is RailEntry.Header) Modifier.testTag("rail_header_${entry.playlist?.id}") else Modifier)
                    // A section's lists sit a little in from its title.
                    .padding(start = if (tree && entry is RailEntry.Pick) 12.dp else 0.dp)
                    .fillMaxWidth()
                    .onFocusChanged {
                        if (it.isFocused) focusedAt = i
                        if (it.isFocused && entry is RailEntry.Pick) browse.focus(entry.category)
                    },
                container = app.dayiplayer.ui.guide.groupRowColor(highlight),
                shape = Tokens.PillShape,
                scale = 1.02f,
            ) {
                app.dayiplayer.ui.guide.GroupRowContent(icon, label, highlight, count, expand, locked = (entry as? RailEntry.Pick)?.locked == true)
            }
        }
        item { Spacer(Modifier.height(40.dp)) }
    }
}

/** The panels over the video: the app's background, nearly solid (Settings → transparency still applies), so busy pictures don't show through the text. */
@Composable
private fun panelBackground() = Tokens.Background.copy(alpha = 0.95f * (1f - app.dayiplayer.ui.theme.ThemeState.transparency / 100f))

/** A clock after the name of a channel with an archive (catch-up), as on the guide's past programmes (report #149). */
/** Settings → Menus and groups → "Channel counts beside the groups" (Reddit, flchamp89: some want them gone). */
@Composable
internal fun groupCountsShown(): Boolean {
    val graph = app.dayiplayer.ui.LocalGraph.current
    val flow = remember(graph) { graph.settings.screenSettings.map { it.groupCounts }.distinctUntilChanged() }
    return flow.collectAsState(initial = true).value
}

@Composable
internal fun ArchiveMark(channel: ChannelEntity) {
    if (!app.dayiplayer.core.catchup.Catchup.supported(channel.catchupType, channel.catchupSource)) return
    androidx.tv.material3.Icon(
        androidx.compose.material.icons.Icons.Rounded.History, contentDescription = t("Catch-up"), tint = Tokens.TextSecondary,
        modifier = Modifier.size(16.dp).testTag("channel_archive"),
    )
}
