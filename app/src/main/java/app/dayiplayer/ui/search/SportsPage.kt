package app.dayiplayer.ui.search

import android.app.Activity
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.core.match.Seen
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BoardGame
import app.dayiplayer.data.NoChannel
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.Reminders
import app.dayiplayer.data.ScheduleDay
import app.dayiplayer.data.ScoreSpoilers
import app.dayiplayer.data.SportsGame
import app.dayiplayer.data.SportsNow
import app.dayiplayer.data.SportsSchedule
import app.dayiplayer.data.withChannelsOnly
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.LocalScreenActive
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.SkeletonSection
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.usesBottomSheets
import app.dayiplayer.ui.library.Chip
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The parts of the Sports page. */
enum class SportsTab { GAMES, TEAMS, TABLES }

/** What every part of the page works with: the games loaded, what plays, and what OK and held OK do. */
internal class SportsView(
    val settings: AppSettings,
    val schedule: SportsSchedule?,
    val now: SportsNow?,
    val current: ChannelEntity?,
    val phone: Boolean,
    /** Every sport picked or with games, and the one chosen (null: all). */
    val sports: List<String>,
    val sport: String?,
    val pickSport: (String?) -> Unit,
    val notes: RowNotes,
    val hidden: (BoardGame) -> Boolean,
    val open: (BoardGame) -> Unit,
    val hold: (BoardGame) -> Unit,
    val play: (ChannelEntity) -> Unit,
    val fullscreen: () -> Unit,
    val watch: (SportsGame) -> Unit,
    /** Held OK on a guide game: pick its channel. */
    val choose: (SportsGame) -> Unit,
    val remind: (ProgrammeHit) -> Unit,
    /** The game the focus rests on. */
    val rest: (BoardGame) -> Unit,
    /** The focus is on something else that plays: the guide's card or a Live TV channel ([remembersPlace]). */
    val stand: (String) -> Unit,
    /** What had the focus last: a dialog's close gives it back. */
    val focused: Array<FocusRequester?>,
    val teams: TeamsState,
    /** The game the viewer left the page at ([gameKey]), and its row's focus. */
    val backTo: String?,
    val back: FocusRequester,
) {
    /** A sport's games of a day, by league. */
    fun leagues(d: ScheduleDay) = d.leagues.filter { sport == null || sportOf(it.first.id) == sport }

    /** The live game on the picture. */
    val playing: BoardGame? get() = schedule?.days?.firstOrNull { it.offset == 0 }?.leagues?.firstNotNullOfOrNull { (_, games) -> games.firstOrNull { playsOn(it, current) } }

    /** "GAL 2 – 1 FEN  63'" on the picture, unless it is hidden. */
    val score: String? @Composable get() = playing?.takeUnless(hidden)?.let { g -> shortScore(g)?.let { it + "  " + statusText(g, mine = false, hideScore = false).orEmpty() } }
}

private fun SportsSchedule.game(key: String): BoardGame? = days.firstNotNullOfOrNull { d -> d.leagues.firstNotNullOfOrNull { (_, games) -> games.firstOrNull { gameKey(it) == key } } }

/** A game's row that remembers it had the focus. */
@Composable
internal fun ViewRow(view: SportsView, g: BoardGame, narrow: Boolean, first: FocusRequester? = null) {
    val own = remember { FocusRequester() }
    MatchRow(
        g, view.hidden(g), view.notes, view.settings,
        Modifier.focusRequester(own).then(if (view.backTo == gameKey(g)) Modifier.focusRequester(view.back) else Modifier).then(if (first != null) Modifier.focusRequester(first) else Modifier).onFocusChanged { if (it.hasFocus) { view.focused[0] = own; view.rest(g) } },
        narrow, onClick = { view.open(g) }, onHold = { view.hold(g) },
    )
}

