package app.dayiplayer.core.sports

import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RaceCalendarTest {

    private val year = """{"races":[
        {"name":"Spain","location":"Jerez","sessions":{"fp1":"2026-04-24T08:45:00Z","race":"2026-04-26T12:00:00Z","sprint":"2026-04-25T13:00:00Z","unknown":"x"}},
        {"name":"Hungria","canceled":true,"sessions":{"race":"2026-06-07T12:00:00Z"}},
        {"name":"Spain","location":"Aragon","sessions":{"race":"2026-08-30T12:00:00Z","warmup":null}}]}"""

    private fun games(json: String, league: String = "racing/motogp") = RaceCalendar.games(Buffer().writeUtf8(json), league, "2026")

    @Test
    fun aWeekendsSessionsComeInOrder() {
        val games = games(year)
        assertEquals(
            listOf("Grand Prix of Spain · FP1", "Grand Prix of Spain · Sprint", "Grand Prix of Spain · Race", "Grand Prix of Aragon · Race"),
            games.map { it.title },
        )
        val race = games[2]
        assertEquals(1_777_204_800_000L, race.startMs) // 2026-04-26T12:00:00Z
        assertTrue(race.timeValid)
        assertEquals("racing/motogp", race.league)
        assertEquals("one id per session", games.size, games.map { it.id }.toSet().size)
    }

    @Test
    fun theClockTellsASessionsState() {
        val race = games(year)[2]
        assertEquals(GameState.PRE, RaceCalendar.at(race, race.startMs - 1).state)
        assertEquals(GameState.LIVE, RaceCalendar.at(race, race.startMs).state)
        assertEquals(GameState.POST, RaceCalendar.at(race, race.endMs!!).state)
    }

    @Test
    fun aRaceWithOnlyItsDayIsNeverLive() {
        val race = games("""{"races":[{"name":"Qatar","sessions":{"race":"2026-03-07"}}]}""").single()
        assertFalse(race.timeValid)
        assertNull(race.endMs)
        assertEquals(1_772_859_600_000L, race.startMs) // midnight in New York
        assertEquals(GameState.PRE, RaceCalendar.at(race, race.startMs + 15 * 3_600_000L).state)
        assertEquals(GameState.POST, RaceCalendar.at(race, race.startMs + 25 * 3_600_000L).state)
    }

    @Test
    fun theShippedSeasonHasItsRaceDays() {
        val games = RaceCalendar.announced("racing/motogp", "2027")
        assertEquals(22, games.size)
        assertEquals("Grand Prix of Thailand · Race", games.first().title)
        assertTrue(games.none { it.timeValid })
        assertEquals("no race named twice", 22, games.map { it.title }.toSet().size)
        assertTrue(RaceCalendar.announced("racing/f2", "2027").isEmpty())
    }

    @Test
    fun aBrokenFileThrows() {
        try {
            games("""{"races":[{"name":""")
        } catch (_: Exception) {
            return
        }
        fail("a cut-off file must not pass for a year without races")
    }

    @Test
    fun onlyTheSeriesEspnLacksAreRead() {
        assertTrue(RaceCalendar.has("racing/motogp") && RaceCalendar.has("racing/f2") && RaceCalendar.has("racing/f3"))
        assertFalse(RaceCalendar.has("racing/f1"))
        assertEquals("motogp/2026.json", RaceCalendar.path("racing/motogp", "2026"))
    }
}
