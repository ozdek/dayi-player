package app.dayiplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.LibraryCopies
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.VodPlay
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.player.focusSoon
import app.dayiplayer.ui.t
import kotlinx.coroutines.flow.first

/** One copy of a film or a series: in which playlist, and how that playlist names it. */
internal data class Source(val playlistId: Long, val id: Long, val name: String, val group: String?, val playlist: String) {
    val key get() = "$playlistId:$id"
}

/** The copies of the title on the page, the one it shows, and the dialog that picks another. */
internal class Sources(val all: List<Source>, val shown: Source, private val choose: (Source) -> Unit) {
    var open by mutableStateOf(false)
    val button = FocusRequester()

    /** The same film or series in the other copies, for marks that count for the title. */
    fun marks(series: Boolean): List<Pair<Long, String>> =
        all.map { it.playlistId to if (series) LibraryRepository.seriesKey(it.id) else LibraryRepository.movieKey(it.id) }

    fun pick(source: Source) {
        open = false
        choose(source)
    }
}

/** Whether a playing film or episode has copies to look for, and the film's or series' number. */
internal fun titleOf(item: VodPlay): Pair<Boolean, Long>? = item.seriesId?.let { true to it }
    ?: item.itemKey.removePrefix("movie:").takeIf { it != item.itemKey }?.toLongOrNull()?.let { false to it }

/** The same film or episode from another [source], at [positionMs]; null when that one doesn't have it. */
internal suspend fun playFrom(graph: AppGraph, item: VodPlay, source: Source, positionMs: Long): VodPlay? {
    val playlist = graph.playlists.get(source.playlistId) ?: return null
    if (item.seriesId == null) return graph.db.vod().movie(source.playlistId, source.id)?.let { graph.library.moviePlay(playlist, it, positionMs) }
    val series = graph.db.vod().seriesItem(source.playlistId, source.id) ?: return null
    val episode = graph.library.seriesInfo(playlist, source.id).episodes.firstOrNull { it.season == item.season && it.episode == item.episode } ?: return null
    return graph.library.episodePlay(playlist, source.id, series.name, episode, series.cover, positionMs)
}

/** Every copy of the title in [lists], the opened one among them. */
internal suspend fun sourcesOf(graph: AppGraph, lists: List<Long>, series: Boolean, playlistId: Long, id: Long): List<Source> {
    if (lists.isNotEmpty()) graph.library.copies.refresh(lists)
    return knownSources(graph, lists, series, playlistId, id)
}

/** [sourcesOf] as last looked up, without waiting for a new look. */
internal suspend fun knownSources(graph: AppGraph, lists: List<Long>, series: Boolean, playlistId: Long, id: Long): List<Source> {
    val names = graph.playlists.playlists.first().associate { it.id to it.name }
    fun source(pid: Long, itemId: Long, name: String, group: String?) = Source(pid, itemId, name, group, names[pid].orEmpty())
    val vod = graph.db.vod()
    val found = if (lists.isEmpty()) emptyList()
    else if (series) vod.seriesCopies(playlistId, id, lists).map { source(it.playlistId, it.seriesId, it.name, it.category) }
    else vod.movieCopies(playlistId, id, lists).map { source(it.playlistId, it.streamId, it.name, it.category) }
    if (found.any { it.playlistId == playlistId && it.id == id }) return found
    val own = if (series) vod.seriesItem(playlistId, id)?.let { source(playlistId, id, it.name, it.category) }
    else vod.movie(playlistId, id)?.let { source(playlistId, id, it.name, it.category) }
    return listOfNotNull(own) + found
}

/**
 * The sources of the title a details page was opened for; null until what is already known of them is read. Copies
 * found after that join the list and leave the page on the one it shows. With copies merged the page starts on the one
 * watched last, else on a normal quality one; otherwise on the one that was opened.
 */
@Composable
internal fun rememberSources(series: Boolean, playlistId: Long, id: Long): Sources? {
    val graph = LocalGraph.current
    val settings by graph.settings.screenSettings.collectAsStateWithLifecycle<AppSettings?>(null)
    val s = settings ?: return null
    val lists = rememberLibraryLists(s) ?: return null
    // Picked by hand, and since when: whatever is watched after that (the player can change the source too) takes over.
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    var since by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    val found by produceState<Pair<List<Source>, Source?>?>(null, lists, playlistId, id, s.library.mergeCopies) {
        // The page the viewer is on is not swapped for another copy's once it is shown.
        var on: String? = null
        suspend fun show(all: List<Source>) {
            val opened = all.firstOrNull { it.playlistId == playlistId && it.id == id }
            val watched = if (all.size < 2) emptyMap() else all.associateWith { graph.library.lastWatched(it.playlistId, series, it.id) ?: 0L }
            val recent = watched.entries.filter { it.value > since }.maxByOrNull { it.value }?.key
            if (recent != null) { picked = recent.key; since = watched.getValue(recent) }
            val start = all.firstOrNull { it.key == on } ?: if (!s.library.mergeCopies || all.size < 2) opened else
                all.maxWithOrNull(compareBy<Source>({ watched[it] ?: 0L }, { LibraryCopies.preference(it.name) }, { it == opened }))
            on = start?.key
            value = all to start
        }
        // Looking for copies reads every name in the library: the page opens first, on what the last look found.
        show(knownSources(graph, lists, series, playlistId, id))
        show(sourcesOf(graph, lists, series, playlistId, id))
    }
    val (all, start) = found ?: return null
    val shown = all.firstOrNull { it.key == picked } ?: start ?: Source(playlistId, id, "", null, "")
    return remember(all, shown) { Sources(all, shown) { picked = it.key; since = System.currentTimeMillis() } }
}

/** The list of sources: the title as each one names it, over its playlist's name. */
@Composable
internal fun SourcesDialog(sources: Sources) {
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(sources.open) { if (sources.open) opened = true else if (opened) focusSoon(sources.button) }
    if (!sources.open) return
    BackHandler { sources.open = false }
    ChoiceDialog(
        t("Sources"),
        sources.all.map { source -> Choice(source.name, source == sources.shown, source.playlist) { sources.pick(source) } },
        tag = "sources_dialog",
        onDismiss = { sources.open = false },
    )
}
