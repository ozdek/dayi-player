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
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

/** The Movies page's banner turns by the viewer's hand; back from its first title are the groups. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HeroPagingTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private lateinit var nav: Navigator

    @After
    fun tearDown() { LibraryTab.pick(false) }

    private fun show(device: FormFactor, more: suspend (Long) -> Unit = {}) {
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        nav = Navigator(Screen.Library)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.XTREAM, xtreamServer = "http://example.invalid", xtreamUser = "u", xtreamPass = "p", lastSyncAt = System.currentTimeMillis()))
            graph.db.vod().upsertMoviesBlocking(List(3) { i -> MovieEntity(pid, i.toLong(), "Film $i", "Action", null, null, "mp4", 100_000L - i, i, 1) })
            more(pid)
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
        // The page puts the focus on its tabs by itself, a few frames in: later than a test's own request, it would take it back.
        if (device == FormFactor.TV) waitFor { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Focused) == true
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000, what)
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    private fun heroNames(title: String) = rule.onAllNodes(hasText(title) and hasAnyAncestor(hasTestTag("library_hero"))).fetchSemanticsNodes().isNotEmpty()

    /** The buttons open the title the banner shows now, not the one it showed first. */
    @Test
    fun theButtonsFollowTheTitleShown() {
        show(FormFactor.TV)
        waitFor { heroNames("Film 0") }
        rule.onNodeWithTag("hero_info").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionRight)
        waitFor { heroNames("Film 1") }
        rule.onNodeWithTag("hero_info").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1L, (nav.current as Screen.MovieDetails).streamId)
        nav.back()
    }

    @Test
    fun watchNowPlaysTheTitleShown() {
        show(FormFactor.TV)
        waitFor { heroNames("Film 0") }
        rule.onNodeWithTag("hero_info").performSemanticsAction(SemanticsActions.RequestFocus)
        press(Key.DirectionRight)
        waitFor { heroNames("Film 1") }
        rule.onNodeWithTag("hero_play").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { nav.current is Screen.VodPlayer }
        assertEquals("Film 1", (nav.current as Screen.VodPlayer).item.title)
    }

    /** The banner follows a Continue watching card as it does a poster: a film's, and a series' for its episode. */
    @Test
    fun theBannerFollowsContinueWatching() {
        show(FormFactor.TV) { pid ->
            // Far down the recent titles: the banner never turns to these by itself.
            graph.db.vod().upsertMoviesBlocking(listOf(MovieEntity(pid, 50, "Old film", "Action", null, null, "mp4", 1L, 50, 1)))
            graph.db.vod().upsertMoviesBlocking(List(8) { i -> MovieEntity(pid, 10L + i, "New $i", "Action", null, null, "mp4", 90_000L - i, 10 + i, 1) })
            graph.db.vod().upsertSeriesBlocking(listOf(SeriesEntity(pid, 7, "Old show", "Drama", null, null, null, null, null, 0, 1)))
            graph.db.vod().saveProgress(WatchProgressEntity(pid, "movie:50", "Old film", null, 1_000, 5_000, System.currentTimeMillis()))
            graph.db.vod().saveProgress(WatchProgressEntity(pid, "episode:9", "Old show · S1 E1", null, 1_000, 5_000, System.currentTimeMillis(), 7))
        }
        waitFor { exists("library_resume_0") && exists("hero_play") }
        assertTrue(!heroNames("Old film"))
        rule.onNodeWithTag("library_resume_0").performSemanticsAction(SemanticsActions.RequestFocus)
        waitFor { heroNames("Old film") }
        LibraryTab.pick(true)
        // The series' card itself: the Movies tab, still on the screen for a moment, has a library_resume_0 too.
        waitFor { rule.onAllNodes(hasTestTag("library_resume_0") and (hasText("Old show", substring = true) or hasAnyDescendant(hasText("Old show", substring = true)))).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("library_resume_0").performSemanticsAction(SemanticsActions.RequestFocus)
        waitFor { heroNames("Old show") }
    }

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
    fun aPhoneHasNoBannerAndASwipeOpensTheGroups() {
        show(FormFactor.PHONE)
        waitFor { exists("library_rows") }
        assertTrue(!exists("library_hero"))
        rule.onNodeWithTag("library_screen").performTouchInput { swipeRight() }
        waitFor { exists("library_drawer") }
    }
}
