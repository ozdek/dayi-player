package app.dayiplayer.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.dayiplayer.AppGraph
import app.dayiplayer.core.match.SportsDetector
import app.dayiplayer.data.Category
import app.dayiplayer.data.SportsGame
import app.dayiplayer.data.SportsPicks
import app.dayiplayer.data.db.CategoryRow
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.ToggleChoice
import app.dayiplayer.ui.t
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A channel Dayı Player found for a game, as a row of Choose a channel. */
internal class Found(val label: String, val channel: ChannelEntity, val detail: String? = null)

/**
 * Choose a channel: the ones found for the game first, then "All channels", which goes through every playlist that is on
 * (playlists, their groups, their channels). Back goes up a step.
 */
@Composable
internal fun SportsChannelDialog(
    graph: AppGraph, title: String, found: List<Found>, ticked: (ChannelEntity) -> Boolean,
    onPick: (ChannelEntity) -> Unit, onDismiss: () -> Unit, toggle: ToggleChoice? = null, message: String? = null,
) {
    var browsing by remember { mutableStateOf(false) }
    if (browsing) {
        ChannelBrowser(graph, ticked, onPick) { browsing = false }
        return
    }
    ChoiceDialog(
        title,
        found.map { f -> Choice(f.label, ticked(f.channel), detail = f.detail, playlistId = f.channel.playlistId) { onPick(f.channel) } } +
            Choice(t("All channels"), false, detail = t("Any channel from your playlists")) { browsing = true },
        toggle = toggle, tag = "sports_channels", message = message, onDismiss = onDismiss,
    )
    BackHandler { onDismiss() }
}

private sealed interface At {
    data object Playlists : At
    data class Groups(val playlist: PlaylistEntity) : At
    /** [group] null: all of the playlist's channels. */
    data class Channels(val playlist: PlaylistEntity, val group: String?, val shown: String) : At
}

@Composable
private fun ChannelBrowser(graph: AppGraph, ticked: (ChannelEntity) -> Boolean, onPick: (ChannelEntity) -> Unit, onExit: () -> Unit) {
    val playlists by produceState<List<PlaylistEntity>?>(null) { value = graph.playlists.playlists.first().filter { it.enabled } }
    // Null: where the list starts, the playlists, or the only one's groups.
    var chosen by remember { mutableStateOf<At?>(null) }
    // The row Back came from: the focus returns to it.
    var from by remember { mutableStateOf<String?>(null) }
    val all = playlists
    val at = chosen ?: all?.let { if (it.size == 1) At.Groups(it.first()) else At.Playlists }
    val loaded by produceState<Pair<At, List<Any>>?>(null, at) {
        value = at?.let { a ->
            a to when (a) {
                At.Playlists -> all.orEmpty()
                is At.Groups -> graph.channels.groups(a.playlist.id).first()
                is At.Channels -> graph.channels.list(a.playlist.id, a.group?.let { Category.Group(it) } ?: Category.All)
            }
        }
    }
    val rows = loaded?.takeIf { it.first == at }?.second
    fun go(to: At) { from = null; chosen = to }
    fun up() {
        when (at) {
            is At.Channels -> { from = at.shown; chosen = At.Groups(at.playlist) }
            is At.Groups -> if (all.orEmpty().size > 1) { from = at.playlist.name; chosen = At.Playlists } else onExit()
            else -> onExit()
        }
    }
    val choices = ArrayList<Choice>()
    val names = ArrayList<String>()
    fun add(name: String, choice: Choice) { names += name; choices += choice }
    if (rows != null) {
        (at as? At.Groups)?.let { g ->
            val everything = t("All channels")
            add(everything, Choice(everything, false) { go(At.Channels(g.playlist, null, everything)) })
        }
        rows.forEach { row ->
            when (row) {
                is PlaylistEntity -> add(row.name, Choice(row.name, false) { go(At.Groups(row)) })
                is CategoryRow -> {
                    val playlist = (at as At.Groups).playlist
                    val group = row.name.orEmpty()
                    add(row.shownName.orEmpty(), Choice("${row.shownName} (${row.count})", false) { go(At.Channels(playlist, group, row.shownName.orEmpty())) })
                }
                is ChannelEntity -> add(row.name, Choice(row.name, ticked(row), playlistId = row.playlistId) { onPick(row) })
            }
        }
    }
    ChoiceDialog(
        listOfNotNull(
            t("Choose a channel"),
            (at as? At.Groups)?.playlist?.name ?: (at as? At.Channels)?.playlist?.name,
            (at as? At.Channels)?.shown,
        ).joinToString(" · "),
        choices,
        empty = if (rows == null) t("Loading channels…") else t("No channels here yet"),
        tag = "sports_browse", onDismiss = onExit,
        initial = from?.let { names.indexOf(it) }?.coerceAtLeast(0) ?: 0,
    )
    BackHandler { up() }
}

/** The name a game known only from the TV guide is remembered under. */
private fun guideId(g: SportsGame) = "epg:${SportsDetector.gameKey(g.programme.title)}@${g.programme.startMs}"

/** The channel picked for [game] earlier, while that lasts and its playlist is on. */
internal suspend fun pickedChannel(graph: AppGraph, game: SportsGame): ChannelEntity? {
    val pick = SportsPicks.ofGuide(graph.settings.latest.sports.picks, guideId(game), System.currentTimeMillis()) ?: return null
    if (graph.db.playlists().get(pick.playlistId)?.enabled != true) return null
    return graph.db.channels().byKey(pick.playlistId, pick.stableKey)
}

/** Choose a channel for a game the TV guide lists; the pick is kept for the next press. */
@Composable
internal fun GuideGameDialog(graph: AppGraph, game: SportsGame, current: ChannelEntity?, play: (ChannelEntity) -> Unit, onClose: () -> Unit) {
    val picked by produceState<ChannelEntity?>(null, game) { value = pickedChannel(graph, game) }
    val channels = (listOfNotNull(picked) + game.channels).distinctBy { it.playlistId to it.stableKey }
    SportsChannelDialog(
        graph, game.programme.title, channels.map { Found(it.name, it) },
        ticked = { c -> (picked ?: current)?.let { sameChannel(c, it) } == true },
        onPick = { c ->
            onClose()
            graph.appScope.launch {
                graph.settings.update {
                    it.copy(sports = it.sports.copy(picks = SportsPicks.rememberGuide(it.sports.picks, guideId(game), game.programme.startMs, c, System.currentTimeMillis())))
                }
            }
            play(c)
        },
        onDismiss = onClose,
    )
}
