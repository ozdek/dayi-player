package app.dayiplayer.ui.library

import androidx.compose.foundation.lazy.rememberLazyListState
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.components.FocusRoom
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.components.Text
import app.dayiplayer.core.meta.TmdbPerson
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.RemoteImage
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.rememberReturnTo
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens

/** Someone from a title's cast (TMDB): photo, name, a short biography and their films and series in the playlist. */
@Composable
fun PersonScreen(playlistId: Long, personId: Long) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val phone = LocalFormFactor.current == FormFactor.PHONE
    val person by produceState<TmdbPerson?>(null, personId) { value = graph.meta.person(personId) }
    // In the playlists picked for films and series, the one the title was opened from first.
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val looked = rememberLibraryLists(settings)
    val inPlaylist by produceState(emptyList<Any>(), person, looked) {
        val lists = (listOf(playlistId) + looked.orEmpty()).distinct()
        person?.let { value = graph.library.findInLibrary(lists, it.credits) }
    }
    val first = remember { FocusRequester() }
    val returnTo = rememberReturnTo()
    val row = rememberLazyListState()
    fun key(item: Any) = if (item is MovieEntity) "m${item.playlistId}:${item.streamId}" else "s${(item as SeriesEntity).playlistId}:${item.seriesId}"
    LaunchedEffect(inPlaylist.isNotEmpty()) {
        if (inPlaylist.isEmpty()) return@LaunchedEffect
        val at = inPlaylist.indexOfFirst { key(it) == returnTo.pending }
        if (at < 0) { focusSoon(first); return@LaunchedEffect }
        if (row.layoutInfo.visibleItemsInfo.none { it.index == at }) row.scrollToItem(at)
        returnTo.focus(first)
    }
    val p = person
    Column(Modifier.fillMaxSize().padding(Tokens.SafeMargin).testTag("person_screen"), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        if (p == null) {
            Text(t("Loading…"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.width(if (phone) 96.dp else 140.dp).aspectRatio(2f / 3f).background(Tokens.Raised, Tokens.SmallShape)) {
                RemoteImage(graph.meta.image(p.photo, "w185"), Modifier.fillMaxSize())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(p.name, style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
                p.biography?.let { Text(it, maxLines = 6, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)) }
            }
        }
        Text(t("In your playlist"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
        if (inPlaylist.isEmpty()) {
            Text(t("None of their films or series are in this playlist."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
        }
        LazyRow(Modifier.roomForFocus(), state = row, contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(inPlaylist) { i, item ->
                val modifier = if (i == 0) Modifier.focusRequester(first) else Modifier
                Box(modifier.then(returnTo.on(key(item)))) {
                    when (item) {
                        is MovieEntity -> PosterCard(item.name, item.poster, "person_item_$i", width = 110.dp) { returnTo.opened(key(item)); nav.push(Screen.MovieDetails(item.playlistId, item.streamId)) }
                        is SeriesEntity -> PosterCard(item.name, item.cover, "person_item_$i", width = 110.dp) { returnTo.opened(key(item)); nav.push(Screen.SeriesDetails(item.playlistId, item.seriesId)) }
                    }
                }
            }
        }
    }
}
