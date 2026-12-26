package app.dayiplayer.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.core.sports.Game
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.core.sports.TeamSeason
import app.dayiplayer.data.FollowedTeam
import app.dayiplayer.data.ScoreSpoilers
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.Standings
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.formatTime
import app.dayiplayer.ui.guide.dayLabel
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import kotlinx.coroutines.launch

/**
 * Sports → My teams page: each followed team's record and place, the table around it, and its games of the next two
 * weeks. OK on a team shows its whole season; hold OK also offers to unfollow it. Teams are added by name or league (as in Settings → Sports), or from a league's table.
 */
@Composable
fun MyTeamsScreen() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val follows = SportsScores.followed(settings)
    // A finished game's score stays hidden with Hide scores on (every game here is a followed team's).
    val hideScores = settings.sportsHideScores != ScoreSpoilers.OFF
    var full by remember { mutableStateOf<Pair<FollowedTeam, TeamSeason>?>(null) }
    var menu by remember { mutableStateOf<Pair<FollowedTeam, TeamSeason?>?>(null) }
    val add = remember { FocusRequester() }
    val opener = remember { arrayOfNulls<FocusRequester>(1) }
    LaunchedEffect(Unit) { focusSoon(add) }
    BackHandler(enabled = full == null && menu == null) { nav.back() }
    fun refocus() { scope.launch { focusSoon(opener[0] ?: add) } }

    Column(Modifier.fillMaxSize().pageBackground().padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = Tokens.SafeMargin).testTag("sports_my_teams"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(t("My teams"), modifier = Modifier.weight(1f), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.ExtraBold))
            ActionButton(t("Add a team"), { nav.push(Screen.TeamSearch) }, Modifier.focusRequester(add), tag = "my_teams_add", icon = Icons.Rounded.Add)
        }
        if (!settings.sportsScores) {
            Text(t("For scores and every game of your leagues, turn on Settings → Sports."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
            return@Column
        }
        if (follows.isEmpty()) {
            Text(t("None yet: find a team above, or hold OK on a game in Sports."), modifier = Modifier.testTag("my_teams_empty"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
            return@Column
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(top = 8.dp, bottom = Tokens.SafeMargin)) {
            items(follows, key = { it.stored }) { team ->
                TeamBlock(team, hideScores, { r -> opener[0] = r }, { season -> season?.let { full = team to it } }) { season -> menu = team to season }
            }
        }
    }
    full?.let { (team, season) ->
        SeasonDialog(team, season, hideScores) { full = null; refocus() }
        BackHandler { full = null; refocus() }
    }
    menu?.let { (team, season) ->
        fun close() { menu = null; refocus() }
        ChoiceDialog(
            team.name,
            listOfNotNull(
                season?.let { s -> Choice(t("Whole season"), false) { menu = null; full = team to s } },
                Choice(tf("Unfollow %s", team.name), false) {
                    close()
                    graph.appScope.launch { graph.scores.toggleFollow(team) }
                },
            ),
            tag = "my_teams_menu", onDismiss = ::close,
        )
        BackHandler { close() }
    }
}

/** A followed team: its name, record and place, the table around it, and its games of the next two weeks (each focusable, to scroll). */
@Composable
private fun TeamBlock(team: FollowedTeam, hideScores: Boolean, onFocusTarget: (FocusRequester) -> Unit, onOpen: (TeamSeason?) -> Unit, onHold: (TeamSeason?) -> Unit) {
    val graph = LocalGraph.current
    val season by produceState<TeamSeason?>(null, team) { value = graph.scores.season(team.league, team.teamId) }
    val table by produceState<Standings?>(null, team) { value = Leagues.byId(team.league)?.takeIf(SportsScores::hasStandings)?.let { graph.scores.standings(it) } }
    val league = Leagues.byId(team.league)
    val own = season?.games?.flatMap { listOfNotNull(it.home, it.away) }?.firstOrNull { it.id == team.teamId }
    val place = table?.find(team.teamId)
    val now = System.currentTimeMillis()
    val next = season?.games.orEmpty().filter { it.state != GameState.POST && it.startMs < now + 14 * 24 * 3_600_000L }.sortedBy { it.startMs }.take(8)
    val header = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(22.dp))).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FocusSurface(
            onClick = { onFocusTarget(header); onOpen(season) }, onLongClick = { onFocusTarget(header); onHold(season) },
            modifier = Modifier.fillMaxWidth().focusRequester(header).testTag("my_team_${team.teamId}"), shape = Tokens.RowShape, container = Tokens.Raised,
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                TeamLogo(own?.logo ?: place?.let { (g, i) -> g.rows[i].logo.ifEmpty { null } }, own?.short ?: team.name, 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(team.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
                    val line = listOfNotNull(league?.name?.let(::t), season?.record?.takeIf { !hideScores }, season?.standing?.takeIf { !hideScores }).joinToString("  ·  ")
                    Text(line.ifEmpty { if (season == null) t("Loading…") else "" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                }
                Text(t("Whole season"), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
            }
        }
        // The table around the team: two places above and below.
        if (!hideScores) place?.let { (g, i) ->
            val rows = g.rows.subList((i - 2).coerceAtLeast(0), (i + 3).coerceAtMost(g.rows.size))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEach { r ->
                    val us = r.teamId == team.teamId
                    Row(Modifier.fillMaxWidth().background(if (us) Tokens.Selected else Color.Transparent, Tokens.SmallShape).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${r.position}", modifier = Modifier.width(28.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.Bold))
                        Text(r.team, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = if (us) Tokens.Cyan else Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = if (us) FontWeight.Bold else FontWeight.Medium))
                        Text(listOfNotNull(r.played.takeIf { it.isNotEmpty() }?.let { tf("%s played", it) }, r.points.takeIf { g.points && it.isNotEmpty() }?.let { tf("%s pts", it) }).joinToString("  ·  "), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                    }
                }
            }
        }
        when {
            season == null -> Unit
            next.isEmpty() -> Text(t("No games in the next two weeks."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
            else -> next.forEach { g ->
                androidx.compose.runtime.key(g.id) {
                    val self = remember { FocusRequester() }
                    GameLine(g, team.teamId, hideScores, Modifier.focusRequester(self), { onFocusTarget(self); onOpen(season) }) { onFocusTarget(self); onHold(season) }
                }
            }
        }
    }
}

/** One of a team's games: day and time, the other side (vs at home, at away), and the result or state. */
@Composable
private fun GameLine(g: Game, teamId: String, hideScore: Boolean, modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit) {
    val home = g.home?.id == teamId
    val us = if (home) g.home else g.away
    val them = if (home) g.away else g.home
    val vs = them?.let { if (home) tf("vs %s", it.name) else tf("at %s", it.name) } ?: g.title
    val now = System.currentTimeMillis()
    val result = when {
        g.state == GameState.POST && hideScore -> t("Score hidden")
        g.state == GameState.POST -> {
            val letter = when { us?.winner == true -> t("W"); them?.winner == true -> t("L"); else -> t("D") }
            listOfNotNull(letter, if (us?.score != null && them?.score != null) "${us.score}–${them.score}" else null).joinToString(" ")
        }
        g.state == GameState.LIVE -> if (hideScore) t("Live") else g.status ?: t("Live")
        else -> null
    }
    FocusSurface(onClick = onClick, onLongClick = onHold, modifier = modifier.fillMaxWidth(), shape = Tokens.RowShape, scale = 1.01f) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                dayLabel(g.startMs, now) + if (g.timeValid) " · " + formatTime(g.startMs) else "", modifier = Modifier.width(if (LocalFormFactor.current == FormFactor.PHONE) 136.dp else 170.dp), maxLines = 1,
                style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
            )
            them?.let { TeamLogo(it.logo, it.short, 26.dp) }
            Text(vs, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium))
            result?.let { StatusPill(g.state, it) }
        }
    }
}

/** Hold OK on a team (My teams): every game of its season, opened at the next one. */
@Composable
private fun SeasonDialog(team: FollowedTeam, season: TeamSeason, hideScores: Boolean, onClose: () -> Unit) {
    val games = remember(season) { season.games.sortedBy { it.startMs } }
    val next = games.indexOfFirst { it.state != GameState.POST }.let { if (it < 0) games.size - 1 else it }.coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (next - 2).coerceAtLeast(0))
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (games.isNotEmpty()) focusSoon(first) }
    app.dayiplayer.ui.organise.DialogFrame(tf("%s · Season", team.name), "my_team_season", width = 760, onDismiss = onClose) {
        if (games.isEmpty()) Text(t("No games for this team yet."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
        LazyColumn(Modifier.heightIn(max = 460.dp), state = list, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = ListFocusRoom) {
            itemsIndexed(games, key = { _, g -> g.id }) { i, g ->
                GameLine(g, team.teamId, hideScores, if (i == next) Modifier.focusRequester(first) else Modifier, {}, {})
            }
        }
    }
}
