package app.dayiplayer.data

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * How much the TV guide holds on screen, for the watchdog (reports 132 and 133: the app stopped answering while drawing
 * the guide, and nothing said how big the guide was then). Written by the guide's rows, read from the watchdog's thread.
 */
object GuideLoad {
    class Row {
        @Volatile var tiles = 0
        @Volatile var programmes = 0
    }

    private val rows: MutableSet<Row> = Collections.newSetFromMap(ConcurrentHashMap())

    fun show(row: Row) { rows.add(row) }

    fun hide(row: Row) { rows.remove(row) }

    /** Null when no guide row is on screen. */
    fun describe(): String? {
        val now = rows.toList()
        if (now.isEmpty()) return null
        return "guide on screen: ${now.size} rows, ${now.sumOf { it.tiles }} programme tiles, ${now.sumOf { it.programmes }} programmes in those rows"
    }
}
