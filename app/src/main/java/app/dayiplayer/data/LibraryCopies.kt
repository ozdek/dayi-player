package app.dayiplayer.data

import androidx.room.withTransaction
import app.dayiplayer.core.match.QualityTag
import app.dayiplayer.core.meta.TitleCleaner
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.MetaCacheEntity
import app.dayiplayer.data.db.TitleName
import app.dayiplayer.data.db.VodCopyEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import java.util.Locale

/**
 * Which films and series of the playlists on show are copies of one title: the same name once tags like "4K" or "TR |"
 * are gone ([TitleCleaner.matchKey]), and no different years. Kept in vod_copy, only titles with more than one.
 */
class LibraryCopies(private val db: DayiPlayerDatabase) {
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * On while a film or episode is on screen: a look waits, as reading every name keeps a TV stick's memory and
     * processor busy for minutes with a large library. The film player sets it.
     */
    val filmPlaying = MutableStateFlow(false)

    /**
     * Looks again when the playlists on show, their films or their series have changed since last time. A look that
     * has started is finished even if the screen that asked is left: with a large library it takes many seconds on a
     * TV stick, and the next screen would start over.
     */
    suspend fun refresh(lists: List<Long>) {
        mutex.lock()
        scope.async {
            try {
                look(lists)
            } finally {
                mutex.unlock()
            }
        }.await()
    }

    private suspend fun look(lists: List<Long>) {
        val stamp = "${lists.sorted().joinToString(",")}|${db.vod().titlesStamp().first()}"
        if (db.vod().cached(KIND, STAMP)?.json == stamp) return
        val started = System.nanoTime()
        var waited = 0L
        var names = 0
        suspend fun waitForFilm() {
            if (!filmPlaying.value) return
            val from = System.nanoTime()
            filmPlaying.first { !it }
            waited += System.nanoTime() - from
        }
        val read: suspend (Int) -> Unit = { count -> names += count; waitForFilm() }
        waitForFilm()
        val rows = copies(lists, series = false, read) + copies(lists, series = true, read)
        db.withTransaction {
            db.vod().clearCopies()
            rows.chunked(500).forEach { db.vod().addCopies(it) }
            db.vod().cache(MetaCacheEntity(KIND, STAMP, stamp, System.currentTimeMillis()))
        }
        val seconds = (System.nanoTime() - started - waited) / 1e9
        EventLog.note("Library", "looked for copies of $names titles in %.1f s".format(Locale.ROOT, seconds) + if (waited > 0) ", after waiting ${waited / 1_000_000_000} s for a film" else "")
    }

    private class Title(val playlistId: Long, val id: Long, val year: Int?)

    private suspend fun copies(lists: List<Long>, series: Boolean, read: suspend (Int) -> Unit): List<VodCopyEntity> {
        val byName = HashMap<String, MutableList<Title>>()
        for (playlist in lists) {
            var after = Long.MIN_VALUE
            while (true) {
                val some: List<TitleName> = if (series) db.vod().seriesNamesBlocking(playlist, after, PAGE) else db.vod().movieNamesBlocking(playlist, after, PAGE)
                for (t in some) {
                    val (key, year) = TitleCleaner.keyAndYear(t.name)
                    if (key.isNotEmpty()) byName.getOrPut(key) { ArrayList(1) } += Title(playlist, t.id, year)
                }
                read(some.size)
                if (some.size < PAGE) break
                after = some.last().id
            }
        }
        val out = ArrayList<VodCopyEntity>()
        for ((name, titles) in byName) {
            if (titles.size < 2) continue
            // A name without a year joins the only year there is; with two or more years it could be either.
            val years = titles.mapNotNullTo(HashSet()) { it.year }
            val groups = if (years.size <= 1) mapOf(years.firstOrNull() to titles) else titles.filter { it.year != null }.groupBy { it.year }
            for ((year, group) in groups) {
                if (group.size > 1) group.forEach { out += VodCopyEntity(series, it.playlistId, it.id, "$name|${year ?: ""}") }
            }
        }
        return out
    }

    companion object {
        private const val KIND = "vod_copy"
        private const val STAMP = "stamp"
        private const val PAGE = 2000

        /** Which copy to start with: a normal one before 4K, which not every device plays; SD last. */
        fun preference(name: String): Int = when (QualityTag.rank(name)) {
            3 -> 4
            2 -> 3
            1 -> 2
            4 -> 1
            else -> 0
        }
    }
}
