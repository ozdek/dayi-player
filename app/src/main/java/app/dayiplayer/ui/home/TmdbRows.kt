package app.dayiplayer.ui.home

import app.dayiplayer.AppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** How many titles a row shows at most. */
private const val ROW_TITLES = 20
/** Rows looked up at a time: each is a search through the library, and a TV stick has little to spare. */
private const val AT_ONCE = 2
/** When TMDB gave nothing (a TV just switched on may have no network yet), asked again after these waits. */
private val AGAIN_AFTER = longArrayOf(0, 10_000, 60_000)

/**
 * The home page's rows from TMDB for [sections]: the titles of them that the playlists [lists] have, [shown] each time
 * a row is ready. What a row showed last time is there at once.
 */
internal suspend fun tmdbRows(graph: AppGraph, lists: List<Long>, sections: List<String>, before: Map<String, List<Any>>, shown: (Map<String, List<Any>>) -> Unit) {
    var rows = before.filterKeys { it in sections }
    fun show(section: String, items: List<Any>) {
        rows = rows + (section to items)
        shown(rows)
    }
    shown(rows)
    for (section in sections) {
        if (section in rows) continue
        val saved = attempt { graph.library.savedHomeRow(lists, section) }.orEmpty()
        if (saved.isNotEmpty()) show(section, saved)
    }
    val turn = Semaphore(AT_ONCE)
    coroutineScope {
        for (section in sections) launch {
            for (wait in AGAIN_AFTER) {
                delay(wait)
                val titles = attempt { graph.meta.homeTitles(section) }.orEmpty()
                if (titles.isEmpty()) continue
                val items = turn.withPermit {
                    attempt { graph.library.findInLibrary(lists, titles, Int.MAX_VALUE, enough = ROW_TITLES).take(ROW_TITLES) }
                } ?: continue
                show(section, items)
                attempt { graph.library.saveHomeRow(lists, section, items) }
                break
            }
        }
    }
}

/** [work]'s answer, or null when it fails. */
private suspend fun <T> attempt(work: suspend () -> T): T? = try {
    work()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
