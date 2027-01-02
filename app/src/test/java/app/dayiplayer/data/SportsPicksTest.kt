package app.dayiplayer.data

import app.dayiplayer.core.sports.Game
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.Side
import app.dayiplayer.data.db.ChannelEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Choose a channel remembers the viewer's pick, for the game or for a team. */
class SportsPicksTest {
    private val habs = Side("10", "Montreal Canadiens", "Canadiens", listOf("Montreal Canadiens"), null, false)
    private val leafs = Side("21", "Toronto Maple Leafs", "Maple Leafs", listOf("Toronto Maple Leafs"), null, false)
    private val start = 1_800_000_000_000L
    private fun game(id: String) = Game(id, "hockey/nhl", start, null, false, GameState.PRE, null, "Leafs at Habs", habs, leafs, emptyList())
    private fun channel(name: String, group: String? = null) = ChannelEntity(
        playlistId = 1, stableKey = name, number = 1, name = name, groupName = group, logoUrl = null, streamUrl = "s", tvgId = null,
        tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null, sortIndex = 1, syncStamp = 1,
    )

    @Test
    fun aGamesPickIsForThatGameOnly() {
        val picks = SportsPicks.remember(emptySet(), game("1"), null, channel("TSN 1"), start - 60_000)
        assertEquals("TSN 1", SportsPicks.of(picks, game("1"), start)?.stableKey)
        assertNull(SportsPicks.of(picks, game("2"), start))
    }

    @Test
    fun aTeamsPickIsForEveryGameOfTheTeamAndTheGamesOwnComesFirst() {
        var picks = SportsPicks.remember(emptySet(), game("1"), "10", channel("TSN 2"), start)
        assertEquals("TSN 2", SportsPicks.of(picks, game("2"), start)?.stableKey)
        picks = SportsPicks.remember(picks, game("3"), null, channel("Sportsnet"), start)
        assertEquals("Sportsnet", SportsPicks.of(picks, game("3"), start)?.stableKey)
        assertEquals("TSN 2", SportsPicks.of(picks, game("4"), start)?.stableKey)
        picks = SportsPicks.remember(picks, game("3"), "10", channel("RDS"), start)
        assertEquals("the team's new pick replaces both", "RDS", SportsPicks.of(picks, game("3"), start)?.stableKey)
        assertEquals(1, picks.size)
    }

    @Test
    fun anEventChannelIsOnlyRememberedForItsGame() {
        val picks = SportsPicks.remember(emptySet(), game("1"), "10", channel("NHL 04: Leafs @ Habs 19:00", "LIVE EVENTS"), start)
        assertEquals("NHL 04: Leafs @ Habs 19:00", SportsPicks.of(picks, game("1"), start)?.stableKey)
        assertNull("tomorrow it carries another game", SportsPicks.of(picks, game("2"), start))
    }

    @Test
    fun oldGamePicksGoAndBrokenOnesAreIgnored() {
        val old = SportsPicks.remember(setOf("junk", "g\u001Fx\u001Fnot-a-number\u001Fk\u001F0"), game("1"), null, channel("TSN 1"), start)
        assertEquals(1, old.size)
        val later = SportsPicks.remember(old, game("2"), null, channel("TSN 3"), start + 3 * 24 * 3_600_000L)
        assertNull("two days after its start", SportsPicks.of(later, game("1"), start))
        assertEquals(SportsPick("2", null, 1, "TSN 3", start + 3 * 24 * 3_600_000L + SportsPicks.KEEP_MS), SportsPicks.decode(later.single()))
    }

    @Test
    fun aGamesPickIsForgottenSomeHoursAfterItsStart() {
        val picks = SportsPicks.remember(emptySet(), game("1"), null, channel("TSN 1"), start - 2 * 24 * 3_600_000L)
        assertEquals("TSN 1", SportsPicks.of(picks, game("1"), start + SportsPicks.KEEP_MS - 1)?.stableKey)
        assertNull(SportsPicks.of(picks, game("1"), start + SportsPicks.KEEP_MS))
    }

    @Test
    fun aGuideGamesPickLastsFromWhenItWasMade() {
        val late = start + 3_600_000L
        val picks = SportsPicks.rememberGuide(emptySet(), "epg:final@$start", start, channel("TSN 1"), late)
        assertEquals("TSN 1", SportsPicks.ofGuide(picks, "epg:final@$start", late + SportsPicks.KEEP_MS - 1)?.stableKey)
        assertNull(SportsPicks.ofGuide(picks, "epg:final@$start", late + SportsPicks.KEEP_MS))
        assertNull(SportsPicks.ofGuide(picks, "epg:other@$start", late))
        val again = SportsPicks.rememberGuide(picks, "epg:final@$start", start, channel("TSN 2"), late)
        assertEquals("TSN 2", SportsPicks.decode(again.single())?.stableKey)
    }
}
