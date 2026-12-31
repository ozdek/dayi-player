package app.dayiplayer.ui.library

import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.sp
import app.dayiplayer.ui.components.HeroDots
import app.dayiplayer.ui.components.heroKeys
import app.dayiplayer.ui.components.pageKey
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.components.FocusRoom
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.ui.components.Text
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.data.AppSettings
import app.dayiplayer.core.meta.TmdbTitle
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.Tracker
import app.dayiplayer.data.MetaRepository
import app.dayiplayer.data.Resume
import app.dayiplayer.core.meta.Kind
import androidx.compose.runtime.produceState
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.TopBarState
import app.dayiplayer.ui.behindTopBar
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ProgressLine
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.clock
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.fadeIntoPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The Movies or the Series tab, kept between visits; the phone's Movies and Series buttons and the menu's entries pick it. */
object LibraryTab {
    var series by mutableStateOf(false)
    /** My list's own tab instead (TV, tablets). */
    var saved by mutableStateOf(false)

    /** Opened from a menu: on Movies or on Series ([series]), or on the one shown last (null). */
    fun pick(series: Boolean?) {
        series?.let { this.series = it }
        saved = false
    }
}

/**
 * Movies & Series home: a large picture of one title at the top (it follows the highlighted poster; until then it
 * turns through recent titles), then rows: Continue watching, Recently added, My list, Favorites and one per group.
 * Typing a search shows the matching posters instead.
 */
@Composable
fun LibraryScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val tv = LocalFormFactor.current == FormFactor.TV
    val phone = !tv && LocalFormFactor.current == FormFactor.PHONE
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    // The playlist in use (or the one beside it with the films, Reddit, n8th8n), or the ones picked for films and series.
    val looked = rememberLibraryLists(settings) ?: return
    // None has films: the one in use (its tabs say they're empty, and why).
    val lists = looked.ifEmpty { listOfNotNull(settings.activePlaylistId) }
    val pid = lists.firstOrNull() ?: return
    var seriesTab by LibraryTab::series
    // TV, tablets: My list's own tab, once it has titles: them and Continue watching only, nothing asked of the provider.
    // (Phones pick Movies or Series in the bottom bar, each with its My list row.)
    val listed = remember(lists) {
        combine(graph.db.vod().markedMovies(lists, LibraryRepository.MY_LIST), graph.db.vod().markedSeries(lists, LibraryRepository.MY_LIST)) { m, s -> m.isNotEmpty() to s.isNotEmpty() }
    }.collectAsStateWithLifecycle(null).value?.let { (m, s) -> if (settings.libraryTogether) m || s else if (seriesTab) s else m }
    var savedChoice by LibraryTab::saved
    // Movies and Series each on a page of its own (the menu switches), or together with a tab for each.
    val together = settings.libraryTogether
    val savedTab = !phone && savedChoice && listed != false
    var heroImage by remember { mutableStateOf<String?>(null) }
    val first = remember { FocusRequester() }
    // The title opened from a row ("<row>\u001F<title>"): coming back from its page, the focus returns to that row and card.
    var backTo by rememberSaveable { mutableStateOf<String?>(null) }
    val groupsFocus = remember { FocusRequester() }
    // Where the remote starts: on the Movies tab, or on a page of one kind (no tabs) on the Groups button.
    val start = if (phone || together) first else groupsFocus
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // Simkl: its watchlist and what was watched elsewhere, looked at again (one small call when unchanged).
    LaunchedEffect(Unit) { graph.appScope.launch { graph.trackers.pull() } }
    LaunchedEffect(Unit) {
        if (backTo == null) focusSoon(start)
        else { kotlinx.coroutines.delay(3_000); if (backTo != null) { backTo = null; focusSoon(start) } } // the card is gone: the header
    }
    // TV: Left from the rows or the header's first button opens the groups (like Live TV); closing it goes back there.
    // Phones and tablets: a swipe to the right, or the Groups button.
    var drawer by remember { mutableStateOf(false) }
    var genreDrawer by remember { mutableStateOf(false) }
    var genresUsed by remember { mutableStateOf(false) }
    val genresFocus = remember { FocusRequester() }
    var drawerUsed by remember { mutableStateOf(false) }
    var drawerBack by remember { mutableStateOf<FocusRequester?>(null) } // where the remote was when the groups opened
    val rowsFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(drawer) { if (!drawer && drawerUsed && (tv || inputMode.inputMode != InputMode.Touch)) drawerBack?.let { focusSoon(it) } }
    LaunchedEffect(genreDrawer) { if (!genreDrawer && genresUsed && (tv || inputMode.inputMode != InputMode.Touch)) focusSoon(genresFocus) }
    fun openDrawer(back: FocusRequester) { drawer = true; drawerUsed = true; drawerBack = back }
    // Hold OK on a Continue watching card: its menu; closing it goes back to the rows.
    var holding by remember { mutableStateOf<Resume?>(null) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(holding) { if (holding == null && held) focusSoon(rowsFocus) }
    var removing by remember { mutableStateOf<String?>(null) } // the card taken off, until it has gone

    Box(Modifier.fillMaxSize().onSwipe(enabled = !tv && !drawer) { openDrawer(start) }.testTag("library_screen")) {
        // The highlighted title's picture, behind the top of the screen, fading into the background.
        if (!phone) {
            val over = TopBarState.height
            Crossfade(heroImage, animationSpec = if (ThemeState.animations) tween(450) else snap(), label = "hero") { image ->
                if (image != null) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(0.62f).behindTopBar(over).fadeIntoPage(0.45f)) {
                        // Cut at the foot only: the box is wider than the picture, and faces are near its top.
                        RemoteImage(image, Modifier.fillMaxSize().testTag("library_hero_image"), alignment = Alignment.TopCenter)
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Tokens.Background, 0.38f to Tokens.Background.copy(alpha = 0.85f), 1f to Tokens.Background.copy(alpha = 0.15f))))
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Tokens.Background.copy(alpha = 0f), 1f to Tokens.Background)))
                        // The header lies over the picture's top.
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Tokens.Background.copy(alpha = 0.65f), 0.3f to Tokens.Background.copy(alpha = 0f))))
                    }
                }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).padding(horizontal = Tokens.SafeMargin).padding(top = Tokens.SafeMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // On a phone the row scrolls, so long words never push a button off the screen.
                Row(
                    (if (phone) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!phone) {
                        Box(Modifier.size(46.dp).background(Tokens.Cyan.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            androidx.tv.material3.Icon(if (seriesTab && !together) Icons.Rounded.Tv else Icons.Rounded.Movie, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(24.dp))
                        }
                        Text(if (together) t("Movies & Series") else if (seriesTab) t("Series") else t("Movies"), modifier = Modifier.padding(start = 4.dp, end = 12.dp), style = TextStyle(color = Tokens.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp))
                    }
                    // Left on the first button led nowhere (a viewer's email): it opens the groups too.
                    fun leftOpens(back: FocusRequester) = if (tv) Modifier.onPreviewKeyEvent { e ->
                        (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft).also { if (it) openDrawer(back) }
                    } else Modifier
                    val myList = !phone && (listed == true || savedTab)
                    // Phones: the bottom bar's Movies and Series tabs pick the tab; the page says which it is.
                    if (phone) Text(if (seriesTab) t("Series") else t("Movies"), modifier = Modifier.padding(top = 4.dp), style = TextStyle(color = Tokens.Text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp))
                    else if (together) {
                        Chip(t("Movies"), !savedTab && !seriesTab, "library_tab_movies", Modifier.focusRequester(first).then(leftOpens(first))) { savedChoice = false; seriesTab = false }
                        Chip(t("Series"), !savedTab && seriesTab, "library_tab_series") { savedChoice = false; seriesTab = true }
                    }
                    // My list: pressed again, or Back, shows everything again.
                    if (myList) Chip(t("My list"), savedTab, "library_tab_mylist", if (together) Modifier else Modifier.focusRequester(first).then(leftOpens(first))) { savedChoice = !savedTab }
                    // The same groups on every screen; a TV's Left opens them too.
                    val groupsHere = if (phone) first else groupsFocus
                    GroupsButton(Modifier.focusRequester(groupsHere).then(if (!phone && !together && !myList) leftOpens(groupsHere) else Modifier)) { openDrawer(groupsHere) }
                    if (!savedTab) GenresButton(Modifier.focusRequester(genresFocus)) { genreDrawer = true; genresUsed = true }
                    if (phone) SearchButton { nav.push(Screen.Search) }
                }
                HomeRows(
                    lists, seriesTab, saved = savedTab, together = together, onHeroImage = { heroImage = it }, modifier = Modifier.weight(1f), rowsFocus = rowsFocus,
                    onLeft = if (tv) ({ openDrawer(rowsFocus) }) else null,
                    onHeroBack = { openDrawer(it) },
                    onResumeHold = { holding = it; held = true },
                    removing = removing, onRemoved = { removing = null },
                    backTo = backTo, onOpen = { backTo = it }, onRestored = { backTo = null },
                )
            }
        }
        androidx.activity.compose.BackHandler(enabled = savedTab && !drawer && !genreDrawer) { savedChoice = false; scope.launch { focusSoon(start) } }
        if (drawer) LibraryDrawer(
            lists, seriesTab,
            onPick = { category, all -> nav.push(Screen.LibraryAll(series = seriesTab, category = category, all = all, newest = all)) },
            onEverything = { nav.push(Screen.LibraryAll(series = seriesTab, category = null, all = true)) },
        ) { drawer = false }
        if (genreDrawer) LibraryDrawer(
            lists, seriesTab, genres = true,
            onPick = { genre, _ -> nav.push(Screen.LibraryAll(series = seriesTab, category = null, all = true, genre = genre)) },
        ) { genreDrawer = false }
        holding?.let { ResumeMenu(it, onOpen = { backTo = resumeId(it.progress) }, onGone = { removing = it.progress.itemKey }) { holding = null } }
    }
}

