package app.dayiplayer.ui.home

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.BoxWithConstraints
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import app.dayiplayer.data.HomeFeed
import app.dayiplayer.data.HomeSections
import app.dayiplayer.data.LiveHome
import app.dayiplayer.data.OnNow
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.Reminders
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.Tracker
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.player.ExternalPlayer
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.TopBarState
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.FocusRoom
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ProgressLine
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.components.progressOf
import app.dayiplayer.ui.components.rememberNow
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.components.showWhole
import app.dayiplayer.ui.guide.UpcomingChoices
import app.dayiplayer.ui.library.PosterCard
import app.dayiplayer.ui.library.ResumeRow
import app.dayiplayer.ui.library.rememberCopyKeys
import app.dayiplayer.ui.library.rememberLibraryLists
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf

/** The room over the top of a TV's page. */
private val TV_TOP = 12.dp

/** In where the focus goes back to: a Continue watching card, not a show's. */
private const val FILM = "resume:"

/** The newest films and series of the films' playlist [pid]; empty without one. */
private class NewTitles(val films: List<MovieEntity>, val series: List<SeriesEntity>)

/** What the page showed last: opened again it is there at once, and brought up to date. Not with profiles on (as Sports and Radar). */
private object LastHome {
    var of: Pair<Long, LiveHome>? = null
    var titles: NewTitles? = null
    var listed: Map<String, List<Any>> = emptyMap()
}