/** Anything that plays besides the games' rows: it remembers it had the focus, so Back from the video returns to it. */
@Composable
internal fun Modifier.remembersPlace(view: SportsView, key: String): Modifier {
    val own = remember { FocusRequester() }
    return focusRequester(own).then(if (view.backTo == key) Modifier.focusRequester(view.back) else Modifier)
        .onFocusChanged { if (it.hasFocus) { view.focused[0] = own; view.stand(key) } }
}

/**
 * Sports on one page: the sport at the top, then Games (day by day, league by league), My teams and Standings. The channel
 * playing stays in a small picture that never takes the focus. In Sports Mode the picture is big ([SportsModePage]) and
 * this page is one of its buttons.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SportsScreen(start: SportsTab = SportsTab.GAMES) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = LocalScreenActive.current
    val phone = usesBottomSheets()
    val upright = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val current by graph.player.current.collectAsStateWithLifecycle()
    val recordings by remember { graph.db.recordings().observeActive() }.collectAsStateWithLifecycle(emptyList())
    val playlistId = settings.activePlaylistId

    var schedule by remember { mutableStateOf(graph.scores.schedulePeek(playlistId)) }
    var now by remember { mutableStateOf(playlistId?.let { graph.channels.sportsPeek(it) }) }
    var reload by remember { mutableIntStateOf(0) }
    val force = remember { booleanArrayOf(false) }
    var tab by rememberSaveable { mutableStateOf(start) }
    var sport by rememberSaveable { mutableStateOf<String?>(null) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    // Sports Mode: the whole page instead of the big picture; its Live TV.
    var wholePage by rememberSaveable { mutableStateOf(false) }
    var liveTv by rememberSaveable { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    var choosing by remember { mutableStateOf<SportsGame?>(null) }
    var resting by remember { mutableStateOf<BoardGame?>(null) }
    val gameState = rememberSaveable(saver = GameActionsState.saver { key -> schedule?.game(key) }) { GameActionsState() }
    val teams = remember { TeamsState() }
    val videoRect = remember { mutableStateOf(Rect.Zero) }
    // Where the focus starts, and falls back to: the day, the tab, or the first button.
    val home = remember { FocusRequester() }
    val focused = remember { arrayOfNulls<FocusRequester>(1) }
    // What was last stood on or opened (a game, a guide card, a Live TV channel); back from the video, the focus returns to it.
    var place by rememberSaveable { mutableStateOf<String?>(null) }
    val backTo = remember { place }
    val back = remember { FocusRequester() }
    // The viewer took the remote in hand: the focus is theirs from then on.
    val moved = remember { booleanArrayOf(false) }

    LaunchedEffect(toast) { if (toast != null) { delay(2_500); toast = null } }
    LifecycleStartEffect(playlistId, settings.sportsScores, settings.sportsLeagues, settings.sportsTeams, reload) {
        val again = force[0]
        force[0] = false
        val games = scope.launch {
            var fresh = again
            while (settings.sportsScores) {
                graph.scores.schedule(playlistId, fresh).collect { schedule = it }
                fresh = false
                delay(30_000)
            }
        }
        val guide = scope.launch {
            while (playlistId != null) {
                now = graph.channels.sports(playlistId)
                delay(60_000)
            }
        }
        onStopOrDispose { games.cancel(); guide.cancel() }
    }

    val mode = SportsMode.on
    val inMode = mode && !wholePage
    val covered = gameState.detailsFor != null
    val dialog = gameState.choosing != null || gameState.menu != null || covered || choosing != null || teams.open

    // A tablet held upright has the phone's layout, but room for the picture too.
    val pictureRoom = !phone || LocalFormFactor.current == FormFactor.TABLET

    fun refocus() { scope.launch { focusFirst(*listOfNotNull(focused[0], back, home).toTypedArray()) } }

    fun fullscreen() {
        // Over this page: Back in the video returns here.
        nav.playOver()
        // Turned, in Sports Mode or not: upright, the video would sit over the channel list, not over Sports.
        // Held sideways already, there is nothing to turn (nor to turn back afterwards).
        if (phone && upright) (context as? Activity)?.let { app.dayiplayer.ui.phone.Rotation.fullscreen(it, on = true) }
    }

    // OK plays in the picture, OK again goes fullscreen; a phone has no picture outside Sports Mode and goes there at once.
    fun play(channel: ChannelEntity) {
        scope.launch {
            val same = sameChannel(channel, graph.player.current.value)
            if (!same) {
                val outside = app.dayiplayer.player.ExternalPlayer.handOffIfAlways(context, graph.settings.latest.alwaysExternalPlayer, channel.streamUrl, channel.name) {
                    toast = t("No other video player is installed")
                }
                if (outside) return@launch
                graph.player.tune(channel, graph.playlists.get(channel.playlistId)?.userAgent)
            }
            if (same || (phone && !SportsMode.on)) fullscreen()
        }
    }

    val actions = GameActions(gameState, graph, context, ::play, { toast = it }, { reload++ }, ::refocus)
    fun hidden(g: BoardGame) = scoreHidden(g, settings.sportsHideScores, gameState.revealed)

    // Channels are looked up ahead only for the next two days: a later game's when it is pressed.
    fun withChannels(g: BoardGame, then: (BoardGame) -> Unit) {
        if (g.channels.isNotEmpty() || (g.game.state != GameState.PRE && g.noChannel != NoChannel.LOOKING)) then(g)
        else scope.launch {
            toast = t("Looking for your channels…")
            val found = graph.scores.withChannels(playlistId, g)
            toast = null
            then(found)
        }
    }

    fun remind(hit: ProgrammeHit) {
        graph.appScope.launch { toast = toggleReminder(context, graph, hit.channel, hit.programme.title, hit.programme.startMs, null) }
    }

    fun leaveSportsMode() {
        SportsMode.on = false
        nav.replaceAll(Screen.Player)
        if (!phone && settings.guideScreen && !settings.startFullscreen) nav.push(Screen.Guide)
    }

    // Resting on a live game for a moment plays it in the picture (a setting; always in Sports Mode on a remote).
    LaunchedEffect(resting?.game?.id, inMode) {
        val g = resting ?: return@LaunchedEffect
        if (phone || !moved[0] || !(settings.sports.preview || inMode) || g.game.state != GameState.LIVE || g.channels.isEmpty()) return@LaunchedEffect
        delay(1_500)
        if (g.channels.none { sameChannel(it.channel, graph.player.current.value) }) {
            val best = g.channels.first().channel
            graph.player.tune(best, graph.playlists.get(best.playlistId)?.userAgent)
        }
    }

    // A notification's game: its page, once the games are here.
    val wanted = SportsMode.pendingGame
    LaunchedEffect(wanted, schedule) {
        val g = (schedule ?: return@LaunchedEffect).game(wanted ?: return@LaunchedEffect)
        val loading = schedule?.days?.all { it.loaded } != true
        if (g == null && loading || g?.noChannel == NoChannel.LOOKING) return@LaunchedEffect
        SportsMode.pendingGame = null
        if (g != null) gameState.detailsFor = g
    }

    // Settings → Sports can leave out games no channel shows; a notification's game still opens from all of them.
    val shownSchedule = remember(schedule, settings.sports.sportsWithChannelOnly) { schedule?.let { if (settings.sports.sportsWithChannelOnly) it.withChannelsOnly() else it } }
    val days = shownSchedule?.days.orEmpty()
    // Every sport picked, with games in these days or not: a missing one looks like a fault.
    val sports = remember(shownSchedule) { (shownSchedule?.picked.orEmpty() + days.flatMap { it.leagues }.map { it.first }).map { sportOf(it.id) }.distinct() }
    val reminders = remember(settings.reminders) { Reminders.all(settings).mapNotNullTo(HashSet()) { it.game } }
    val view = SportsView(
        settings, shownSchedule, now, current, phone, sports, sport?.takeIf { it in sports }, { sport = it; focused[0] = null },
        RowNotes(current, reminders, recordings), ::hidden,
        open = { g -> place = gameKey(g); if (playsOn(g, current)) fullscreen() else withChannels(g, actions::open) },
        hold = { g -> withChannels(g) { gameState.menu = it } },
        ::play, ::fullscreen,
        watch = { game ->
            scope.launch {
                val picked = pickedChannel(graph, game)
                when {
                    picked != null -> play(picked)
                    game.channels.size == 1 -> play(game.channels.first())
                    else -> choosing = game
                }
            }
        },
        choose = { choosing = it },
        ::remind, rest = { resting = it; place = gameKey(it) }, stand = { resting = null; place = it }, focused, teams, backTo, back,
    )

    // Without a mode to leave, Back on a page with the top bar goes to the bar.
    BackHandler(enabled = active && !dialog && (mode || !app.dayiplayer.ui.TopBarState.present)) {
        when {
            mode && liveTv -> liveTv = false
            mode && wholePage -> wholePage = false
            mode -> leaveSportsMode()
            else -> nav.leave()
        }
    }

    Box(
        Modifier.fillMaxSize().hiddenWhile { covered }.pageBackground({ videoRect.value.takeIf { current != null && !covered && it != Rect.Zero } })
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) moved[0] = true; false }
            .focusProperties { onEnter = { if (dialog) cancelFocusChange() } }.focusGroup().testTag("sports_screen"),
    ) {
        if (inMode) {
            SportsModePage(view, home, showPicture = !covered, onBounds = { videoRect.value = it }, liveTv = liveTv, onLiveTv = { liveTv = it }, onWholePage = { wholePage = true; videoRect.value = Rect.Zero }, onLeave = ::leaveSportsMode, playlistId = playlistId, moved = { moved[0] })
        } else {
            WholePage(
                view, tab, { tab = it; focused[0] = null }, offset, { offset = it; focused[0] = null }, home, { moved[0] },
                showPicture = current != null && pictureRoom && !covered, onBounds = { videoRect.value = it },
                onRefresh = { force[0] = true; reload++ },
                onMode = { videoRect.value = Rect.Zero; SportsMode.on = true; wholePage = false },
                onLiveOnly = { graph.appScope.launch { graph.settings.update { it.copy(sportsLiveOnly = !it.sportsLiveOnly) } } },
            )
        }
        toast?.let {
            Text(
                it, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).background(Tokens.Raised, Tokens.PillShape)
                    .padding(horizontal = 20.dp, vertical = 10.dp).testTag("schedule_toast"),
                style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium),
            )
        }
    }
    // The page of a game keeps up with the loading: its score and channels.
    GameDialogs(actions, current, ::hidden, picture = pictureRoom || mode) { g ->
        schedule?.game(gameKey(g))?.takeIf { it.channels.isNotEmpty() || g.channels.isEmpty() } ?: g
    }
    TeamsDialogs(teams, settings.sportsHideScores != ScoreSpoilers.OFF, ::refocus)
    choosing?.let { game ->
        GuideGameDialog(graph, game, current, ::play) { choosing = null; refocus() }
    }
}

/** The sport chips; the chosen one takes the focus when the strip is entered. */
@Composable
internal fun SportChips(view: SportsView, modifier: Modifier, end: Boolean) {
    val chosen = remember { FocusRequester() }
    LazyRow(
        modifier.entersAt(chosen), horizontalArrangement = Arrangement.spacedBy(8.dp, if (end) Alignment.End else Alignment.Start),
        contentPadding = PaddingValues(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (view.sports.size > 1) {
            item(key = "all") { SportChip(t("All"), Icons.Rounded.GridView, view.sport == null, "schedule_sport_all", if (view.sport == null) Modifier.focusRequester(chosen) else Modifier) { view.pickSport(null) } }
            items(view.sports, key = { it }) { s ->
                SportChip(t(s), sportIcon(s), view.sport == s, "schedule_sport_$s", if (view.sport == s) Modifier.focusRequester(chosen) else Modifier) { view.pickSport(s) }
            }
        }
    }
}

/** The page with its tabs. */
@Composable
private fun WholePage(
    view: SportsView, tab: SportsTab, onTab: (SportsTab) -> Unit, offset: Int, onDay: (Int) -> Unit, home: FocusRequester, moved: () -> Boolean,
    showPicture: Boolean, onBounds: (Rect) -> Unit, onRefresh: () -> Unit, onMode: () -> Unit, onLiveOnly: () -> Unit,
) {
    val phone = view.phone
    val scores = view.settings.sportsScores
    val chosenTab = remember { FocusRequester() }
    val firstGame = remember { FocusRequester() }
    val segments = listOf(
        Segment(t("Games"), Icons.Rounded.CalendarMonth.takeIf { !phone }, "sports_tab_games"),
        Segment(t("My teams"), Icons.Rounded.Star.takeIf { !phone }, "sports_tab_teams"),
        Segment(t("Standings"), Icons.Rounded.EmojiEvents.takeIf { !phone }, "sports_tab_tables"),
    )
    // The first thing to stand on (the day, or the tab where there are no days); then the game the viewer left the page at
    // or the day's first, unless the viewer went somewhere already.
    LaunchedEffect(Unit) { focusFirst(home) }
    val listed = view.now?.let { it.onNow.isNotEmpty() || it.events.isNotEmpty() || (it.later.isNotEmpty() && !view.settings.sportsLiveOnly) } == true
    val ready = if (!scores) listed else tab == SportsTab.GAMES && (view.schedule?.days?.firstOrNull { it.offset == offset }?.let { d -> d.loaded && view.leagues(d).isNotEmpty() } == true)
    // Back at a card of the guide on a day without games: there is nothing else to wait for.
    val atGuide = tab == SportsTab.GAMES && listed && view.backTo?.startsWith(GUIDE_PLACE) == true
    LaunchedEffect(ready || atGuide) { if ((ready || atGuide) && !phone && !moved()) { delay(50); if (!moved()) focusFirst(view.back, firstGame) } }

    val refresh: @Composable () -> Unit = { RoundButton(Icons.Rounded.Refresh, t("Refresh"), "schedule_refresh", if (!scores) Modifier.focusRequester(home) else Modifier, onClick = onRefresh) }
    Column(Modifier.fillMaxSize().padding(start = Tokens.SafeMargin - 4.dp, end = Tokens.SafeMargin - 4.dp, top = if (phone) 12.dp else 18.dp).testTag("sports_schedule"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // A tablet: a picture as big as its screen allows, on top when held upright and beside the header sideways. A TV's stays small.
        val tablet = LocalFormFactor.current == FormFactor.TABLET
        val picture: @Composable (Modifier) -> Unit = { m -> view.current?.let { PagePicture(it, view.score, m, onBounds, view.fullscreen) } }
        if (showPicture && phone) picture(Modifier.padding(horizontal = 4.dp).fillMaxWidth().aspectRatio(16f / 9f))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    SportsTitle(if (phone) Modifier.weight(1f) else Modifier)
                    if (phone) {
                        RoundButton(Icons.Rounded.Tv, t("Sports Mode"), "sports_mode_toggle", on = SportsMode.on, onClick = onMode)
                        refresh()
                    } else SportChips(view, Modifier.weight(1f), end = true)
                }
                if (phone && view.sports.size > 1) SportChips(view, Modifier.fillMaxWidth(), end = false)
                if (scores || !phone) Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (scores) Segments(segments, tab.ordinal, if (tab == SportsTab.GAMES) chosenTab else home, if (phone) Modifier.weight(1f) else Modifier, fill = phone) { onTab(SportsTab.entries[it]) }
                    if (!phone) {
                        Box(Modifier.weight(1f))
                        ActionButton(t("Sports Mode"), onMode, tag = "sports_mode_toggle", icon = Icons.Rounded.Tv)
                        refresh()
                    }
                }
                if (scores && tab == SportsTab.GAMES) DayStrip(view, offset, home, onDay)
            }
            val width = if (tablet) maxOf(224.dp, (LocalConfiguration.current.screenWidthDp * 0.3f).dp) else 224.dp
            if (showPicture && !phone) picture(Modifier.padding(end = 4.dp).size(width, width * 9 / 16))
        }
        when {
            !scores || tab == SportsTab.GAMES -> GamesTab(view, offset, firstGame, onLiveOnly, Modifier.weight(1f).fillMaxWidth())
            tab == SportsTab.TEAMS -> MyTeamsTab(view, Modifier.weight(1f).fillMaxWidth())
            else -> StandingsTab(view, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** All eight days at once, before anything has loaded: their counts fill in as the games come. */
@Composable
private fun DayStrip(view: SportsView, offset: Int, chosen: FocusRequester, onDay: (Int) -> Unit) {
    LazyRow(Modifier.fillMaxWidth().entersAt(chosen), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
        items((-1..6).toList(), key = { it }) { i ->
            val d = view.schedule?.days?.firstOrNull { it.offset == i }
            DayPill(
                i, d?.takeIf { it.loaded }?.let { day -> view.leagues(day).sumOf { it.second.size } }, i == offset,
                if (i == offset) Modifier.focusRequester(chosen) else Modifier,
            ) { onDay(i) }
        }
    }
}

/** On now first, then what comes, then what is over. */
private val BY_STATE = compareBy<BoardGame>({ when (it.game.state) { GameState.LIVE -> 0; GameState.PRE -> 1; GameState.POST -> 2 } }, { it.game.startMs })

/** A day's games: the followed teams' first, then league by league; under today's, what the guide alone knows of. */
@Composable
private fun GamesTab(view: SportsView, offset: Int, first: FocusRequester, onLiveOnly: () -> Unit, modifier: Modifier) {
    val scores = view.settings.sportsScores
    val day = view.schedule?.days?.firstOrNull { it.offset == offset }
    val leagues = if (scores) day?.let(view::leagues).orEmpty() else emptyList()
    val mine = leagues.flatMap { it.second }.filter { it.followed.isNotEmpty() }.sortedWith(BY_STATE)
    // (key, name, games): a followed team's game is in My teams only.
    val sections = (listOf(Triple("mine", t("My teams"), mine)) + leagues.map { (l, games) -> Triple(l.id, t(l.name), games.filter { it.followed.isEmpty() }.sortedWith(BY_STATE)) }).filter { it.third.isNotEmpty() }
    val quiet = if (scores) view.schedule?.quiet.orEmpty().filter { view.sport == null || sportOf(it.league.id) == view.sport } else emptyList()
    val guide = !scores || (offset == 0 && view.sport == null)
    val seen = if (scores && day != null) day.leagues.flatMap { it.second }.flatMap { it.channels }.filter { it.seen == Seen.SURE }.mapNotNullTo(HashSet()) { it.programme?.id } else emptySet()
    val secondary = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize)
    val small = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)

    BoxWithConstraints(modifier) {
        val columns = if (maxWidth >= 720.dp) 2 else 1
        // Next to a narrow column there is no room for the channel: it goes under the sides.
        val narrow = maxWidth / columns < 420.dp
        key(offset, view.sport) {
            LazyVerticalGrid(
                GridCells.Fixed(columns), state = rememberLazyGridState(), modifier = Modifier.fillMaxSize().testTag("sports_games"),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 2.dp, bottom = Tokens.SafeMargin),
            ) {
                val whole: androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
                if (!scores) item(key = "off", span = whole) { Text(t("For scores and every game of your leagues, turn on Settings → Sports."), modifier = Modifier.testTag("sports_scores_hint"), style = secondary) }
                view.schedule?.problem?.takeIf { scores }?.let { item(key = "problem", span = whole) { Text(sportsProblem(it), maxLines = 3, style = small) } }
                if (scores && sections.isEmpty()) item(key = "empty", span = whole) {
                    Text(if (day == null || !day.loaded) t("Loading…") else t("No games in your leagues on this day."), modifier = Modifier.testTag("schedule_empty"), style = secondary)
                }
                sections.forEachIndexed { s, (id, name, games) ->
                    item(key = "header|$id", span = whole) { GamesHeader(name, games.size, star = id == "mine") }
                    items(games.size, key = { "${games[it].game.league}|${games[it].game.id}" }) { i -> ViewRow(view, games[i], narrow, first.takeIf { s == 0 && i == 0 }) }
                }
                // A race series between seasons: when it goes on, instead of nothing at all.
                if (quiet.isNotEmpty()) item(key = "quiet", span = whole) {
                    Text(quiet.joinToString("   ·   ") { quietText(it) }, modifier = Modifier.padding(top = 4.dp).testTag("schedule_quiet"), maxLines = 6, overflow = TextOverflow.Ellipsis, style = small)
                }
                if (guide) item(key = "guide", span = whole) { GuideGames(view, seen, first.takeIf { !scores }, onLiveOnly) }
            }
        }
    }
}

