package app.dayiplayer.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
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

/** Content → Playlists: a playlist can be turned off, the one in use too. With SETTINGS_SHOTS set, saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlaylistsPageTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val settings get() = runBlocking { graph.settings.settings.first() }
    private fun playlist(id: Long) = runBlocking { graph.db.playlists().get(id)!! }

    @After
    fun tearDown() {
        SettingsPlace.close()
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    private fun show(device: FormFactor = FormFactor.TV, language: String = "en", theme: AppTheme = AppTheme.LIQUID_GLASS) {
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking {
            for ((id, name) in listOf(1L to "First list", 2L to "Second list")) {
                graph.db.playlists().insert(PlaylistEntity(id = id, name = name, type = PlaylistType.M3U_FILE, lastSyncAt = 1_800_000_000_000))
            }
            graph.settings.update { it.withTheme(theme).copy(language = language, activePlaylistId = 1) }
        }
        SettingsPlace.open(Section.PLAYLISTS)
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(settings)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Settings), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SettingsFrame(s, phone = device == FormFactor.PHONE) }
                }
            }
        }
        rule.waitTurning(5_000) { exists("playlist_more_1") }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /** The switch works in the app's scope: its steps run when the main looper is let run. */
    private fun waitFor(done: () -> Boolean) = rule.waitTurning(5_000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        done()
    }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun turningOffTheListInUseHandsOverToTheOtherOne() {
        show()
        shot("tv-on")
        assertFalse(exists("playlist_enabled_0"))
        click("playlist_more_0")
        click("playlist_more_1")
        shot("tv-open")
        click("playlist_enabled_0")
        waitFor { !playlist(1).enabled && settings.activePlaylistId == 2L }
        // The only list still on has no switch: something must stay on to watch.
        waitFor { !exists("playlist_enabled_1") }
        assertFalse(exists("playlist_refresh_0"))
        assertTrue(exists("playlist_off_0"))
        shot("tv-off")

        click("playlist_enabled_0")
        waitFor { playlist(1).enabled && exists("playlist_enabled_1") }
        assertEquals(2L, settings.activePlaylistId)
    }

    @Test
    fun turkish() {
        show(language = "tr")
        shot("tv")
        click("playlist_more_0")
        shot("tv-open")
    }

    @Test
    fun darkTheme() {
        show(language = "tr", theme = AppTheme.DARK)
        shot("tv-dark")
    }

    @Test
    @Config(application = Application::class, qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tablet() {
        show(FormFactor.TABLET, "tr")
        shot("tablet")
        click("playlist_more_0")
        shot("tablet-open")
    }

    @Test
    @Config(application = Application::class, qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun phone() {
        show(FormFactor.PHONE, "tr")
        shot("phone")
        click("playlist_more_0")
        shot("phone-open")
    }
}
