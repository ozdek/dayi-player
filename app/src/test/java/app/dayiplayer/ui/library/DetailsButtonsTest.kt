package app.dayiplayer.ui.library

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
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A film's page with every button it can have: all of them on the screen, on two lines. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class DetailsButtonsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private var pid = 0L

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.requestUrl!!.queryParameter("action")) {
                "get_vod_info" -> MockResponse().setBody("""{"info":{"plot":"A film.","youtube_trailer":"eRsGyueVLvQ","releasedate":"2026-01-01","genre":"Drama"},"movie_data":{"stream_id":8}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        runBlocking {
            graph.settings.update { it.copy(downloads = true, library = it.library.copy(allPlaylists = true)) }
            val address = server.url("/").toString().trimEnd('/')
            pid = graph.db.playlists().insert(PlaylistEntity(name = "One", type = PlaylistType.XTREAM, xtreamServer = address, xtreamUser = "u", xtreamPass = "p"))
            val other = graph.db.playlists().insert(PlaylistEntity(name = "Two", type = PlaylistType.XTREAM, xtreamServer = address, xtreamUser = "u", xtreamPass = "p"))
            withContext(Dispatchers.IO) {
                graph.db.vod().upsertMoviesBlocking(listOf(MovieEntity(pid, 8, "Sintel (2026)", null, null, null, "mp4", null, 0, 1), MovieEntity(other, 8, "Sintel (2026)", null, null, null, "mp4", null, 0, 1)))
            }
        }
    }

    @After
    fun tearDown() = server.shutdown()

    private fun show(device: FormFactor) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.MovieDetails(pid, 8)), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { MovieDetailsScreen(pid, 8) }
                }
            }
        }
        rule.waitTurning(10_000) { exists("details_trailer") && exists("details_sources") && exists("movie_download") }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    private val buttons = listOf("movie_play", "details_sources", "details_trailer", "details_mylist", "details_favorite", "movie_download", "movie_mark_watched", "details_match")

    private fun top(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.y

    /** Every button inside the screen's width; returns how many lines they are on. */
    private fun lines(): Int {
        val width = rule.onRoot().fetchSemanticsNode().size.width
        val places = buttons.map { rule.onNodeWithTag(it).fetchSemanticsNode() }
        places.forEachIndexed { i, n -> assertTrue("${buttons[i]} is cut off", n.positionInRoot.x >= 0 && n.positionInRoot.x + n.size.width <= width) }
        return places.map { it.positionInRoot.y.toInt() }.distinct().size
    }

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
    fun onTvAllAreOnTwoLinesAndTheRemoteReachesBoth() {
        show(FormFactor.TV)
        rule.waitTurning(10_000) { focused("movie_play") }
        assertEquals(2, lines())
        shot("tv")
        // Down goes to the second line of buttons, then to the TMDB hint under them (no key here), and back the same way.
        fun secondLine() = buttons.any { focused(it) && top(it) > top("movie_play") }
        press(Key.DirectionDown)
        assertTrue("Down from Play reaches the second line", secondLine())
        press(Key.DirectionDown)
        assertTrue("then the hint", focused("details_tmdb_hint"))
        press(Key.DirectionUp)
        assertTrue("Up from the hint is the second line", secondLine())
        press(Key.DirectionUp)
        assertTrue("then the first", !secondLine() && !focused("details_tmdb_hint"))
        press(Key.DirectionDown)
        repeat(8) { press(Key.DirectionRight) }
        assertTrue(focused("details_match"))
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun onATabletAllAreInSight() {
        show(FormFactor.TABLET)
        assertTrue(lines() <= 2)
        shot("tablet")
    }
}
