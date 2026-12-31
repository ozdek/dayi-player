package app.dayiplayer.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Follows
import app.dayiplayer.data.MenuSections
import app.dayiplayer.data.PlaylistRepository
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.FontSize
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.update.WhatsNew
import app.dayiplayer.ui.components.UpdatePrompt
import app.dayiplayer.ui.theme.DayiPlayerTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The first screen's demo, "Notify me" on a series, the "What's new" window and upright fullscreen, on a TV and on a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class NewFeaturesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val language = System.getenv("SHOTS_LANGUAGE") ?: "en"

    @After
    fun tearDown() {
        forcedFormFactor = null
        UpdatePrompt.whatsNew = emptyList()
        UpdatePrompt.telegramInvite = false
        app.dayiplayer.ui.library.LibraryTab.pick(false)
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    private fun show(device: FormFactor, playlist: Boolean = true, seen: String = app.dayiplayer.BuildConfig.VERSION_NAME) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking(Dispatchers.IO) {
            if (playlist) {
                val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.XTREAM, lastSyncAt = System.currentTimeMillis()))
                graph.db.channels().insertAll(listOf(ChannelEntity(playlistId = pid, stableKey = "one", number = 1, name = "Channel One", groupName = null, logoUrl = null, streamUrl = "http://example.invalid/1", tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = "1:one", logoFallback = null, catchupDays = null, sortIndex = 0, syncStamp = 0)))
                graph.db.vod().upsertSeriesBlocking(List(3) { SeriesEntity(pid, it + 1L, "Show ${it + 1}", "Drama", null, null, null, "Drama", null, it, 1) })
                graph.settings.update { it.copy(activePlaylistId = pid) }
            }
            graph.settings.update { it.copy(language = language, seenVersion = seen) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent { DayiPlayerTheme(s) { CompositionLocalProvider(LocalGraph provides graph) { AppRoot() } } }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    /** The settings as AppRoot reads them. The app saves on the main thread, which is this one: let it run. */
    private fun settings(): app.dayiplayer.data.AppSettings {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        return graph.settings.latest
    }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        Thread.sleep(1500)
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun theDemoLoads(device: FormFactor, name: String) {
        show(device, playlist = false)
        rule.waitTurning(15_000) { exists("welcome_demo") }
        shot("welcome-$name")
        rule.onNodeWithTag("welcome_demo").performScrollTo().performClick()
        rule.waitTurning(20_000) {
            runBlocking(Dispatchers.IO) { graph.db.playlists().all().singleOrNull()?.lastSyncAt != null }
        }
        val demo = runBlocking(Dispatchers.IO) { graph.db.playlists().all().single() }
        assertEquals(PlaylistRepository.DEMO_URI, demo.url)
        assertEquals(5, runBlocking(Dispatchers.IO) { graph.db.channels().count(demo.id) })
        assertEquals("pressed twice, still one", demo.id, runBlocking(Dispatchers.IO) { graph.playlists.addDemo("Demo") })
    }

    @Test
    fun theDemoLoadsOnAPhone() = theDemoLoads(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun theDemoLoadsOnATv() = theDemoLoads(FormFactor.TV, "tv")

    private fun aSeriesIsFollowed(device: FormFactor, name: String) {
        show(device)
        rule.waitTurning(15_000) { settings().activePlaylistId != null }
        graph.openTitle.value = settings().activePlaylistId!! to "series:1"
        rule.waitTurning(15_000) { exists("details_notify") }
        rule.onNodeWithTag("details_notify").performScrollTo().performClick()
        rule.waitTurning(10_000) { settings().menu.followedSeries != null }
        val pid = settings().activePlaylistId!!
        assertTrue(Follows.following(settings(), pid, 1))
        shot("notify-$name")
        rule.onNodeWithTag("details_notify").performClick()
        rule.waitTurning(10_000) { !Follows.following(settings(), pid, 1) }
    }

    @Test
    fun aSeriesIsFollowedOnAPhone() = aSeriesIsFollowed(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun aSeriesIsFollowedOnATv() = aSeriesIsFollowed(FormFactor.TV, "tv")

    private fun theWindowShowsAndTurnsOff(device: FormFactor, name: String) {
        show(device)
        rule.waitForIdle()
        val items = WhatsNew.items(File("src/main/assets/${WhatsNew.ASSET}").readText(), "0.9.83")
        rule.runOnIdle { UpdatePrompt.whatsNew = items }
        rule.waitTurning(10_000) { exists("whats_new_ok") }
        shot("whatsnew-$name")
        rule.onNodeWithTag("whats_new_ok").performClick()
        rule.waitTurning(10_000) { !exists("whats_new") }
        assertTrue("OK keeps it for the next version", settings().menu.whatsNew)
        rule.runOnIdle { UpdatePrompt.whatsNew = items }
        rule.waitTurning(10_000) { exists("whats_new_off") }
        rule.onNodeWithTag("whats_new_off").performClick()
        rule.waitTurning(10_000) { !settings().menu.whatsNew }
        assertFalse(exists("whats_new"))
    }

    @Test
    fun theWindowShowsAndTurnsOffOnAPhone() = theWindowShowsAndTurnsOff(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun theWindowShowsAndTurnsOffOnATv() = theWindowShowsAndTurnsOff(FormFactor.TV, "tv")

    /** A long list at the largest text size: the buttons keep their full height, the list scrolls instead (they were cut off on TVs). */
    private fun theButtonsAreNotSquashed(device: FormFactor, name: String) {
        show(device)
        runBlocking(Dispatchers.IO) { graph.settings.update { it.copy(fontSize = FontSize.LARGEST) } }
        rule.waitForIdle()
        fun heights() = listOf("whats_new_ok", "whats_new_off").map { rule.onNodeWithTag(it).fetchSemanticsNode().size.height }
        rule.runOnIdle { UpdatePrompt.whatsNew = listOf(WhatsNew.Item("Fixes", "")) }
        rule.waitTurning(10_000) { exists("whats_new_ok") }
        val free = heights()
        rule.runOnIdle { UpdatePrompt.whatsNew = emptyList() }
        rule.waitTurning(10_000) { !exists("whats_new") }
        val json = File("src/main/assets/${WhatsNew.ASSET}").readText()
        rule.runOnIdle { UpdatePrompt.whatsNew = WhatsNew.items(json, "0.9.87.1") }
        rule.waitTurning(10_000) { exists("whats_new_ok") }
        shot("whatsnew-long-$name")
        assertEquals(free, heights())
    }

    @Test
    fun theWindowsButtonsStayWholeOnAPhone() = theButtonsAreNotSquashed(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun theWindowsButtonsStayWholeOnATv() = theButtonsAreNotSquashed(FormFactor.TV, "tv")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun theWindowsButtonsStayWholeOnATablet() = theButtonsAreNotSquashed(FormFactor.TABLET, "tablet")
}
