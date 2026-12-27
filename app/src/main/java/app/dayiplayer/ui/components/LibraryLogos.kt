package app.dayiplayer.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.dayiplayer.core.match.AlwaysOn
import app.dayiplayer.data.db.AlwaysOnRow
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.TitlePoster
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * A 24/7 channel without a logo takes the picture of the film or series it is named after (Movies & Series). So does
 * one whose logo is the panel's stock picture, the same on channels of different titles.
 */
object LibraryLogos {
    private const val PAGE = 2000
    /** A picture on 24/7 channels of this many different titles belongs to none of them. */
    private const val STOCK_TITLES = 3

    /** What the channels ask of the library: their titles, and the logo links that are stock pictures. */
    data class Wanted(val keys: Set<String>, val stock: Set<String> = emptySet())

    fun wanted(rows: List<AlwaysOnRow>): Wanted {
        val keys = HashSet<String>()
        val titles = HashMap<String, HashSet<String>>()
        for (row in rows) {
            if (!AlwaysOn.isAlwaysOn(row.name, row.groupName)) continue
            val key = AlwaysOn.titleKey(row.name)
            if (key.isEmpty()) continue
            keys += key
            for (url in listOfNotNull(row.logoUrl, row.logoFallback)) titles.getOrPut(url) { HashSet() }.add(key)
        }
        val stock = titles.filterValues { it.size >= STOCK_TITLES }.keys
        // With the https form the logo is also tried as.
        return Wanted(keys, stock.flatMapTo(HashSet()) { imageCandidates(it) })
    }

    /** Pictures by title, only for the titles 24/7 channels carry: film lists run to tens of thousands. */
    data class Posters(
        val own: Map<Pair<Long, String>, String> = emptyMap(),
        val any: Map<String, String> = emptyMap(),
        val stock: Set<String> = emptySet(),
    ) {
        /** The channel's own playlist first, then another's (live TV from a link, films from an account beside it). */
        fun find(channel: ChannelEntity): String? {
            if (any.isEmpty()) return null
            val name = channel.originalName ?: channel.name
            if (!AlwaysOn.isAlwaysOn(name, channel.groupName)) return null
            val key = AlwaysOn.titleKey(name)
            return own[channel.playlistId to key] ?: any[key]
        }
    }

    /** Observable, so logos on screen appear once the films and series have loaded. */
    var posters by mutableStateOf(Posters())
        private set

    suspend fun follow(db: DayiPlayerDatabase) {
        val wanted = db.channels().alwaysOnRows().map(::wanted).distinctUntilChanged()
        combine(wanted, db.vod().titlesStamp().distinctUntilChanged()) { ask, stamp -> ask to stamp }
            .collectLatest { (ask, _) ->
                // A playlist update writes in batches: wait for it to settle instead of reading after each.
                kotlinx.coroutines.delay(1_500)
                posters = read(db, ask)
            }
    }

    internal suspend fun read(db: DayiPlayerDatabase, wanted: Wanted): Posters {
        val keys = wanted.keys
        if (keys.isEmpty()) return Posters()
        val own = HashMap<Pair<Long, String>, String>()
        val any = HashMap<String, String>()
        // Series first: a 24/7 channel of one name is more often the series than the film.
        for (page in listOf<suspend (Long) -> List<TitlePoster>>({ db.vod().seriesPosters(it, PAGE) }, { db.vod().moviePosters(it, PAGE) })) {
            var after = Long.MIN_VALUE
            while (true) {
                val rows = page(after)
                for (row in rows) {
                    val key = AlwaysOn.titleKey(row.name)
                    if (key !in keys) continue
                    own.getOrPut(row.playlistId to key) { row.poster }
                    any.getOrPut(key) { row.poster }
                }
                if (rows.size < PAGE) break
                after = rows.last().rid
            }
        }
        return Posters(own, any, wanted.stock)
    }
}