private const val GUIDE_PLACE = "guide:"

/** What the TV guide lists as sport beyond the leagues followed: on now, the provider's event channels, later today. */
@Composable
private fun GuideGames(view: SportsView, seen: Set<Long>, first: FocusRequester?, onLiveOnly: () -> Unit) {
    // Without scores these games are the whole page: the focus starts on the first of them.
    val alone = first != null
    val found = view.now
    if (found == null) {
        if (alone) SkeletonSection()
        return
    }
    val liveOnly = view.settings.sportsLiveOnly
    val onNow = found.onNow.filter { it.programme.id !in seen }
    val later = found.later.filter { it.programme.id !in seen }
    if (onNow.isEmpty() && later.isEmpty() && found.events.isEmpty()) {
        if (alone) Text(t("No sports in your TV guide right now. Games show here when the guide lists them."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
        return
    }
    fun hits(list: List<SportsGame>) = list.map { ProgrammeHit(it.programme, it.channels.first()) }
    Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // The choice is kept: it leaves out what starts later.
        Chip(t("Live events only") + ": " + (if (liveOnly) t("On") else t("Off")), liveOnly, "sports_live_only", onClick = onLiveOnly)
        ProgrammeSection(t("Sports on now"), hits(onNow), "sports_now", withDay = false, first = first, each = { Modifier.remembersPlace(view, GUIDE_PLACE + "now:" + it.programme.id) }, onHold = { hit -> view.choose(onNow.first { it.programme.id == hit.programme.id }) }) { hit -> view.watch(onNow.first { it.programme.id == hit.programme.id }) }
        EventRow(found.events, first.takeIf { onNow.isEmpty() }, each = { Modifier.remembersPlace(view, GUIDE_PLACE + "event:" + it.id) }, onPlay = view.play)
        if (!liveOnly) ProgrammeSection(t("Sports later today"), hits(later), "sports_later", withDay = false, dayAfterMidnight = true, first = first.takeIf { onNow.isEmpty() && found.events.isEmpty() }, reminds = true, each = { Modifier.remembersPlace(view, GUIDE_PLACE + "later:" + it.programme.id) }) { hit ->
            val game = later.first { it.programme.id == hit.programme.id }
            // Started since the list was made: it plays (a reminder now would go off at once).
            if (game.programme.startMs <= System.currentTimeMillis()) view.watch(game) else view.remind(hit)
        }
    }
}

/** The leagues with a table, of the sport chosen. */
@Composable
internal fun tableLeagues(view: SportsView) = remember(view.settings, view.sport) {
    SportsScores.standingsLeagues(view.settings, Locale.getDefault().country).filter { view.sport == null || sportOf(it.id) == view.sport }
}
