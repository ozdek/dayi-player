package app.dayiplayer.ui.phone

import app.dayiplayer.AppGraph
import app.dayiplayer.data.LibraryKinds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * What the database last answered for the menus' entries. The bar is drawn anew after full-screen video; starting from
 * these it has all its entries in the first frame, not Movies, Series, Radar and so on a moment later (slow TV sticks).
 * Read and written on the main thread only.
 */
class MenuMemory(private val graph: AppGraph) {
    internal val hasGuide = HashMap<Long, Boolean>()
    internal val library = HashMap<Long, Boolean>()
    internal val kinds = HashMap<Long, LibraryKinds>()
    internal var kids = false

    internal fun hasGuide(pid: Long?): Flow<Boolean> =
        if (pid == null) flowOf(false) else graph.db.channels().hasGuide(pid).onEach { hasGuide[pid] = it }

    internal fun library(pid: Long?): Flow<Boolean> = graph.library.showsEntry(pid).onEach { if (pid != null) library[pid] = it }

    internal fun kinds(pid: Long?): Flow<LibraryKinds> =
        graph.library.shownKinds(pid, graph.playlists.libraryProblems.map { it.keys }).onEach { if (pid != null) kinds[pid] = it }

    internal fun kidsOn(): Flow<Boolean> = graph.profiles.kidsOn.onEach { kids = it }

    /** Asked once ahead of the first bar, for an app that opens straight into live TV. */
    suspend fun warm(pid: Long?) {
        hasGuide(pid).first()
        library(pid).first()
        kinds(pid).first()
        kidsOn().first()
    }
}
