package app.dayiplayer.ui.home

import app.dayiplayer.AppGraph
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.TmdbTitle
import app.dayiplayer.data.HomeSections
import app.dayiplayer.data.Media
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
/** How far down a Simkl watchlist is looked: a title the playlists lack costs a search for each of its names. */
private const val WATCHLIST_TITLES = 200
/** When a list gave nothing (a TV just switched on may have no network yet), asked again after these waits. */
private val AGAIN_AFTER = longArrayOf(0, 10_000, 60_000)

/**
 * The home page's rows from TMDB and Simkl for [sections]: the titles of them that the playlists [lists] have, [shown]
 * each time a row is ready. What a row showed last time is there at once. [watchlist]: the Simkl account's; null until
 * it is read.
 */
internal suspend fun listRows(graph: AppGraph, lists: List<Long>, sections: List<String>, watchlist: List<Media>?, before: Map<String, List<Any>>, shown: (Map<String, List<Any>>) -> Unit) {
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
                val titles = attempt { titlesOf(graph, section, watchlist) } ?: continue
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

/** [section]'s titles, best first; null when they can't be had now. An empty watchlist is an answer. */
private suspend fun titlesOf(graph: AppGraph, section: String, watchlist: List<Media>?): List<TmdbTitle>? {
    if (HomeSections.fromTmdb(section)) return graph.meta.homeTitles(section).ifEmpty { null }
    val titles = if (section in HomeSections.SIMKL_WATCHLIST) {
        val series = section == HomeSections.SIMKL_SERIES
        watchlist?.filter { it.show == series }?.take(WATCHLIST_TITLES)
            // A title without a TMDB number gets one of its own, so that finding one doesn't stand for the others.
            ?.mapIndexed { i, m -> TmdbTitle(m.tmdb ?: -(i + 1L), if (series) Kind.TV else Kind.MOVIE, m.title, m.year) }
    } else {
        graph.trackers.trending(section)
    }
    return titles?.let { graph.meta.withTmdbNames(it) }
}

/** [work]'s answer, or null when it fails. */
private suspend fun <T> attempt(work: suspend () -> T): T? = try {
    work()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
