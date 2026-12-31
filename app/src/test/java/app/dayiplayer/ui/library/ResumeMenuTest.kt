package app.dayiplayer.ui.library

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.home.HomeScreen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Continue watching card's menu: on TV, phone and tablet, from the home page and from Movies. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
class ResumeMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private lateinit var nav: Navigator
    private var pid = 0L

    private fun picture(): String {
        val b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        Canvas(b).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 640f, 360f, 0xFF2B5876.toInt(), 0xFFE0A458.toInt(), Shader.TileMode.CLAMP) })
        val file = File.createTempFile("poster", ".png")
        file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "file://${file.absolutePath}"
    }

    private fun show(start: Screen, device: FormFactor) {
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        nav = Navigator(start)
        val poster = picture()
        runBlocking(Dispatchers.IO) {
            pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.XTREAM, xtreamServer = "http://example.invalid", xtreamUser = "u", xtreamPass = "p", lastSyncAt = System.currentTimeMillis()))
            graph.db.vod().upsertMoviesBlocking(List(3) { i -> MovieEntity(pid, i.toLong(), "Film $i", "Action", poster, null, "mp4", 100L - i, i, 1) })
            graph.db.vod().saveProgress(WatchProgressEntity(pid, "movie:1", "Film 1", poster, 1_200_000, 3_720_000, System.currentTimeMillis()))
            graph.settings.update { it.copy(activePlaylistId = pid) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        when (nav.current) {
                            Screen.Home -> HomeScreen()
                            Screen.Library -> LibraryScreen()
                            else -> Unit
                        }
                    }
                }
            }
        }
        rule.waitTurning(20_000) { exists("library_resume_0") }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun progress() = runBlocking(Dispatchers.IO) { graph.db.vod().progress(pid, "movie:1") }

    private fun hold(touch: Boolean) {
        val card = rule.onNodeWithTag("library_resume_0")
        runCatching { card.performScrollTo() }
        if (touch) card.performTouchInput { longClick() } else card.performSemanticsAction(SemanticsActions.OnLongClick)
        rule.waitTurning(10_000) { exists("library_resume_menu") }
    }

    private fun press(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitTurning(10_000) { !exists("library_resume_menu") }
    }

    private fun shot(name: String) {
        val dir = System.getenv("SETTINGS_SHOTS") ?: return
        Thread.sleep(1_000)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val page = rule.activity.window.decorView
        val b = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread {
            val canvas = Canvas(b)
            page.draw(canvas)
            org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView.draw(canvas)
        }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun allFour() = listOf("details", "start", "watched", "remove").forEach { rule.onNodeWithTag("resume_menu_$it").assertExists() }

    @Test
    fun tvHomeOpensWithDetailsFocused() {
        show(Screen.Home, FormFactor.TV)
        hold(touch = false)
        allFour()
        rule.waitTurning(5_000) { runCatching { rule.onNodeWithTag("resume_menu_details").assertIsFocused() }.isSuccess }
        shot("tv")
        press("resume_menu_details")
        assertEquals(Screen.MovieDetails(pid, 1), nav.current)
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xxhdpi")
    fun phoneHomeLongPressRemoves() {
        show(Screen.Home, FormFactor.PHONE)
        hold(touch = true)
        allFour()
        shot("phone")
        press("resume_menu_remove")
        rule.waitTurning(10_000) { !exists("library_resume_0") }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletHomeMarksWatched() {
        show(Screen.Home, FormFactor.TABLET)
        hold(touch = true)
        allFour()
        shot("tablet")
        press("resume_menu_watched")
        rule.waitTurning(10_000) { progress()?.finished == true && !exists("library_resume_0") }
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xxhdpi")
    fun phoneMoviesStartsFromTheBeginning() {
        show(Screen.Library, FormFactor.PHONE)
        hold(touch = true)
        allFour()
        press("resume_menu_start")
        rule.waitTurning(10_000) { nav.current is Screen.VodPlayer }
        assertEquals(0L, (nav.current as Screen.VodPlayer).item.startAtMs)
    }
}
