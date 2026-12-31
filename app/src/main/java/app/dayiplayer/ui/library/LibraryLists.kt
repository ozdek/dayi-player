package app.dayiplayer.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.LibraryPrefs
import app.dayiplayer.data.db.VodCopyEntity
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.player.Choice
import app.dayiplayer.ui.player.ChoiceDialog
import app.dayiplayer.ui.t
import app.dayiplayer.ui.tf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The playlists whose films and series are on show (null: still looking; empty: none has any). Also looks for copies
 * among them, again when their titles change.
 */
@Composable
internal fun rememberLibraryLists(settings: AppSettings): List<Long>? {
    val graph = LocalGraph.current
    val open by graph.player.unlocked.collectAsStateWithLifecycle()
    val lists by remember(settings.activePlaylistId, settings.library, settings.pin.lockedPlaylists, open) { graph.library.libraryLists(settings, open) }
        .collectAsStateWithLifecycle(null)
    val stamp by remember { graph.db.vod().titlesStamp() }.collectAsStateWithLifecycle(null)
    LaunchedEffect(lists, stamp) { lists?.takeIf { it.isNotEmpty() && stamp != null }?.let { graph.library.copies.refresh(it) } }
    return lists
}

/** Which titles are copies of one another, for lists put together in the app. */
internal class CopyKeys(rows: List<VodCopyEntity> = emptyList()) {
    private val keys = rows.associate { Triple(it.copySeries, it.copyPlaylist, it.copyId) to it.copyKey }

    /** The same for every copy of a title, its own for any other. */
    fun of(series: Boolean, playlistId: Long, id: Long): Any = Triple(series, playlistId, id).let { keys[it] ?: it }
}

/** The copies to show as one card; none while "Merge copies" is off. */
@Composable
internal fun rememberCopyKeys(settings: AppSettings): CopyKeys {
    val graph = LocalGraph.current
    val keys by remember(settings.library.mergeCopies) {
        if (!settings.library.mergeCopies) kotlinx.coroutines.flow.flowOf(CopyKeys()) else graph.db.vod().copies().map(::CopyKeys)
    }.collectAsStateWithLifecycle(CopyKeys())
    return keys
}

/** What the button above the groups says, as Live TV's. It opens [LibraryPlaylistDialog]. */
internal fun libraryListsLabel(settings: AppSettings, shown: List<Long>, names: Map<Long, String>): String = when {
    settings.library.allPlaylists -> t("All lists") + " (${shown.size})"
    shown.size > 1 -> tf("%s playlists", shown.size)
    else -> names[shown.firstOrNull()].orEmpty()
}

/** Which playlists films and series come from: the one in use, all of them, or the ticked ones. */
@Composable
internal fun LibraryPlaylistDialog(settings: AppSettings, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    val all by graph.playlists.playlists.collectAsStateWithLifecycle(emptyList())
    val withFilms by remember { graph.db.vod().libraryPlaylists() }.collectAsStateWithLifecycle(emptyList())
    val active by remember(settings.activePlaylistId) { graph.library.libraryPlaylist(settings.activePlaylistId) }.collectAsStateWithLifecycle(null)
    val prefs = settings.library
    val follows = !prefs.allPlaylists && prefs.playlists.isEmpty()
    fun save(change: (LibraryPrefs) -> LibraryPrefs) {
        graph.appScope.launch { graph.settings.update { it.copy(library = change(it.library)) } }
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    ChoiceDialog(
        t("Playlists for films and series"),
        listOf(
            Choice(t("The playlist in use"), follows) { save { it.copy(allPlaylists = false, playlists = emptySet()) }; onDismiss() },
            Choice(t("All playlists"), prefs.allPlaylists) { save { it.copy(allPlaylists = true, playlists = emptySet()) }; onDismiss() },
        ) + all.filter { it.enabled }.map { p ->
            val has = p.id in withFilms
            val ticked = has && (prefs.allPlaylists || p.id.toString() in prefs.playlists || (follows && p.id == active))
            Choice(if (has) p.name else "${p.name} (0)", ticked) {
                if (!has) return@Choice
                val toggle = {
                    // What is ticked now, with this one turned over; the last one stays.
                    val now = when {
                        prefs.allPlaylists -> withFilms.mapTo(HashSet()) { it.toString() }
                        follows -> setOfNotNull(active?.toString())
                        else -> prefs.playlists
                    }
                    val next = if (p.id.toString() in now) now - p.id.toString() else now + p.id.toString()
                    if (next.isNotEmpty()) save { it.copy(allPlaylists = false, playlists = next) }
                }
                if (ticked || !graph.player.needsPlaylistPin(p.id, toggle)) toggle()
            }
        },
        message = t("Tick one or several. Sources are looked for in these."),
        tag = "library_playlist_dialog", onDismiss = onDismiss, keepFocus = true,
    )
}
