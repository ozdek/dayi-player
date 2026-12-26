package app.dayiplayer.core.sports

import app.dayiplayer.core.meta.array
import app.dayiplayer.core.meta.obj
import app.dayiplayer.core.meta.reader
import app.dayiplayer.core.meta.string
import app.dayiplayer.core.xmltv.XmltvTime
import okio.Buffer
import okio.BufferedSource

/**
 * Series ESPN has no scoreboard for, from the open calendars of f1calendar.com (github.com/sportstimes/f1, MIT licence):
 * one file a year with each weekend's session times, and no results. A session's state is therefore told by the clock.
 */
object RaceCalendar {
    /** One session: its key in the files, what the app calls it, and how long it takes, in minutes. */
    private class Session(val key: String, val label: String, val minutes: Int)

    private class Series(val folder: String, val sessions: List<Session>)

    private fun feeder(folder: String) = Series(
        folder,
        listOf(Session("practice", "Practice", 45), Session("qualifying", "Qualifying", 30), Session("sprint", "Sprint", 45), Session("feature", "Race", 60)),
    )

    private val SERIES = mapOf(
        "racing/motogp" to Series(
            "motogp",
            listOf(
                Session("fp1", "FP1", 45), Session("practice", "Practice", 60), Session("fp2", "FP2", 30), Session("qualifying1", "Q1", 15),
                Session("qualifying2", "Q2", 15), Session("sprint", "Sprint", 45), Session("warmup", "Warm-up", 10), Session("race", "Race", 60),
            ),
        ),
        "racing/f2" to feeder("f2"),
        "racing/f3" to feeder("f3"),
    )

    /** The files' own spellings ("Hungria"), in English; the second Spanish round of 2026 is Aragon's. */
    private val PLACES = mapOf(
        "Brasil" to "Brazil", "Americas" to "the Americas", "España" to "Spain", "Catalunya" to "Catalonia", "Hungria" to "Hungary",
        "Czeck Republiky" to "Czechia", "Netherlands" to "the Netherlands",
    )

    fun has(league: String): Boolean = league in SERIES

    /** Where [league]'s [year] is, under the calendars' address. */
    fun path(league: String, year: String): String = "${SERIES.getValue(league).folder}/$year.json"

    /** The dates of a season not in the calendars yet, shipped with the app: races only, without times; empty when unknown. */
    fun announced(league: String, year: String): List<Game> =
        RaceCalendar::class.java.getResourceAsStream("${SERIES.getValue(league).folder}-$year.json")
            ?.use { games(Buffer().readFrom(it), league, year) }.orEmpty()

    /** A year's sessions, in order, all still to come: [at] gives them their state. A broken file throws. */
    fun games(src: BufferedSource, league: String, year: String): List<Game> {
        val series = SERIES.getValue(league)
        val r = reader(src)
        val out = ArrayList<Game>()
        var spain = false
        var races = 0
        obj(r) { a ->
            if (a != "races") return@obj false
            array(r) {
                var name: String? = null
                var off = false
                val times = HashMap<String, String>()
                obj(r) { n ->
                    when (n) {
                        "name" -> name = string(r)
                        "canceled" -> off = string(r) == "true"
                        "sessions" -> obj(r) { s -> string(r)?.let { times[s] = it }; true }
                        else -> return@obj false
                    }
                    true
                }
                races++
                var place = PLACES[name] ?: name.orEmpty()
                if (league == "racing/motogp" && place == "Spain") {
                    if (spain) place = "Aragon"
                    spain = true
                }
                val title = if (league == "racing/motogp") "Grand Prix of $place" else "$place Grand Prix"
                if (!off && place.isNotEmpty()) for (s in series.sessions) {
                    game(times[s.key] ?: continue, "$league-$year-$races-${s.key}", league, "$title · ${s.label}", s.minutes)?.let(out::add)
                }
            }
            true
        }
        return out.sortedBy { it.startMs }
    }

    /** [game] as it stands at [nowMs]. */
    fun at(game: Game, nowMs: Long): Game {
        val end = game.endMs ?: (game.startMs + DAY)
        return when {
            nowMs >= end -> game.copy(state = GameState.POST, status = "Final")
            // Only its day is known: never "live".
            nowMs >= game.startMs && game.timeValid -> game.copy(state = GameState.LIVE)
            else -> game
        }
    }

    /** [time] is "2026-03-01T08:00:00Z", or only a day ("2027-03-07"): midnight in New York then, as ESPN dates such a game. */
    private fun game(time: String, id: String, league: String, title: String, minutes: Int): Game? {
        val digits = time.filter(Char::isDigit)
        val dated = digits.length == 8
        val start = XmltvTime.parse(if (dated) "${digits}120000" else digits.take(14)) ?: return null
        val startMs = if (dated) EspnDays.midnight(start) else start
        return Game(
            id, league, startMs, if (dated) null else startMs + minutes * 60_000L, false, GameState.PRE, if (dated) "TBD" else null, title,
            null, null, emptyList(), timeValid = !dated,
        )
    }

    private const val DAY = 24 * 3_600_000L
}
