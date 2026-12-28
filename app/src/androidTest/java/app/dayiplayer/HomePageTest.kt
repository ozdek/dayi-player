package app.dayiplayer

import android.app.UiAutomation
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.dayiplayer.data.Category
import app.dayiplayer.data.SyncProgress
import app.dayiplayer.data.record.Recordings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The live TV home page, record by keyword, and a channel's HD, FHD and 4K copies as one, on a TV remote (and the home page on a phone: -e phone true). */
@RunWith(AndroidJUnit4::class)
class HomePageTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private lateinit var fixtures: FixtureServer
    private var scenario: ActivityScenario<MainActivity>? = null
    private val context get() = ApplicationProvider.getApplicationContext<DayiPlayerApp>()
    private val graph get() = context.graph
    private val ui get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @Before
    fun setUp() {
        fixtures = FixtureServer().start()
        runBlocking { graph.playlists.playlists.first().forEach { graph.playlists.delete(it.id) } } // the home page has every playlist's favourites
    }

    @After
    fun tearDown() {
        runBlocking {
            graph.db.recordings().observeAll().first().forEach { Recordings.delete(context, it.id) }
            graph.settings.update { it.copy(startOnHome = false, mergeQualities = false, recordKeywords = emptySet(), showHome = true) }
        }
        ui.setRotation(UiAutomation.ROTATION_UNFREEZE)
        scenario?.close()
        fixtures.shutdown()
    }

    private fun seed(list: String = "/list.m3u", favorites: Int = 3): Long = runBlocking {
        val id = graph.playlists.addM3uUrl("Fixture", fixtures.url(list), null, null)
        graph.playlists.sync(id).first { it is SyncProgress.Done || it is SyncProgress.Failed }
        val channels = graph.channels.list(id, Category.All)
        channels.take(favorites).forEach { graph.channels.toggleFavorite(id, it.stableKey) }
        channels.drop(3).take(2).forEach { graph.channels.recordWatch(id, it.stableKey, 60) }
        graph.settings.update { it.copy(activePlaylistId = id, startFullscreen = false, seenVersion = BuildConfig.VERSION_NAME) }
        id
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1_000)
        ui.executeShellCommand("mkdir -p /sdcard/dayi-tv").close()
        Thread.sleep(200)
        ui.executeShellCommand("screencap -p /sdcard/dayi-tv/$name.png").close()
        Thread.sleep(1_500)
    }

    private fun focused(tag: String) = runCatching { rule.onNodeWithTag(tag).assertIsFocused() }.isSuccess
    private fun exists(tag: String) = rule.onAllNodesWithTagExists(tag)

    @Test
    fun theHomePagePlaysWhatIsOnAndOffersWhatComes() {
        seed()
        runBlocking { graph.settings.update { it.copy(startOnHome = true) } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(60_000) { focused("tab_home") && exists("home_favorites_0") }
        Remote.down()
        rule.waitUntil(60_000) { focused("home_favorites_0") }
        assertTrue("watched last", exists("home_recent_0"))
        shot("home")

        // Down to what starts soon: OK offers the reminder, Back returns to the card.
        repeat(6) { if (!focused("home_soon_0")) { Remote.down(); rule.waitForIdle() } }
        assertTrue(focused("home_soon_0"))
        shot("home_soon")
        Remote.ok()
        rule.waitUntil(60_000) { exists("upcoming_choices") }
        shot("home_upcoming")
        Remote.back()
        rule.waitUntil(60_000) { !exists("upcoming_choices") && focused("home_soon_0") }

        repeat(6) { if (!focused("home_favorites_0")) { Remote.up(); rule.waitForIdle() } }
        Remote.ok()
        rule.waitUntil(60_000) { exists("player_screen") && graph.player.current.value?.name == "Aurora News" }
    }

    @Test
    fun backOnTheHomePageAsksToExitAndTheGuideMenuLeadsBackToIt() {
        seed(favorites = 0)
        runBlocking { graph.settings.update { it.copy(startOnHome = true) } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(60_000) { focused("tab_home") && exists("home_recent_0") }
        Remote.back() // the side menu
        rule.waitUntil(60_000) { focused("rail_home") }
        Remote.back() // asks to exit
        rule.waitUntil(60_000) { exists("home_exit") }
        Remote.back() // no: the page again
        rule.waitUntil(60_000) { !exists("home_exit") && focused("tab_home") }
        rule.onNodeWithTag("tab_guide").activate()
        rule.waitUntil(60_000) { exists("guide_screen") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(60_000) { exists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(60_000) { exists("guide_rail") && focused("rail_tv") }
        Remote.up()
        rule.waitUntil(60_000) { focused("rail_home") }
        shot("home_menu")
        Remote.ok()
        rule.waitUntil(60_000) { focused("tab_home") && exists("home_recent_0") }
    }

    @Test
    fun recordByKeywordShowsWhatItFindsThenBooksIt() {
        seed()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(60_000) { exists("guide_screen") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(60_000) { exists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(60_000) { exists("rail_recordings") }
        rule.onNodeWithTag("rail_recordings").activate()
        rule.waitUntil(60_000) { exists("record_keyword_add") }
        rule.onNodeWithTag("record_keyword_add").activate()
        rule.waitUntil(60_000) { exists("record_keyword_dialog_field") }
        rule.onNode(isFocused()).assertExists()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextReplacement("aurora show")
        shot("keyword_words")
        rule.onNodeWithTag("record_keyword_dialog_save").activate()
        rule.waitUntil(60_000) { rule.textExists("In the next two days: ") }
        shot("keyword_found")
        Remote.ok()
        rule.waitUntil(60_000) { runBlocking { graph.db.recordings().listActive() }.isNotEmpty() }
        rule.waitUntil(60_000) { exists("record_keyword_0") }
        shot("keyword_booked")
        assertTrue("the focus stays off the new recordings' Cancel", focused("record_keyword_add"))
        assertTrue(runBlocking { graph.db.recordings().listActive() }.all { it.channelName == "Aurora News" })

        rule.onNodeWithTag("record_keyword_0").activate()
        rule.waitUntil(60_000) { exists("record_keyword_rule") }
        Remote.ok() // Stop recording these
        rule.waitUntil(60_000) { graph.settings.latest.recordKeywords.isEmpty() && !exists("record_keyword_0") }
        assertTrue("what was booked stays", runBlocking { graph.db.recordings().listActive() }.isNotEmpty())
    }

    @Test
    fun copiesOfAChannelShowAsOneAndPlayTheBest() {
        val id = seed("/copies.m3u", favorites = 0)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(60_000) { exists("guide_screen") && rule.textExists("TR: Aurora News HD") }
        shot("copies_off")
        runBlocking { graph.settings.update { it.copy(mergeQualities = true) } }
        rule.waitUntil(60_000) { rule.textExists("TR: Aurora News 4K") && !rule.textExists("TR: Aurora News HD") && !rule.textExists("TR: Aurora News FHD") }
        assertTrue(rule.textExists("TR: Beacon HD"))
        shot("copies_on")
        val best = runBlocking { graph.channels.first(id, Category.All) }!!
        assertEquals("TR: Aurora News 4K", best.name)
        assertEquals(listOf("TR: Aurora News FHD", "TR: Aurora News HD"), runBlocking { graph.channels.siblingSources(best) }.map { it.channel.name })
    }

    @Test
    fun theHomePageOnAPhone() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("phone") == "true")
        seed()
        ui.setRotation(UiAutomation.ROTATION_FREEZE_0)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(60_000) { exists("tab_home") }
        rule.onNodeWithTag("tab_home").activate()
        rule.waitUntil(60_000) { exists("home_favorites_0") }
        shot("phone_home")
        rule.onNodeWithTag("home_favorites_1").activate()
        rule.waitUntil(60_000) { graph.player.current.value?.name == "Beacon Sports" && !exists("home_screen") }
    }
}
