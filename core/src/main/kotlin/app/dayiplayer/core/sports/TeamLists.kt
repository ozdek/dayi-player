package app.dayiplayer.core.sports

/**
 * The team lists shipped with the app, so a team can be found when ESPN can't be reached. `tools/sports/team_lists.py`
 * writes them (the Release workflow runs it for every build); don't edit teams.tsv by hand.
 */
object TeamLists {
    private val byLeague: Map<String, List<Team>> by lazy {
        val text = TeamLists::class.java.getResourceAsStream("teams.tsv")?.bufferedReader()?.use { it.readText() }.orEmpty()
        parse(text)
    }

    /** [league]'s teams, or none for a league without a shipped list. */
    fun of(league: String): List<Team> = byLeague[league].orEmpty()

    /** One team per line: league, id, name, then its other names, tab-separated. */
    private fun parse(text: String): Map<String, List<Team>> = text.lineSequence()
        .map { it.split('\t') }
        .filter { it.size >= 3 }
        .groupBy({ it[0] }) {
            val shown = TeamNames.proper(it[2])
            Team(it[1], shown, (it.subList(2, it.size) - shown).distinct())
        }
}
