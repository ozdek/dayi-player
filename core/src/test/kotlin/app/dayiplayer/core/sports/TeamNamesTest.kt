package app.dayiplayer.core.sports

import app.dayiplayer.core.match.GameMatcher
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamNamesTest {
    private fun competitor(at: String, id: String, name: String) =
        """{"homeAway":"$at","team":{"id":"$id","displayName":"$name","shortDisplayName":"$name"}}"""

    private val game = EspnJson.games(
        Buffer().writeUtf8(
            """{"events":[{"id":"1","date":"2026-12-24T17:00Z","name":"Fenerbahce at Kasimpasa","competitions":[{"competitors":[
                ${competitor("home", "6870", "Kasimpasa")},${competitor("away", "436", "Fenerbahce")}]}]}]}""",
        ),
        "soccer/tur.1", 0,
    ).single()

    @Test fun cardsSpellTurkishClubsProperly() {
        assertEquals("Kasımpaşa", game.home?.name)
        assertEquals("Fenerbahçe", game.away?.short)
    }

    @Test fun bothSpellingsAreStillFoundInGuidesAndChannelNames() {
        val league = Leagues.byId("soccer/tur.1")!!
        for (title in listOf("Kasimpasa - Fenerbahce", "Kasımpaşa - Fenerbahçe")) {
            assertNotNull(title, GameMatcher.programme(game, league, title, null))
            assertTrue(title, GameMatcher.channelNamesGame(game, title))
        }
        val terms = GameMatcher.terms(game, league)
        assertTrue(terms.toString(), "%kasimpasa%" in terms && "%kasımpaşa%" in terms)
    }
}
