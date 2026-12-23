package app.dayiplayer.ui.phone

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.AppRoot
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.forcedFormFactor
import app.dayiplayer.ui.theme.DayiPlayerTheme
import java.io.File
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

/** The whole app on phones and tablets: the menu stays at the foot of every screen. SETTINGS_SHOTS saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class BottomMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val language = System.getenv("SHOTS_LANGUAGE") ?: "en"

    @After
    fun tearDown() {
        forcedFormFactor = null
        PhoneHomeView.current = PhoneView.CHANNELS
        app.dayiplayer.ui.library.LibraryTab.pick(false)
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    private fun show(device: FormFactor) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(
                PlaylistEntity(name = "Example", type = PlaylistType.XTREAM, lastSyncAt = System.currentTimeMillis()),
            )
            graph.db.vod().upsertMoviesBlocking(List(12) { MovieEntity(pid, it + 1L, "Film ${it + 1}", "Drama", null, null, "mp4", null, it, 1) })
            graph.db.vod().upsertSeriesBlocking(List(6) { SeriesEntity(pid, it + 1L, "Show ${it + 1}", "Drama", null, null, null, listOf("Drama, Crime", "Comedy")[it % 2], null, it, 1) })
            graph.settings.update { it.copy(activePlaylistId = pid, language = language, seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) { CompositionLocalProvider(LocalGraph provides graph) { AppRoot() } }
        }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun tab(tag: String) {
        rule.waitUntil(15_000) { exists(tag) }
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue("menu after $tag", exists("phone_bottom_bar"))
    }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        Thread.sleep(1500) // lists and posters arrive from the database
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun everyTab(prefix: String) {
        for (name in listOf("tab_series", "tab_library", "tab_home", "tab_radio", "tab_search", "tab_settings", "tab_guide")) {
            tab(name)
            shot("$prefix-${name.removePrefix("tab_")}")
        }
    }

    @Test
    fun aPhoneKeepsTheMenuOnEveryScreen() {
        show(FormFactor.PHONE)
        everyTab("menu-phone")
        tab("tab_live")
    }

    @Test
    fun thePagesUnderTheTabsKeepTheMenu() {
        show(FormFactor.PHONE)
        tab("tab_settings")
        rule.onNodeWithTag("section_theme").performScrollTo().performClick()
        rule.waitForIdle()
        shot("menu-phone-settings-page")
        assertTrue(exists("phone_bottom_bar"))
        tab("tab_settings") // the lit tab goes back to the categories
        rule.onNodeWithTag("section_theme").assertExists()
        tab("tab_library")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Film 1").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Film 1")[0].performClick()
        rule.waitForIdle()
        shot("menu-phone-movie")
        assertTrue(exists("phone_bottom_bar"))
    }

    private fun aGenreOnTheSeriesPageShowsItsSeries(prefix: String) {
        tab("tab_series")
        rule.waitUntil(10_000) { exists("library_genre_Comedy") }
        shot("genres-$prefix")
        rule.onNodeWithTag("library_genre_Comedy").performClick()
        rule.waitUntil(10_000) { exists("library_all_screen") && rule.onAllNodesWithText("Show 2").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText("Show 1").fetchSemanticsNodes().isEmpty())
        assertTrue(exists("phone_bottom_bar"))
        shot("genres-$prefix-picked")
    }

    @Test
    fun aPhoneShowsTheGenresOnTheSeriesPage() {
        show(FormFactor.PHONE)
        aGenreOnTheSeriesPageShowsItsSeries("phone")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletShowsTheGenresOnTheSeriesPage() {
        show(FormFactor.TABLET)
        aGenreOnTheSeriesPageShowsItsSeries("tablet-upright")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletHeldSidewaysShowsTheGenresOnTheSeriesPage() {
        show(FormFactor.TABLET)
        aGenreOnTheSeriesPageShowsItsSeries("tablet")
    }

    @Test
    fun theRadiosFullScreenHasNoMenu() {
        show(FormFactor.PHONE)
        tab("tab_radio")
        rule.onNodeWithText("Full screen", substring = true).performClick()
        rule.waitForIdle()
        assertTrue(!exists("phone_bottom_bar"))
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletKeepsTheMenuOnEveryScreen() {
        show(FormFactor.TABLET)
        everyTab("menu-tablet-upright")
        tab("tab_live")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletHeldSidewaysKeepsTheMenuOnEveryScreen() {
        show(FormFactor.TABLET)
        everyTab("menu-tablet")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvHasNoBottomMenu() {
        show(FormFactor.TV)
        rule.waitForIdle()
        Thread.sleep(1000)
        rule.waitForIdle()
        assertTrue(!exists("phone_bottom_bar"))
    }
}
