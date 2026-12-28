package app.dayiplayer.ui.search

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.ChannelLogo
import app.dayiplayer.ui.components.FocusRoom
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.roomForFocus
import app.dayiplayer.ui.guide.GroupEntry
import app.dayiplayer.ui.guide.groupEntries
import app.dayiplayer.ui.library.Chip
import app.dayiplayer.ui.t
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** Sports Mode for this run of Dayı Player, and the game a sports notification was tapped for. */
object SportsMode {
    /**
     * Sports is the home: the game picked plays in a big picture, today's games beside it, Live TV inside.
     * Settings → Sports → Open Dayı Player in Sports Mode turns it on at the start; the Sports screen enters and leaves it.
     */
    var on by mutableStateOf(false)

    /** "league|id" of the game a notification was tapped for: the Sports screen opens on it, once. */
    var pendingGame by mutableStateOf<String?>(null)
}


/**
 * Sports Mode's Live TV: the active playlist's groups (as the guide lists them: Favorites, All channels, Recent, your
 * groups, the provider's) and the chosen group's channels. OK on a channel is [onPlay] (it plays on top; OK again
 * goes fullscreen). A kids profile sees its own groups only (the channel queries keep to them). [onGames]: a chip
 * back to the games first.
 */
@Composable
internal fun SportsLiveTv(playlistId: Long?, current: ChannelEntity?, onPlay: (ChannelEntity) -> Unit, modifier: Modifier = Modifier, onGames: (() -> Unit)? = null, each: @Composable (ChannelEntity) -> Modifier = { Modifier }) {
    val graph = LocalGraph.current
    if (playlistId == null) return
    val groups by remember(playlistId) { graph.channels.groups(playlistId) }.collectAsStateWithLifecycle(emptyList())
    val custom by remember(playlistId) { graph.channels.customGroupsIn(playlistId) }.collectAsStateWithLifecycle(emptyList())
    val picks = remember(groups, custom, playlistId) {
        groupEntries(groups, emptyList(), playlistId, custom).filterIsInstance<GroupEntry.Pick>()
    }
    // The group the guide had last, as the guide itself opens.
    var selected by remember(playlistId) { mutableStateOf<Category?>(null) }
    // The one chosen here is kept: back from the video, the list is the same again.
    var picked by rememberSaveable(playlistId) { mutableStateOf<String?>(null) }
    LaunchedEffect(playlistId) {
        if (selected == null && picked == null) selected = graph.channels.restoreGroup(playlistId, graph.settings.settings.first().lastGroup)
    }
    val shown = picks.firstOrNull { it.category.toString() == picked }?.category ?: selected
    val grid = rememberLazyGridState()
    val channels = remember(playlistId, shown) { shown?.let { graph.channels.page(playlistId, it) } ?: flowOf<androidx.paging.PagingData<ChannelEntity>>() }.collectAsLazyPagingItems()
    Column(modifier.testTag("sports_live_tv"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LazyRow(Modifier.roomForFocus().testTag("sports_live_tv_groups"), contentPadding = FocusRoom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onGames != null) item { Chip(t("Games"), false, "sports_live_tv_games", onClick = onGames) }
            itemsIndexed(picks, key = { _, p -> p.category.toString() }) { i, p ->
                Chip(p.label, p.category == shown, "sports_live_tv_group_$i") { selected = p.category; picked = p.category.toString() }
            }
        }
        if (shown != null && channels.itemCount == 0 && channels.loadState.refresh !is androidx.paging.LoadState.Loading) {
            Text(t("No channels in this group."), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
        }
        // Not before the channels are there: an empty grid would forget how far it was scrolled.
        if (channels.itemCount > 0) LazyVerticalGrid(
            columns = GridCells.Adaptive(250.dp),
            state = grid,
            modifier = Modifier.weight(1f).fillMaxWidth().focusRestorer().testTag("sports_live_tv_channels"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            // Room inside the grid for a focused row's ring (scroll containers clip at their edges).
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            items(channels.itemCount, key = channels.itemKey { it.id }) { i ->
                val c = channels[i]
                FocusSurface(onClick = { c?.let(onPlay) }, modifier = (c?.let { each(it) } ?: Modifier).fillMaxWidth().testTag("sports_live_tv_channel_$i"), shape = Tokens.RowShape) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        c?.let { ChannelLogo(it, 36.dp) }
                        app.dayiplayer.ui.components.NameText(
                            c?.name.orEmpty(), twoLines = true, scroll = false, modifier = Modifier.weight(1f, fill = false),
                            style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold),
                        )
                        app.dayiplayer.ui.components.ListMark(c?.playlistId)
                        if (c != null && c.stableKey == current?.stableKey && c.playlistId == current.playlistId) app.dayiplayer.ui.guide.PlayingBars("sports_live_tv_playing")
                    }
                }
            }
        }
    }
}
