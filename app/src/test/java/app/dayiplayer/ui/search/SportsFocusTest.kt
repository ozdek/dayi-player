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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The TV's Sports with a channel playing: the arrows between the left column, the games and the small player. */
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
    @Volatile private var slow = false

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
                if (slow) answers.await(20, TimeUnit.SECONDS)
                return MockResponse().setBody("""{"events":[${if ("tur.1" in request.path!!) (1..games).joinToString(",") { game(it * 2, if (it <= games / 2) -20L else 1L) } else ""}]}""")
            }
        }
        server.start()
        SportsEndpoints.espn = server.url("/").toString().removeSuffix("/")
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/tur.1")) } }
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
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SearchScreen(sports = true) }
                }
            }
        }
        rule.waitForIdle()
    }

    /** The tag of what has the focus. */
    private fun at(): String? = rule.onAllNodes(isFocused()).fetchSemanticsNodes().firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.TestTag) }
    private fun waitFor(what: () -> Boolean) = rule.waitUntil(10_000) { what() }
    private fun press(key: Key): String? { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle(); return at() }

    /** Right until the column ends: the days are side by side in it. */
    private fun leaveColumn(): String? {
        repeat(3) { if (press(Key.DirectionRight).orEmpty().startsWith("sports_day").not()) return at() }
        return at()
    }

    private fun theArrowsKeepTheirWay() {
        show()
        waitFor { at().orEmpty().startsWith("sports_game") }
        // From every entry of the column, Right goes to the games, and Left comes back.
        press(Key.DirectionLeft)
        val seen = mutableSetOf<String?>()
        var row = 0
        while (true) {
            repeat(12) { press(Key.DirectionUp) }
            repeat(row++) { press(Key.DirectionDown) }
            val entry = at()
            assertTrue("in the column: $entry", entry != null && !entry.startsWith("sports_game") && entry != PREVIEW)
            if (!seen.add(entry)) break // the last one again
            val right = leaveColumn()
            assertTrue("Right from $entry went to $right", right.orEmpty().startsWith("sports_game"))
            val left = press(Key.DirectionLeft)
            assertTrue("Left went to $left", !left.orEmpty().startsWith("sports_game") && left != PREVIEW)
        }
        assertTrue("$seen", seen.size >= 6)
        // Along the first row to its end and beyond: never up to the player.
        press(Key.DirectionRight)
        repeat(8) { assertTrue(press(Key.DirectionRight).orEmpty().startsWith("sports_game")) }
        // The player is above the games: Up there, Down back.
        repeat(3) { if (at() != PREVIEW) press(Key.DirectionUp) }
        assertEquals(PREVIEW, at())
        assertEquals(PREVIEW, press(Key.DirectionRight))
        assertTrue(press(Key.DirectionDown).orEmpty().startsWith("sports_game"))
        // The second row, and up again.
        assertTrue(press(Key.DirectionDown).orEmpty().startsWith("sports_game"))
        repeat(3) { assertTrue(press(Key.DirectionDown).orEmpty().startsWith("sports_game")) }
    }

    @Test
    fun theArrowsKeepTheirWayWithTheSmallPlayerOpen() = theArrowsKeepTheirWay()

    @Test
    fun andInSportsModeWithThePlayerOnTheLeft() {
        SportsMode.on = true
        theArrowsKeepTheirWay()
    }

    @Test
    fun withoutGamesThePlayerIsStillReached() {
        games = 0
        show()
        waitFor { rule.onAllNodesWithTag("sports_day_empty").fetchSemanticsNodes().isNotEmpty() && at() == "sports_day_today" }
        assertEquals(PREVIEW, generateSequence { press(Key.DirectionRight) }.take(3).last())
        assertTrue(press(Key.DirectionLeft) != PREVIEW)
    }

    /** While the scores are on their way there is nothing to go to on the right: the focus waits in the column. */
    @Test
    fun whileTheGamesLoadTheFocusWaitsInTheColumn() {
        slow = true
        show()
        waitFor { at() != null }
        repeat(5) { assertTrue("${at()}", press(Key.DirectionRight).orEmpty().startsWith("sports_day")) }
        answers.countDown()
        waitFor { rule.onAllNodesWithTag("sports_game_2").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        if (!at().orEmpty().startsWith("sports_game")) press(Key.DirectionRight)
        assertTrue("${at()}", at().orEmpty().startsWith("sports_game"))
    }

    private companion object {
        const val PREVIEW = "search_video_full"
    }
}
