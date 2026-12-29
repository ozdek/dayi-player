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
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.data.HomeFeed
import app.dayiplayer.data.LiveHome
import app.dayiplayer.data.OnNow
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.Reminders
import app.dayiplayer.data.WeatherPlace
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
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

/** In where the focus goes back to: a Continue watching card, not a show's. */
private const val FILM = "resume:"

/** The newest films and series of the films' playlist [pid]; empty without one. */
private class NewTitles(val films: List<MovieEntity>, val series: List<SeriesEntity>)

/** What the page showed last: opened again it is there at once, and brought up to date. Not with profiles on (as Sports and Radar). */
private object LastHome {
    var of: Pair<Long, LiveHome>? = null
    var titles: NewTitles? = null
}

/**
 * The home page: the app's name with settings, search, accounts, weather and clock; a banner of newly added films and
 * series; the films to go on with; what's on now on the favourites; the newest films and series; then the channels watched
 * last, sport on now, what starts soon and tonight. OK plays what is on; a show to come can be reminded, recorded or its
 * channel watched. On a TV or tablet the header is the top bar's ([app.dayiplayer.ui.TopBarFrame]).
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
    val place = remember(settings.menu.weatherPlace) { WeatherPlace.decode(settings.menu.weatherPlace) }
    val weather = weatherNow(place)
    var upcoming by remember { mutableStateOf<ProgrammeHit?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { delay(2_500); toast = null } }

    // While on screen: again every half minute, as programmes end and favourites change.
    LifecycleStartEffect(pid, settings.showSports) {
        val job = scope.launch {
            while (pid != null) {
                runCatching { graph.channels.liveHome(pid) }.getOrNull()?.let { home = it; LastHome.of = pid to it }
                sports = if (!settings.showSports) emptyList() else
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
    val showFilms = ready && !kids && films.isNotEmpty() && filmLists.isNotEmpty()
    val newFilms = remember(fresh, copies, library) {
        if (!library) emptyList() else fresh?.films.orEmpty().distinctBy { copies.of(false, it.playlistId, it.streamId) }.take(20)
    }
    val newSeries = remember(fresh, copies, library) {
        if (!library) emptyList() else fresh?.series.orEmpty().distinctBy { copies.of(true, it.playlistId, it.seriesId) }.take(20)
    }
    val banner = remember(newFilms, newSeries) { HomeFeed.banner<Any>(newFilms, newSeries) }
    val empty = ready && shown?.isEmpty == true && sports.isEmpty() && !showFilms && banner.isEmpty()
    // Gone to a Continue watching card: its row puts the focus back, not the first show.
    val onFilm = focusedTag?.startsWith(FILM) == true
    LaunchedEffect(ready, empty) { if (ready && !onFilm) focusSoon(first) }
    LaunchedEffect(Unit) { if (onFilm) { delay(3_000); if (focusedTag?.startsWith(FILM) == true) { focusedTag = null; delay(50); focusSoon(first) } } } // it is gone
    LaunchedEffect(upcoming, accounts) { if (upcoming == null && !accounts && ready && !onFilm) focusSoon(first) }

    val reminders = remember(settings.reminders) { Reminders.keys(settings) }
    val card = if (phone) 220.dp else 268.dp
    // Smaller than the shows' cards: four across a TV, and more of the next row in sight.
    val resumeCard = if (phone) 180.dp else if (tv) 200.dp else 220.dp
    val side = if (phone) 16.dp else Tokens.SafeMargin
    // The rows in order. Down from the menu, or on a phone, the focus is on what had it, else on the banner, else on the first card.
    val playlists by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    val favorites = Shelf("home_favorites", t("Favorites on now"), shown?.favorites.orEmpty().map(::Cell))
    val rows = if (shown == null) emptyList() else listOf(
        Shelf("home_recent", t("Watched last"), shown.recent.map(::Cell)),
        Shelf("home_sports", t("Sports on now"), sports.map(::Cell)),
        Shelf("home_soon", t("Starting soon"), shown.soon.map(::Cell)),
        Shelf("home_tonight", t("Tonight"), shown.tonight.map(::Cell)),
    ).filter { it.cells.isNotEmpty() }
    // A TV's and a tablet's header is the top bar's, over every page.
    val headerTags = if (phone) listOf("home_account") else emptyList()
    val bannerTags = if (banner.isEmpty()) emptyList() else listOf("hero_play", "hero_info")
    val cardTags = (listOf(favorites) + rows).flatMap { r -> r.cells.indices.map { "${r.tag}_$it" } }
    val tags = headerTags + bannerTags + cardTags +
        List(newFilms.size) { "home_new_films_$it" } + List(newSeries.size) { "home_new_series_$it" }
    val target = focusedTag?.takeIf { it in tags } ?: bannerTags.firstOrNull() ?: cardTags.firstOrNull()
        ?: "home_new_films_0".takeIf { newFilms.isNotEmpty() } ?: "home_new_series_0".takeIf { newSeries.isNotEmpty() }
    fun held(tag: String): Modifier =
        (if (tag == target) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) focusedTag = tag }

    // A show that began (or ended) leaves its row, and with it went the focus: to the card in its place. A remote's only: a finger scrolls.
    var focusInside by remember { mutableStateOf(false) }
    LaunchedEffect(tags.size, home, sports) { if (tv && ready && upcoming == null && !accounts && !onFilm) { delay(100); if (!focusInside && !TopBarState.focused) focusSoon(first) } }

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
            if (onFilm && showFilms && list.layoutInfo.visibleItemsInfo.none { it.key == "films" }) list.scrollToItem(1)
        }
        // On a phone or tablet held upright the banner leaves room for the header over it and the whole Continue watching
        // row under it: title, the card's picture and its two lines.
        var headerHeight by remember { mutableIntStateOf(0) }
        val density = LocalDensity.current
        val rowHeight = resumeCard * 9 / 16 + 100.dp * density.fontScale.coerceAtLeast(1f)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val above = side + if (phone) with(density) { headerHeight.toDp() } + 14.dp else 0.dp
            val room = maxHeight - above - (if (phone) 18.dp else 22.dp) - rowHeight
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (phone) 18.dp else 22.dp),
                contentPadding = PaddingValues(start = side, end = side, top = if (tv) 12.dp else side, bottom = side),
            ) {
                item(key = "top") {
                    // Up to the banner or the buttons: the whole top of the page shows.
                    Column(
                        Modifier.onFocusChanged { if (it.hasFocus && tv) scope.launch { list.animateScrollToItem(0) } },
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (phone) Box(Modifier.onSizeChanged { headerHeight = it.height }) {
                            HomeHeader(
                                phone, weather, place?.name, accounts = !kids || settings.profiles,
                                onSettings = { nav.push(Screen.Settings) }, onSearch = { nav.push(Screen.Search) }, onAccounts = { accounts = true },
                                button = { held(it).testTag(it) },
                            )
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
                if (showFilms) item(key = "films") {
                    val newEpisodes by remember(filmLists) { app.dayiplayer.ui.library.newEpisodesOf(graph, filmLists) }.collectAsStateWithLifecycle(emptySet())
                    ResumeRow(
                        films, resumeCard, newEpisodes, 
                        backTo = focusedTag?.takeIf { onFilm }?.removePrefix(FILM),
                        onOpen = { focusedTag = FILM + it }, onRestored = { focusedTag = null },
                        onHold = onHold@{ r ->
                            val p = r.progress
                            val series = p.seriesId
                            focusedTag = FILM + app.dayiplayer.ui.library.resumeId(p)
                            nav.push(if (series != null) Screen.SeriesDetails(p.playlistId, series) else Screen.MovieDetails(p.playlistId, p.itemKey.removePrefix("movie:").toLongOrNull() ?: return@onHold))
                        },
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
                if (favorites.cells.isNotEmpty()) channelRow(favorites)
                val poster = if (phone) 108.dp else 136.dp
                if (newFilms.isNotEmpty()) item(key = "new_films") {
                    Column(Modifier.testTag("home_new_films"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RowTitle(t("Newly added films"))
                        LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(newFilms, key = { _, m -> "${m.playlistId}:${m.streamId}" }) { i, m ->
                                val tag = "home_new_films_$i"
                                Box {
                                    PosterCard(
                                        m.name, m.poster, tag, { if (it) focusedTag = tag }, width = poster,
                                        focusRequester = first.takeIf { tag == target }, caption = added(m.addedAt, now),
                                    ) { nav.push(Screen.MovieDetails(m.playlistId, m.streamId)) }
                                }
                            }
                        }
                    }
                }
                if (newSeries.isNotEmpty()) item(key = "new_series") {
                    Column(Modifier.testTag("home_new_series"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RowTitle(t("Newly added series"))
                        LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(newSeries, key = { _, s -> "${s.playlistId}:${s.seriesId}" }) { i, s ->
                                val tag = "home_new_series_$i"
                                Box {
                                    PosterCard(
                                        s.name, s.cover, tag, { if (it) focusedTag = tag }, width = poster,
                                        focusRequester = first.takeIf { tag == target }, caption = added(s.lastModified, now),
                                    ) { nav.push(Screen.SeriesDetails(s.playlistId, s.seriesId)) }
                                }
                            }
                        }
                    }
                }
                rows.forEach { channelRow(it) }
            }
        }
    }
    }
    // A phone or tablet: Back on the home page leaves the app (it went to the live TV screen under it first). Before
    // the windows below, so their Back comes first. A TV does this from the top bar (ui/TopBar.kt).
    var exit by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = !tv) {
        if (settings.confirmExit) exit = true else (context as? android.app.Activity)?.finish()
    }
    if (exit) {
        ChoiceDialog(
            t("Exit Dayı Player?"),
            listOf(
                Choice(t("Exit Dayı Player"), false) { (context as? android.app.Activity)?.finish() },
                Choice(t("Cancel"), false) { exit = false },
            ),
            tag = "home_exit", onDismiss = { exit = false },
        )
        androidx.activity.compose.BackHandler { exit = false }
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

private class Shelf(val tag: String, val title: String, val cells: List<Cell>)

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
