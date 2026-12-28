package app.dayiplayer

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.dayiplayer.core.xtream.XtreamCredentials
import app.dayiplayer.data.SyncProgress
import app.dayiplayer.ui.library.LibraryTab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Movies and Series in the TV's side menu: an entry and a page for each, or one entry with a tab for each (the setting). */
@RunWith(AndroidJUnit4::class)
class LibraryMenuTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private lateinit var fixtures: FixtureServer
    private var scenario: ActivityScenario<MainActivity>? = null
    private val graph get() = ApplicationProvider.getApplicationContext<DayiPlayerApp>().graph
    private val ui get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Before
    fun setUp() {
        fixtures = FixtureServer().start()
    }

    @After
    fun tearDown() {
        runBlocking { graph.settings.update { it.copy(library = it.library.copy(together = false)) } }
        LibraryTab.pick(false)
        scenario?.close()
        fixtures.shutdown()
    }

    private fun start(together: Boolean) {
        val id = runBlocking {
            graph.playlists.playlists.first().forEach { graph.playlists.delete(it.id) }
            val id = graph.playlists.addXtream("Fixture Xtream", XtreamCredentials(fixtures.url("/").trimEnd('/'), "u", "p"), preferHls = true)
            graph.playlists.sync(id).first { it is SyncProgress.Done || it is SyncProgress.Failed }
            graph.settings.update { it.copy(activePlaylistId = id, startFullscreen = false, seenVersion = BuildConfig.VERSION_NAME, library = it.library.copy(together = together)) }
            id
        }
        rule.waitUntil(60_000) { runBlocking { graph.library.count(id).first() } == FixtureServer.LIBRARY_COUNT }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(60_000) { exists("guide_screen") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(60_000) { exists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(60_000) { exists("rail_library") }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTagExists(tag)
    private fun focused(tag: String) = runCatching { rule.onNodeWithTag(tag).assertIsFocused() }.isSuccess

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1_000)
        ui.executeShellCommand("mkdir -p /sdcard/dayi-tv").close()
        Thread.sleep(200)
        ui.executeShellCommand("screencap -p /sdcard/dayi-tv/$name.png").close()
        Thread.sleep(1_500)
    }

    @Test
    fun moviesAndSeriesEachHaveTheirOwnEntryAndPage() {
        start(together = false)
        rule.downToRail("rail_series")
        shot("menu_apart")
        Remote.ok()
        rule.waitUntil(60_000) { exists("library_rows") && focused("library_tab_all") }
        assertTrue("on Series", LibraryTab.series)
        assertFalse("no tab for the other", exists("library_tab_movies") || exists("library_tab_series"))
        shot("series_page")

        // Left: the menu beside the groups; Movies there switches the page.
        Remote.left()
        rule.waitUntil(60_000) { exists("library_drawer") }
        rule.waitForIdle()
        rule.onNodeWithTag("rail_library").activate()
        rule.waitUntil(60_000) { !exists("library_drawer") && !LibraryTab.series }
        shot("movies_page")

        // Back: the guide's menu, on the entry of the page just left.
        Remote.back()
        rule.waitUntil(60_000) { exists("guide_rail") && focused("rail_library") }
    }

    @Test
    fun oneEntryWithATabForEachWhenTheSettingIsOn() {
        start(together = true)
        assertFalse(exists("rail_series"))
        rule.downToRail("rail_library")
        shot("menu_together")
        Remote.ok()
        rule.waitUntil(60_000) { exists("library_tab_movies") && focused("library_tab_movies") }
        Remote.right()
        rule.waitForIdle()
        Remote.ok()
        rule.waitUntil(60_000) { LibraryTab.series }
        shot("page_together")
    }
}