/** The groups of the Movies or the Series tab, from the left edge; OK or a tap opens one. */
@Composable
internal fun LibraryDrawer(
    lists: List<Long>, series: Boolean,
    genres: Boolean = false,
    /** The group shown now, marked and brought into view: its name, and whether one is shown at all. */
    shown: String? = null, showsGroup: Boolean = false,
    /** A group, or (all) the titles added last. */
    onPick: (category: String?, all: Boolean) -> Unit,
    /** Every title, as listed ([everything]: that is what is shown now). */
    onEverything: () -> Unit = {}, everything: Boolean = false,
    onClose: () -> Unit,
) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val vod = graph.db.vod()
    val pid = lists.first()
    val categories by remember(lists, series) { if (series) vod.seriesCategories(lists) else vod.movieCategories(lists) }.collectAsStateWithLifecycle(emptyList())
    val values by remember(lists, series) { if (series) vod.seriesGenreValues(lists) else vod.movieGenreValues(lists) }.collectAsStateWithLifecycle(emptyList())
    val genreCounts = remember(values) { values.flatMap { it.split(',', '/', '|') }.map { it.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value } }
    // Groups are managed one playlist at a time: with several, which one is asked first.
    var manage by remember { mutableStateOf(false) }
    val playlists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    // Which playlists' films and series, chosen as on Live TV: the button above the groups and its window.
    var picking by rememberSaveable { mutableStateOf(false) }
    val listsButton = remember { FocusRequester() }
    var picked by remember { mutableStateOf(false) }
    val pin by graph.player.pinRequest.collectAsStateWithLifecycle()
    LaunchedEffect(picking) { if (!picking && picked) { picked = false; focusSoon(listsButton) } }
    val first = remember { FocusRequester() }
    val list = rememberLazyListState()
    val tv = LocalFormFactor.current == FormFactor.TV
    val inputMode = LocalInputModeManager.current
    val shownAt = if (!showsGroup) -1 else if (genres) genreCounts.indexOfFirst { it.key == shown } else categories.indexOfFirst { it.name == shown }
    LaunchedEffect(categories.isNotEmpty(), genreCounts.isNotEmpty()) {
        if (shownAt >= 0) list.scrollToItem(shownAt) // a few entries come before the groups, so some stay above it
        if (tv || inputMode.inputMode != InputMode.Touch) focusSoon(first)
    }
    // By touch it slides in, as the finger does.
    val away = remember { Animatable(if (!tv && ThemeState.animations) 1f else 0f) }
    LaunchedEffect(Unit) { away.animateTo(0f, tween(180)) }
    val side = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    androidx.activity.compose.BackHandler(onBack = onClose)
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(AppSettings())
    val close by rememberUpdatedState(onClose)
    var focus by remember { mutableStateOf(false) }
    LaunchedEffect(settings.menu.filmGenres) { if (focus && settings.menu.filmGenres) { focus = false; focusSoon(first) } }
    @Composable
    fun Note(text: String) = Text(text, modifier = Modifier.padding(horizontal = 14.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
    @Composable
    fun Entry(label: String, count: Int?, tag: String, modifier: Modifier = Modifier, selected: Boolean = false, playlists: String? = null, onClick: () -> Unit) {
        FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth().testTag(tag), container = if (selected) Tokens.Selected else Color.Transparent, shape = Tokens.SmallShape, scale = 1.02f) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.BodySize))
                    app.dayiplayer.ui.components.GroupMarks(playlists)
                }
                count?.takeIf { settings.groupCounts }?.let { Text("$it", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            }
        }
    }
    app.dayiplayer.ui.phone.CoversBar()
    Box(
        Modifier.fillMaxSize().background(Tokens.Scrim)
            .onSwipe(enabled = !tv, towardsStart = true, onSwipe = onClose)
            .pointerInput(Unit) { detectTapGestures { close() } } // beside the groups
            .testTag("library_drawer_beside"),
    ) {
        Row(Modifier.fillMaxHeight().graphicsLayer { translationX = side * away.value * size.width }) {
        Column(
            // On a narrow screen a strip of the page stays beside it, to tap.
            Modifier.fillMaxHeight().width(minOf(360, LocalConfiguration.current.screenWidthDp * 85 / 100).dp).background(Tokens.Surface)
                .pointerInput(Unit) { detectTapGestures { } } // between the entries: stays open
                .padding(horizontal = 16.dp, vertical = Tokens.SafeMargin)
                // Right (or Back) closes; focus stays in here otherwise.
                .focusProperties {
                    onExit = {
                        // The playlists' window and the PIN pad lie over the groups and take the remote.
                        if (!picking && graph.player.pinRequest.value == null) when (requestedFocusDirection) {
                            FocusDirection.Left -> cancelFocusChange() // nothing there to go to
                            FocusDirection.Right -> { cancelFocusChange(); onClose() }
                            else -> cancelFocusChange()
                        }
                    }
                }
                .focusGroup()
                .testTag("library_drawer"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (genres) t("Genres") else if (series) t("Series") else t("Movies"), modifier = Modifier.padding(horizontal = 14.dp), style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
            // Also a playlist whose films have not loaded counts, so the choice does not vanish.
            if (!genres && playlists.count { it.enabled } > 1) {
                app.dayiplayer.ui.guide.ListsChip(
                    libraryListsLabel(settings, lists, playlists.associate { it.id to it.name }), null, "library_drawer_lists",
                    Modifier.focusRequester(listsButton),
                ) { picked = true; picking = true }
            }
            LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = ListFocusRoom) {
                if (genres) {
                    item(key = "any") {
                        Entry(t("Every genre"), null, "library_genre_any", if (shownAt < 0) Modifier.focusRequester(first) else Modifier) { onClose(); onPick(null, true) }
                    }
                    itemsIndexed(genreCounts, key = { _, g -> "g:" + g.key }) { i, g ->
                        Entry(g.key, g.value, "library_genre_$i", if (i == shownAt) Modifier.focusRequester(first) else Modifier, selected = i == shownAt) { onClose(); onPick(g.key, false) }
                    }
                    // Films: most providers name no genre in their list.
                    if (!series && !settings.menu.filmGenres) item(key = "collect") {
                        Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Note(t("Most providers give a film's genre only film by film. Collect them in the background (can take hours for a big list)."))
                            Entry(t("Collect film genres"), null, "library_genre_collect", Modifier.background(Tokens.Cell, Tokens.SmallShape)) {
                                focus = true // this entry goes away: the remote moves to the first one
                                graph.appScope.launch { graph.settings.update { it.copy(menu = it.menu.copy(filmGenres = true)) } }
                            }
                        }
                    }
                    if (!series && settings.menu.filmGenres && genreCounts.isEmpty()) item(key = "coming") { Note(t("Genres appear here as they arrive.")) }
                } else {
                    item(key = "manage") {
                        Entry(t("Manage groups"), null, "library_drawer_manage") {
                            if (lists.size > 1) manage = true else { onClose(); nav.push(Screen.ManageLibraryGroups(pid, series)) }
                        }
                    }
                    item(key = "recent") {
                        Entry(t("Recently added"), null, "library_drawer_recent", if (shownAt < 0 && !everything) Modifier.focusRequester(first) else Modifier) {
                            onClose(); onPick(null, true)
                        }
                    }
                    item(key = "all") {
                        Entry(t("All"), null, "library_drawer_all", if (everything) Modifier.focusRequester(first) else Modifier, selected = everything) { onClose(); onEverything() }
                    }
                    itemsIndexed(categories, key = { _, c -> "c:" + c.name }) { i, c ->
                        Entry(c.name ?: t("Other"), c.count, "library_drawer_$i", if (i == shownAt) Modifier.focusRequester(first) else Modifier, selected = i == shownAt, playlists = c.playlists) {
                            onClose(); onPick(c.name, false)
                        }
                    }
                }
            }
        }
        }
    }
    // Not while the PIN pad is up (it would take the remote back); it opens again after, as ticked.
    if (picking && pin == null) LibraryPlaylistDialog(settings) { picking = false }
    if (manage) {
        androidx.activity.compose.BackHandler { manage = false }
        ChoiceDialog(
            t("Manage groups"),
            playlists.filter { it.id in lists }.map { p -> Choice(p.name, false) { manage = false; onClose(); nav.push(Screen.ManageLibraryGroups(p.id, series)) } },
            tag = "library_drawer_manage_dialog", onDismiss = { manage = false },
        )
    }
}

