package app.dayiplayer.ui.organise

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.data.FollowedTeam
import app.dayiplayer.data.ListedTeam
import app.dayiplayer.data.SportsScores
import app.dayiplayer.data.update.DownloadProblem
import app.dayiplayer.data.update.UpdateChecker
import app.dayiplayer.ui.components.errorLine
import app.dayiplayer.ui.search.sportsProblem
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.ToggleRow
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** As many rows as a search shows: a letter or two would match hundreds. */
private const val MAX_FOUND = 60

/**
 * Settings → Sports → Find a team: the teams followed, a search over every league's teams and each league's list.
 * OK follows a team, OK again stops. Teams are read league by league, only once searched or opened ([SportsScores.teams]).
 */
@Composable
fun TeamSearchScreen() {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
    val country = remember { java.util.Locale.getDefault().country }
    val leagues = remember { SportsScores.teamLeagues(graph.settings.latest, country) }
    val follows = SportsScores.followed(settings)
    // A team stays listed (shown off) until the screen closes: OK on it doesn't take the focus away with the row.
    var shown by remember { mutableStateOf(emptyList<FollowedTeam>()) }
    LaunchedEffect(follows) { shown = (shown + follows).distinct() }

    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) } // the league whose teams are listed
    val lists = remember { mutableStateMapOf<String, List<ListedTeam>?>() } // by league; null: couldn't be had
    val searching = query.isNotBlank()

    // A search needs every league's list, four at a time, so results appear as they come.
    LaunchedEffect(searching) {
        if (!searching) return@LaunchedEffect
        for (batch in leagues.filter { lists[it.id] == null }.chunked(4)) {
            coroutineScope { batch.map { l -> async { l.id to graph.scores.teams(l) } }.awaitAll() }.forEach { (id, teams) -> lists[id] = teams }
            // Unreachable (offline, blocked): the rest would each wait for their timeout too.
            if (batch.all { lists[it.id] == null }) { leagues.forEach { if (it.id !in lists) lists[it.id] = null }; break }
        }
    }
    LaunchedEffect(open) { open?.let(Leagues::byId)?.let { l -> if (lists[l.id] == null) { lists.remove(l.id); lists[l.id] = graph.scores.teams(l) } } }

    val tv = LocalFormFactor.current == FormFactor.TV
    val field = remember { FocusRequester() }
    val openedRow = remember { FocusRequester() }
    val teamRow = remember { FocusRequester() }
    var lastOpen by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { if (tv) focusSoon(field) }
    // Into a league: its first team; back out: the league's own row.
    LaunchedEffect(open, lists[open] != null) {
        if (!tv) return@LaunchedEffect
        if (open != null && !lists[open].isNullOrEmpty()) { listState.scrollToItem(0); focusSoon(teamRow) }
        else if (open == null) lastOpen?.let { id ->
            // "Teams you follow" with its rows, then "Leagues".
            val before = (if (shown.isEmpty()) 0 else shown.size + 1) + 1
            listState.scrollToItem((before + leagues.indexOfFirst { it.id == id }).coerceAtLeast(0))
            focusSoon(openedRow)
        }
    }

    // The reason says what to check; without one known, the general advice.
    fun failedText(leagueId: String): String {
        val e = graph.scores.teamsProblem(leagueId) ?: return t("The teams couldn't be loaded. Check the internet connection.")
        val general = UpdateChecker.problem(e) != DownloadProblem.CERTIFICATE
        return if (general) t("The teams couldn't be loaded. Check the internet connection.") + "\n" + errorLine(e) else sportsProblem(e)
    }

    fun leagueName(id: String) = Leagues.byId(id)?.name?.let(::t) ?: id
    fun LazyListScope.teams(kind: String, list: List<FollowedTeam>, withLeague: Boolean, first: FocusRequester? = null) {
        items(list, key = { "$kind:${it.league}:${it.teamId}" }) { team ->
            ToggleRow(
                if (withLeague) "${team.name} · ${leagueName(team.league)}" else team.name,
                follows.any { it.isSameTeam(team) },
                { scope.launch { graph.scores.toggleFollow(team) } },
                modifier = if (first != null && team == list.first()) Modifier.focusRequester(first) else Modifier,
                tag = "${kind}_team_${team.league}:${team.teamId}",
            )
        }
    }
    fun LazyListScope.note(key: String, text: String) = item(key = key) {
        Text(text, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp).testTag(key), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
    }
    fun LazyListScope.heading(key: String, text: String) = item(key = key) {
        Text(text, modifier = Modifier.padding(top = 12.dp), style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold))
    }

    ManagerFrame(
        open?.takeIf { !searching }?.let(::leagueName) ?: t("Find a team"),
        t("OK follows a team, OK again stops."),
        "team_search",
    ) {
        val league = open
        // Above the list, not in it: it is there at once to take the focus, and stays in sight while results scroll.
        if (league == null) Box(Modifier.padding(ListFocusRoom)) {
            TvTextField(
                "", query, { query = it },
                modifier = Modifier.focusRequester(field), tag = "team_query", hint = t("Team name"),
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Text, clearable = true,
            )
        }
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = ListFocusRoom) {
            when {
                league != null -> {
                    val list = lists[league]
                    when {
                        league !in lists || (list == null && lists.isEmpty()) -> note("team_loading", t("Loading…"))
                        list == null -> note("team_failed", failedText(league))
                        list.isEmpty() -> note("team_none", t("No team found."))
                        else -> teams("list", list.map { it.team }, withLeague = false, first = teamRow)
                    }
                }
                searching -> {
                    // A club is in its league, its cups and Europe: listed once, under the first of those.
                    val found = leagues.flatMap { lists[it.id].orEmpty() }.filter { it.matches(query) }
                        .distinctBy { Leagues.family(it.team.league) to it.team.teamId }.map { it.team }
                    val loading = leagues.any { it.id !in lists }
                    teams("found", found.take(MAX_FOUND), withLeague = true)
                    when {
                        loading -> note("team_loading", t("Loading…"))
                        leagues.all { lists[it.id] == null } -> note("team_failed", failedText(leagues.firstOrNull()?.id.orEmpty()))
                        found.isEmpty() -> note("team_none", t("No team found."))
                        found.size > MAX_FOUND -> note("team_more", t("Type more of the name to narrow the list."))
                    }
                }
                else -> {
                    if (shown.isNotEmpty()) {
                        heading("followed_heading", t("Teams you follow"))
                        teams("followed", shown, withLeague = true)
                    }
                    heading("leagues_heading", t("Leagues"))
                    items(leagues, key = { "league:${it.id}" }) { l ->
                        FocusSurface(
                            onClick = { lastOpen = l.id; open = l.id },
                            modifier = (if (l.id == lastOpen) Modifier.focusRequester(openedRow) else Modifier).fillMaxWidth().testTag("team_league_${l.id}"),
                            scale = 1.01f,
                        ) {
                            Text(t(l.name), modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
                        }
                    }
                }
            }
        }
    }
    // After the frame's own Back: the newest handler wins, so Back leaves a league's list first.
    BackHandler(open != null) { open = null }
}
