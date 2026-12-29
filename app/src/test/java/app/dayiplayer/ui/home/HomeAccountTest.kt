package app.dayiplayer.ui.home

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
import androidx.compose.ui.test.assertIsDisplayed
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
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The account button's window with made-up playlists on a server of the test's own. With ACCOUNT_SHOTS set to a folder
 * it also saves pictures there.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeAccountTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private var asked: Boolean? = null
    private var closed = false

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.requestUrl?.encodedPath != "/player_api.php") return MockResponse().setResponseCode(404)
                val end = (System.currentTimeMillis() + 290 * 86_400_000L) / 1000
                return MockResponse().setBody(
                    """{"user_info":{"status":"Active","exp_date":"$end","active_cons":"0","max_connections":"1"}}""",
                )
            }
        }
        start()
    }

    @After
    fun stop() = server.shutdown()

    private fun list(name: String, channels: Int, films: Int, series: Int): Long = runBlocking(Dispatchers.IO) {
        val pid = graph.db.playlists().insert(
            PlaylistEntity(
                name = name, type = PlaylistType.XTREAM, xtreamServer = server.url("/").toString().trimEnd('/'),
                xtreamUser = "viewer", xtreamPass = "secret", lastSyncAt = System.currentTimeMillis(),
            ),
        )
        graph.db.channels().insertAll(
            (0 until channels).map { i ->
                ChannelEntity(
                    playlistId = pid, stableKey = "k$i", number = i + 1, name = "Channel $i", groupName = "Example", logoUrl = null,
                    streamUrl = "http://example.invalid/$i", tvgId = null, tvgName = null, userAgent = null, referrer = null,
                    epgRef = null, logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1,
                )
            },
        )
        graph.db.vod().upsertMoviesBlocking((0 until films).map { MovieEntity(pid, it + 1L, "Film $it", "Example", null, null, "mp4", 0, it, 1) })
        graph.db.vod().upsertSeriesBlocking(
            (0 until series).map { SeriesEntity(pid, it + 1L, "Series $it", "Example", null, null, null, null, null, it, 1, lastModified = 0) },
        )
        pid
    }

    private fun two() {
        val first = list("Salon", 13_551, 13_620, 4_661)
        list("Yazlık", 1_204, 860, 112)
        runBlocking { graph.settings.update { it.copy(activePlaylistId = first) } }
    }

    private fun current() = runBlocking { graph.settings.settings.first() }

    private fun show(device: FormFactor) {
        runBlocking { graph.settings.update { it.copy(language = "tr") } }
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        val start = current()
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(start)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        HomeAccount(s, onClose = { closed = true }, onPlaylists = { asked = it })
                    }
                }
            }
        }
        waitFor { exists("home_account_dialog") && exists("home_account_edit") }
    }

    /** Every row has read its account. */
    private fun loaded(lists: Int) = waitFor {
        rule.onAllNodesWithText("Bağlı", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size == lists
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    // The window's own work runs on the main looper, which has to be turned for it.
    private fun waitFor(what: () -> Boolean) = rule.waitUntil(20_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        what()
    }
    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val folder = System.getenv("ACCOUNT_SHOTS") ?: return
        repeat(4) { Thread.sleep(300); rule.waitForIdle() }
        rule.runOnUiThread {
            // The window is a dialog of its own: the last window on screen is the one to draw.
            val views = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView ?: rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(views.width, views.height, android.graphics.Bitmap.Config.ARGB_8888)
            views.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun aRemoteStartsOnTheListInUseAndReachesTheButtons() {
        two()
        show(FormFactor.TV)
        loaded(2)
        val first = current().activePlaylistId
        waitFor { focused("home_account_$first") }
        shot("tv")
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        assertTrue(focused("home_account_refresh"))
        press(Key.DirectionDown)
        assertTrue(focused("home_account_add") || focused("home_account_edit"))
        repeat(2) { press(Key.DirectionLeft) }
        press(Key.DirectionCenter)
        assertEquals(true, asked)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(false, asked)
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun allPlaylistsIsOnUntilOneIsPicked() {
        two()
        show(FormFactor.PHONE)
        loaded(2)
        shot("phone")
        rule.onNodeWithTag("home_account_all").performClick()
        waitFor { current().let { it.menu.live.allPlaylists && it.library.allPlaylists } }
        assertTrue(closed)
        val first = current().activePlaylistId
        rule.onNodeWithTag("home_account_$first").performClick()
        waitFor { current().let { !it.menu.live.allPlaylists && !it.library.allPlaylists } }
    }

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun onATablet() {
        two()
        show(FormFactor.TABLET)
        loaded(2)
        shot("tablet")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun manyListsScrollAndTheButtonsStayOnScreen() {
        val first = (1..8).map { list("Liste $it", 20, 10, 5) }.first()
        runBlocking { graph.settings.update { it.copy(activePlaylistId = first) } }
        show(FormFactor.PHONE)
        waitFor { exists("home_account_$first") }
        shot("phone-eight")
        for (tag in listOf("home_account_refresh", "home_account_add", "home_account_edit")) rule.onNodeWithTag(tag).assertIsDisplayed()
    }

    @Test
    fun withNoPlaylistTheFocusIsOnAdd() {
        show(FormFactor.TV)
        waitFor { focused("home_account_add") }
        assertTrue(!exists("home_account_all") && !exists("home_account_refresh"))
    }
}
