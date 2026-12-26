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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import androidx.compose.ui.semantics.SemanticsProperties
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sports → Standings, with a remote and by touch. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StandingsDialogTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    private val standings = SportsEndpoints.standings
    private val cricket = SportsEndpoints.cricket
    @Volatile private var down = false

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                if (!path.endsWith("/standings")) return MockResponse().setBody("""{"events":[]}""")
                if (down) return MockResponse().setResponseCode(500)
                val rows = (1..20).joinToString(",") { i ->
                    val stats = listOf("rank" to "$i", "gamesPlayed" to "17", "wins" to "${20 - i}", "ties" to "2", "losses" to "$i", "pointDifferential" to "${21 - 2 * i}", "points" to "${62 - 3 * i}")
                    """{"team":{"id":"$i","displayName":"Test Club $i"},"stats":[${stats.joinToString(",") { (k, v) -> """{"name":"$k","displayValue":"$v"}""" }}]}"""
                }
                return MockResponse().setBody("""{"children":[{"name":"Table","standings":{"entries":[$rows]}}]}""")
            }
        }
        server.start()
        val url = server.url("/").toString().removeSuffix("/")
        SportsEndpoints.espn = url
        SportsEndpoints.standings = url
        SportsEndpoints.cricket = "$url/cricket"
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/eng.1", "soccer/tur.1"), sportsTeams = setOf("soccer/tur.1\u001F3\u001FTest Club 3")) } }
        runBlocking { graph.settings.settings.first() }
    }

    @After
    fun tearDown() {
        SportsEndpoints.espn = espn
        SportsEndpoints.standings = standings
        SportsEndpoints.cricket = cricket
        server.shutdown()
    }

    private fun show(device: FormFactor) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Sports), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SearchScreen(sports = true) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = rule.waitUntil(10_000) { what() }
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    /** A dialog is its own window: it is drawn over the screen's picture. */
    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(picture)
            view.draw(canvas)
            org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView?.let { d ->
                canvas.drawColor(0x99000000.toInt())
                canvas.translate((view.width - d.width) / 2f, (view.height - d.height) / 2f)
                d.draw(canvas)
            }
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun theFollowedLeaguesTableOpensWithTheRemoteAndBackReturnsToTheButton() {
        show(FormFactor.TV)
        waitFor { exists("sports_standings") }
        shot("tv-sports")
        // There by remote, as a viewer goes. A click without a key press let a late scores board (it takes the first
        // focus only until a key is pressed) pull the focus off the button after Back.
        waitFor { focused("sports_day_today") }
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        waitFor { focused("sports_standings") }
        press(Key.DirectionCenter)
        // The followed team's league is the one opened.
        waitFor { exists("standings_row_1") && focused("standings_league_soccer/tur.1") }
        shot("tv-standings")
        press(Key.DirectionDown)
        waitFor { focused("standings_row_0") }
        repeat(20) { press(Key.DirectionDown) }
        waitFor { focused("standings_row_20") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { !exists("standings_table") && focused("sports_standings") }
    }

    @Test
    fun okOnATeamInTheTableFollowsItAndAgainStops() {
        show(FormFactor.TV)
        waitFor { exists("sports_standings") }
        rule.onNodeWithTag("sports_standings").performClick()
        waitFor { exists("standings_row_1") }
        fun follows() = runBlocking { graph.settings.settings.first() }.sportsTeams.any { it.startsWith("soccer/tur.1\u001F1\u001F") }
        rule.onNodeWithTag("standings_row_1").performClick()
        waitFor { follows() }
        rule.onNodeWithTag("standings_row_1").performClick()
        waitFor { !follows() }
    }

    @Test
    fun aTableThatDoesNotLoadCanBeTriedAgain() {
        down = true
        show(FormFactor.TV)
        waitFor { exists("sports_standings") }
        rule.onNodeWithTag("sports_standings").performClick()
        waitFor { exists("standings_retry") }
        down = false
        rule.onNodeWithTag("standings_retry").performClick()
        waitFor { exists("standings_table") }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun onAPhone() {
        show(FormFactor.PHONE)
        waitFor { exists("sports_standings") }
        shot("phone-sports")
        rule.onNodeWithTag("sports_standings").performClick()
        waitFor { exists("standings_table") }
        shot("phone-standings")
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun onATabletWithScoresHiddenTheTableWaitsToBeAsked() {
        runBlocking { graph.settings.update { it.copy(sportsHideScores = app.dayiplayer.data.ScoreSpoilers.ALL) } }
        runBlocking { graph.settings.settings.first() }
        show(FormFactor.TABLET)
        waitFor { exists("sports_standings") }
        rule.onNodeWithTag("sports_standings").performClick()
        waitFor { exists("standings_show") }
        assertTrue(!exists("standings_table"))
        rule.onNodeWithTag("standings_show").performClick()
        waitFor { exists("standings_table") }
        shot("tablet-standings")
    }
}
