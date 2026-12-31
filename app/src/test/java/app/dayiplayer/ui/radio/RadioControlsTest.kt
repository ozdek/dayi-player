package app.dayiplayer.ui.radio

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.AppRoot
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.forcedFormFactor
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
import java.io.File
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

/** The Radio page's Previous, Pause, Stop and Next station buttons. SETTINGS_SHOTS saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class RadioControlsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val language = System.getenv("SHOTS_LANGUAGE") ?: "en"

    @After
    fun tearDown() {
        forcedFormFactor = null
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    private fun show(device: FormFactor) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(
                PlaylistEntity(name = "Example", type = PlaylistType.M3U_URL, lastSyncAt = System.currentTimeMillis()),
            )
            graph.db.channels().insertAll(
                listOf("One", "Two").mapIndexed { i, n ->
                    ChannelEntity(
                        playlistId = pid, stableKey = n, number = i + 1, name = "Radio $n", groupName = "Radio", logoUrl = null,
                        streamUrl = "http://127.0.0.1:1/$n.mp3", tvgId = null, tvgName = null, userAgent = null, referrer = null,
                        epgRef = null, logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1,
                    )
                },
            )
            // With the radio's background video off the visualiser draws every frame and the test never goes idle.
            graph.settings.update { it.copy(radioBackgroundVideo = true, activePlaylistId = pid, language = language, seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) { CompositionLocalProvider(LocalGraph provides graph) { AppRoot() } }
        }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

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

    private fun press(tag: String) {
        rule.onNodeWithTag(tag).assertIsDisplayed().performClick()
        rule.waitForIdle()
    }

    private fun playing() = graph.player.current.value?.name

    /** [card]: a phone's small player, where Stop is in its full screen. */
    private fun theButtonsWork(shotName: String, card: Boolean = false) {
        rule.waitTurning(15_000) { rule.onAllNodesWithText("Radio One").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Radio One")[0].performClick()
        rule.waitTurning(10_000) { exists("radio_next") }
        shot(shotName)
        press("radio_next")
        assertEquals("Radio Two", playing())
        press("radio_next") // round to the first again
        assertEquals("Radio One", playing())
        press("radio_previous") // round to the last
        assertEquals("Radio Two", playing())
        press("radio_previous")
        assertEquals("Radio One", playing())
        if (card) {
            press("radio_full")
            shot("$shotName-full")
        }
        press("radio_stop")
        assertEquals(null, playing())
        press("radio_play_pause") // the stopped station comes back
        assertEquals("Radio One", playing())
        if (card) {
            press("radio_full_exit")
            assertTrue(exists("radio_card"))
        }
    }

    @Test
    fun aPhoneHasTheTransportButtons() {
        show(FormFactor.PHONE)
        rule.waitTurning(15_000) { exists("tab_radio") }
        rule.onNodeWithTag("tab_radio").performScrollTo().performClick()
        theButtonsWork("radio-phone", card = true)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletHasTheTransportButtons() {
        show(FormFactor.TABLET)
        rule.waitTurning(15_000) { exists("tab_radio") }
        rule.onNodeWithTag("tab_radio").performScrollTo().performClick()
        theButtonsWork("radio-tablet")
    }
}
