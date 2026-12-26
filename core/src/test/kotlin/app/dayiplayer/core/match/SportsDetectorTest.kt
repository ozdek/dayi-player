package app.dayiplayer.core.match

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsDetectorTest {

    private fun sport(title: String, vararg categories: String, channel: String? = "Some Channel", group: String? = null) =
        SportsDetector.isSport(title, categories.toList(), channel, group)

    @Test
    fun aMatchupOnASportsChannelIsSport() {
        assertTrue(sport("Arsenal v Chelsea", channel = "Beacon Sports"))
        assertTrue("an ESPN channel, number attached", sport("Lakers at Celtics", channel = "ESPN2", group = "USA"))
        assertTrue("a dash only counts on sports channels", sport("Inter - Milan", channel = "Sport 1"))
        assertTrue("the group says sports", sport("Flamengo x Palmeiras", channel = "Canal 7", group = "BR | Sports"))
    }

    @Test
    fun aMatchupElsewhereNeedsASportCategory() {
        assertFalse(sport("Arsenal v Chelsea", channel = "Cobalt Movies", group = "Entertainment"))
        assertFalse(sport("Inter - Milan", channel = "Rai 1"))
        assertTrue(sport("Inter - Milan", "Calcio", channel = "Rai 1"))
    }

    @Test
    fun sportCategoriesInManyLanguages() {
        for (category in listOf("Fußball", "Fussball", "Deportes", "Спорт", "Fútbol", "Sports", "Motorsport", "Serie A")) {
            assertTrue(category, sport("Bundesliga am Samstag", category, channel = "Das Erste"))
        }
        assertFalse("whole words only", sport("Rush hour", "Transport", channel = "Das Erste"))
    }

    @Test
    fun filmsAndFillersAreNeverGames() {
        assertFalse(sport("Kramer vs. Kramer", "Movie", channel = "Beacon Sports", group = "Sports"))
        assertFalse(sport("Goal!", "Film", "Football", channel = "Beacon Sports"))
        assertFalse("one category saying both", sport("Goal!", "Sports film", channel = "Beacon Sports"))
        assertFalse(sport("No Event Scheduled", "Sports", channel = "beIN Sports 4"))
        assertFalse(sport("To Be Announced", channel = "Sky Sports Main Event"))
    }

    @Test
    fun aLeagueInTheTitleCountsOnSportsChannelsOnly() {
        assertTrue(sport("Formula 1: Qualifying", channel = "Sky Sports F1"))
        assertTrue(sport("NFL RedZone", channel = "DAZN 1"))
        assertFalse(sport("Formula 1: Qualifying", channel = "Channel 4"))
    }

    @Test
    fun theSameGameHasOneKeyHoweverTheGuideWritesIt() {
        assertEquals(SportsDetector.gameKey("Arsenal v Chelsea"), SportsDetector.gameKey("LIVE: Arsenal vs. Chelsea"))
        assertTrue(SportsDetector.isMatchup("Lakers @ Celtics", sportsChannel = false))
        assertFalse(SportsDetector.isMatchup("Inter - Milan", sportsChannel = false))
    }

    /** Discussion #184 (drnks1-rgb): "Live events only" leaves out replays and highlights, whatever the guide's language. */
    @Test
    fun replaysAreKnownInManyLanguages() {
        assertTrue(SportsDetector.isReplay("Benfica - Porto (Repetição)", null))
        assertTrue(SportsDetector.isReplay("Real Madrid vs Barcelona", "Diferido"))
        assertTrue(SportsDetector.isReplay("Premier League Highlights", null))
        assertTrue(SportsDetector.isReplay("Bundesliga: Wiederholung", null))
        assertTrue(SportsDetector.isReplay("PSG - OM", "Rediffusion"))
        assertFalse("a live game", SportsDetector.isReplay("Arsenal v Chelsea", "Live"))
        assertFalse("a word inside another word doesn't count", SportsDetector.isReplay("Repeaters FC v United", null))
    }

    /** EuroLeague and Liga ACB games in a Spanish guide, on Movistar's and DAZN's channels. */
    @Test
    fun europeanBasketballInTheGuide() {
        assertTrue(sport("Euroliga: Real Madrid - Barcelona", channel = "Movistar Liga de Campeones", group = "ES | DEPORTES"))
        assertTrue(sport("Liga Endesa: Unicaja - Valencia Basket", channel = "DAZN 1"))
    }
}
