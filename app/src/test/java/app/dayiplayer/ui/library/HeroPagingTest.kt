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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Movies page's banner turns by the viewer's hand; back from its first title are the groups. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HeroPagingTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }

    @After
    fun tearDown() { LibraryTab.pick(false) }

    private fun show(device: FormFactor) {
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        val nav = Navigator(Screen.Library)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.XTREAM, xtreamServer = "http://example.invalid", xtreamUser = "u", xtreamPass = "p", lastSyncAt = System.currentTimeMillis()))
            graph.db.vod().upsertMoviesBlocking(List(3) { i -> MovieEntity(pid, i.toLong(), "Film $i", "Action", null, null, "mp4", 100_000L - i, i, 1) })
            // Without animations the banner does not turn by itself: its 8 s could pass between two presses on a slow machine.
            graph.settings.update { it.copy(activePlaylistId = pid, animations = false) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val settings by graph.settings.settings.collectAsStateWithLifecycle(s)
            DayiPlayerTheme(settings) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { LibraryScreen() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Focused) == true
    private fun waitFor(what: () -> Boolean) = rule.waitUntil(10_000, what)
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    @Test
    fun aRemoteTurnsTheBanner() {
        show(FormFactor.TV)
        waitFor { exists("hero_play") && exists("hero_dot_on_0") }
        rule.onNodeWithTag("hero_play").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        waitFor { focused("hero_info") && exists("hero_dot_on_1") }
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        waitFor { focused("hero_play") && exists("hero_dot_on_0") }
        assertTrue(!exists("library_drawer"))
        press(Key.DirectionLeft)
        waitFor { exists("library_drawer") }
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun aSwipeTurnsTheBannerOnAPhone() {
        show(FormFactor.PHONE)
        waitFor { exists("hero_dot_on_0") }
        rule.onNodeWithTag("library_hero").performTouchInput { swipeLeft() }
        waitFor { exists("hero_dot_on_1") }
        rule.onNodeWithTag("library_hero").performTouchInput { swipeRight() }
        waitFor { exists("hero_dot_on_0") }
        rule.onNodeWithTag("library_hero").performTouchInput { swipeRight() }
        waitFor { exists("library_drawer") }
    }
}