/**
 * The home page: the app's name with settings, search, accounts, weather and clock; a banner of newly added films and
 * series; then the sections the viewer keeps, in their order ([HomeSections]; by default the films to go on with, what's on
 * now on the favourites, the newest films and series, the channels watched last, sport on now, what starts soon and
 * tonight; TMDB's and Simkl's lists and the viewer's own when turned on). OK plays what is on; a show to come can be reminded,
 * recorded or its channel watched. On a TV or tablet the header is the top bar's ([app.dayiplayer.ui.TopBarFrame]).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun HomeScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val pid = settings.activePlaylistId
    val cached = remember { LastHome.of?.takeIf { it.first == graph.settings.latest.activePlaylistId && !graph.settings.latest.profiles }?.second }
    // With something cached there are no profiles, so no kids.
    val kidsKnown by graph.profiles.kidsOn.collectAsStateWithLifecycle(if (cached == null) null else false)
    val kids = kidsKnown != false // until it is known, no films
    var home by remember { mutableStateOf(cached) }
    var sports by remember { mutableStateOf<List<ProgrammeHit>>(emptyList()) }
    // The playlists Movies & Series show; null while looking.
    val lists = rememberLibraryLists(settings)
    val filmLists = lists.orEmpty()
    val films by remember(filmLists) { if (filmLists.isEmpty()) flowOf(emptyList()) else graph.library.continueWatching(filmLists) }.collectAsStateWithLifecycle(emptyList())
    val fresh by remember(lists) {
        val ids = lists
        when {
            ids == null -> emptyFlow() // keeps what was cached
            ids.isEmpty() -> flowOf(NewTitles(emptyList(), emptyList()))
            // Twice as many as shown: copies of a title count as one.
            else -> combine(graph.db.vod().recentMovies(ids, 40), graph.db.vod().recentSeries(ids, 40), ::NewTitles)
        }
    }.collectAsStateWithLifecycle(cached?.let { LastHome.titles })
    LaunchedEffect(fresh) { fresh?.let { LastHome.titles = it } }
    LaunchedEffect(Unit) { graph.appScope.launch { graph.trackers.pull() } }
    // With "Merge copies", a title in two qualities or two playlists is one card.
    val copies = rememberCopyKeys(settings)
    val now = rememberNow()
    var accounts by rememberSaveable { mutableStateOf(false) }
    var upcoming by remember { mutableStateOf<ProgrammeHit?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { delay(2_500); toast = null } }

    val sections = settings.menu.home
    val sectionIds = sections.shown()
    val showSports = settings.showSports && HomeSections.SPORTS in sectionIds
    // The lists from outside (TMDB's, the viewer's own, Simkl's): the titles of them these playlists have. Key and
    // account are read from the settings, so that rows shown before don't go while they are looked for.
    val listIds = sectionIds.filter { id ->
        when {
            HomeSections.fromTmdb(id) -> !settings.tmdbKey.isNullOrBlank()
            id in HomeSections.SIMKL_WATCHLIST -> Tracker.SIMKL.account(settings) != null
            else -> id in HomeSections.SIMKL
        }
    }.takeIf { !kids && settings.menu.library }.orEmpty()
    val trackerStates by remember { graph.trackers.states }.collectAsStateWithLifecycle(emptyMap())
    val watchlist = trackerStates[Tracker.SIMKL]?.watchlist.takeIf { listIds.any { it in HomeSections.SIMKL_WATCHLIST } }
    val listed by produceState(LastHome.listed, lists, listIds, settings.language, watchlist) {
        val ids = lists ?: return@produceState
        listRows(graph, ids, listIds, watchlist, value) { value = it; LastHome.listed = it }
    }

    // While on screen: again every half minute, as programmes end and favourites change.
    LifecycleStartEffect(pid, showSports) {
        val job = scope.launch {
            while (pid != null) {
                runCatching { graph.channels.liveHome(pid) }.getOrNull()?.let { home = it; LastHome.of = pid to it }
                sports = if (!showSports) emptyList() else
                    runCatching { graph.channels.sports(pid).onNow.map { ProgrammeHit(it.programme, it.channels.first()) } }.getOrDefault(emptyList()).take(20)
                delay(30_000)
            }
        }
        onStopOrDispose { job.cancel() }
    }

    fun play(c: ChannelEntity) {
        val handedOff = ExternalPlayer.handOffIfAlways(context, graph.settings.latest.alwaysExternalPlayer, c.streamUrl, c.name) {
            Toast.makeText(context, t("No other video player is installed"), Toast.LENGTH_SHORT).show()
        }
        if (!handedOff) graph.openChannel.value = c.playlistId to c.stableKey // AppRoot tunes it, in its own playlist, and goes fullscreen
    }

    // Coming back from a film's page or a dialog, the focus is where it was.
    val first = remember { FocusRequester() }
    var focusedTag by rememberSaveable { mutableStateOf<String?>(null) }
    val tv = LocalFormFactor.current == FormFactor.TV
    // A TV page opened fresh starts on Home in the top bar (ui/TopBar.kt); coming back, on what had the focus.
    LaunchedEffect(Unit) { if (tv && focusedTag == null) TopBarState.focus() }
    val library = !kids && settings.menu.library
    // Nothing of the page before the banner's titles are there: its rows would show first, then move down for the banner.
    val shown = home.takeIf { kidsKnown != null && (!library || fresh != null) }
    val ready = shown != null
    val showFilms = ready && !kids && films.isNotEmpty() && filmLists.isNotEmpty() && HomeSections.CONTINUE in sectionIds
    val newFilms = remember(fresh, copies, library) {
        if (!library) emptyList() else fresh?.films.orEmpty().distinctBy { copies.of(false, it.playlistId, it.streamId) }.take(20)
    }
    val newSeries = remember(fresh, copies, library) {
        if (!library) emptyList() else fresh?.series.orEmpty().distinctBy { copies.of(true, it.playlistId, it.seriesId) }.take(20)
    }
    val bannerOn = sections.isOn(HomeSections.BANNER)
    val banner = remember(newFilms, newSeries, bannerOn) { if (bannerOn) HomeFeed.banner<Any>(newFilms, newSeries) else emptyList() }
    // The sections that have something, in the viewer's order.
    val rows: List<HomeRow> = if (shown == null) emptyList() else sectionIds.mapNotNull { id ->
        fun channels(title: String, cells: List<Cell>) = Shelf("home_$id", title, cells).takeIf { cells.isNotEmpty() }
        fun posters(title: String, items: List<Any>) = Posters("home_$id", id, title, items).takeIf { items.isNotEmpty() }
        when (id) {
            HomeSections.CONTINUE -> Resume.takeIf { showFilms }
            HomeSections.FAVORITES -> channels(t("Favorites on now"), shown.favorites.map(::Cell))
            HomeSections.RECENT -> channels(t("Watched last"), shown.recent.map(::Cell))
            HomeSections.SPORTS -> channels(t("Sports on now"), sports.map(::Cell))
            HomeSections.SOON -> channels(t("Starting soon"), shown.soon.map(::Cell))
            HomeSections.TONIGHT -> channels(t("Tonight"), shown.tonight.map(::Cell))
            HomeSections.NEW_FILMS -> posters(t("Newly added films"), newFilms)
            HomeSections.NEW_SERIES -> posters(t("Newly added series"), newSeries)
            else -> posters(sectionTitle(sections, id), listed[id].orEmpty().takeIf { id in listIds }.orEmpty())
        }
    }
    val empty = ready && banner.isEmpty() && rows.isEmpty()
    // Gone to a Continue watching card: its row puts the focus back, not the first show.
    val onFilm = focusedTag?.startsWith(FILM) == true
    // Hold on a Continue watching card: its menu. A card it takes off leaves the focus to its neighbour.
    var holding by remember { mutableStateOf<app.dayiplayer.data.Resume?>(null) }
    var gone by remember { mutableStateOf<Pair<app.dayiplayer.data.Resume, Int>?>(null) } // the card and its place
    LaunchedEffect(gone, holding, films) {
        val (card, at) = gone ?: return@LaunchedEffect
        if (holding != null || films.any { it.progress.itemKey == card.progress.itemKey }) return@LaunchedEffect
        gone = null
        if (!tv) return@LaunchedEffect
        val id = app.dayiplayer.ui.library.resumeId(card.progress)
        val to = films.firstOrNull { app.dayiplayer.ui.library.resumeId(it.progress) == id } ?: films.getOrNull(at) ?: films.lastOrNull()
        if (to != null) focusedTag = FILM + app.dayiplayer.ui.library.resumeId(to.progress) else { focusedTag = null; delay(50); focusSoon(first) }
    }
    LaunchedEffect(ready, empty) { if (ready && !onFilm) focusSoon(first) }
    LaunchedEffect(Unit) { if (onFilm) { delay(3_000); if (focusedTag?.startsWith(FILM) == true) { focusedTag = null; delay(50); focusSoon(first) } } } // it is gone
    LaunchedEffect(upcoming, accounts) { if (upcoming == null && !accounts && ready && !onFilm) focusSoon(first) }

    val reminders = remember(settings.reminders) { Reminders.keys(settings) }
    val card = if (phone) 220.dp else 268.dp
    // Smaller than the shows' cards: four across a TV, and more of the next row in sight.
    val resumeCard = if (phone) 180.dp else if (tv) 200.dp else 220.dp
    val side = if (phone) 16.dp else Tokens.SafeMargin
    // Down from the menu, or on a phone, the focus is on what had it, else on the banner, else on the first card.
    val playlists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    // A TV's and a tablet's header is the top bar's, over every page.
    val headerTags = if (phone) listOf("home_account") else emptyList()
    val bannerTags = if (banner.isEmpty()) emptyList() else listOf("hero_play", "hero_info")
    // The Continue watching row looks after its own focus.
    val cardTags = rows.flatMap { r ->
        when (r) {
            is Shelf -> r.cells.indices.map { "${r.tag}_$it" }
            is Posters -> r.items.indices.map { "${r.tag}_$it" }
            Resume -> emptyList()
        }
    }
    val tags = headerTags + bannerTags + cardTags
    val target = focusedTag?.takeIf { it in tags } ?: bannerTags.firstOrNull() ?: cardTags.firstOrNull()
    fun held(tag: String): Modifier =
        (if (tag == target) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) focusedTag = tag }

    // A show that began (or ended) leaves its row, and with it went the focus: to the card in its place. A remote's only: a finger scrolls.
    var focusInside by remember { mutableStateOf(false) }
    LaunchedEffect(tags.size, home, sports, listed) { if (tv && ready && upcoming == null && !accounts && !onFilm) { delay(100); if (!focusInside && !TopBarState.focused) focusSoon(first) } }

    val list = rememberLazyListState()
    // The banner's picture lies behind the page, header and all: from the page's top to the banner's foot, and it
    // leaves with the banner as the page scrolls.
    var art by remember { mutableStateOf<HeroArt?>(null) }
    var pageTop by remember { mutableFloatStateOf(0f) }
    var artFoot by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { pageTop = it.positionInRoot().y }) {
    art?.takeIf { banner.isNotEmpty() && artFoot > 0 }?.let { shownArt ->
        // On a TV and a tablet the top bar's header is above the page: the picture reaches up behind it.
        val over = if (phone) 0 else TopBarState.height
        HomeHeroArt(
            shownArt, phone,
            Modifier.fillMaxWidth().layout { measurable, constraints ->
                val picture = measurable.measure(constraints.copy(minHeight = artFoot + over, maxHeight = artFoot + over))
                layout(picture.width, artFoot) { picture.place(0, -over) }
            }.graphicsLayer {
                val gone = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else artFoot.toFloat()
                translationY = -gone
                alpha = (1f - gone / artFoot).coerceIn(0f, 1f)
            },
        )
    }
    Column(Modifier.fillMaxSize().onFocusChanged { focusInside = it.hasFocus }.testTag("home_screen")) {
        // The films' row loads after the shows: back to it.
        LaunchedEffect(showFilms, ready) {
            if (onFilm && showFilms && list.layoutInfo.visibleItemsInfo.none { it.key == "films" }) list.scrollToItem(1 + rows.indexOf(Resume))
        }
        // On a phone or tablet held upright the banner leaves room for the header over it and the whole Continue watching
        // row under it: title, the card's picture and its two lines.
        var headerHeight by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val rowHeight = resumeCard * 9 / 16 + 100.dp * density.fontScale.coerceAtLeast(1f)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val above = side + if (phone) with(density) { headerHeight.toDp() } + 14.dp else 0.dp
            // The day under the list takes the floating bar's room itself.
            val barRoom = if (phone && settings.menu.dayBottom) 0.dp else app.dayiplayer.ui.phone.LocalBarRoom.current
            val room = maxHeight - above - (if (phone) 18.dp else 22.dp) - rowHeight - barRoom
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (phone) 18.dp else 22.dp),
                contentPadding = PaddingValues(start = side, end = side, top = if (tv) TV_TOP else side, bottom = side + barRoom),
            ) {
                item(key = "top") {
                    // Up to the banner: the whole top of the page shows.
                    Column(
                        if (tv) Modifier.showWhole(above = TV_TOP) else Modifier,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (phone) Box(Modifier.onSizeChanged { headerHeight = it.height }) {
                            app.dayiplayer.ui.phone.PhoneTopRow({ accounts = true }, Modifier.testTag("home_header"), button = { held(it).testTag(it) })
                        }
                        if (banner.isNotEmpty()) HomeHero(
                            banner, phone, play = held("hero_play"), info = held("hero_info"), room = room,
                            modifier = Modifier.onGloballyPositioned {
                                if (list.firstVisibleItemIndex == 0) artFoot = (it.positionInRoot().y - pageTop).toInt() + it.size.height + list.firstVisibleItemScrollOffset
                            },
                            onArt = { art = it },
                        )
                    }
                }
                if (empty) item(key = "empty") {
                    Column(Modifier.testTag("home_empty"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(t("Your favourites and the channels you watched last show here, with what's on now and later today. Hold OK on a channel to add it to Favorites."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                        ActionButton(t("Back"), { nav.back() }, Modifier.focusRequester(first))
                    }
                }
                fun resumeRow() = item(key = "films") {
                    val newEpisodes by remember(filmLists) { app.dayiplayer.ui.library.newEpisodesOf(graph, filmLists) }.collectAsStateWithLifecycle(emptySet())
                    ResumeRow(
                        films, resumeCard, newEpisodes, 
                        backTo = focusedTag?.takeIf { onFilm }?.removePrefix(FILM),
                        onOpen = { focusedTag = FILM + it }, onRestored = { focusedTag = null },
                        onHold = { holding = it },
                    )
                }
                fun channelRow(row: Shelf) = item(key = row.tag) {
                    Column(Modifier.testTag(row.tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RowTitle(row.title)
                        LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(row.cells, key = { _, c -> if (row.tag == "home_favorites" || row.tag == "home_recent") c.channel.id else "${c.channel.id}|${c.programme?.id}" }) { i, c ->
                                val tag = "${row.tag}_$i"
                                val later = c.upcoming(now)
                                ShowCard(
                                    c, now, later && c.programme?.let { Reminders.key(c.channel.playlistId, c.channel.stableKey, it.startMs) } in reminders,
                                    Modifier.width(card).then(held(tag)).testTag(tag),
                                ) { if (later) upcoming = ProgrammeHit(c.programme!!, c.channel) else play(c.channel) }
                            }
                        }
                    }
                }
                val poster = if (phone) 108.dp else 136.dp
                fun posterRow(row: Posters) = item(key = if (row.id == HomeSections.NEW_FILMS || row.id == HomeSections.NEW_SERIES) row.id else row.tag) {
                    Column(Modifier.testTag(row.tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RowTitle(row.title)
                        LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(row.items, key = { _, it -> if (it is MovieEntity) "m${it.playlistId}:${it.streamId}" else (it as SeriesEntity).let { s -> "s${s.playlistId}:${s.seriesId}" } }) { i, title ->
                                val tag = "${row.tag}_$i"
                                // Only the newly added rows say when: a list's titles are in it for other reasons.
                                val dated = row.id == HomeSections.NEW_FILMS || row.id == HomeSections.NEW_SERIES
                                Box {
                                    when (title) {
                                        is MovieEntity -> PosterCard(
                                            title.name, title.poster, tag, { if (it) focusedTag = tag }, width = poster,
                                            focusRequester = first.takeIf { tag == target }, caption = if (dated) added(title.addedAt, now) else null,
                                        ) { nav.push(Screen.MovieDetails(title.playlistId, title.streamId)) }
                                        is SeriesEntity -> PosterCard(
                                            title.name, title.cover, tag, { if (it) focusedTag = tag }, width = poster,
                                            focusRequester = first.takeIf { tag == target }, caption = if (dated) added(title.lastModified, now) else null,
                                        ) { nav.push(Screen.SeriesDetails(title.playlistId, title.seriesId)) }
                                    }
                                }
                            }
                        }
                    }
                }
                rows.forEach { row ->
                    when (row) {
                        Resume -> resumeRow()
                        is Shelf -> channelRow(row)
                        is Posters -> posterRow(row)
                    }
                }
            }
        }
        if (phone && settings.menu.dayBottom) app.dayiplayer.ui.phone.PhoneDayFooter()
    }
    }
    // A phone or tablet: Back on the home page leaves the app (it went to the live TV screen under it first). Before
    // the windows below, so their Back comes first. A TV does this from the top bar (ui/TopBar.kt).
    var exit by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = !tv) {
        if (settings.confirmExit) exit = true else (context as? android.app.Activity)?.finish()
    }
    if (exit) {
        app.dayiplayer.ui.components.ExitDialog(onLeave = { (context as? android.app.Activity)?.finish() }, onStay = { exit = false })
    }
    if (accounts) {
        HomeAccount(settings, onClose = { accounts = false }) { add ->
            accounts = false
            app.dayiplayer.ui.settings.settingsOpenPlaylists(add)
            nav.push(Screen.Settings)
        }
    }
    upcoming?.let { hit ->
        androidx.activity.compose.BackHandler { upcoming = null }
        UpcomingChoices(hit.channel, hit.programme, onClose = { upcoming = null }, onMessage = { toast = it }, onWatch = { upcoming = null; play(hit.channel) })
    }
    holding?.let { card ->
        app.dayiplayer.ui.library.ResumeMenu(
            card, onOpen = { focusedTag = FILM + app.dayiplayer.ui.library.resumeId(card.progress) },
            onGone = { gone = card to films.indexOf(card).coerceAtLeast(0) },
        ) { holding = null }
    }
    toast?.let { app.dayiplayer.ui.player.Toast(it) }
}

@Composable
private fun RowTitle(title: String) = Text(title, style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))

/** When a title came: "Today", "3 days ago"; a date after two months; nothing when the provider gave none. */
private fun added(at: Long?, now: Long): String? {
    val days = HomeFeed.daysSince(at, now) ?: return null
    return when {
        days == 0 -> t("Today")
        days == 1 -> t("Yesterday")
        days < 7 -> tf("%d days ago", days)
        days < 14 -> t("1 week ago")
        days < 60 -> tf("%d weeks ago", days / 7)
        else -> app.dayiplayer.ui.mediumDate(at!!)
    }
}

