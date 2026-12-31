package app.dayiplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.core.meta.TmdbHit
import app.dayiplayer.data.Tracker
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** [MatchDialog] while [open]; once it's closed the focus goes back to [button], which opened it. */
@Composable
internal fun Matching(open: Boolean, button: FocusRequester, playlistId: Long, titleKey: String, name: String, original: String?, kind: Kind, current: Long?, byHand: Boolean, onClose: () -> Unit) {
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (open) opened = true else if (opened) focusSoon(button) }
    if (open) MatchDialog(playlistId, titleKey, name, original, kind, current, byHand, onClose)
}

private sealed interface Found {
    data object Searching : Found
    data class Titles(val query: String, val hits: List<TmdbHit>) : Found
    /** Neither a TMDB key nor Simkl. */
    data object NoSource : Found
    data object NoAnswer : Found
}

/**
 * Pick the right film or series by hand, for a name TMDB and Simkl don't know (a translation, a provider's own
 * spelling): searched on TMDB, or on Simkl when there is no TMDB key. [current]: the TMDB number in use, [byHand] when
 * the viewer picked it.
 */
@Composable
internal fun MatchDialog(playlistId: Long, titleKey: String, name: String, original: String?, kind: Kind, current: Long?, byHand: Boolean, onClose: () -> Unit) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(TitleCleaner.clean(original ?: name)) }
    var found by remember { mutableStateOf<Found>(Found.Searching) }
    val first = remember { FocusRequester() }
    LaunchedEffect(query) {
        found = Found.Searching
        val asked = query.trim()
        if (asked.isEmpty()) { found = Found.Titles("", emptyList()); return@LaunchedEffect }
        delay(500)
        found = search(graph, kind, asked)
    }
    LaunchedEffect(Unit) { focusSoon(first) }
    // On a TV, Back closes this and not the page behind it.
    BackHandler(onBack = onClose)
    fun pick(tmdbId: Long?) { scope.launch { graph.library.setMatch(playlistId, titleKey, tmdbId); onClose() } }
    DialogFrame(tf("Match “%s”", name), "match_dialog", width = 760, onDismiss = onClose) {
        Note(t("Pick the right title. Its details and Simkl then use it. If it isn't listed, search by its original name."))
        TvTextField(t("Search"), query, { query = it }, Modifier.focusRequester(first), tag = "match_search")
        val state = found
        LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = ListFocusRoom) {
            item(key = "auto") { Choice(t("Automatic (match by name)"), !byHand, "match_auto") { pick(null) } }
            if (state is Found.Titles) items(state.hits, key = { it.id }) { hit ->
                Choice(label(hit), byHand && hit.id == current, "match_${hit.id}") { pick(hit.id) }
            }
        }
        when (state) {
            Found.Searching -> Note(t("Searching…"))
            Found.NoSource -> Note(t("To search here, add a free TMDB key or connect Simkl in Settings → Connected services and AI."))
            Found.NoAnswer -> Note(t("The search didn't answer. Check the connection and try again."))
            is Found.Titles -> if (state.hits.isEmpty() && state.query.isNotEmpty()) Note(tf("Nothing found for “%s”", state.query))
        }
    }
}

private suspend fun search(graph: app.dayiplayer.AppGraph, kind: Kind, query: String): Found {
    val tmdb = graph.meta.search(kind, query)
    if (!tmdb.isNullOrEmpty()) return Found.Titles(query, tmdb.distinctBy { it.id })
    // No TMDB key, no answer or nothing found: Simkl may know it.
    val hits = graph.trackers.search(show = kind == Kind.TV, query) ?: tmdb
    return when {
        hits != null -> Found.Titles(query, hits.distinctBy { it.id })
        graph.settings.settings.first().tmdbKey.isNullOrBlank() && Tracker.SIMKL !in graph.trackers.connected.first() -> Found.NoSource
        else -> Found.NoAnswer
    }
}

/** "Büyük Hesaplaşma · Heat · 1995": the name in the app's language, the original one when it differs, the year. */
private fun label(hit: TmdbHit) =
    listOfNotNull(hit.title, hit.originalTitle?.takeIf { it != hit.title }, hit.year?.toString()).joinToString("  ·  ")

@Composable
private fun Note(text: String) = Text(text, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))

@Composable
private fun Choice(label: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag(tag), scale = 1.02f) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
            if (selected) Text("✓", style = TextStyle(color = Tokens.Cyan, fontSize = Tokens.HeadingSize, fontWeight = FontWeight.Bold))
        }
    }
}
