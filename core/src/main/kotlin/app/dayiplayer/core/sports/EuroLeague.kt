package app.dayiplayer.core.sports

import app.dayiplayer.core.xmltv.XmltvTime
import app.dayiplayer.core.meta.array
import app.dayiplayer.core.meta.obj
import app.dayiplayer.core.meta.reader
import app.dayiplayer.core.meta.string
import okio.BufferedSource

/**
 * The EuroLeague, which ESPN has no scoreboard for: read from the league's own public API (no key). A season is asked
 * whole, all its games in one answer.
 */
object EuroLeague {
    const val LEAGUE = "basketball/euroleague"
    private const val HOUR = 3_600_000L
    /** A game with no result this long after its start is no longer on. */
    private const val LASTS = 3 * HOUR

    /** The season of [date] ("yyyyMMdd"), as the API names it: "E2026" from July 2026 to June 2027. */
    fun season(date: String): String {
        if (date.startsWith("E")) return date
        val year = date.take(4).toInt()
        return "E" + if (date.substring(4, 6).toInt() >= 7) year else year - 1
    }

    /** A game, with its round and whether it counts for the table (the regular season). */
    data class Played(val game: Game, val round: Int, val regular: Boolean)

    /** One team's line in the table after a round. */
    data class Place(val position: Int, val teamId: String, val team: String, val played: Int, val wins: Int, val losses: Int, val scored: Int, val conceded: Int, val logo: String?)

    private class Club {
        var code: String? = null
        var name: String? = null
        var short: String? = null
        var editorial: String? = null
        var crest: String? = null

        fun shown() = (short ?: name)?.let(TeamNames::proper)
        // "Real" alone is also Real Sociedad and Real Betis in a guide.
        fun names() = listOfNotNull(short, name, editorial?.takeIf { it != "Real" }).let { (it + it.map(TeamNames::proper)).distinct() }
    }

    private fun club(r: com.squareup.moshi.JsonReader): Club {
        val c = Club()
        obj(r) { n ->
            when (n) {
                "code" -> c.code = string(r)
                "name" -> c.name = string(r)
                "abbreviatedName" -> c.short = string(r)
                "editorialName" -> c.editorial = string(r)
                "images" -> obj(r) { m -> if (m == "crest") { c.crest = string(r)?.takeIf { it.startsWith("https://") }; true } else false }
                else -> return@obj false
            }
            true
        }
        return c
    }

    /** `v2/competitions/E/seasons/E2026/games`. */
    fun games(src: BufferedSource, nowMs: Long): List<Played> {
        val out = ArrayList<Played>()
        val r = reader(src)
        obj(r) { field ->
            if (field != "data") return@obj false
            array(r) { game(r, nowMs)?.let(out::add) }
            true
        }
        return out
    }

    private fun game(r: com.squareup.moshi.JsonReader, nowMs: Long): Played? {
        var id: String? = null
        var date: String? = null
        var confirmedHour = true
        var played = false
        var round = 0
        var phase: String? = null
        var home: Pair<Club, Int>? = null
        var away: Pair<Club, Int>? = null
        fun side(): Pair<Club, Int> {
            var c = Club()
            var score = 0
            obj(r) { n ->
                when (n) {
                    "club" -> c = club(r)
                    "score" -> score = string(r)?.toIntOrNull() ?: 0
                    else -> return@obj false
                }
                true
            }
            return c to score
        }
        obj(r) { n ->
            when (n) {
                "identifier" -> id = string(r)
                "utcDate" -> date = string(r)
                "confirmedHour" -> confirmedHour = string(r) != "false"
                "played" -> played = string(r) == "true"
                "round" -> round = string(r)?.toIntOrNull() ?: 0
                "phaseType" -> obj(r) { m -> if (m == "code") { phase = string(r); true } else false }
                "local" -> home = side()
                "road" -> away = side()
                else -> return@obj false
            }
            true
        }
        val start = date?.let { XmltvTime.parse(it.filter(Char::isDigit).take(14)) } ?: return null
        val state = when {
            played -> GameState.POST
            start > nowMs -> GameState.PRE
            nowMs - start < LASTS -> GameState.LIVE
            else -> GameState.POST
        }
        fun sideOf(of: Pair<Club, Int>?, other: Pair<Club, Int>?): Side? {
            val (c, score) = of ?: return null
            val shown = c.shown() ?: return null
            val against = other?.second ?: 0
            // 0–0 is a game not begun, or one the API has no score of yet.
            val told = state != GameState.PRE && (score > 0 || against > 0)
            return Side(c.code, shown, shown, c.names(), if (told) "$score" else null, played && score > against, c.crest)
        }
        val h = sideOf(home, away)
        val a = sideOf(away, home)
        // A playoff game whose teams aren't known yet is left out.
        if (h == null || a == null) return null
        val game = Game(
            "el-" + (id ?: return null), LEAGUE, start, null, false, state, if (played) "Final" else null,
            "${a.name} at ${h.name}", h, a, emptyList(), confirmedHour,
        )
        return Played(game, round, phase == "RS")
    }

    /** A team's season from all the games: its games and its wins and losses. */
    fun teamSeason(games: List<Played>, teamId: String): TeamSeason {
        val own = games.map { it.game }.filter { it.home?.id == teamId || it.away?.id == teamId }.sortedBy { it.startMs }
        val sides = own.filter { it.state == GameState.POST }.mapNotNull { g ->
            val us = if (g.home?.id == teamId) g.home else g.away
            val them = if (g.home?.id == teamId) g.away else g.home
            if (us?.winner == true) true else if (them?.winner == true) false else null
        }
        val record = if (sides.isEmpty()) null else "${sides.count { it }}-${sides.count { !it }}"
        return TeamSeason(record, null, own)
    }

    /** The latest round of the regular season with a result, or null before the first. */
    fun lastRound(games: List<Played>): Int? = games.filter { it.regular && it.game.state == GameState.POST && it.game.home?.score != null }.maxOfOrNull { it.round }

    /** `v2/competitions/E/seasons/E2026/rounds/17/standings`. */
    fun standings(src: BufferedSource): List<Place> {
        val out = ArrayList<Place>()
        val r = reader(src)
        array(r) {
            obj(r) { group ->
                if (group != "standings") return@obj false
                array(r) { place(r)?.let(out::add) }
                true
            }
        }
        return out.sortedBy { it.position }
    }

    private fun place(r: com.squareup.moshi.JsonReader): Place? {
        var club = Club()
        val data = HashMap<String, Int>()
        obj(r) { n ->
            when (n) {
                "club" -> club = club(r)
                "data" -> obj(r) { m -> string(r)?.toIntOrNull()?.let { data[m] = it }; true }
                else -> return@obj false
            }
            true
        }
        return Place(
            data["position"] ?: return null, club.code ?: return null, club.shown() ?: return null,
            data["gamesPlayed"] ?: 0, data["gamesWon"] ?: 0, data["gamesLost"] ?: 0,
            data["pointsFavour"] ?: 0, data["pointsAgainst"] ?: 0, club.crest,
        )
    }
}