/** One section under the banner. */
private sealed interface HomeRow

/** Continue watching. */
private data object Resume : HomeRow

private class Shelf(val tag: String, val title: String, val cells: List<Cell>) : HomeRow

/** Films and series ([MovieEntity], [SeriesEntity]) of the section [id]. */
private class Posters(val tag: String, val id: String, val title: String, val items: List<Any>) : HomeRow

/** A channel with the show its card is about. */
private class Cell(val channel: ChannelEntity, val programme: ProgrammeEntity?) {
    constructor(o: OnNow) : this(o.channel, o.programme)
    constructor(h: ProgrammeHit) : this(h.channel, h.programme)

    fun upcoming(now: Long) = programme != null && programme.startMs > now
}

@Composable
private fun ShowCard(c: Cell, now: Long, reminded: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = c.programme
    FocusSurface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(16.dp), scale = 1.04f) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ChannelLogo(c.channel, 40.dp)
                NameText(c.channel.name, twoLines = false, scroll = app.dayiplayer.ui.components.LocalSurfaceFocused.current.value, modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                app.dayiplayer.ui.components.ListMark(c.channel.playlistId)
                if (reminded) Icon(Icons.Rounded.Notifications, contentDescription = t("Reminder set"), tint = Tokens.Cyan, modifier = Modifier.size(18.dp))
            }
            // Two lines always, so the cards of a row are as high as each other.
            Text(
                p?.title ?: t("No programme information"), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = if (p == null) Tokens.TextSecondary else Tokens.Text, fontSize = 15.sp, fontWeight = if (p == null) FontWeight.Normal else FontWeight.Bold, lineHeight = 20.sp),
            )
            Text(p?.let { formatTime(it.startMs) + " – " + formatTime(it.stopMs) }.orEmpty(), maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            if (p != null && p.startMs <= now) ProgressLine(progressOf(p.startMs, p.stopMs, now)) else Box(Modifier.height(3.dp))
        }
    }
}
