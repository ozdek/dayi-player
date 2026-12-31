package app.dayiplayer.ui.organise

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
import androidx.compose.ui.test.performTextInput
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
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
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

/** Finding a team to follow, with a remote and by touch. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TeamSearchTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    private val shipped = SportsEndpoints.teams
    private val teams get() = runBlocking { graph.settings.settings.first() }.sportsTeams

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val list = when (request.requestUrl!!.encodedPath) {
                    "/soccer/tur.1/teams" -> listOf("Beşiktaş", "Fenerbahçe", "Galatasaray", "Trabzonspor")
                    "/soccer/eng.1/teams" -> listOf("Arsenal", "Chelsea", "Liverpool")
                    else -> emptyList()
                }
                val body = list.joinToString(",") { """{"team":{"id":"${it.hashCode()}","displayName":"$it"}}""" }
                return MockResponse().setBody("""{"sports":[{"leagues":[{"teams":[$body]}]}]}""")
            }
        }
        server.start()
        SportsEndpoints.espn = server.url("/").toString().removeSuffix("/")
        SportsEndpoints.teams = { emptyList() } // the mock server's lists, not the shipped ones
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/tur.1", "soccer/eng.1"), sportsTeams = emptySet()) } }
        runBlocking { graph.settings.settings.first() } // as AppRoot, which keeps `latest` current
    }

    @After
    fun tearDown() {
        SportsEndpoints.espn = espn
        SportsEndpoints.teams = shipped
        server.shutdown()
    }

    private fun show(device: FormFactor = FormFactor.TV) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.TeamSearch), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { TeamSearchScreen() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } }
    private fun id(name: String) = name.hashCode().toString()
    private fun type(words: String) { rule.onNodeWithTag("team_query_input", useUnmergedTree = true).performTextInput(words); rule.waitForIdle() }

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
    fun aLeaguesTeamIsFollowedWithTheRemoteAndBackReturnsToTheLeague() {
        show()
        waitFor { focused("team_query") }
        press(Key.DirectionDown)
        waitFor { focused("team_league_soccer/eng.1") }
        press(Key.DirectionCenter)
        val arsenal = "list_team_soccer/eng.1:${id("Arsenal")}"
        waitFor { focused(arsenal) }
        press(Key.DirectionCenter)
        waitFor { teams.size == 1 }
        shot("tv-team-league")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { focused("team_league_soccer/eng.1") }
        assertTrue(exists("followed_team_soccer/eng.1:${id("Arsenal")}"))
        shot("tv-team-home")
    }

    @Test
    fun aSearchWithoutAccentsFindsTheTeamByTouch() {
        show(FormFactor.PHONE)
        type("fenerbahce")
        val club = "found_team_soccer/tur.1:${id("Fenerbahçe")}"
        waitFor { exists(club) }
        rule.onNodeWithTag(club).performClick()
        waitFor { teams.size == 1 }
        rule.onNodeWithTag(club).performClick()
        waitFor { teams.isEmpty() }
        rule.onNodeWithTag(club).performClick()
        waitFor { teams.size == 1 }
        waitFor { !exists("team_loading") }
        shot("tablet-team-search")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun onAPhone() {
        runBlocking { graph.settings.update { it.copy(sportsTeams = setOf("soccer/tur.1\u001F${id("Galatasaray")}\u001FGalatasaray")) } }
        show(FormFactor.PHONE)
        waitFor { exists("team_league_soccer/tur.1") }
        shot("phone-team-home")
        type("a")
        waitFor { exists("found_team_soccer/eng.1:${id("Arsenal")}") && !exists("team_loading") }
        shot("phone-team-search")
    }
}
