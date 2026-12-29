package app.dayiplayer.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.launch

/**
 * Sports → My teams: a card per followed team with its place, last results and next games. OK on a team shows its whole
 * season; hold OK also offers to unfollow it. Teams are added by name or league (as in Settings → Sports), or from a league's table.
 */
@Composable
internal fun MyTeamsTab(view: SportsView, modifier: Modifier) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val state = view.teams
    val follows = SportsScores.followed(view.settings).filter { view.sport == null || sportOf(it.league) == view.sport }
    // A finished game's score stays hidden with Hide scores on (every game here is a followed team's).
    val hideScores = view.settings.sportsHideScores != ScoreSpoilers.OFF
    val add = remember { FocusRequester() }
    // The channel of each of the week's games, for the cards' next games.
    val tags = app.dayiplayer.ui.components.LocalListTags.current
    val channels = remember(view.schedule, tags) {
        view.schedule?.days.orEmpty().flatMap { d -> d.leagues.flatMap { it.second } }.associateBy({ "${it.game.league}|${it.game.id}" }, { it.channels.firstOrNull()?.channel?.let { c -> app.dayiplayer.ui.components.markedName(c.name, tags[c.playlistId]) } })
    }

    BoxWithConstraints(modifier.testTag("sports_my_teams")) {
        val columns = (maxWidth / 270.dp).toInt().coerceIn(1, 3)
        LazyVerticalGrid(
            GridCells.Fixed(columns), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 6.dp, bottom = Tokens.SafeMargin),
        ) {
            if (follows.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Text(t("None yet: find a team above, or hold OK on a game in Sports."), modifier = Modifier.testTag("my_teams_empty"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
            }
            items(follows, key = { it.stored }) { team ->
                TeamCard(team, hideScores, channels, { r -> view.focused[0] = r }, { season -> season?.let { state.full = team to it } }) { season -> state.menu = team to season }
            }
            item(key = "add", span = { GridItemSpan(maxLineSpan) }) {
                Row { ActionButton(t("Add a team"), { view.focused[0] = add; nav.push(Screen.TeamSearch) }, Modifier.focusRequester(add), tag = "my_teams_add", icon = Icons.Rounded.Add) }
            }
        }
    }
}

/** What My teams has open over the page. */
internal class TeamsState {
    var full by mutableStateOf<Pair<FollowedTeam, TeamSeason>?>(null)
    var menu by mutableStateOf<Pair<FollowedTeam, TeamSeason?>?>(null)
    val open get() = full != null || menu != null
}

