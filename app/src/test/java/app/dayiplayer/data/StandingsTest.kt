package app.dayiplayer.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** ESPN's standings answers, cut down to what is read. */
@RunWith(AndroidJUnit4::class)
class StandingsTest {
    private fun entry(id: String, name: String, vararg stats: Pair<String, String>) =
        """{"team":{"id":"$id","displayName":"$name"},"stats":[${stats.joinToString(",") { (k, v) -> """{"name":"$k","displayValue":"$v"}""" }}]}"""
    private fun table(name: String, vararg entries: String) = """{"name":"$name","standings":{"entries":[${entries.joinToString(",")}]}}"""

    @Test
    fun aFootballTableIsOrderedByRankWithPoints() {
        fun team(id: String, rank: Int, points: String) = entry(
            id, "Team $id", "rank" to "$rank", "gamesPlayed" to "10", "wins" to "6", "ties" to "2", "losses" to "2",
            "pointDifferential" to "+9", "points" to points,
        )
        val group = Standings.parse("""{"children":[${table("League", team("b", 2, "18"), team("a", 1, "20"))}]}""").groups.single()
        assertTrue(group.points)
        assertEquals(listOf("a" to 1, "b" to 2), group.rows.map { it.teamId to it.position })
        assertEquals(Standings.Row(1, "a", "Team a", "10", "6", "2", "2", "+9", "20", ""), group.rows.first())
    }

    @Test
    fun hockeyShowsOvertimeLossesAndBasketballItsShareOfWins() {
        val hockey = Standings.parse(table("East", entry("1", "H", "gamesPlayed" to "30", "wins" to "20", "losses" to "7", "otLosses" to "3", "points" to "43"))).groups.single()
        assertTrue(hockey.points && hockey.overtime)
        assertEquals("7" to "3", hockey.rows.single().let { it.losses to it.draws })

        val nba = Standings.parse(
            """{"children":[${table("East", entry("1", "B", "wins" to "20", "losses" to "5", "winPercent" to ".800", "points" to "-2", "playoffSeed" to "1"))},${table("West", entry("2", "C", "wins" to "1", "losses" to "0", "winPercent" to "1.000"))}]}""",
        ).groups
        assertEquals(listOf("East" to false, "West" to false), nba.map { it.name to it.points })
        assertEquals(".800", nba.first().rows.single().percent)
    }

    @Test
    fun aCompetitionWithoutATableHasNoGroups() {
        assertEquals(emptyList<Standings.Group>(), Standings.parse("""{"name":"Cup"}""").groups)
    }

    @Test
    fun turkishClubsAreSpelledProperlyAndKeepTheirBadge() {
        val row = Standings.parse(
            """{"standings":{"entries":[{"team":{"id":"1895","displayName":"Besiktas","logos":[{"href":"https://example.com/1895.png"}]},"stats":[]}]}}""",
        ).groups.single().rows.single()
        assertEquals("Beşiktaş" to "https://example.com/1895.png", row.team to row.logo)
    }
}
