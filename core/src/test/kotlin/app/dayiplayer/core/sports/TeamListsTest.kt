package app.dayiplayer.core.sports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamListsTest {
    @Test
    fun everyLeagueWhoseTeamsCanBeSearchedShipsAList() {
        val leagues = Leagues.ALL.filter { !it.event && !it.id.startsWith("cricket/") }
        assertEquals("run tools/sports/team_lists.py", emptyList<String>(), leagues.map { it.id }.filter { TeamLists.of(it).isEmpty() })
        assertTrue(TeamLists.of("soccer/tur.1").any { it.name == "Galatasaray" })
    }
}
