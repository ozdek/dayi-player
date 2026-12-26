package app.dayiplayer.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.League
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.data.BoardGame
import app.dayiplayer.data.ScheduleDay
import app.dayiplayer.data.ScoreSpoilers
import app.dayiplayer.core.match.Seen
import app.dayiplayer.data.NoChannel
import app.dayiplayer.data.QuietLeague
import app.dayiplayer.data.SportsSchedule
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.NameText
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.library.Chip
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The sport of a league, from its ESPN path ("soccer/tur.1"), in English. */
private fun sportOf(league: String): String = when (league.substringBefore('/')) {
    "soccer" -> "Football"
    "football" -> "American football"
    "basketball" -> "Basketball"
    "hockey" -> "Ice hockey"
    "baseball" -> "Baseball"
    "cricket" -> "Cricket"
    "racing" -> "Motorsport"
    "mma" -> "Fighting"
    "tennis" -> "Tennis"
    "golf" -> "Golf"
    else -> "Rugby"
}

/**
 * Sports → Match schedule: every game of the followed leagues, yesterday to six days ahead, a day at a time. OK and held
 * OK on a game do what they do on the Sports screen.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ScheduleScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val phone = app.dayiplayer.ui.components.usesBottomSheets()
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val current by graph.player.current.collectAsStateWithLifecycle()
    var schedule by remember { mutableStateOf<SportsSchedule?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    val force = remember { booleanArrayOf(false) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var sport by rememberSaveable { mutableStateOf<String?>(null) }
    var standings by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    val gameState = remember { GameActionsState() }
    // The day shown: where the focus starts.
    val dayTab = remember { FocusRequester() }
    val entered = remember { booleanArrayOf(false) }
    val standingsButton = remember { FocusRequester() }
    // The game that had the focus: a dialog's close gives it back.
    val focused = remember { arrayOfNulls<FocusRequester>(1) }

    LaunchedEffect(toast) { if (toast != null) { delay(2_500); toast = null } }
    LifecycleStartEffect(settings.activePlaylistId, settings.sportsScores, settings.sportsLeagues, settings.sportsTeams, reload) {
        val job = scope.launch {
            var again = force[0]
            force[0] = false
            while (true) {
                graph.scores.schedule(settings.activePlaylistId, again).collect { schedule = it }
                again = false
                delay(30_000)
            }
        }
        onStopOrDispose { job.cancel() }
    }

    fun refocus() { scope.launch { focusSoon(focused[0] ?: dayTab) } }

    fun play(channel: ChannelEntity) {
        scope.launch {
            val same = channel.stableKey == current?.stableKey && channel.playlistId == current?.playlistId
            if (!same) {
                if (app.dayiplayer.player.ExternalPlayer.handOffIfAlways(context, graph.settings.latest.alwaysExternalPlayer, channel.streamUrl, channel.name) {
                        toast = t("No other video player is installed")
                    }
                ) return@launch
                graph.player.tune(channel, graph.playlists.get(channel.playlistId)?.userAgent)
            }
            nav.replaceAll(Screen.Player)
            if (phone && SportsMode.on) (context as? android.app.Activity)?.let { app.dayiplayer.ui.phone.Rotation.fullscreen(it, on = true) }
        }
    }

    val actions = GameActions(gameState, graph, context, ::play, { toast = it }, { reload++ }, ::refocus)
    fun hidden(g: BoardGame) = scoreHidden(g, settings.sportsHideScores, gameState.revealed)

    // Channels are looked up ahead only for the next two days: a later game's when it is pressed.
    fun withChannels(g: BoardGame, then: (BoardGame) -> Unit) {
        if (g.channels.isNotEmpty() || (g.game.state != GameState.PRE && g.noChannel != NoChannel.LOOKING)) then(g)
        else scope.launch { then(graph.scores.withChannels(settings.activePlaylistId, g)) }
    }

    val days = schedule?.days.orEmpty()
    val day = days.firstOrNull { it.offset == offset }
    // Every sport picked, with games in these days or not: a missing one looks like a fault.
    val sports = (schedule?.picked.orEmpty() + days.flatMap { it.leagues }.map { it.first }).map { sportOf(it.id) }.distinct()
    val chosen = sport?.takeIf { it in sports }
    fun shown(d: ScheduleDay): List<Pair<League, List<BoardGame>>> = d.leagues.filter { chosen == null || sportOf(it.first.id) == chosen }
    val standingsLeagues = remember(settings) { SportsScores.standingsLeagues(settings, Locale.getDefault().country) }
    val dialog = gameState.choosing != null || gameState.menu != null || gameState.detailsFor != null || standings

    BackHandler(enabled = !dialog) { nav.back() }

    val chips: @Composable () -> Unit = {
        if (sports.size > 1) {
            Chip(t("All"), chosen == null, "schedule_sport_all") { sport = null }
            sports.forEach { s -> Chip(t(s), chosen == s, "schedule_sport_$s") { sport = s } }
        }
    }
    val buttons: @Composable () -> Unit = {
        if (standingsLeagues.isNotEmpty()) ActionButton(t("Standings"), { standings = true }, Modifier.focusRequester(standingsButton), tag = "schedule_standings", icon = Icons.Rounded.EmojiEvents)
        ActionButton(t("Refresh"), { force[0] = true; reload++ }, tag = "schedule_refresh", icon = Icons.Rounded.Refresh)
    }

    Box(Modifier.fillMaxSize().pageBackground()) {
        Column(
            Modifier.fillMaxSize().padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = Tokens.SafeMargin).testTag("sports_schedule")
                .focusProperties { onEnter = { if (dialog) cancelFocusChange() } }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Match schedule"), modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.ExtraBold))
                if (!phone && settings.sportsScores) {
                    chips()
                    buttons()
                }
            }
            if (!settings.sportsScores) {
                Text(t("For scores and every game of your leagues, turn on Settings → Sports."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                return@Column
            }
            if (phone) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chips()
                buttons()
            }
            // All eight days at once, before anything has loaded: their counts fill in as the games come.
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp)) {
                items((-1..6).toList()) { i ->
                    val d = days.firstOrNull { it.offset == i }
                    DayPill(
                        i, d?.takeIf { it.loaded }?.let { shown(it).sumOf { l -> l.second.size } }, i == offset,
                        if (i == offset) Modifier.focusRequester(dayTab) else Modifier,
                    ) { offset = i; focused[0] = null }
                    // Asked for once its pill is there: the strip's items are made after the screen's first frame.
                    if (i == offset && !entered[0]) LaunchedEffect(Unit) { entered[0] = true; focusSoon(dayTab) }
                }
            }
            schedule?.problem?.let { Text(sportsProblem(it), maxLines = 3, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
            // A race series between seasons: when it goes on, instead of nothing at all.
            schedule?.quiet.orEmpty().filter { chosen == null || sportOf(it.league.id) == chosen }.takeIf { it.isNotEmpty() }?.let { quiet ->
                Text(
                    quiet.joinToString(if (chosen == null) "   ·   " else "\n") { quietText(it) }, modifier = Modifier.testTag("schedule_quiet"),
                    maxLines = if (chosen == null) 2 else 6, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                )
            }
            val leagues = day?.let(::shown).orEmpty()
            if (leagues.isEmpty()) {
                Text(
                    if (day == null || !day.loaded) t("Loading…") else t("No games in your leagues on this day."),
                    modifier = Modifier.padding(top = 8.dp).testTag("schedule_empty"),
                    style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize),
                )
                return@Column
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val columns = if (maxWidth >= 720.dp) 2 else 1
                androidx.compose.runtime.key(offset, chosen) {
                    LazyVerticalGrid(
                        GridCells.Fixed(columns), state = rememberLazyGridState(), modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = Tokens.SafeMargin),
                    ) {
                        leagues.forEach { (league, games) ->
                            item(key = league.id, span = { GridItemSpan(maxLineSpan) }) {
                                Text(t(league.name), modifier = Modifier.padding(top = 6.dp), maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
                            }
                            items(games, key = { "${league.id}|${it.game.id}" }) { g ->
                                val requester = remember { FocusRequester() }
                                GameRow(
                                    g, hidden(g),
                                    Modifier.focusRequester(requester).onFocusChanged { if (it.hasFocus) focused[0] = requester },
                                    onClick = { withChannels(g, actions::open) },
                                    onHold = { withChannels(g) { gameState.menu = it } },
                                )
                            }
                        }
                    }
                }
            }
        }
        toast?.let {
            Text(
                it, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).background(Tokens.Raised, Tokens.PillShape)
                    .padding(horizontal = 20.dp, vertical = 10.dp).testTag("schedule_toast"),
                style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium),
            )
        }
    }
    GameDialogs(actions, current, ::hidden)
    if (standings) {
        val follows = SportsScores.followed(settings)
        fun close() { standings = false; scope.launch { focusSoon(standingsButton) } }
        StandingsDialog(standingsLeagues, null, follows.mapTo(HashSet()) { Leagues.family(it.league) to it.teamId }, settings.sportsHideScores != ScoreSpoilers.OFF) { close() }
        BackHandler { close() }
    }
}

/** "Formula 1: next Bahrain Grand Prix, 12 Mar". */
private fun quietText(q: QuietLeague): String = q.next?.let {
    tf("%s: next %s, %s", t(q.league.name), eventName(it), SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(it.startMs)))
} ?: tf("%s: nothing in these days", t(q.league.name))

