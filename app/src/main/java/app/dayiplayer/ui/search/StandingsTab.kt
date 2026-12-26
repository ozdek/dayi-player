package app.dayiplayer.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.core.sports.League
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.FollowedTeam
import app.dayiplayer.data.ScoreSpoilers
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.Standings
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

/**
 * Sports → Standings: the tables of the leagues followed, one at a time; the followed teams stand out. While scores are
 * hidden the table is shown only when asked for, as it tells the results. OK on a team follows it or stops.
 */
@Composable
internal fun StandingsTab(view: SportsView, modifier: Modifier) {
    val leagues = tableLeagues(view)
    val note = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize)
    if (leagues.isEmpty()) {
        Text(t("This competition has no table right now."), modifier.padding(4.dp).testTag("standings_empty"), style = note)
        return
    }
    var pickedId by rememberSaveable { mutableStateOf(SportsScores.followed(view.settings).firstOrNull()?.league) }
    val picked = leagues.firstOrNull { it.id == pickedId } ?: leagues.first()
    val chosen = remember { FocusRequester() }
    Column(modifier.testTag("standings"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LazyRow(
            Modifier.fillMaxWidth().entersAt(chosen), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp),
            state = rememberLazyListState(leagues.indexOf(picked)),
        ) {
            items(leagues, key = { it.id }) { l ->
                SportChip(t(l.name), null, l == picked, "standings_league_${l.id}", if (l == picked) Modifier.focusRequester(chosen) else Modifier) { pickedId = l.id }
            }
        }
        LeagueTable(picked, view.settings, Modifier.weight(1f).fillMaxWidth(), emptySet())
    }
}

/** [league]'s table with all its states; [marked]: teams to point out beside the followed ones (a match's two sides). */
@Composable
internal fun LeagueTable(league: League, settings: AppSettings, modifier: Modifier, marked: Set<String>) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val hide = settings.sportsHideScores != ScoreSpoilers.OFF
    var shown by rememberSaveable(hide) { mutableStateOf(!hide) }
    var attempt by remember { mutableIntStateOf(0) }
    var said by remember(league.id) { mutableStateOf<String?>(null) }
    val followed = remember(settings.sportsTeams) { SportsScores.followed(settings).mapTo(HashSet()) { Leagues.family(it.league) to it.teamId } }
    // null: loading; a failed Result's value is null too, told apart by [Loaded].
    val loaded by produceState<Loaded?>(null, league.id, shown, attempt) {
        value = null
        if (shown) value = Loaded(graph.scores.standings(league))
    }
    val note = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize)
    val table = loaded?.table
    Column(modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            !shown -> {
                Text(t("Scores are hidden, and the table tells them."), style = note)
                ActionButton(t("Show table"), { shown = true }, tag = "standings_show")
            }
            loaded == null -> Text(t("Loading…"), style = note)
            table == null -> {
                Text(t("The table couldn't be loaded."), modifier = Modifier.testTag("standings_failed"), style = note)
                ActionButton(t("Try again"), { attempt++ }, tag = "standings_retry")
            }
            table.groups.isEmpty() -> Text(t("This competition has no table right now."), modifier = Modifier.testTag("standings_empty"), style = note)
            else -> {
                Text(said ?: t("OK on a team follows it, or stops."), modifier = Modifier.testTag("standings_note"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = if (said == null) Tokens.TextSecondary else Tokens.Cyan, fontSize = Tokens.CaptionSize))
                StandingsTable(table, Leagues.family(league.id), followed, marked, Modifier.weight(1f)) { row ->
                    val team = FollowedTeam(league.id, row.teamId, row.team)
                    scope.launch { said = if (graph.scores.toggleFollow(team)) tf("Following %s", row.team) else tf("No longer following %s", row.team) }
                }
            }
        }
    }
}

private class Loaded(val table: Standings?)

/** The rows take the focus, so a remote scrolls them. A narrow screen (a phone) keeps fewer columns. */
@Composable
private fun StandingsTable(table: Standings, family: String, followed: Set<Pair<String, String>>, marked: Set<String>, modifier: Modifier, onTeam: (Standings.Row) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val narrow = maxWidth < 520.dp
        // A heading per group (only when there are several), a line naming the columns, then the teams.
        val lines = remember(table) {
            buildList<Pair<Standings.Group, Standings.Row?>> {
                table.groups.forEach { g ->
                    add(g to null)
                    g.rows.forEach { add(g to it) }
                }
            }
        }
        val start = remember(table, marked) { lines.indexOfFirst { it.second?.teamId in marked }.let { (it - 2).coerceAtLeast(0) } }
        LazyColumn(
            Modifier.fillMaxSize().background(Tokens.Cell, Tokens.corners(RoundedCornerShape(18.dp))).testTag("standings_table"), state = rememberLazyListState(start),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        ) {
            itemsIndexed(lines) { i, (group, row) ->
                val mine = row != null && (family to row.teamId) in followed
                FocusSurface(
                    onClick = { row?.let(onTeam) }, modifier = Modifier.fillMaxWidth().testTag("standings_row_$i"), shape = Tokens.SmallShape, scale = 1.0f,
                    container = if (mine || row?.teamId in marked) Tokens.Selected else Color.Transparent,
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (row == null && table.groups.size > 1) Text(group.name, style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                        val color = if (row == null) Tokens.TextSecondary else if (mine) Tokens.Cyan else Tokens.Text
                        val style = TextStyle(color = color, fontSize = if (row == null) Tokens.CaptionSize else Tokens.BodySize, fontWeight = if (mine) FontWeight.Bold else FontWeight.Medium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(row?.position?.toString().orEmpty(), Modifier.width(30.dp), style = style)
                            // The badge's room is kept on every line, so the names stay in one column.
                            if (group.rows.any { it.logo.isNotEmpty() }) {
                                Box(Modifier.padding(end = 9.dp).size(20.dp)) {
                                    if (!row?.logo.isNullOrEmpty()) AsyncImage(row.logo, contentDescription = null, modifier = Modifier.fillMaxSize())
                                }
                            }
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(row?.team ?: t("Team"), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
                                if (mine) Icon(Icons.Rounded.Star, contentDescription = null, tint = Tokens.Cyan, modifier = Modifier.size(14.dp))
                            }
                            columns(group, row, narrow).forEach { (value, width) ->
                                Text(value, Modifier.width(width.dp), maxLines = 1, style = style.copy(textAlign = TextAlign.End))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** [row]'s numbers (null: the columns' names), each with its width. */
private fun columns(g: Standings.Group, row: Standings.Row?, narrow: Boolean): List<Pair<String, Int>> = buildList {
    if (g.points) {
        add((row?.played ?: t("Pld")) to 40)
        if (!narrow) {
            add((row?.wins ?: t("W")) to 44)
            add((row?.draws ?: if (g.overtime) "OTL" else t("D")) to 44)
            add((row?.losses ?: t("L")) to 44)
            if (g.rows.any { it.scored.isNotEmpty() }) {
                add((row?.scored ?: t("GF")) to 48)
                add((row?.conceded ?: t("GA")) to 48)
            }
        }
        add((row?.difference ?: "+/-") to 52)
        add((row?.points ?: t("Pts")) to 46)
    } else {
        add((row?.wins ?: t("W")) to 42)
        add((row?.losses ?: t("L")) to 42)
        if (g.rows.any { it.draws.isNotEmpty() && it.draws != "0" }) add((row?.draws ?: t("D")) to 40)
        add((row?.percent ?: "%") to 60)
    }
}
