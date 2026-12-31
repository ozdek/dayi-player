package app.dayiplayer.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.GoalWatch
import app.dayiplayer.data.ScoreSpoilers
import app.dayiplayer.data.SportsEndpoints
import app.dayiplayer.data.SportsScores
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.components.GoalToast
import app.dayiplayer.ui.theme.DayiPlayerTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Goal alerts from ESPN's scoreboard (a local server, with made-up games) to the text on screen, and the test button. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class GoalAlertTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    private var now = 1_795_964_400_000L // 2026-11-29T15:00:00Z
    private val watch by lazy {
        GoalWatch(graph.settings, SportsScores(graph.db, OkHttpClient(), graph.settings, guideVersion = { 1L }, clock = { now }, zone = { TimeZone.getTimeZone("Europe/London") }, country = { "GB" }))
    }
    /** The two games' scores, home first. */
    private var first = 0 to 0
    private var second = 0 to 0

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val today = request.requestUrl!!.queryParameter("dates") == "20261129"
                val games = if (today) listOf(game("1", "11", "Red Town", "Blue City", first), game("2", "22", "Green Vale", "White Park", second)) else emptyList()
                return MockResponse().setBody("""{"events":[${games.joinToString(",")}]}""")
            }
        }
        server.start()
        SportsEndpoints.espn = server.url("/espn").toString()
        runBlocking {
            graph.settings.update {
                it.copy(sportsScores = true, goalAlerts = true, sportsHideScores = ScoreSpoilers.OFF, sportsLeagues = setOf("soccer/eng.1"), sportsTeams = setOf("soccer/eng.1\u001F11\u001FRed Town", "soccer/eng.1\u001F22\u001FGreen Vale"))
            }
            graph.settings.settings.first()
        }
    }

    @After
    fun tearDown() {
        SportsEndpoints.espn = espn
        server.shutdown()
    }

    /** The next look, a minute later. */
    private fun look() {
        now += 61_000
        runBlocking { watch.look() }
        rule.waitForIdle()
    }

    private fun onScreen(text: String) {
        rule.onNodeWithText(text).assertExists()
    }

    @Test
    fun aGoalGoesFromTheScoreboardToTheScreen() {
        rule.setContent { DayiPlayerTheme(graph.settings.latest) { GoalToast(watch) } }
        look()
        assertNull("the first look only notes the score", watch.alert.value)
        first = 1 to 0
        rule.mainClock.autoAdvance = false // the 8 seconds are counted below
        now += 61_000
        runBlocking { watch.look() }
        rule.mainClock.advanceTimeBy(100)
        onScreen("Goal: Red Town 1–0 Blue City (12')")
        rule.mainClock.advanceTimeBy(8_100)
        assertNull("gone after 8 seconds", watch.alert.value)
    }

    @Test
    fun twoGoalsInTheSameMinuteAreBothShown() {
        look()
        first = 1 to 0
        second = 0 to 1
        look()
        assertEquals("Goal: Red Town 1–0 Blue City (12')\nGoal: Green Vale 0–1 White Park (12')", watch.alert.value)
    }

    @Test
    fun aHiddenScoreIsNotTold() {
        runBlocking { graph.settings.update { it.copy(sportsHideScores = ScoreSpoilers.FOLLOWED) } }
        look()
        first = 1 to 0
        look()
        assertEquals("Goal: Red Town – Blue City", watch.alert.value)
    }

    @Test
    fun nothingWithAlertsOff() {
        runBlocking { graph.settings.update { it.copy(goalAlerts = false) } }
        look()
        first = 1 to 0
        look()
        assertNull(watch.alert.value)
        assertEquals("ESPN isn't asked", 0, server.requestCount)
    }

    @Test
    fun theButtonOnTvShowsATestAlert() = button(FormFactor.TV)

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-notnight-xxhdpi")
    fun theButtonOnAPhoneShowsATestAlert() = button(FormFactor.PHONE)

    private fun button(device: FormFactor) {
        rule.setContent {
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Settings), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize()) {
                        SportsSection()
                        GoalToast(graph.goals)
                    }
                }
            }
        }
        rule.waitForIdle()
        // Scrolled to while the clock runs: with it stopped, a row below the screen is never reached.
        rule.onNodeWithTag("setting_goal_alert_test").performScrollTo()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag("setting_goal_alert_test").performClick()
        rule.mainClock.advanceTimeBy(100)
        onScreen("Goal: Dayı FK 2–1 Test United (67')")
    }

    private fun game(id: String, teamId: String, home: String, away: String, score: Pair<Int, Int>): String {
        val start = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(1_795_964_400_000L - 720_000))
        fun side(at: String, sideId: String, name: String, goals: Int) =
            """{"homeAway":"$at","score":"$goals","team":{"id":"$sideId","displayName":"$name","shortDisplayName":"$name"}}"""
        return """{"id":"$id","date":"$start","name":"$away at $home","competitions":[{"timeValid":true,"status":{"type":{"state":"in","shortDetail":"12'"}},
            "competitors":[${side("home", teamId, home, score.first)},${side("away", "9$teamId", away, score.second)}],"broadcasts":[]}]}"""
    }
}
