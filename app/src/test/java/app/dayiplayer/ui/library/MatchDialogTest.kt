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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.MetaEndpoints
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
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

/** "Match" on a film's and a series' page: the right title picked by hand, with a remote and by touch. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MatchDialogTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val tmdb = MetaEndpoints.tmdb
    private var pid = 0L

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                val query = url.queryParameter("query").orEmpty()
                return when {
                    url.encodedPath == "/player_api.php" && url.queryParameter("action") == "get_vod_info" -> MockResponse().setBody("""{"info":{"plot":"x"},"movie_data":{"stream_id":8}}""")
                    url.encodedPath == "/player_api.php" -> MockResponse().setBody("""{"info":{"name":"Dizi"},"episodes":{"1":[{"id":"901","episode_num":1,"title":"1","container_extension":"mkv"}]}}""")
                    url.encodedPath == "/tmdb/search/movie" && query.startsWith("Carrie") ->
                        MockResponse().setBody("""{"results":[{"id":133805,"title":"Carrie","release_date":"2013-10-18"},{"id":7340,"title":"Carrie","release_date":"1976-11-03"}]}""")
                    url.encodedPath == "/tmdb/search/tv" -> MockResponse().setBody("""{"results":[{"id":1396,"name":"Breaking Bad","first_air_date":"2008-01-20"},{"id":5,"name":"Bad","first_air_date":"2001-01-20"}]}""")
                    url.encodedPath.startsWith("/tmdb/search/") -> MockResponse().setBody("""{"results":[]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        MetaEndpoints.tmdb = server.url("/tmdb").toString()
        runBlocking {
            graph.settings.update { it.copy(tmdbKey = "key") }
            pid = graph.db.playlists().insert(PlaylistEntity(name = "X", type = PlaylistType.XTREAM, xtreamServer = server.url("/").toString().trimEnd('/'), xtreamUser = "u", xtreamPass = "p"))
            withContext(Dispatchers.IO) {
                graph.db.vod().upsertMoviesBlocking(listOf(MovieEntity(pid, 8, "Günah Tohumu", null, null, null, "mp4", null, 0, 1)))
                graph.db.vod().upsertSeriesBlocking(listOf(SeriesEntity(pid, 9, "Dizi", null, null, null, null, null, null, 1, 1)))
            }
        }
    }

    @After
    fun tearDown() {
        MetaEndpoints.tmdb = tmdb
        server.shutdown()
    }

    private fun show(device: FormFactor, screen: Screen) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(screen), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        if (screen is Screen.SeriesDetails) SeriesDetailsScreen(pid, 9) else MovieDetailsScreen(pid, 8)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } }
    private fun search(words: String) { rule.onNodeWithTag("match_search_input", useUnmergedTree = true).performTextReplacement(words); rule.waitForIdle() }
    private fun match(key: String) = runBlocking { graph.library.match(pid, key).first() }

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
    fun aFilmIsMatchedWithTheRemoteAndTheFocusComesBack() {
        val key = LibraryRepository.movieKey(8)
        show(FormFactor.TV, Screen.MovieDetails(pid, 8))
        waitFor { focused("movie_play") }
        press(Key.DirectionDown)
        repeat(5) { if (!focused("details_match")) press(Key.DirectionRight) }
        waitFor { focused("details_match") }
        shot("tv-match-button")
        press(Key.DirectionCenter)
        waitFor { focused("match_search") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { focused("details_match") && !exists("match_dialog") }
        press(Key.DirectionCenter)
        waitFor { focused("match_search") }
        search("Carrie")
        waitFor { exists("match_133805") }
        press(Key.DirectionDown)
        waitFor { focused("match_auto") }
        press(Key.DirectionDown)
        waitFor { focused("match_133805") }
        shot("tv-match-dialog")
        press(Key.DirectionCenter)
        waitFor { match(key) == 133805L && !exists("match_dialog") }
        waitFor { focused("details_match") }
        press(Key.DirectionCenter)
        waitFor { focused("match_search") }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        waitFor { match(key) == null && !exists("match_dialog") }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun aSeriesIsMatchedOnAPhone() {
        show(FormFactor.PHONE, Screen.SeriesDetails(pid, 9))
        waitFor { exists("details_match") }
        rule.onNodeWithTag("details_match").performScrollTo()
        shot("phone-match-button")
        rule.onNodeWithTag("details_match").performClick()
        waitFor { exists("match_1396") }
        shot("phone-match-dialog")
        rule.onNodeWithTag("match_1396").performClick()
        waitFor { match(LibraryRepository.seriesKey(9)) == 1396L && !exists("match_dialog") }
        assertNull("the film with another number is left alone", match(LibraryRepository.movieKey(8)))
    }

    @Test
    fun withoutAKeyOrSimklItSaysWhatIsNeeded() {
        runBlocking { graph.settings.update { it.copy(tmdbKey = null) } }
        show(FormFactor.TABLET, Screen.MovieDetails(pid, 8))
        waitFor { exists("details_match") }
        rule.onNodeWithTag("details_match").performClick()
        val hint = "To search here, add a free TMDB key or connect Simkl in Settings → Connected services and AI."
        waitFor { rule.onAllNodes(androidx.compose.ui.test.hasText(hint)).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(null, match(LibraryRepository.movieKey(8)))
    }
}
