package app.dayiplayer.ui.library

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.unit.sp
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.components.FocusRoom
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import app.dayiplayer.ui.components.Text
import app.dayiplayer.core.xtream.XtreamDetails
import app.dayiplayer.data.SearchText
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.VodSort
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * "Show all" of a row: every film or series of a group (or all of them, or the most recently added films), as a
 * poster grid with group chips; on the TV, what the highlighted title is about beside it.
 */
@Composable
fun LibraryAllScreen(series: Boolean, category: String?, all: Boolean, newestFirst: Boolean = false, onlyGenre: String? = null) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(AppSettings())
    val looked = rememberLibraryLists(settings) ?: return
    // None has films: the one in use (its tabs say they're empty, and why).
    val lists = looked.ifEmpty { listOfNotNull(settings.activePlaylistId) }
    if (lists.isEmpty()) return
    var chosen by rememberSaveable { mutableStateOf(category) }
    var everything by rememberSaveable { mutableStateOf(all) }
    var sort by rememberSaveable { mutableStateOf(if (newestFirst) VodSort.NEWEST else VodSort.PROVIDER) }
    var genre by rememberSaveable { mutableStateOf(onlyGenre) }
    val categories by remember(lists, series) { if (series) graph.db.vod().seriesCategories(lists) else graph.db.vod().movieCategories(lists) }
        .collectAsStateWithLifecycle(emptyList())
    val genres = libraryGenres(lists, series)
    val sortNames = listOf(t("As listed"), t("Newest"), t("A–Z"), t("Rating"))
    val first = remember { FocusRequester() }
    // The poster opened from here: coming back from its page, the focus returns to it (not to the first chip).
    var backTo by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (backTo == null) focusSoon(first) }
    // The groups from the left, as on the Movies and Series pages; OK or a tap shows that group here.
    val touch = LocalFormFactor.current != FormFactor.TV
    var drawer by remember { mutableStateOf(false) }
    var drawerUsed by remember { mutableStateOf(false) }
    val groupsFocus = remember { FocusRequester() }
    // A TV inside a group or a genre: the remote starts on the posters, so Left brings the groups straight back.
    var enter by rememberSaveable { mutableStateOf(!touch && (!all || onlyGenre != null)) }
    var leftFrom by remember { mutableStateOf<String?>(null) } // the poster the groups were opened from
    fun openDrawer(from: String? = null) { leftFrom = from; drawer = true; drawerUsed = true }
    // Left with nothing further left, on the first chip of a row.
    val leftOpens = if (touch) Modifier else Modifier.onPreviewKeyEvent { e ->
        (e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft).also { if (it) openDrawer() }
    }
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    LaunchedEffect(drawer) { if (!drawer && drawerUsed && (!touch || inputMode.inputMode != androidx.compose.ui.input.InputMode.Touch)) { if (leftFrom != null) backTo = leftFrom else if (!enter) focusSoon(groupsFocus) } }
    val chips = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().onSwipe(enabled = touch && !drawer) { drawer = true }) {
    Column(Modifier.fillMaxSize().testTag("library_all_screen")) {
        Column(Modifier.weight(1f).padding(horizontal = Tokens.SafeMargin).padding(top = Tokens.SafeMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (!phone) Box(Modifier.size(46.dp).background(Tokens.Cyan.copy(alpha = 0.16f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    androidx.tv.material3.Icon(
                        if (series) androidx.compose.material.icons.Icons.Rounded.Tv else androidx.compose.material.icons.Icons.Rounded.Movie,
                        contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(24.dp),
                    )
                }
                Text(
                    if (everything) (if (series) t("Series") else t("Movies")) else chosen ?: t("Other"),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = Tokens.Text, fontSize = if (phone) Tokens.TitleSize else 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.3).sp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { // as wide as the row's own room
                GroupsButton(Modifier.focusRequester(groupsFocus).then(leftOpens)) { openDrawer() }
                LazyRow(Modifier.weight(1f).roomForFocus(), state = chips, contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "sort") { Chip(tf("Sort: %s", sortNames[sort]), sort != VodSort.PROVIDER, "library_sort") { sort = (sort + 1) % sortNames.size } }
                    item(key = "all") {
                        Chip(t("All"), everything && sort != VodSort.NEWEST, "library_cat_all", Modifier.focusRequester(first)) {
                            everything = true; chosen = null; genre = null; if (sort == VodSort.NEWEST) sort = VodSort.PROVIDER
                        }
                    }
                    if (lists.size == 1) item(key = "manage") { Chip(t("Manage groups"), false, "library_manage_groups") { nav.push(Screen.ManageLibraryGroups(lists[0], series)) } }
                    item(key = "recent") { Chip(t("Recently added"), everything && sort == VodSort.NEWEST, "library_cat_recent") { everything = true; chosen = null; sort = VodSort.NEWEST } }
                    items(categories, key = { "c:" + it.name }) { c ->
                        Chip("${c.name ?: t("Other")}  ${c.count}", !everything && chosen == c.name, "library_cat_${c.name}") { everything = false; chosen = c.name }
                    }
                }
            }
            if (genres.isNotEmpty()) {
                // A genre picked on the Series page: its chip in view.
                val genreChips = rememberLazyListState()
                LaunchedEffect(Unit) { onlyGenre?.let { genreChips.scrollToItem(1 + genres.indexOf(it).coerceAtLeast(0)) } }
                LazyRow(Modifier.roomForFocus(), state = genreChips, contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item(key = "any") { Chip(t("Every genre"), genre == null, "library_genre_any", leftOpens) { genre = null } }
                    items(genres, key = { "g:$it" }) { g -> Chip(g, genre == g, "library_genre_$g") { genre = if (genre == g) null else g } }
                }
            }
            LibraryGrid(lists, series, everything, chosen, search = "", sort = sort, genre = genre, modifier = Modifier.weight(1f), backTo = backTo, onOpen = { backTo = it }, onRestored = { backTo = null }, onGone = { focusSoon(first); backTo = null },
                enter = enter, onEntered = { enter = false }, onLeft = if (touch) null else ({ openDrawer(it) }))
        }
    }
    if (drawer) LibraryDrawer(
        lists, series, shown = chosen, showsGroup = !everything,
        onPick = { category, all ->
            leftFrom = null; enter = !touch
            everything = all; chosen = category
            if (all) sort = VodSort.NEWEST else if (sort == VodSort.NEWEST) sort = VodSort.PROVIDER
            // Its chip into view (four chips stand before the groups).
            scope.launch { chips.scrollToItem(if (all) 3 else 4 + categories.indexOfFirst { it.name == category }) }
        },
    ) { drawer = false }
    }
}

/** The film or series genres of these playlists, most common first ("Drama, Crime" counts for both). */
@Composable
internal fun libraryGenres(lists: List<Long>, series: Boolean): List<String> {
    val graph = LocalGraph.current
    val values by remember(lists, series) { if (series) graph.db.vod().seriesGenreValues(lists) else graph.db.vod().movieGenreValues(lists) }.collectAsStateWithLifecycle(emptyList())
    return remember(values) {
        values.flatMap { it.split(',', '/', '|') }.map { it.trim() }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(20).map { it.key }
    }
}

/** Posters of films or series (a group, all, a search), paged; on the TV with the highlighted title's details beside them. */
@Composable
internal fun LibraryGrid(
    lists: List<Long>, series: Boolean, all: Boolean, category: String?, search: String, sort: Int, genre: String? = null, modifier: Modifier = Modifier,
    /** The poster ("m<id>" / "s<id>") opened last: [backTo] is it while its page is open, and the focus goes back to it ([onRestored] once it has). */
    backTo: String? = null, onOpen: (String) -> Unit = {}, onRestored: () -> Unit = {},
    /** [backTo]'s poster is not among the titles any more. */
    onGone: suspend () -> Unit = {},
    onSearching: (Boolean) -> Unit = {},
    /** Puts the focus on the first poster once it is there. */
    enter: Boolean = false, onEntered: () -> Unit = {},
    /** Left from the leftmost posters, with the poster the focus was on. */
    onLeft: ((String?) -> Unit)? = null,
) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val tv = LocalFormFactor.current == FormFactor.TV
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val merge = graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest).value.library.mergeCopies
    // Only the kind shown is read: the other one's query cost as much again at every search, on a big library.
    val movies = remember(lists, series, merge, all, category, search, sort, genre) { if (series) emptyFlow() else Pager(PagingConfig(pageSize = 60)) { val vod = graph.db.vod(); val glob = SearchText.glob(search); if (merge) vod.moviesMerged(lists, all, category, glob, sort, genre) else vod.movies(lists, all, category, glob, sort, genre) }.flow }.collectAsLazyPagingItems()
    val shows = remember(lists, series, merge, all, category, search, sort, genre) { if (!series) emptyFlow() else Pager(PagingConfig(pageSize = 60)) { val vod = graph.db.vod(); val glob = SearchText.glob(search); if (merge) vod.seriesMerged(lists, all, category, glob, sort, genre) else vod.series(lists, all, category, glob, sort, genre) }.flow }.collectAsLazyPagingItems()
    val newEpisodes by remember(lists) { newEpisodesOf(graph, lists) }.collectAsStateWithLifecycle(emptySet())
    // The highlighted poster (a film or a series) and the films' details, fetched once each.
    var highlighted by remember { mutableStateOf<Any?>(null) }
    val filmDetails = remember(lists) { mutableStateMapOf<Pair<Long, Long>, XtreamDetails>() }
    val highlightedFilm = (highlighted as? MovieEntity)?.let { it.playlistId to it.streamId }
    LaunchedEffect(highlightedFilm) {
        val id = highlightedFilm ?: return@LaunchedEffect
        if (!tv || id in filmDetails) return@LaunchedEffect
        delay(300) // only the title the viewer stops on, not each one passed
        val playlist = graph.playlists.get(id.first) ?: return@LaunchedEffect
        filmDetails[id] = graph.library.movieDetails(playlist, id.second)
    }
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    // The poster that has the focus, by its key.
    fun highlightedKey() = (highlighted as? MovieEntity)?.let { "m${it.playlistId}:${it.streamId}" } ?: (highlighted as? app.dayiplayer.data.db.SeriesEntity)?.let { "s${it.playlistId}:${it.seriesId}" }
    val back = remember { FocusRequester() }
    val loaded = if (series) shows.itemSnapshotList.items.size else movies.itemSnapshotList.items.size
    val loads = if (series) shows.loadState else movies.loadState
    val loading = listOf(loads.refresh, loads.prepend, loads.append).any { it is androidx.paging.LoadState.Loading }
    LaunchedEffect(backTo, if (series) shows.itemCount else movies.itemCount, loaded, loading) {
        val want = backTo ?: return@LaunchedEffect
        val at = if (series) shows.itemSnapshotList.indexOfFirst { it != null && "s${it.playlistId}:${it.seriesId}" == want }
        else movies.itemSnapshotList.indexOfFirst { it != null && "m${it.playlistId}:${it.streamId}" == want }
        if (at < 0) {
            // Not loaded yet, or gone. Only time with nothing loading counts: a long list takes a while to get there again.
            if (!loading) { delay(3_000); onGone() }
            return@LaunchedEffect
        }
        if (gridState.layoutInfo.visibleItemsInfo.none { it.index == at }) gridState.scrollToItem(at)
        app.dayiplayer.ui.focusUntilHeld(back) { highlightedKey() == want }
        onRestored()
    }
    LaunchedEffect(enter, lists, all, category, genre, loaded > 0) {
        if (!enter || loaded == 0) return@LaunchedEffect
        gridState.scrollToItem(0)
        app.dayiplayer.ui.focusUntilHeld(back) { highlightedKey() != null }
        onEntered()
    }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val leftOpens = if (onLeft == null) Modifier else Modifier
        // Left with nothing further left: no focus change happens at all, so onExit below never hears of it.
        .onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown || e.key != Key.DirectionLeft) return@onPreviewKeyEvent false
            if (!focusManager.moveFocus(FocusDirection.Left)) onLeft(highlightedKey())
            true
        }
        .focusProperties { onExit = { if (requestedFocusDirection == FocusDirection.Left) { cancelFocusChange(); onLeft(highlightedKey()) } } }
        .focusGroup()
    fun focusOn(item: Any?) = { focused: Boolean -> if (focused) highlighted = item else if (highlighted == item) highlighted = null }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val count = if (series) shows.itemCount else movies.itemCount
        // A new search, nothing found yet: still looking, not yet "no titles" (the field shows its spinner). Only with
        // nothing shown: the database's writes (a sync) reload the list too, and the results stay meanwhile.
        val searching = search.isNotEmpty() && count == 0 &&
            (if (series) shows.loadState.refresh else movies.loadState.refresh) is androidx.paging.LoadState.Loading
        LaunchedEffect(searching) { onSearching(searching) }
        if (count == 0 && !searching) {
            val empty = if (search.isNotEmpty()) t("No titles match this search.") else t("Nothing here yet. Movies and series load after the channels; check again in a minute.")
            Text(empty, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyVerticalGrid(
                // Posters stay shorter than the grid, so a highlighted one never needs to scroll itself into view.
                columns = GridCells.Adaptive(if (phone) 104.dp else 130.dp),
                state = gridState,
                modifier = Modifier.weight(1f).then(leftOpens).testTag("library_grid"),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = ListFocusRoom,
            ) {
                if (series) {
                    items(shows.itemCount, key = shows.itemKey { "s${it.playlistId}:${it.seriesId}" }) { i ->
                        val s = shows[i]
                        val wanted = s != null && (backTo == "s${s.playlistId}:${s.seriesId}" || (enter && i == 0))
                        PosterCard(s?.name.orEmpty(), s?.cover, "library_item_$i", focusOn(s), newTag = s?.takeIf { (it.playlistId to it.seriesId) in newEpisodes }?.let { "library_new_${it.seriesId}" },
                            focusRequester = back.takeIf { wanted }) {
                            s?.let { onOpen("s${it.playlistId}:${it.seriesId}"); nav.push(Screen.SeriesDetails(it.playlistId, it.seriesId)) }
                        }
                    }
                } else {
                    items(movies.itemCount, key = movies.itemKey { "m${it.playlistId}:${it.streamId}" }) { i ->
                        val m = movies[i]
                        val wanted = m != null && (backTo == "m${m.playlistId}:${m.streamId}" || (enter && i == 0))
                        PosterCard(m?.name.orEmpty(), m?.poster, "library_item_$i", focusOn(m), focusRequester = back.takeIf { wanted }) {
                            m?.let { onOpen("m${it.playlistId}:${it.streamId}"); nav.push(Screen.MovieDetails(it.playlistId, it.streamId)) }
                        }
                    }
                }
            }
            if (tv) InfoPanel(highlighted, (highlighted as? MovieEntity)?.let { filmDetails[it.playlistId to it.streamId] })
        }
    }
}

