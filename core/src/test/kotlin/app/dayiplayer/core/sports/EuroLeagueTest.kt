package app.dayiplayer.core.sports

import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

/** The EuroLeague API's answers, cut down to what is read. */
class EuroLeagueTest {
    private val now = Instant.parse("2026-12-30T19:00:00Z").toEpochMilli()

    private fun club(code: String, short: String, name: String = short, editorial: String = short) =
        """{"code":"$code","name":"$name","abbreviatedName":"$short","editorialName":"$editorial","images":{"crest":"https://example.org/$code.png"}}"""

    private fun game(n: Int, utc: String, played: Boolean, home: Int, away: Int, round: Int = 18, phase: String = "RS") =
        """{"identifier":"E2026_$n","phaseType":{"code":"$phase"},"round":$round,"played":$played,"confirmedHour":true,"utcDate":"$utc",
           "local":{"club":${club("BES", "Besiktas", "Besiktas Fuzul Istanbul")},"score":$home,"partials":{"partials1":9}},
           "road":{"club":${club("MAD", "Real Madrid", editorial = "Real")},"score":$away}}"""

    private fun games(vararg games: String) = EuroLeague.games(Buffer().writeUtf8("""{"data":[${games.joinToString(",")}],"total":${games.size}}"""), now)

    @Test
    fun aSeasonRunsFromJulyToJune() {
        assertEquals("E2026", EuroLeague.season("20260701"))
        assertEquals("E2026", EuroLeague.season("20270630"))
        assertEquals("E2025", EuroLeague.season("20260630"))
        assertEquals("E2026", EuroLeague.season("E2026"))
    }

    @Test
    fun aGameIsFinishedOnOrComing() {
        val (done, on, coming, late) = games(
            game(1, "2026-12-29T17:00:00Z", true, 80, 91, round = 17),
            game(2, "2026-12-30T18:00:00Z", false, 40, 38),
            game(3, "2026-12-31T17:45:00Z", false, 0, 0),
            game(4, "2026-12-01T17:00:00Z", false, 0, 0, phase = "PO"),
        )
        assertEquals("el-E2026_1", done.game.id)
        assertEquals(GameState.POST, done.game.state)
        assertEquals("Final", done.game.status)
        assertEquals("Beşiktaş", done.game.home!!.name)
        assertEquals("91", done.game.away!!.score)
        assertEquals(true, done.game.away!!.winner)
        assertEquals("Real Madrid at Beşiktaş", done.game.title)
        assertEquals(listOf("Real Madrid"), done.game.away!!.names)
        assertEquals(GameState.LIVE, on.game.state)
        assertEquals("40", on.game.home!!.score)
        assertEquals(GameState.PRE, coming.game.state)
        assertNull(coming.game.home!!.score)
        assertEquals(Instant.parse("2026-12-31T17:45:00Z").toEpochMilli(), coming.game.startMs)
        // Long past without a result (put off): no longer on, and nobody won.
        assertEquals(GameState.POST, late.game.state)
        assertNull(late.game.home!!.score)

        assertEquals(18, EuroLeague.lastRound(listOf(done, on.copy(game = on.game.copy(state = GameState.POST)), late)))
        assertEquals(17, EuroLeague.lastRound(listOf(done, on, coming, late)))
        val season = EuroLeague.teamSeason(listOf(late, done, coming), "MAD")
        assertEquals("1-0", season.record)
        assertEquals(3, season.games.size)
    }

    @Test
    fun theTableOfARound() {
        fun line(position: Int, code: String, wins: Int) =
            """{"club":${club(code, code)},"data":{"position":$position,"gamesPlayed":17,"gamesWon":$wins,"gamesLost":${17 - wins},"pointsFavour":1470,"pointsAgainst":1338,"qualified":false}}"""
        val places = EuroLeague.standings(Buffer().writeUtf8("""[{"group":{"name":"Regular Season"},"standings":[${line(2, "OLY", 12)},${line(1, "ULK", 13)}]}]"""))
        assertEquals(listOf("ULK", "OLY"), places.map { it.teamId })
        assertEquals(13, places.first().wins)
        assertEquals("https://example.org/ULK.png", places.first().logo)
    }
}