/** A watchlist's titles looked up in the playlist: one small database question each. */
private const val WATCHLIST_LOOKUPS = 200

private fun watchlistKey(tracker: Tracker) = "watchlist_" + tracker.name.lowercase()

/** The hero and the rows of the Movies or the Series tab. */
@Composable
private fun HomeRows(
    lists: List<Long>, series: Boolean, onHeroImage: (String?) -> Unit, modifier: Modifier,
    /** The My list tab: Continue watching and My list's films and series, from the database only. */
    saved: Boolean = false,
    /** With [saved]: films and series both, or only this page's kind. */
    together: Boolean = true,
    rowsFocus: FocusRequester = remember { FocusRequester() },
    /** Back past the banner's first title: the groups and the menu; the focus returns there on closing. */
    onHeroBack: (FocusRequester) -> Unit,
    /** Left past the first poster of a row (TV: opens the groups). */
    onLeft: (() -> Unit)? = null,
    onResumeHold: (Resume) -> Unit,
    /** The Continue watching card being taken off; [onRemoved] once it has gone from the row. */
    removing: String? = null,
    onRemoved: () -> Unit = {},
    /** The row and card opened last, while its page is open; [onOpen] says which is opened, [onRestored] that the focus is back. */
    backTo: String? = null, onOpen: (String) -> Unit = {}, onRestored: () -> Unit = {},
) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val vod = graph.db.vod()
    val pid = lists.first()
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    // With "Merge copies", a film in two qualities or two playlists is one card in every row.
    val copies = rememberCopyKeys(settings)
    fun same(item: Any): Any = when (item) {
        is MovieEntity -> copies.of(false, item.playlistId, item.streamId)
        is SeriesEntity -> copies.of(true, item.playlistId, item.seriesId)
        else -> item
    }
    val watched by remember(lists) { graph.library.continueWatching(lists) }.collectAsStateWithLifecycle(emptyList())
    val resume = remember(watched, copies) {
        watched.distinctBy { r ->
            val p = r.progress
            val show = p.seriesId
            if (show != null) copies.of(true, p.playlistId, show)
            else p.itemKey.removePrefix("movie:").toLongOrNull()?.let { copies.of(false, p.playlistId, it) } ?: r
        }
    }
    val recentDays by remember { graph.settings.settings.map { it.seriesRecentDays }.distinctUntilChanged() }.collectAsStateWithLifecycle(graph.settings.latest.seriesRecentDays)
    val recent by remember(lists, series, saved, recentDays) { if (saved) flowOf(emptyList()) else if (series) vod.recentSeries(lists, 20, if (recentDays > 0) System.currentTimeMillis() - recentDays * 86_400_000L else 0L) else vod.recentMovies(lists, 20) }.collectAsStateWithLifecycle(emptyList())
    val topRated by remember(lists, series, saved) { if (series && !saved) vod.topRatedSeries(lists, 20) else flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    val myList by remember(lists, series) { if (series) vod.markedSeries(lists, LibraryRepository.MY_LIST) else vod.markedMovies(lists, LibraryRepository.MY_LIST) }.collectAsStateWithLifecycle(emptyList())
    // The My list tab: its films and its series, each in a row.
    val savedMovies by remember(lists, saved, series, together) { if (saved && (together || !series)) vod.markedMovies(lists, LibraryRepository.MY_LIST) else flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    val savedSeries by remember(lists, saved, series, together) { if (saved && (together || series)) vod.markedSeries(lists, LibraryRepository.MY_LIST) else flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    val favorites by remember(lists, series, saved) { if (saved) flowOf(emptyList()) else if (series) vod.markedSeries(lists, LibraryRepository.FAVORITE) else vod.markedMovies(lists, LibraryRepository.FAVORITE) }.collectAsStateWithLifecycle(emptyList())
    val categories by remember(lists, series) { if (series) vod.seriesCategories(lists) else vod.movieCategories(lists) }.collectAsStateWithLifecycle(null)
    val heroSeries by remember(lists, series, saved) { if (series && !saved && !phone) vod.heroSeries(lists, 6) else flowOf(emptyList()) }.collectAsStateWithLifecycle(emptyList())
    val newEpisodes by remember(lists) { newEpisodesOf(graph, lists) }.collectAsStateWithLifecycle(emptySet())
    val resumeHere = remember(resume, series, saved, together) { if (saved && together) resume else resume.filter { (it.progress.seriesId != null) == series } }
    // With a TMDB key: today's most watched that this playlist has, and more like the title watched last (not on My list's tab).
    val services by remember { graph.meta.services }.collectAsStateWithLifecycle(emptySet())
    val online = !saved && MetaRepository.Service.TMDB in services
    val kind = if (series) Kind.TV else Kind.MOVIE
    val top10 by produceState(emptyList<Any>(), lists, series, online) {
        value = if (online) graph.library.findInLibrary(lists, graph.meta.trending().filter { it.kind == kind }).take(10) else emptyList()
    }
    val lastWatched = resumeHere.firstOrNull()?.progress
    val because by produceState<Pair<String, List<Any>>?>(null, lists, series, online, lastWatched?.itemKey) {
        value = null
        val w = lastWatched ?: return@produceState
        if (!online) return@produceState
        val name = if (w.seriesId != null) vod.seriesItem(w.playlistId, w.seriesId)?.name else w.title
        val info = name?.let { graph.meta.titleInfo(kind, it, null) } ?: return@produceState
        val found = graph.library.findInLibrary(lists, info.recommendations)
        if (found.isNotEmpty()) value = name to found
    }
    // A connected Simkl account: its watchlist's titles that this playlist has (not on My list's tab).
    val trackerStates by remember { graph.trackers.states }.collectAsStateWithLifecycle(emptyMap())
    val watchlists by produceState(emptyList<Pair<Tracker, List<Any>>>(), lists, series, saved, trackerStates) {
        value = if (saved) emptyList() else trackerStates.entries.sortedBy { it.key }.mapNotNull { (tracker, state) ->
            val wanted = state.watchlist.filter { it.show == series }.map { TmdbTitle(it.tmdb ?: 0, kind, it.title, it.year) }
            graph.library.findInLibrary(lists, wanted, limit = WATCHLIST_LOOKUPS).takeIf { it.isNotEmpty() }?.let { tracker to it }
        }
    }

    // The hero: the highlighted title; until one is highlighted, recent titles in turn (every 8 s, not without animations).
    // A phone has none: its page starts with the rows.
    var highlighted by remember(series, saved) { mutableStateOf<Any?>(null) }
    val pool: List<Any> = if (phone) emptyList() else if (saved) (savedSeries.filter { it.backdrop != null } + savedMovies).distinctBy(::same).take(6) else if (series) heroSeries.distinctBy(::same) else recent.distinctBy(::same).take(6)
    var turn by remember(series, saved) { mutableIntStateOf(0) }
    LaunchedEffect(pool.size, highlighted == null, ThemeState.animations, turn) {
        if (highlighted != null || pool.size < 2 || !ThemeState.animations) return@LaunchedEffect
        delay(8_000); turn = (turn + 1).mod(pool.size)
    }
    // A highlighted Continue watching card stands for its film or series. Looked up for the whole row at once, so the
    // banner answers as fast as for a poster.
    val resumeTitles by produceState(emptyMap<String, Any>(), resumeHere, phone) {
        value = if (phone) emptyMap() else buildMap {
            for (p in resumeHere.map { it.progress }) {
                val title: Any? = if (p.seriesId != null) vod.seriesItem(p.playlistId, p.seriesId)
                else p.itemKey.removePrefix("movie:").toLongOrNull()?.let { vod.movie(p.playlistId, it) }
                if (title != null) put(resumeId(p), title)
            }
        }
    }
    val picked = highlighted.let { if (it is Resume) resumeTitles[resumeId(it.progress)] else it }
    val shown = if (phone) null else picked ?: pool.getOrNull(turn.mod(pool.size.coerceAtLeast(1)))
    // Where the banner stands among those titles; -1 while it follows a poster that isn't one of them.
    val heroAt = if (shown == null) -1 else pool.indexOfFirst { same(it) == same(shown) }
    val heroPlay = remember { FocusRequester() }
    // The viewer's own turn (a swipe, the remote): from the first title, back goes on to the groups.
    val pager = HeroPager(
        count = pool.size, at = heroAt,
        previous = { if (heroAt > 0) { turn = heroAt - 1; highlighted = null } else onHeroBack(heroPlay) },
        next = { if (pool.isNotEmpty()) { turn = (heroAt + 1).mod(pool.size); highlighted = null } },
        play = heroPlay,
    )
    val filmDetails = remember(lists, saved) { mutableStateMapOf<Pair<Long, Long>, XtreamDetails>() }
    val shownFilm = (shown as? MovieEntity)?.let { it.playlistId to it.streamId }
    LaunchedEffect(shownFilm, saved) {
        val id = shownFilm ?: return@LaunchedEffect
        if (id in filmDetails) return@LaunchedEffect
        delay(300) // only the title the viewer stops on
        val playlist = graph.playlists.get(id.first) ?: return@LaunchedEffect
        filmDetails[id] = graph.library.movieDetails(playlist, id.second, offline = saved)
    }
    val info = shownInfo(shown, shownFilm?.let { filmDetails[it] })
    val image = heroPicture(shown?.let(::same), info.details.backdrop, info.settled)
    LaunchedEffect(image) { onHeroImage(image) }
    val highlight = { item: Any -> highlighted = item }

    // Up from a row whose row above has scrolled away went to the hero's Watch now (Sam): the row above instead.
    val listState = rememberLazyListState()
    // The card taken off Continue watching had the focus: once it has gone, back into the rows (not lost with it).
    LaunchedEffect(removing, resumeHere) {
        if (removing != null && resumeHere.none { it.progress.itemKey == removing }) { onRemoved(); focusSoon(rowsFocus) }
    }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val upRetry = remember { booleanArrayOf(false) }
    var focusedRow by remember { mutableStateOf<Any?>(null) }
    // No focusRestorer per row: it refused focus to a row that never had it, so Up could not enter the row above.
    fun Modifier.homeRow(key: Any) = onFocusChanged { if (it.hasFocus) focusedRow = key }
        .focusGroup()

    // The rows in the order of the list below, to bring the row of the title opened last into view when coming back.
    val rowKeys = buildList {
        if (resumeHere.isNotEmpty()) add("resume")
        if (saved) {
            if (savedMovies.isNotEmpty()) add("mylist_movies")
            if (savedSeries.isNotEmpty()) add("mylist_series")
            return@buildList
        }
        if (top10.isNotEmpty()) add("top10")
        if (because != null) add("because")
        watchlists.forEach { (tracker, _) -> add(watchlistKey(tracker)) }
        if (recent.isNotEmpty()) add("recent")
        if (topRated.isNotEmpty()) add("toprated")
        if (myList.isNotEmpty()) add("mylist")
        if (favorites.isNotEmpty()) add("favorites")
        if (categories?.isEmpty() == true) add("empty")
        categories.orEmpty().forEach { add("c:" + it.name) }
    }
    // Rows that come late (Continue watching, Recently added) go above those shown; the list keeps its first row in
    // place by default, which hid them: on a slow stick the categories are often there first. At the top, it stays there.
    val topRow = rowKeys.firstOrNull()
    val lastTopRow = remember { arrayOfNulls<String>(1) }
    SideEffect {
        if (topRow != lastTopRow[0] && listState.firstVisibleItemIndex == 0) listState.requestScrollToItem(0)
        lastTopRow[0] = topRow
    }
    // Where the list stood when a title was opened. The rows come back one by one, so it is put back by its top row's
    // name once that row and the opened one are there.
    var topKey by rememberSaveable { mutableStateOf<String?>(null) }
    var topOffset by rememberSaveable { mutableIntStateOf(0) }
    fun opened(what: String) {
        topKey = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == listState.firstVisibleItemIndex }?.key as? String
        topOffset = listState.firstVisibleItemScrollOffset
        onOpen(what)
    }
    // Nothing is returned to until the groups are in: with only the rows above them the list is too short to stand
    // where it stood, and once the focus is back it is not put right again (the row's name stayed cut under the hero).
    val returnTo = backTo?.takeIf { saved || categories != null }
    LaunchedEffect(returnTo, rowKeys) {
        val at = rowKeys.indexOf(returnTo?.substringBefore(BACK_SEP) ?: return@LaunchedEffect)
        if (at < 0) return@LaunchedEffect
        val top = topKey?.let { rowKeys.indexOf(it) } ?: -1
        if (top >= 0) listState.scrollToItem(top, topOffset)
        else if (listState.layoutInfo.visibleItemsInfo.none { it.index == at }) listState.scrollToItem(at)
    }
    BoxWithConstraints(modifier) {
        // Rows stay one poster row high at least; the hero takes what is left (and drops its description first).
        val card: Dp = if (phone) 104.dp else if (maxHeight < 380.dp) 84.dp else 100.dp
        // A row: its name, the poster and its title, plus the focused poster's growth and ring. With less, the list
        // scrolled a little to fit the focused poster and cut the row's name under the hero (GitHub #49).
        val rowHeight = card * 1.5f + 88.dp
        val heroHeight = if (phone) 0.dp else (maxHeight - rowHeight - 12.dp).coerceIn(0.dp, 300.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!phone && shown != null && heroHeight >= 110.dp) Hero(shown, filmDetails, pager, Modifier.height(heroHeight), heroHeight)
            // Two focus groups: this outer one handles leaving the rows (its exit rules would be replaced by the
            // focusRestorer's if both sat on the list); the list inside remembers the poster for coming back.
            val leftOpens = onLeft != null && categories?.isNotEmpty() == true
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    // Left with nothing further left: no focus change happens at all, so onExit below never hears of it.
                    .onPreviewKeyEvent { e ->
                        if (!leftOpens || e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                        if (!focusManager.moveFocus(FocusDirection.Left)) onLeft?.invoke()
                        true
                    }
                    .focusProperties {
                        onExit = {
                            if (requestedFocusDirection == FocusDirection.Left && leftOpens) { cancelFocusChange(); onLeft?.invoke() }
                            val at = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == focusedRow }?.index
                            if (requestedFocusDirection == FocusDirection.Up && at != null && at > 0) {
                                cancelFocusChange()
                                // Bring the row above into view, then move Up again: it is now the nearest thing above.
                                // (A row group that never had the focus refuses requestFocus.) If the row above has
                                // nothing to focus yet (still loading), the focus stays where it is.
                                if (!upRetry[0]) scope.launch {
                                    listState.scrollToItem(at - 1)
                                    // A row coming into view needs a frame or two before it has a size (its titles load).
                                    kotlinx.coroutines.withTimeoutOrNull(1_000) {
                                        while ((listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at - 1 }?.size ?: 0) <= 0) withFrameNanos { }
                                    }
                                    upRetry[0] = true
                                    focusManager.moveFocus(FocusDirection.Up)
                                    upRetry[0] = false
                                }
                            }
                        }
                    }
                    .focusGroup(),
            ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("library_rows")
                    .focusRequester(rowsFocus)
                    .focusRestorer()
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp + app.dayiplayer.ui.phone.LocalBarRoom.current)) {
                if (resumeHere.isNotEmpty()) item(key = "resume") {
                    Box(Modifier.homeRow("resume")) {
                        ResumeRow(
                            resumeHere, if (phone) 200.dp else card * 2.2f, newEpisodes, onResumeHold, highlight,
                            backTo = returnTo?.takeIf { it.substringBefore(BACK_SEP) == "resume" }?.substringAfter(BACK_SEP),
                            onOpen = { opened("resume$BACK_SEP$it") }, onRestored = onRestored,
                        )
                    }
                }
                if (saved) {
                    if (savedMovies.isNotEmpty()) item(key = "mylist_movies") { Box(Modifier.homeRow("mylist_movies")) { TitleRow(t("Movies"), "mylist_movies", savedMovies.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                    if (savedSeries.isNotEmpty()) item(key = "mylist_series") { Box(Modifier.homeRow("mylist_series")) { TitleRow(t("Series"), "mylist_series", savedSeries.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                    return@LazyColumn
                }
                if (top10.isNotEmpty()) item(key = "top10") { Box(Modifier.homeRow("top10")) { TitleRow(t("Top 10 today"), "top10", top10.distinctBy(::same), card, newEpisodes, highlight, ranked = true, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                because?.let { (name, titles) ->
                    item(key = "because") { Box(Modifier.homeRow("because")) { TitleRow(tf("Because you watched %s", name), "because", titles.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                }
                watchlists.forEach { (tracker, titles) ->
                    val key = watchlistKey(tracker)
                    val name = t("Simkl watchlist")
                    item(key = key) { Box(Modifier.homeRow(key)) { TitleRow(name, key, titles.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                }
                if (recent.isNotEmpty()) item(key = "recent") {
                    Box(Modifier.homeRow("recent")) {
                        TitleRow(t("Recently added"), "recent", recent.distinctBy(::same), card, newEpisodes, highlight, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) { nav.push(Screen.LibraryAll(series = series, category = null, all = true, newest = true)) }
                    }
                }
                if (topRated.isNotEmpty()) item(key = "toprated") { Box(Modifier.homeRow("toprated")) { TitleRow(t("Top rated"), "toprated", topRated.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                if (myList.isNotEmpty()) item(key = "mylist") { Box(Modifier.homeRow("mylist")) { TitleRow(t("My list"), "mylist", myList.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                if (favorites.isNotEmpty()) item(key = "favorites") { Box(Modifier.homeRow("favorites")) { TitleRow(t("Favorites"), "favorites", favorites.distinctBy(::same), card, newEpisodes, highlight, showAll = null, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) } }
                if (categories?.isEmpty() == true) item(key = "empty") { EmptyLibrary(pid, series) }
                items(categories.orEmpty(), key = { "c:" + it.name }) { c ->
                    // Each group's row asks for its own first posters only when it comes into view.
                    val titles by remember(lists, series, c.name) { if (series) vod.seriesIn(lists, c.name, 20) else vod.moviesIn(lists, c.name, 20) }
                        .collectAsStateWithLifecycle(null)
                    Box(Modifier.homeRow("c:" + c.name)) {
                        when {
                            titles == null -> Box(Modifier.fillMaxWidth().height(card * 1.5f + 100.dp)) // loading: the row's room
                            titles!!.isNotEmpty() -> TitleRow(c.name ?: t("Other"), c.name ?: "other", titles!!.distinctBy(::same), card, newEpisodes, highlight, playlists = c.playlists, id = "c:" + c.name, backTo = returnTo, onOpen = ::opened, onRestored = onRestored) {
                                nav.push(Screen.LibraryAll(series = series, category = c.name, all = false))
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** A tab with nothing in it: says so, why when the provider's list failed to load, and offers to load it again. */
@Composable
private fun EmptyLibrary(pid: Long, series: Boolean) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    // Titles there, but every group of the tab hidden.
    val groups by remember(pid, series) { graph.library.groups(pid, series) }.collectAsStateWithLifecycle(null)
    if (groups == null) return
    if (groups?.isNotEmpty() == true) {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).testTag("library_groups_hidden"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t("Every group is hidden."), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            ActionButton(t("Manage groups"), { nav.push(Screen.ManageLibraryGroups(pid, series)) }, tag = "library_groups_hidden_manage")
        }
        return
    }
    val problems by graph.playlists.libraryProblems.collectAsStateWithLifecycle()
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(loading) { if (loading) { delay(8_000); loading = false } }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).testTag("library_empty"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (series) t("This playlist has no series yet.") else t("This playlist has no films yet."),
            style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold),
        )
        problems[pid]?.let {
            Text(tf("The provider's list could not be loaded: %s", it), modifier = Modifier.testTag("library_problem"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
        app.dayiplayer.ui.components.ActionButton(
            if (loading) t("Loading…") else t("Try again"),
            { if (!loading) { loading = true; graph.playlists.reloadLibrary(pid) } },
            tag = "library_retry",
        )
    }
}

/** One title large: its name, facts, rating, description (when there is room) and Watch now / More info. */
@Composable
private fun Hero(shown: Any, filmDetails: Map<Pair<Long, Long>, XtreamDetails>, pager: HeroPager, modifier: Modifier, height: Dp) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    fun details() = when (shown) {
        is MovieEntity -> nav.push(Screen.MovieDetails(shown.playlistId, shown.streamId))
        is SeriesEntity -> nav.push(Screen.SeriesDetails(shown.playlistId, shown.seriesId))
        else -> Unit
    }
    fun watch() {
        // With an age limit the title's page decides: it knows the rating.
        if (!graph.player.unlocked.value && app.dayiplayer.data.Parental.ageGated(graph.settings.latest)) { details(); return }
        if (shown is SeriesEntity) {
            scope.launch {
                val playlist = graph.playlists.get(shown.playlistId) ?: return@launch
                val play = runCatching { graph.library.seriesPlay(playlist, shown) }.getOrNull()
                if (play != null) nav.push(Screen.VodPlayer(play)) else details()
            }
            return
        }
        val film = shown as? MovieEntity ?: return
        scope.launch {
            val playlist = graph.playlists.get(film.playlistId) ?: return@launch
            val at = graph.db.vod().progress(film.playlistId, LibraryRepository.movieKey(film.streamId))?.takeIf { !it.finished }?.positionMs ?: 0
            nav.push(Screen.VodPlayer(graph.library.moviePlay(playlist, film, at)))
        }
    }
    val (previousKey, nextKey) = heroKeys()
    val touch = LocalFormFactor.current != FormFactor.TV
    val swipe = Modifier.onSwipe(enabled = touch, onSwipeBack = { if (pager.count > 1) pager.next() }) { pager.previous() }
    // Left on the first button and Right on the last turn the banner; a held key stops at the first title.
    val playKeys = Modifier.focusRequester(pager.play).pageKey(previousKey) { held -> if (!held || pager.at > 0) pager.previous(); true }
    val infoKeys = Modifier.pageKey(nextKey) { _ -> (pager.count > 1).also { if (it) pager.next() } }
    // The swipe takes the banner's whole width, not only the text's.
    Box(modifier.fillMaxWidth().then(swipe).testTag("library_hero")) {
    Column(Modifier.fillMaxWidth(0.58f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
        // What the height holds, in the viewer's text size: the description goes first, then the name's second line, then its size.
        val text = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val full = height >= 190.dp * text
        val nameLines = if (height >= (if (full) 215.dp else 170.dp) * text) 2 else 1
        val small = height < 130.dp * text
        val d = shownInfo(shown, (shown as? MovieEntity)?.let { filmDetails[it.playlistId to it.streamId] }).details
        // Measured after the buttons, so that a short banner never squeezes them (their words were cut off at the bottom).
        Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (shown) {
                is MovieEntity -> TitleInfo(shown.name, filmParts(d), d.rating, if (full) d.plot else null, 2, big = true, nameLines = nameLines, small = small)
                is SeriesEntity -> TitleInfo(shown.name, listOfNotNull(d.year, d.genre), d.rating, if (full) d.plot else null, 2, big = true, nameLines = nameLines, small = small)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton(t("Watch now"), { watch() }, playKeys, primary = true, tag = "hero_play", icon = Icons.Rounded.PlayArrow)
            ActionButton(t("More info"), { details() }, infoKeys, tag = "hero_info", icon = Icons.Rounded.Info)
            if (pager.count > 1 && pager.at >= 0) HeroDots(pager.count, pager.at, Modifier.padding(start = 8.dp))
        }
    }
    }
}

/** The titles the banner turns through and how a viewer turns it; [play] is its first button. */
private class HeroPager(val count: Int, val at: Int, val previous: () -> Unit, val next: () -> Unit, val play: FocusRequester)

/** A row of posters with its name; the last card opens all of them ([showAll], when there are more). */
@Composable
private fun TitleRow(
    name: String, key: String, titles: List<Any>, card: Dp, newEpisodes: Set<Pair<Long, Long>>, onHighlight: (Any) -> Unit, ranked: Boolean = false,
    /** The playlists a group's row comes from, for their marks beside its name. */
    playlists: String? = null,
    /** What the focus returns to when coming back: [id] is this row in the list, [backTo] the row and card opened last. */
    id: String = key, backTo: String? = null, onOpen: (String) -> Unit = {}, onRestored: () -> Unit = {},
    showAll: (() -> Unit)?,
) {
    val nav = LocalNavigator.current
    val rowState = rememberLazyListState()
    val back = remember { FocusRequester() }
    val there = remember { booleanArrayOf(false) } // the card gone back to has the focus
    val want = backTo?.takeIf { it.substringBefore(BACK_SEP) == id }?.substringAfter(BACK_SEP)
    val wantAt = when {
        want == null -> -1
        want == "all" -> titles.size
        else -> titles.indexOfFirst { titleId(it) == want }
    }
    LaunchedEffect(wantAt) {
        if (wantAt < 0) return@LaunchedEffect
        // The row comes back where it was scrolled to: only a card that is out of sight is scrolled to.
        kotlinx.coroutines.withTimeoutOrNull(500) { while (rowState.layoutInfo.visibleItemsInfo.isEmpty()) withFrameNanos { } }
        if ((wantAt < titles.size || titles.size >= 20) && rowState.layoutInfo.visibleItemsInfo.none { it.index == wantAt }) rowState.scrollToItem(wantAt)
        app.dayiplayer.ui.focusUntilHeld(back) { there[0] }
        onRestored()
    }
    val allBack = if (wantAt == titles.size) Modifier.focusRequester(back).onFocusChanged { there[0] = it.hasFocus } else Modifier
    fun opened(what: String) = onOpen(id + BACK_SEP + what)
    // Phones: "Show all ›" at the end of the row's name, as phone apps have it; a pill under every short row left the page
    // full of gaps and repeated buttons (TV keeps the pill: Up and Down go through it).
    val phone = LocalFormFactor.current == FormFactor.PHONE
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
                app.dayiplayer.ui.components.GroupMarks(playlists)
            }
            if (phone && showAll != null) FocusSurface(onClick = { opened("all"); showAll() }, modifier = Modifier.testTag("library_all_$key").then(allBack), container = Color.Transparent, shape = Tokens.PillShape, scale = 1f) {
                Text(t("Show all") + "  ›", Modifier.padding(horizontal = 10.dp, vertical = 8.dp), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
            }
        }
        LazyRow(Modifier.roomForFocus().testTag("library_row_$key"), state = rowState, contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(titles, key = { _, it -> titleId(it) }) { i, item ->
                val tag = "library_row_${key}_item_$i"
                when (item) {
                    is MovieEntity -> PosterCard(item.name, item.poster, tag, { if (i == wantAt) there[0] = it; if (it) onHighlight(item) }, width = card, rank = if (ranked) i + 1 else null, focusRequester = back.takeIf { i == wantAt }) {
                        opened(titleId(item)); nav.push(Screen.MovieDetails(item.playlistId, item.streamId))
                    }
                    is SeriesEntity -> PosterCard(
                        item.name, item.cover, tag, { if (i == wantAt) there[0] = it; if (it) onHighlight(item) },
                        newTag = item.seriesId.takeIf { (item.playlistId to it) in newEpisodes }?.let { "library_new_$it" }
                            ?: item.seriesId.takeIf { key == "recent" && (item.lastModified ?: 0L) >= System.currentTimeMillis() - 7 * 86_400_000L }?.let { "library_fresh_$it" },
                        newLabel = if ((item.playlistId to item.seriesId) in newEpisodes) null else t("New"), width = card, rank = if (ranked) i + 1 else null,
                        focusRequester = back.takeIf { i == wantAt },
                    ) { opened(titleId(item)); nav.push(Screen.SeriesDetails(item.playlistId, item.seriesId)) }
                }
            }
            if (!phone && showAll != null && titles.size >= 20) item(key = "all") {
                FocusSurface(onClick = { opened("all"); showAll() }, modifier = Modifier.width(card).aspectRatio(2f / 3f).testTag("library_all_$key").then(allBack), shape = Tokens.SmallShape, scale = 1.05f) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(t("Show all"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
                    }
                }
            }
        }
        if (!phone && showAll != null && titles.size < 20) {
            // Few titles: the row shows them all, so "Show all" is only the group's grid (with its chips).
            FocusSurface(onClick = { opened("all"); showAll() }, modifier = Modifier.testTag("library_all_$key").then(allBack), shape = Tokens.PillShape, scale = 1.04f) {
                Text(t("Show all"), Modifier.padding(horizontal = 14.dp, vertical = 6.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            }
        }
    }
}

/** Continue watching: wide cards with the picture, the title and how much is left, or a series' next episode. Hold OK: [onHold]. */
@Composable
internal fun ResumeRow(
    resume: List<Resume>, cardWidth: Dp, newEpisodes: Set<Pair<Long, Long>>, onHold: (Resume) -> Unit,
    /** The card the focus is on. */
    onHighlight: (Resume) -> Unit = {},
    /** The card opened last ([resumeId]), while its page or player is open; [onOpen] says which, [onRestored] that the focus is back. */
    backTo: String? = null, onOpen: (String) -> Unit = {}, onRestored: () -> Unit = {},
    /** Added to the first card. */
    firstCard: Modifier = Modifier,
) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val phone = LocalFormFactor.current == FormFactor.PHONE
    fun open(p: WatchProgressEntity) {
        if (p.seriesId != null) { onOpen(resumeId(p)); nav.push(Screen.SeriesDetails(p.playlistId, p.seriesId)); return }
        val streamId = p.itemKey.removePrefix("movie:").toLongOrNull() ?: return
        scope.launch {
            val playlist = graph.playlists.get(p.playlistId) ?: return@launch
            val movie = graph.db.vod().movie(p.playlistId, streamId) ?: return@launch
            // A locked group's film goes by its details, which ask for the PIN; with an age limit every film does.
            if (!graph.player.unlocked.value && (app.dayiplayer.data.Parental.ageGated(graph.settings.latest) || app.dayiplayer.data.Parental.libraryLocked(graph.settings.latest, p.playlistId, false, movie.category))) { onOpen(resumeId(p)); nav.push(Screen.MovieDetails(p.playlistId, streamId)); return@launch }
            onOpen(resumeId(p))
            nav.push(Screen.VodPlayer(graph.library.moviePlay(playlist, movie, p.positionMs)))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("Continue watching"), style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
        val rowState = rememberLazyListState()
        val back = remember { FocusRequester() }
        val there = remember { booleanArrayOf(false) }
        // What was just watched moves to the front: the focus goes with it.
        val wantAt = if (backTo == null) -1 else resume.indexOfFirst { resumeId(it.progress) == backTo }
        LaunchedEffect(wantAt) {
            if (wantAt < 0) return@LaunchedEffect
            kotlinx.coroutines.withTimeoutOrNull(500) { while (rowState.layoutInfo.visibleItemsInfo.isEmpty()) withFrameNanos { } }
            if (rowState.layoutInfo.visibleItemsInfo.none { it.index == wantAt }) rowState.scrollToItem(wantAt)
            app.dayiplayer.ui.focusUntilHeld(back) { there[0] }
            onRestored()
        }
        LazyRow(Modifier.roomForFocus(), state = rowState, contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(resume, key = { _, r -> "${r.progress.playlistId}|${r.progress.itemKey}" }) { i, r ->
                val p = r.progress
                val next = r.next
                FocusSurface(
                    onClick = {
                        val series = p.seriesId
                        if (next == null) open(p)
                        else if (series != null && !graph.player.unlocked.value && app.dayiplayer.data.Parental.ageGated(graph.settings.latest)) { onOpen(resumeId(p)); nav.push(Screen.SeriesDetails(p.playlistId, series)) }
                        else { onOpen(resumeId(p)); nav.push(Screen.VodPlayer(next)) }
                    },
                    modifier = Modifier.width(cardWidth).then(if (i == 0) firstCard else Modifier).then(if (i == wantAt) Modifier.focusRequester(back).onFocusChanged { there[0] = it.hasFocus } else Modifier)
                        .onFocusChanged { if (it.hasFocus) onHighlight(r) }.testTag(if (next != null) "library_next_$i" else "library_resume_$i"),
                    onLongClick = { onHold(r) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                ) {
                    Column {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Tokens.Raised)) {
                            RemoteImage(next?.poster ?: p.poster, Modifier.fillMaxSize())
                            if (p.seriesId != null && (p.playlistId to p.seriesId) in newEpisodes) NewEpisodesTag("library_resume_new_${p.seriesId}", Modifier.align(Alignment.TopStart))
                        }
                        // Finished, next episode not known (provider didn't answer): the card opens the series.
                        if (next == null && !p.finished) ProgressLine((p.positionMs.toFloat() / p.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f))
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            // Next episode not known: the series' name (the card opens it), not the episode already watched.
                            Text(next?.title ?: if (p.finished) p.title.substringBefore(" · ") else p.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium))
                            Text(
                                if (next != null || p.finished) t("Next episode") else tf("%s left", clock(p.durationMs - p.positionMs)),
                                style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A Continue watching card: a series' stays the same from one episode to the next. */
internal fun resumeId(p: WatchProgressEntity) = "${p.playlistId}:" + (p.seriesId?.let { "s$it" } ?: p.itemKey)

/** Between a row's id and the card in it, in where the focus goes back to. */
private const val BACK_SEP = '\u001F'

private fun titleId(item: Any) = if (item is MovieEntity) "m${item.playlistId}:${item.streamId}" else "s${(item as SeriesEntity).playlistId}:${item.seriesId}"