@Composable
internal fun SearchField(query: String, busy: Boolean = false, onChange: (String) -> Unit) =
    TvTextField(
        "", query, onChange, tag = "library_search", hint = t("Type what you’re looking for…"), keyboardType = KeyboardType.Text,
        clearable = true, pill = true, leadingIcon = androidx.compose.material.icons.Icons.Rounded.Search, busy = busy,
    )

/** What the highlighted film or series is about (TV): name, year, genre, rating and the description. */
@Composable
private fun InfoPanel(item: Any?, film: XtreamDetails?) {
    Column(Modifier.width(300.dp).fillMaxHeight().testTag("library_info"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val d = shownInfo(item, film).details
        when (item) {
            is MovieEntity -> TitleInfo(item.name, filmParts(d), d.rating, d.plot, 12)
            is SeriesEntity -> TitleInfo(item.name, listOfNotNull(d.year, d.genre), d.rating, d.plot, 12)
        }
    }
}

/** A title's name, its facts (year, genre, length), its rating and the start of its description. */
@Composable
internal fun TitleInfo(name: String, parts: List<String>, rating: String?, plot: String?, plotLines: Int, big: Boolean = false, nameLines: Int = 2, small: Boolean = false) {
    Text(
        name, maxLines = nameLines, overflow = TextOverflow.Ellipsis,
        style = if (big) TextStyle(color = Tokens.Text, fontSize = if (small) 28.sp else 36.sp, fontWeight = FontWeight.ExtraBold, lineHeight = if (small) 33.sp else 42.sp, letterSpacing = (-0.3).sp)
        else TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.SemiBold),
    )
    MetaLine(parts, rating)
    plot?.let { Text(it, maxLines = plotLines, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)) }
}

