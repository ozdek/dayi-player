package app.dayiplayer.data

import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.ProgrammeEntity
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The home page's rows: on now, soon and tonight, from the viewer's own channels. */
class LiveHomeTest {
    private val min = 60_000L
    private val h = 60 * min
    private val utc = TimeZone.getTimeZone("UTC")
    private val day = 20_000 * 24 * h // midnight, UTC

    private fun channel(id: Long, ref: String? = "1:$id") = ChannelEntity(
        id = id, playlistId = 1, stableKey = "k$id", number = 1, name = "C$id", groupName = null, logoUrl = null, streamUrl = "s$id", tvgId = null, tvgName = null,
        userAgent = null, referrer = null, epgRef = ref, logoFallback = null, catchupDays = null, sortIndex = 0, syncStamp = 0,
    )

    private fun shows(vararg s: Triple<String, Long, Long>) = s.map { (t, from, to) -> ProgrammeEntity(sourceId = 1, epgRef = "", startMs = day + from, stopMs = day + to, title = t, generation = 0) }

    @Test
    fun eachRowHasItsShowsOnce() {
        val a = channel(1)
        val copy = channel(2, "1:1") // the HD copy, on the same guide
        val b = channel(3)
        val none = channel(4, null)
        val guide = mapOf(
            "1:1" to shows(Triple("News", 17 * h, 18 * h), Triple("Quiz", 18 * h, 19 * h), Triple("Film", 20 * h, 22 * h), Triple("Weather", 22 * h, 22 * h + 5 * min), Triple("Late", 24 * h, 25 * h)),
            "1:3" to shows(Triple("Match", 18 * h + 30 * min, 20 * h + 30 * min)),
        )
        val home = LiveHome.of(listOf(a, copy), listOf(a, b, none), guide, day + 17 * h + 30 * min, utc)
        assertEquals(listOf("News", "News"), home.favorites.map { it.programme?.title })
        assertEquals("a favourite is not listed again", listOf(3L, 4L), home.recent.map { it.channel.id })
        assertNull(home.recent[0].programme)
        assertEquals(listOf("Quiz" to 1L, "Match" to 3L), home.soon.map { it.programme.title to it.channel.id })
        assertEquals("no five minutes of weather, nothing after midnight", listOf("Film"), home.tonight.map { it.programme.title })
    }

    @Test
    fun theEveningIsTodays() {
        assertEquals((day + 19 * h) until (day + 24 * h), LiveHome.evening(day + 3 * h, utc))
        assertEquals((day + 19 * h) until (day + 24 * h), LiveHome.evening(day + 23 * h + 59 * min, utc))
    }

    @Test
    fun withoutFavouritesOrHistoryItIsEmpty() = assertTrue(LiveHome.of(emptyList(), emptyList(), emptyMap(), day, utc).isEmpty)
}
