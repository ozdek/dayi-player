package app.dayiplayer.data

import app.dayiplayer.core.sports.Game
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.GoalAlerts
import app.dayiplayer.core.sports.Side
import app.dayiplayer.ui.tf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** Goal alerts for followed teams: looks at their games, and holds the [alert] to show over any screen. */
class GoalWatch(private val settings: SettingsStore, private val scores: SportsScores) {

    private val shown = MutableStateFlow<String?>(null)
    /** The text to show now, one line for each game that scored; null when there is none. */
    val alert = shown.asStateFlow()

    /** The followed teams' scores at the last look. */
    private var lines: Map<String, String>? = null

    /** A look every minute until cancelled; scores from before it started tell no goal. */
    suspend fun watch() {
        lines = null
        while (true) {
            look()
            delay(60_000)
        }
    }

    suspend fun look() {
        val s = settings.settings.first()
        if (!s.sportsScores || !s.goalAlerts || s.sportsTeams.isEmpty()) {
            lines = null
            return
        }
        val mine = runCatching { scores.board(null, SportsDay.TODAY)?.mine?.map { it.game } }.getOrNull() ?: return
        lines?.let { before -> tell(GoalAlerts.scored(before, mine), s) }
        lines = GoalAlerts.lines(mine)
    }

    /** A made-up goal, shown as a real one would be (Settings → Sports). */
    fun test() {
        val home = Side(null, "Dayı FK", "DFK", emptyList(), "2", false)
        val away = Side(null, "Test United", "TST", emptyList(), "1", false)
        tell(listOf(Game("test", "soccer/test", 0, null, false, GameState.LIVE, "67'", "", home, away, emptyList())), settings.latest)
    }

    fun dismiss() {
        shown.value = null
    }

    // Every game here is a followed team's, so both kinds of "Hide scores" hide these.
    private fun tell(games: List<Game>, s: AppSettings) {
        if (games.isEmpty()) return
        shown.value = games.joinToString("\n") { tf("Goal: %s", GoalAlerts.text(it, hideScore = s.sportsHideScores != ScoreSpoilers.OFF)) }
    }
}