/** A team's whole season, and the menu of held OK; [refocus]: one closed. */
@Composable
internal fun TeamsDialogs(state: TeamsState, hideScores: Boolean, refocus: () -> Unit) {
    val graph = LocalGraph.current
    fun close() { state.full = null; state.menu = null; refocus() }
    state.full?.let { (team, season) ->
        SeasonDialog(team, season, hideScores, ::close)
        BackHandler { close() }
    }
    state.menu?.let { (team, season) ->
        ChoiceDialog(
            team.name,
            listOfNotNull(
                season?.let { s -> Choice(t("Whole season"), false) { state.menu = null; state.full = team to s } },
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

/** A followed team: its badge, name and place, its last five results, and its next three games. */
@Composable
private fun TeamCard(
    team: FollowedTeam, hideScores: Boolean, channels: Map<String, String?>,
    onFocusTarget: (FocusRequester) -> Unit, onOpen: (TeamSeason?) -> Unit, onHold: (TeamSeason?) -> Unit,
) {
    val graph = LocalGraph.current
    val season by produceState<TeamSeason?>(null, team) { value = graph.scores.season(team.league, team.teamId) }
    val table by produceState<Standings?>(null, team) { value = Leagues.byId(team.league)?.takeIf(SportsScores::hasStandings)?.let { graph.scores.standings(it) } }
    val own = season?.games?.flatMap { listOfNotNull(it.home, it.away) }?.firstOrNull { it.id == team.teamId }
    val place = table?.find(team.teamId)
    val now = System.currentTimeMillis()
    val last = season?.games.orEmpty().filter { it.state == GameState.POST }.sortedBy { it.startMs }.takeLast(5)
    val next = season?.games.orEmpty().filter { it.state != GameState.POST && it.startMs < now + 14 * 24 * 3_600_000L }.sortedBy { it.startMs }.take(3)
    val self = remember { FocusRequester() }
    val small = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize)
    FocusSurface(
        onClick = { onFocusTarget(self); onOpen(season) }, onLongClick = { onFocusTarget(self); onHold(season) },
        modifier = Modifier.fillMaxWidth().focusRequester(self).testTag("my_team_${team.teamId}"), shape = Tokens.corners(RoundedCornerShape(18.dp)), scale = 1.02f,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                TeamLogo(own?.logo ?: place?.let { (g, i) -> g.rows[i].logo.ifEmpty { null } }, own?.short ?: team.name, 40.dp)
                Column(Modifier.weight(1f)) {
                    Text(team.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
                    val row = place?.takeIf { !hideScores }?.let { (g, i) -> g.rows[i].takeIf { g.points } }
                    val line = listOfNotNull(
                        Leagues.byId(team.league)?.name?.let(::t),
                        row?.let { "${it.position}." } ?: season?.standing?.takeIf { !hideScores },
                        row?.points?.takeIf { it.isNotEmpty() }?.let { tf("%s pts", it) } ?: season?.record?.takeIf { !hideScores },
                    ).joinToString(" · ")
                    Text(line.ifEmpty { if (season == null) t("Loading…") else "" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = small)
                }
            }
            if (!hideScores && last.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(t("Recent form"), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = small)
                last.forEach { ResultBox(result(it, team.teamId)) }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Tokens.Outline))
            when {
                season == null -> Text(t("Loading…"), style = small)
                next.isEmpty() -> Text(t("No games in the next two weeks."), style = small)
                else -> next.forEach { g -> NextGame(g, team.teamId, hideScores, channels["${g.league}|${g.id}"], now) }
            }
        }
    }
}

/** 1 won, 0 drawn, -1 lost, for [teamId]. */
private fun result(g: Game, teamId: String): Int {
    val us = if (g.home?.id == teamId) g.home else g.away
    val them = if (g.home?.id == teamId) g.away else g.home
    return when { us?.winner == true -> 1; them?.winner == true -> -1; else -> 0 }
}

/** W, D or L in a small coloured square. */
@Composable
internal fun ResultBox(result: Int) {
    val color = when { result > 0 -> Tokens.Live; result < 0 -> Tokens.Danger; else -> Tokens.TextSecondary }
    Box(Modifier.size(20.dp).background(color.copy(alpha = 0.2f), RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
        Text(when { result > 0 -> t("W"); result < 0 -> t("L"); else -> t("D") }, maxLines = 1, style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

/** A coming game on a team's card: when, against whom, and its channel when the week's games know it. */
@Composable
private fun NextGame(g: Game, teamId: String, hideScore: Boolean, channel: String?, now: Long) {
    val home = g.home?.id == teamId
    val them = if (home) g.away else g.home
    val live = g.state == GameState.LIVE
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        val score = if (live && !hideScore && g.home?.score != null && g.away?.score != null) "  ${g.home?.score} – ${g.away?.score}" else ""
        Text(
            if (live) t("Live") + score else dayLabel(g.startMs, now) + (if (g.timeValid) " · " + formatTime(g.startMs) else "") + channel?.let { " · $it" }.orEmpty(),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = if (live) Tokens.Live else Tokens.TextSecondary, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            them?.let { TeamLogo(it.logo, it.short, 18.dp) }
            Text(
                them?.let { if (home) tf("vs %s", it.name) else tf("at %s", it.name) } ?: g.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.Medium),
            )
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
        g.state == GameState.LIVE -> if (hideScore) t("Live") else g.status?.let(::statusWords) ?: t("Live")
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
    LaunchedEffect(Unit) { if (games.isNotEmpty()) focusFirst(first) }
    app.dayiplayer.ui.organise.DialogFrame(tf("%s · Season", team.name), "my_team_season", width = 760, onDismiss = onClose) {
        if (games.isEmpty()) Text(t("No games for this team yet."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
        LazyColumn(Modifier.heightIn(max = 460.dp), state = list, verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = ListFocusRoom) {
            itemsIndexed(games, key = { _, g -> g.id }) { i, g ->
                GameLine(g, team.teamId, hideScores, if (i == next) Modifier.focusRequester(first) else Modifier, {}, {})
            }
        }
    }
}
