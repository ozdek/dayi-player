package app.dayiplayer.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.core.sports.League
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.data.FollowedTeam
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.Standings
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ActionButton
import app.dayiplayer.ui.components.FocusRoom
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.library.Chip
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.launch

/**
 * The tables of [leagues] (Sports → Standings), one at a time, [start]'s first; the followed teams stand out. With
 * [spoilers] (scores are hidden) the table is shown only when asked for, as it tells the results. OK on a team follows it
 * or stops.
 */
@Composable
internal fun StandingsDialog(leagues: List<League>, start: String?, followed: Set<Pair<String, String>>, spoilers: Boolean, onClose: () -> Unit) {
    val graph = LocalGraph.current
    var picked by remember { mutableStateOf(leagues.firstOrNull { it.id == start } ?: leagues.first()) }
    var shown by remember { mutableStateOf(!spoilers) }
    var attempt by remember { mutableStateOf(0) }
    var said by remember(picked.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    // null: loading; a failed Result's value is null too, told apart by [Loaded].
    val loaded by produceState<Loaded?>(null, picked.id, shown, attempt) {
        value = null
        if (shown) value = Loaded(graph.scores.standings(picked))
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    androidx.activity.compose.BackHandler(onBack = onClose)
    DialogFrame(t("Standings"), "standings", width = 760, onDismiss = onClose) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = FocusRoom,
            state = rememberLazyListState(leagues.indexOf(picked)),
        ) {
            items(leagues, key = { it.id }) { l ->
                Chip(t(l.name), l == picked, "standings_league_${l.id}", if (l == picked) Modifier.focusRequester(first) else Modifier) { picked = l }
            }
        }
        val note = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize)
        val table = loaded?.table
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
                StandingsTable(table, Leagues.family(picked.id), followed) { row ->
                    val team = FollowedTeam(picked.id, row.teamId, row.team)
                    scope.launch { said = if (graph.scores.toggleFollow(team)) tf("Following %s", row.team) else tf("No longer following %s", row.team) }
                }
            }
        }
    }
}

private class Loaded(val table: Standings?)

/** The rows take the focus, so a remote scrolls them. A narrow screen (a phone) keeps fewer columns. */
@Composable
private fun StandingsTable(table: Standings, family: String, followed: Set<Pair<String, String>>, onTeam: (Standings.Row) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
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
        LazyColumn(Modifier.heightIn(max = 400.dp).testTag("standings_table"), verticalArrangement = Arrangement.spacedBy(2.dp), contentPadding = ListFocusRoom) {
            itemsIndexed(lines) { i, (group, row) ->
                val mine = row != null && (family to row.teamId) in followed
                FocusSurface(onClick = { row?.let(onTeam) }, modifier = Modifier.fillMaxWidth().testTag("standings_row_$i"), shape = Tokens.SmallShape, scale = 1.0f) {
                    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (row == null && table.groups.size > 1) Text(group.name, style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
                        val color = if (row == null) Tokens.TextSecondary else if (mine) Tokens.Cyan else Tokens.Text
                        val style = TextStyle(color = color, fontSize = Tokens.CaptionSize, fontWeight = if (mine) FontWeight.Bold else FontWeight.Normal)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(row?.position?.toString().orEmpty(), Modifier.width(28.dp), style = style)
                            // The badge's room is kept on every line, so the names stay in one column.
                            if (group.rows.any { it.logo.isNotEmpty() }) {
                                Box(Modifier.padding(end = 8.dp).size(20.dp)) {
                                    if (!row?.logo.isNullOrEmpty()) AsyncImage(row?.logo, contentDescription = null, modifier = Modifier.fillMaxSize())
                                }
                            }
                            Text(row?.team ?: t("Team"), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = style)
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
        add((row?.played ?: t("Pld")) to 34)
        if (!narrow) {
            add((row?.wins ?: t("W")) to 34)
            add((row?.draws ?: if (g.overtime) "OTL" else t("D")) to 38)
            add((row?.losses ?: t("L")) to 34)
        }
        add((row?.difference ?: "+/-") to 46)
        add((row?.points ?: t("Pts")) to 40)
    } else {
        add((row?.wins ?: t("W")) to 36)
        add((row?.losses ?: t("L")) to 36)
        if (g.rows.any { it.draws.isNotEmpty() && it.draws != "0" }) add((row?.draws ?: t("D")) to 34)
        add((row?.percent ?: "%") to 52)
    }
}
