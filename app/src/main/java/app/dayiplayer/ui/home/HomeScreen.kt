package app.dayiplayer.ui.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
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
import app.dayiplayer.data.LiveHome
import app.dayiplayer.data.OnNow
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.Reminders
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.player.ExternalPlayer
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.Clock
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
import app.dayiplayer.ui.library.ResumeRow
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** In where the focus goes back to: a Continue watching card, not a show's. */
private const val FILM = "resume:"

/** What the page showed last: opened again it is there at once, and brought up to date. Not with profiles on (as Sports and Radar). */
private object LastHome {
    var of: Pair<Long, LiveHome>? = null
}

/**
 * Live TV's home page (an imd-tv idea): what's on now on the favourites and the channels watched last, sport on now, what
 * starts soon and tonight on those channels, and the films to go on with. OK plays what is on; a show to come can be
 * reminded, recorded or its channel watched.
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
    val kids by graph.profiles.kidsOn.collectAsStateWithLifecycle(true) // until it is known, no films
    var home by remember { mutableStateOf(LastHome.of?.takeIf { it.first == graph.settings.latest.activePlaylistId && !graph.settings.latest.profiles }?.second) }
    var sports by remember { mutableStateOf<List<ProgrammeHit>>(emptyList()) }
    // The playlists Movies & Series show; null while looking.
    val unlocked by graph.player.unlocked.collectAsStateWithLifecycle()
    val filmLists by remember(settings.activePlaylistId, settings.library, settings.pin.lockedPlaylists, unlocked) { graph.library.libraryLists(settings, unlocked) }
        .collectAsStateWithLifecycle(emptyList())
    val films by remember(filmLists) { if (filmLists.isEmpty()) flowOf(emptyList()) else graph.library.continueWatching(filmLists) }.collectAsStateWithLifecycle(emptyList())
    val now = rememberNow()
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
    val shown = home
    val showFilms = !kids && films.isNotEmpty() && filmLists.isNotEmpty()
    val empty = shown != null && shown.isEmpty && sports.isEmpty() && !showFilms
    // Gone to a Continue watching card: its row puts the focus back, not the first show.
    val onFilm = focusedTag?.startsWith(FILM) == true
    LaunchedEffect(shown != null, empty) { if (shown != null && !onFilm) focusSoon(first) }
    LaunchedEffect(Unit) { if (onFilm) { delay(3_000); if (focusedTag?.startsWith(FILM) == true) { focusedTag = null; delay(50); focusSoon(first) } } } // it is gone
    LaunchedEffect(upcoming) { if (upcoming == null && shown != null) focusSoon(first) }

    val reminders = remember(settings.reminders) { Reminders.keys(settings) }
    val card = if (phone) 220.dp else 268.dp
    val side = if (phone) 16.dp else Tokens.SafeMargin
    // The rows in order; the first card of the first one, or the one that had the focus, takes it.
    val rows = if (shown == null) emptyList() else listOf(
        Shelf("home_favorites", t("Favorites on now"), shown.favorites.map(::Cell)),
        Shelf("home_recent", t("Watched last"), shown.recent.map(::Cell)),
        Shelf("home_sports", t("Sports on now"), sports.map(::Cell)),
        Shelf("home_soon", t("Starting soon"), shown.soon.map(::Cell)),
        Shelf("home_tonight", t("Tonight"), shown.tonight.map(::Cell)),
    ).filter { it.cells.isNotEmpty() }
    val tags = rows.flatMap { r -> r.cells.indices.map { "${r.tag}_$it" } }
    val target = focusedTag?.takeIf { it in tags } ?: tags.firstOrNull()

    // A show that began (or ended) leaves its row, and with it went the focus: to the card in its place. A remote's only: a finger scrolls.
    var focusInside by remember { mutableStateOf(false) }
    val tv = LocalFormFactor.current == FormFactor.TV
    LaunchedEffect(tags.size, home, sports) { if (tv && shown != null && upcoming == null && !onFilm) { delay(100); if (!focusInside) focusSoon(first) } }

    Column(Modifier.fillMaxSize().onFocusChanged { focusInside = it.hasFocus }.testTag("home_screen")) {
        val list = rememberLazyListState()
        // The films' row is the last one and loads after the shows: down to it again.
        LaunchedEffect(showFilms, rows.size) {
            if (onFilm && showFilms && list.layoutInfo.visibleItemsInfo.none { it.key == "films" }) list.scrollToItem(rows.size + 1)
        }
        LazyColumn(
            state = list,
            modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (phone) 18.dp else 22.dp),
            contentPadding = PaddingValues(start = side, end = side, top = side, bottom = side),
        ) {
            item(key = "title") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (!phone) Box(Modifier.size(46.dp).background(Tokens.Cyan.copy(alpha = 0.16f), RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Home, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(24.dp))
                    }
                    Text(t("Home"), modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = if (phone) 30.sp else 28.sp, fontWeight = FontWeight.ExtraBold))
                    if (!phone) Clock(TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Medium))
                }
            }
            if (empty) item(key = "empty") {
                Column(Modifier.testTag("home_empty"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(t("Your favourites and the channels you watched last show here, with what's on now and later today. Hold OK on a channel to add it to Favorites."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                    ActionButton(t("Back"), { nav.back() }, Modifier.focusRequester(first))
                }
            }
            rows.forEach { row ->
                item(key = row.tag) {
                    Column(Modifier.testTag(row.tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row.title, style = TextStyle(color = Tokens.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold))
                        LazyRow(Modifier.roomForFocus(), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(row.cells, key = { _, c -> if (row.tag == "home_favorites" || row.tag == "home_recent") c.channel.id else "${c.channel.id}|${c.programme?.id}" }) { i, c ->
                                val tag = "${row.tag}_$i"
                                val later = c.upcoming(now)
                                ShowCard(
                                    c, now, later && c.programme?.let { Reminders.key(c.channel.playlistId, c.channel.stableKey, it.startMs) } in reminders,
                                    Modifier.width(card).then(if (tag == target) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.isFocused) focusedTag = tag }.testTag(tag),
                                ) { if (later) upcoming = ProgrammeHit(c.programme!!, c.channel) else play(c.channel) }
                            }
                        }
                    }
                }
            }
            if (showFilms) item(key = "films") {
                val newEpisodes by remember(filmLists) { app.dayiplayer.ui.library.newEpisodesOf(graph, filmLists) }.collectAsStateWithLifecycle(emptySet())
                ResumeRow(
                    films, card, newEpisodes,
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
        }
    }
    upcoming?.let { hit ->
        androidx.activity.compose.BackHandler { upcoming = null }
        UpcomingChoices(hit.channel, hit.programme, onClose = { upcoming = null }, onMessage = { toast = it }, onWatch = { upcoming = null; play(hit.channel) })
    }
    toast?.let { app.dayiplayer.ui.player.Toast(it) }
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
