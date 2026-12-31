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
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.SportsEndpoints
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The TV's Sports with a channel playing: the arrows between the buttons, the days and the games, never lost at the small picture. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SportsFocusTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    @Volatile private var games = 8
    private val answers = CountDownLatch(1)
    /** The answers of the other leagues wait for [answers]; with [all], every answer does. */
    @Volatile private var slow = false
    @Volatile private var all = false

    /** A game that started, or starts, [minutes] from now. */
    private fun game(id: Int, minutes: Long): String {
        val at = Instant.now().plusSeconds(minutes * 60).truncatedTo(ChronoUnit.MINUTES)
        fun side(team: Int, where: String) = """{"homeAway":"$where","score":"0","team":{"id":"$team","displayName":"Test Club $team","shortDisplayName":"Club $team"}}"""
        val status = """{"type":{"state":"${if (minutes < 0) "in" else "pre"}","shortDetail":"Now"}}"""
        return """{"id":"$id","date":"$at","name":"Test","competitions":[{"id":"$id","date":"$at","timeValid":true,"status":$status,"competitors":[${side(id, "home")},${side(id + 1, "away")}]}]}"""
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (slow && ("tur.1" !in request.path!! || all)) answers.await(20, TimeUnit.SECONDS)
                return MockResponse().setBody("""{"events":[${if ("tur.1" in request.path!!) (1..games).joinToString(",") { game(it * 2, if (it <= games / 2) -20L else 1L) } else if ("eng.1" in request.path!!) game(90, -10) else ""}]}""")
            }
        }
        server.start()
        SportsEndpoints.espn = server.url("/").toString().removeSuffix("/")
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/tur.1", "soccer/eng.1")) } }
        runBlocking { graph.settings.settings.first() }
        // Playing, without a real player behind it.
        val field = graph.player.javaClass.getDeclaredField("_current").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(graph.player) as MutableStateFlow<ChannelEntity?>).value = ChannelEntity(
            playlistId = 1, stableKey = "a", number = 1, name = "Test channel", groupName = null, logoUrl = null, streamUrl = "s",
            tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null, sortIndex = 1, syncStamp = 1,
        )
    }

    @After
    fun tearDown() {
        answers.countDown()
        SportsMode.on = false
        SportsEndpoints.espn = espn
        server.shutdown()
    }

    private fun show() {
        rule.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Sports), LocalFormFactor provides FormFactor.TV) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SportsScreen() }
                }
            }
        }
        rule.waitForIdle()
    }

    /** The tag of what has the focus. */
    private fun at(): String? = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun press(key: Key): String? { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle(); return at() }

    /** Presses [key] until the focus stays where it is; the places it came by. */
    private fun until(key: Key): List<String?> {
        val seen = mutableListOf(at())
        repeat(30) {
            val now = press(key)
            assertNotNull("the focus was lost after ${seen.last()}", now)
            assertTrue("the picture took the focus", now != PICTURE)
            if (now == seen.last()) return seen
            seen += now
        }
        return seen
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theArrowsKeepTheirWayBesideThePicture() {
        show()
        waitFor { at().orEmpty().startsWith(GAME) && exists("${GAME}90") }
        assertTrue(exists(PICTURE))
        val top = at()
        // Down through all the games and up again, past the days and the tabs.
        assertTrue(until(Key.DirectionDown).all { it.orEmpty().startsWith(GAME) })
        val up = until(Key.DirectionUp)
        assertTrue("$up", "schedule_day_0" in up && "sports_tab_games" in up)
        // From the end of every line on top, towards the picture, Down leads back to the games.
        repeat(up.size) {
            until(Key.DirectionRight)
            val end = at()
            val down = generateSequence { press(Key.DirectionDown) }.take(4).toList()
            assertTrue("Down from $end: $down", down.any { it.orEmpty().startsWith(GAME) })
            until(Key.DirectionUp)
        }
        // Along a row of games it stops at the ends.
        repeat(6) { if (!at().orEmpty().startsWith(GAME)) press(Key.DirectionDown) }
        assertTrue(until(Key.DirectionRight).all { it.orEmpty().startsWith(GAME) })
        assertTrue(until(Key.DirectionLeft).all { it.orEmpty().startsWith(GAME) })
        assertTrue("$top", exists(PICTURE))
    }

    @Test
    fun andInSportsModeWithTheBigPicture() {
        SportsMode.on = true
        show()
        waitFor { exists("${GAME}2") && at() != null }
        for (key in listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionLeft, Key.DirectionUp, Key.DirectionRight)) until(key)
        repeat(8) { if (!at().orEmpty().startsWith(GAME)) press(Key.DirectionRight) }
        repeat(4) { if (!at().orEmpty().startsWith(GAME)) press(Key.DirectionDown) }
        assertTrue("${at()}", at().orEmpty().startsWith(GAME))
    }

    /** One slow league does not hold back the others, and its late games do not move a viewer who is on their way. */
    @Test
    fun theFirstLeaguesGamesShowWhileAnotherIsStillAwaited() {
        slow = true
        show()
        waitFor { exists("${GAME}2") }
        assertTrue(!exists("${GAME}90"))
        repeat(4) { if (!at().orEmpty().startsWith(GAME)) press(Key.DirectionDown) }
        press(Key.DirectionDown)
        val place = at()
        assertTrue("$place", place.orEmpty().startsWith(GAME))
        answers.countDown()
        waitFor { until(Key.DirectionLeft); exists("${GAME}90") || press(Key.DirectionDown) != null && exists("${GAME}90") }
        assertTrue("${at()}", at().orEmpty().startsWith(GAME))
    }

    /** Before anything has loaded the page is there to walk through, and the games are reached once they come. */
    @Test
    fun whileTheGamesLoadTheFocusStaysOnTheButtons() {
        slow = true
        all = true
        show()
        waitFor { at() != null }
        for (key in listOf(Key.DirectionRight, Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft)) until(key)
        val place = at()
        answers.countDown()
        waitFor { exists("${GAME}2") }
        rule.waitForIdle()
        assertEquals("the games' coming moved the focus", place, at())
        repeat(4) { if (!at().orEmpty().startsWith(GAME)) press(Key.DirectionDown) }
        assertTrue("${at()}", at().orEmpty().startsWith(GAME))
    }

    private companion object {
        const val GAME = "schedule_game_"
        const val PICTURE = "sports_picture"
    }
}