/** A day of the strip: its name over its date and number of games. */
@Composable
private fun DayPill(offset: Int, games: Int?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val date = remember(offset) { java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_MONTH, offset) }.time }
    val name = when (offset) {
        -1 -> t("Yesterday")
        0 -> t("Today")
        1 -> t("Tomorrow")
        else -> SimpleDateFormat("EEEE", Locale.getDefault()).format(date)
    }
    val line = SimpleDateFormat("d MMM", Locale.getDefault()).format(date) + games?.let { " · $it" }.orEmpty()
    FocusSurface(onClick = onClick, modifier = modifier.testTag("schedule_day_$offset"), container = if (selected) Tokens.Selected else Tokens.Cell, scale = 1.04f) {
        Column(Modifier.widthIn(min = 96.dp).padding(horizontal = 12.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name, maxLines = 1, style = TextStyle(color = if (selected) Tokens.Cyan else Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
            Text(line, maxLines = 1, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
        }
    }
}

/** A game in one row: when (or how it stands), its sides (an event: its name), and the channel that has it. */
@Composable
private fun GameRow(g: BoardGame, hideScore: Boolean, modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit) {
    val game = g.game
    val settings = LocalGraph.current.settings.latest
    FocusSurface(onClick = onClick, onLongClick = onHold, modifier = modifier.fillMaxWidth().testTag("schedule_game_${game.id}"), scale = 1.02f) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                statusText(g, mine = false, hideScore = hideScore).orEmpty(), modifier = Modifier.width(70.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = if (game.state == GameState.LIVE) Tokens.Live else Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold),
            )
            Column(Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val sides = sides(g)
                if (sides.isEmpty()) Text(eventName(game), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
                sides.forEach { side ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TeamLogo(side.logo, side.short, 22.dp)
                        NameText(side.name, twoLines = false, scroll = false, modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = if (side.id in g.followed) FontWeight.Bold else FontWeight.Normal))
                        if (game.state != GameState.PRE && !hideScore) Text(side.score.orEmpty(), maxLines = 1, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Bold))
                    }
                }
            }
            if (game.state != GameState.POST) {
                val best = g.channels.firstOrNull()
                Column(Modifier.weight(0.7f), horizontalAlignment = Alignment.End) {
                    if (best != null) {
                        NameText(best.channel.name, twoLines = settings.twoLineNames, scroll = false, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize))
                        Text(
                            if (best.seen == Seen.SURE) t("SHOWING IT") else t("MAYBE"), maxLines = 1,
                            style = TextStyle(color = if (best.seen == Seen.SURE) Tokens.Live else Tokens.TextSecondary, fontSize = Tokens.CaptionSize),
                        )
                    } else noChannelText(g)?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)) }
                }
            }
        }
    }
}
