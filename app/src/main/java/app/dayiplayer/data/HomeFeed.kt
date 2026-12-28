package app.dayiplayer.data

import java.util.Calendar
import java.util.TimeZone

/** The rules of the home page's newly added films and series. */
object HomeFeed {
    /** Whole calendar days from [thenMs] to [nowMs] (0: today); null when the provider gave no date. A later date counts as today. */
    fun daysSince(thenMs: Long?, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): Int? {
        if (thenMs == null || thenMs <= 0) return null
        fun day(ms: Long) = Calendar.getInstance(zone).run {
            timeInMillis = ms
            // Noon in UTC of the same calendar date: a day of 23 or 25 hours still counts as one.
            val y = get(Calendar.YEAR); val m = get(Calendar.MONTH); val d = get(Calendar.DAY_OF_MONTH)
            val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            utc.clear(); utc.set(y, m, d, 12, 0)
            utc.timeInMillis / 86_400_000L
        }
        return (day(nowMs) - day(thenMs)).toInt().coerceAtLeast(0)
    }

    /** What the banner turns through: films and series in turn, newest first, at most [size]. */
    fun <T> banner(films: List<T>, series: List<T>, size: Int = 6): List<T> =
        (0 until maxOf(films.size, series.size)).flatMap { listOfNotNull(films.getOrNull(it), series.getOrNull(it)) }.take(size)
}