/** Facts side by side with room between them, and the rating in a small pill (no dots or separators). */
@Composable
internal fun MetaLine(parts: List<String>, rating: String?, badges: List<Pair<String, String>> = emptyList()) {
    val shownRating = rating?.trim()?.takeIf { r -> r.isNotEmpty() && r.toDoubleOrNull()?.let { it > 0 } != false }
    if (parts.isEmpty() && shownRating == null && badges.isEmpty()) return
    // Wrapping onto a second line where the room ends (a phone's card): a squeezed pill broke its "★ 6.1" in two.
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        parts.forEach { Text(it, maxLines = 1, softWrap = false, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium)) }
        shownRating?.let {
            Text(
                "★ $it", Modifier.background(Tokens.Raised, Tokens.PillShape).padding(horizontal = 10.dp, vertical = 3.dp), maxLines = 1, softWrap = false,
                style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
            )
        }
        // IMDb / Rotten Tomatoes (with the viewer's keys).
        badges.forEach { (tag, text) ->
            Text(
                text, Modifier.testTag(tag).background(Tokens.Raised, Tokens.PillShape).padding(horizontal = 10.dp, vertical = 3.dp), maxLines = 1, softWrap = false,
                style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

internal fun filmParts(d: XtreamDetails) = listOfNotNull(d.year, d.genre, d.durationSec?.let { runtime(it) })

/** A film's or an episode's length: "1 h 32 min". */
internal fun runtime(seconds: Int): String = app.dayiplayer.ui.components.hoursMinutes((seconds + 30) / 60)

@Composable
internal fun Chip(label: String, selected: Boolean, tag: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick, modifier = modifier.testTag(tag), shape = Tokens.PillShape, scale = 1.04f,
        container = if (selected) Tokens.Selected else Tokens.Cell,
    ) {
        Text(label, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp), maxLines = 1, style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Medium))
    }
}

