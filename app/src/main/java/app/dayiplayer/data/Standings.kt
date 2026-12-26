package app.dayiplayer.data

import app.dayiplayer.core.sports.TeamNames
import org.json.JSONArray
import org.json.JSONObject

/**
 * A league's table from ESPN's public standings (Sports → Standings): one group, or one per conference or cup group.
 * A group with [Group.points] is a table of points (football, hockey), else one of wins and losses (NBA, NFL, MLB).
 * [Group.overtime]: hockey's third column is losses after overtime, not draws. Turkish names are spelled by [TeamNames].
 */
data class Standings(val groups: List<Group> = emptyList()) {
    data class Group(val name: String, val rows: List<Row>, val points: Boolean, val overtime: Boolean = false)

    /** What ESPN doesn't give for a sport stays empty; [percent] is the share of games won. */
    data class Row(
        val position: Int, val teamId: String, val team: String, val played: String, val wins: String, val draws: String,
        val losses: String, val difference: String, val points: String, val percent: String, val logo: String = "",
        /** Goals (or points) scored and conceded. */
        val scored: String = "", val conceded: String = "",
    )

    /** A team's group and its row there (null: not in the table). */
    fun find(teamId: String): Pair<Group, Int>? =
        groups.firstNotNullOfOrNull { g -> g.rows.indexOfFirst { it.teamId == teamId }.takeIf { it >= 0 }?.let { g to it } }

    companion object {
        /** Throws on an answer that isn't JSON, so a broken one is never kept as "no table". */
        fun parse(json: String): Standings {
            val groups = ArrayList<Group>()
            fun walk(node: JSONObject) {
                val entries = node.optJSONObject("standings")?.optJSONArray("entries").objects()
                val read = entries.mapNotNull { e ->
                    val team = e.optJSONObject("team") ?: return@mapNotNull null
                    val name = team.optString("displayName").takeIf(String::isNotEmpty) ?: return@mapNotNull null
                    val stats = e.optJSONArray("stats").objects().associate { it.optString("name") to it.optString("displayValue") }
                    val logo = team.optJSONArray("logos")?.optJSONObject(0)?.optString("href").orEmpty()
                    Triple(team.optString("id") to logo, TeamNames.proper(name), stats)
                }
                if (read.isNotEmpty()) {
                    // The NBA gives "points" too, of no use beside its wins: a table of points has games played or overtime losses.
                    val points = read.all { (_, _, s) -> "points" in s && ("ties" in s && "gamesPlayed" in s || "otLosses" in s) && "winPercent" !in s }
                    val overtime = points && read.none { "ties" in it.third }
                    // ESPN doesn't always list them in order.
                    val place: (Map<String, String>) -> Int = { s -> (s["rank"] ?: s["playoffSeed"])?.toIntOrNull()?.takeIf { it > 0 } ?: Int.MAX_VALUE }
                    val rows = read.sortedBy { place(it.third) }.mapIndexed { i, (team, name, s) ->
                        Row(
                            i + 1, team.first, name, s["gamesPlayed"].orEmpty(), s["wins"].orEmpty(), s[if (overtime) "otLosses" else "ties"].orEmpty(), s["losses"].orEmpty(),
                            s["pointDifferential"].orEmpty(), s["points"].orEmpty(), s["winPercent"].orEmpty(), team.second,
                            s["pointsFor"].orEmpty(), s["pointsAgainst"].orEmpty(),
                        )
                    }
                    groups += Group(node.optString("name"), rows, points, overtime)
                }
                node.optJSONArray("children").objects().forEach(::walk)
            }
            walk(JSONObject(json))
            return Standings(groups)
        }

        private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    }
}
