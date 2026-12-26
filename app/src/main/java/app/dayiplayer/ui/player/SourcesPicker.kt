package app.dayiplayer.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dayiplayer.core.match.ChannelMatch
import app.dayiplayer.data.PlaylistChannel
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.FocusSurface
import app.dayiplayer.ui.components.ListFocusRoom
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.components.TvTextField
import app.dayiplayer.ui.organise.DialogFrame
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SourcesPage { LIST, ADD, REMOVE }

/**
 * The links [channel] can play from. With [canAdd] (there is another playlist) the viewer also links a channel by hand
 * whose name differs there, and takes such a link away again. [allowed]: false for what the PIN keeps back.
 */
@Composable
internal fun SourcesPicker(
    channel: ChannelEntity,
    playingKey: String?,
    canAdd: Boolean,
    load: suspend () -> List<PlaylistChannel>,
    heightOf: (PlaylistChannel) -> Int?,
    allowed: (ChannelEntity) -> Boolean,
    onPlay: (PlaylistChannel) -> Unit,
    onClose: () -> Unit,
) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var page by remember(channel.id) { mutableStateOf(SourcesPage.LIST) }
    val sources by produceState<List<PlaylistChannel>?>(null, channel.id, playingKey, page) {
        if (page == SourcesPage.LIST) { value = null; value = load() }
    }
    // Nothing until the links are looked up (closing here would shut the list before it opens).
    val list = sources ?: return
    val linked = list.filter { it.linked }
    fun back() { page = SourcesPage.LIST }
    if (page != SourcesPage.LIST) BackHandler(onBack = ::back)
    when (page) {
        SourcesPage.LIST -> ChoiceDialog(
            title = t("Sources"),
            message = if (list.size < 2) t("This channel has only one link.") else null,
            // Discussion #167 (puxxi2003): "Link 1…4" alone said nothing; each source shows its name, playlist and the
            // size it played at (once played this session), as "Other versions" does.
            choices = list.mapIndexed { i, src ->
                Choice(
                    src.channel.name.ifBlank { tf("Link %d", i + 1) },
                    // A bare key means the channel's own playlist: another playlist's same channel has the same key.
                    (src.channel.playlistId == channel.playlistId && playingKey == src.channel.stableKey) ||
                        playingKey == "${src.channel.playlistId}:${src.channel.stableKey}",
                    detail = listOfNotNull(tf("Link %d", i + 1), src.playlist.name, heightOf(src)?.let(::resolutionLabel), if (src.linked) t("Added by you") else null)
                        .joinToString("  ·  "),
                ) { onPlay(src); onClose() }
            } + listOfNotNull(
                if (canAdd) Choice("+  " + t("Add a channel"), false, detail = t("For a channel with another name in your other playlists")) { page = SourcesPage.ADD } else null,
                if (linked.isNotEmpty()) Choice("−  " + t("Remove an added channel"), false) { page = SourcesPage.REMOVE } else null,
            ),
            tag = "sources_dialog", onDismiss = onClose,
        )
        SourcesPage.ADD -> AddSourceDialog(channel, linked, allowed, onDismiss = ::back) { picked ->
            scope.launch { graph.channels.link(channel, picked); back() }
        }
        SourcesPage.REMOVE -> ChoiceDialog(
            title = t("Remove an added channel"),
            message = t("It only leaves Sources and stays in its playlist."),
            choices = linked.map { src ->
                Choice(src.channel.name, false, detail = src.playlist.name) { scope.launch { graph.channels.unlink(src.channel); back() } }
            },
            tag = "sources_remove", onDismiss = ::back,
        )
    }
}

/** Search the other playlists for the channel that is [channel] under another name. */
@Composable
private fun AddSourceDialog(channel: ChannelEntity, linked: List<PlaylistChannel>, allowed: (ChannelEntity) -> Boolean, onDismiss: () -> Unit, onPick: (ChannelEntity) -> Unit) {
    val graph = LocalGraph.current
    var query by remember { mutableStateOf(ChannelMatch.words(channel.name).joinToString(" ")) }
    var found by remember { mutableStateOf<List<PlaylistChannel>?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(query) {
        found = null
        delay(400)
        found = if (query.isBlank()) emptyList() else graph.channels.linkChoices(channel, query.trim())
            .filter { c -> allowed(c.channel) && linked.none { it.channel.id == c.channel.id } }
    }
    LaunchedEffect(Unit) { focusSoon(first) }
    DialogFrame(t("Add a channel"), "sources_add", width = 760, onDismiss = onDismiss) {
        Column(
            // The arrows stay in here, not on the video behind; Back closes it.
            Modifier.fillMaxWidth().focusProperties {
                onExit = {
                    if (requestedFocusDirection in listOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)) cancelFocusChange()
                }
            }.focusGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Note(tf("Pick the channel that is the same as “%s”. It then stays in Sources.", channel.name))
            TvTextField(t("Search"), query, { query = it }, Modifier.focusRequester(first), tag = "sources_search")
            val rows = found
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = ListFocusRoom) {
                items(rows.orEmpty(), key = { it.channel.id }) { c ->
                    FocusSurface(onClick = { onPick(c.channel) }, modifier = Modifier.fillMaxWidth().testTag("source_${c.channel.id}"), scale = 1.02f) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(c.channel.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize))
                            Note(listOfNotNull(c.playlist.name, c.channel.groupName).joinToString("  ·  "))
                        }
                    }
                }
            }
            if (rows == null) Note(t("Searching…")) else if (rows.isEmpty() && query.isNotBlank()) Note(tf("Nothing found for “%s”", query.trim()))
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
