package app.dayiplayer.data

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeFeedTest {
    private val london = TimeZone.getTimeZone("Europe/London")

    private fun at(month: Int, day: Int, hour: Int) = Calendar.getInstance(london).run {
        clear(); set(2026, month, day, hour, 0); timeInMillis
    }

    @Test
    fun daysAreCalendarDaysNotSpansOfTime() {
        val now = at(Calendar.DECEMBER, 28, 1)
        assertEquals(1, HomeFeed.daysSince(at(Calendar.DECEMBER, 27, 23), now, london))
        assertEquals(0, HomeFeed.daysSince(at(Calendar.DECEMBER, 28, 0), now, london))
        assertEquals("a later date is today", 0, HomeFeed.daysSince(at(Calendar.DECEMBER, 30, 0), now, london))
        // The clocks go forward in between: that day has 23 hours and still counts.
        assertEquals(2, HomeFeed.daysSince(at(Calendar.MARCH, 28, 0), at(Calendar.MARCH, 30, 0), london))
        assertNull(HomeFeed.daysSince(null, now, london))
        assertNull(HomeFeed.daysSince(0, now, london))
    }

    @Test
    fun theBannerTakesFilmsAndSeriesInTurn() {
        assertEquals(listOf("f1", "s1", "f2", "f3"), HomeFeed.banner(listOf("f1", "f2", "f3"), listOf("s1"), 6))
        assertEquals(listOf("f1", "s1", "f2"), HomeFeed.banner(listOf("f1", "f2"), listOf("s1", "s2"), 3))
        assertEquals(emptyList<String>(), HomeFeed.banner(emptyList<String>(), emptyList()))
    }
}