/**
 * Series with episodes added since the viewer last watched or opened them (the provider's dates), and followed series
 * ("Notify me") whose daily check found new ones.
 */
internal fun newEpisodesOf(graph: app.dayiplayer.AppGraph, lists: List<Long>): kotlinx.coroutines.flow.Flow<Set<Pair<Long, Long>>> =
    kotlinx.coroutines.flow.combine(
        lists.map { pid ->
            kotlinx.coroutines.flow.combine(graph.db.vod().seriesWithNewEpisodes(pid), app.dayiplayer.data.Follows.newSeries(graph.settings, pid)) { a, b -> (a + b).map { pid to it } }
        },
    ) { all -> all.flatMapTo(HashSet()) { it } }

/** The "New episodes" mark on a series' picture ([label]: another text in its place). */
@Composable
internal fun NewEpisodesTag(tag: String, modifier: Modifier, label: String? = null) {
    Text(
        label ?: t("New episodes"),
        modifier.padding(6.dp).background(Tokens.Cyan, Tokens.PillShape).padding(horizontal = 8.dp, vertical = 3.dp).testTag(tag),
        style = TextStyle(color = Tokens.Background, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
    )
}

/** A poster with its title under it; [newTag] marks a series with new episodes. [width] fixes its size in a row. */
@Composable
internal fun PosterCard(
    title: String, poster: String?, tag: String, onFocus: (Boolean) -> Unit = {}, newTag: String? = null, width: Dp? = null, rank: Int? = null, newLabel: String? = null,
    focusRequester: FocusRequester? = null,
    /** A line under the title ("Yesterday"). */
    caption: String? = null,
    onClick: () -> Unit,
) {
    FocusSurface(
        onClick = onClick, modifier = (if (width != null) Modifier.width(width) else Modifier).testTag(tag).then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier).onFocusChanged { onFocus(it.hasFocus) },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), scale = 1.05f,
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(Tokens.Raised), contentAlignment = Alignment.Center) {
                Text(title.take(1), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.TitleSize))
                RemoteImage(poster, Modifier.fillMaxSize())
                // Top 10: its place, large, in the corner.
                if (rank != null) {
                    Text(
                        "$rank", Modifier.align(Alignment.BottomStart).padding(6.dp).background(Tokens.Background.copy(alpha = 0.85f), Tokens.SmallShape).padding(horizontal = 10.dp),
                        style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.TitleSize, fontWeight = FontWeight.Bold),
                    )
                }
                // A series with episodes added since the viewer last watched or opened it.
                if (newTag != null) NewEpisodesTag(newTag, Modifier.align(Alignment.TopStart), newLabel)
            }
            Text(
                title, maxLines = if (width != null) 1 else 2, minLines = if (width != null) 1 else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 9.dp, end = 9.dp, top = 8.dp, bottom = if (caption == null) 8.dp else 2.dp), style = TextStyle(color = Tokens.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
            if (caption != null) Text(caption, maxLines = 1, modifier = Modifier.padding(start = 9.dp, end = 9.dp, bottom = 8.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = 12.sp))
        }
    }
}
