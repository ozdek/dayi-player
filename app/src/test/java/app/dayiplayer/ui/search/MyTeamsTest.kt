package app.dayiplayer.ui.search

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.SportsEndpoints
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sports → My teams page, with a remote and by touch. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MyTeamsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    private val standings = SportsEndpoints.standings
    private val nav = Navigator(Screen.Sports)

    private fun game(id: Int, days: Long): String {
        val done = days < 0
        val at = Instant.now().plus(days, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES)
        fun side(team: Int, where: String, score: Int) =
            """{"homeAway":"$where","winner":${done && score > 1},"team":{"id":"$team","displayName":"Test Club $team","shortDisplayName":"Club $team"}${if (done) ""","score":{"displayValue":"$score"}""" else ""}}"""
        val status = """{"type":{"state":"${if (done) "post" else "pre"}","shortDetail":"${if (done) "FT" else "Scheduled"}"}}"""
        return """{"id":"$id","date":"$at","name":"Test Club 3 v Test Club $id","competitions":[{"id":"$id","date":"$at","timeValid":true,"status":$status,"competitors":[${side(3, "home", 2)},${side(id, "away", 1)}]}]}"""
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                return MockResponse().setBody(
                    when {
                        url.encodedPath.endsWith("/standings") -> {
                            val rows = (1..8).joinToString(",") { i ->
                                """{"team":{"id":"$i","displayName":"Test Club $i"},"stats":[{"name":"rank","displayValue":"$i"},{"name":"gamesPlayed","displayValue":"17"},{"name":"ties","displayValue":"2"},{"name":"points","displayValue":"${50 - 3 * i}"}]}"""
                            }
                            """{"children":[{"name":"Table","standings":{"entries":[$rows]}}]}"""
                        }
                        url.encodedPath.endsWith("/schedule") -> {
                            val games = if (url.queryParameter("fixture") == "true") listOf(game(5, 2), game(6, 9)) else listOf(game(7, -12), game(8, -5))
                            """{"team":{"recordSummary":"11-3-3","standingSummary":"3rd in Test League"},"events":[${games.joinToString(",")}]}"""
                        }
                        else -> """{"events":[]}"""
                    },
                )
            }
        }
        server.start()
        val url = server.url("/").toString().removeSuffix("/")
        SportsEndpoints.espn = url
        SportsEndpoints.standings = url
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/tur.1"), sportsTeams = setOf("soccer/tur.1\u001F3\u001FTest Club 3")) } }
        runBlocking { graph.settings.settings.first() }
    }

    @After
    fun tearDown() {
        SportsEndpoints.espn = espn
        SportsEndpoints.standings = standings
        server.shutdown()
    }

    private fun show(device: FormFactor) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize()) { SportsScreen(SportsTab.TEAMS) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun says(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun aTeamShowsItsPlaceAndComingGamesAndOkOpensItsSeason() {
        show(FormFactor.TV)
        waitFor { focused("sports_tab_teams") && says(" · 3. · 41 pts") && says("vs Test Club 5") }
        shot("tv-my-teams")
        repeat(3) { if (!focused("my_team_3")) press(Key.DirectionDown) }
        waitFor { focused("my_team_3") }
        press(Key.DirectionCenter)
        // The games played are only in the whole season.
        waitFor { exists("my_team_season") && says("vs Test Club 8") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { !exists("my_team_season") && focused("my_team_3") }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun onAPhone() {
        show(FormFactor.PHONE)
        waitFor { says("vs Test Club 5") }
        shot("phone-my-teams")
    }

    @Test
    fun withNoTeamItSaysSoAndLeadsToTheSearch() {
        runBlocking { graph.settings.update { it.copy(sportsTeams = emptySet()) } }
        show(FormFactor.TV)
        waitFor { exists("my_teams_empty") && focused("sports_tab_teams") }
        press(Key.DirectionDown)
        waitFor { focused("my_teams_add") }
        rule.onNodeWithTag("my_teams_add").performClick()
        rule.waitForIdle()
        assertEquals(Screen.TeamSearch, nav.current)
    }
}
