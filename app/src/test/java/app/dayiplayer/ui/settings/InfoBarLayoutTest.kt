package app.dayiplayer.ui.settings

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.DetailsPlace
import app.dayiplayer.data.InfoBarDetail
import app.dayiplayer.data.InfoBarLine
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.NumberPlace
import app.dayiplayer.data.ProgressPlace
import app.dayiplayer.data.SidePlace
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import java.io.File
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

/** The info bar's order and places. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class InfoBarLayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val prefs get() = runBlocking { graph.settings.settings.first() }.infoBar

    private fun show(device: FormFactor) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(if (device == FormFactor.TV) InputMode.Keyboard else InputMode.Touch) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.InfoBarLayout), LocalFormFactor provides device) {
                    InfoBarLayoutScreen()
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(tag: String, scroll: Boolean = false) {
        val node = rule.onNodeWithTag(tag)
        if (scroll) node.performScrollTo()
        val before = prefs
        node.performSemanticsAction(SemanticsActions.OnClick)
        // The settings are written off the main thread.
        rule.waitUntil(5_000) { prefs != before }
        rule.waitForIdle()
    }

    private fun picture(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(folder, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theLayoutSurvivesBeingStored() {
        val changed = InfoBarPrefs(showSource = true, order = listOf(InfoBarLine.NOW, InfoBarLine.NAME), logo = SidePlace.OFF, progress = ProgressPlace.TOP, detailOrder = listOf(InfoBarDetail.AUDIO, InfoBarDetail.VIDEO))
        assertEquals(changed, InfoBarPrefs.decode(changed.encodeLayout(), true))
        assertEquals(InfoBarPrefs(), InfoBarPrefs.decode(null, false))
        assertEquals(listOf(InfoBarLine.NOW, InfoBarLine.NAME, InfoBarLine.SOURCE, InfoBarLine.DETAILS, InfoBarLine.NEXT), changed.lines())
        assertEquals(listOf(InfoBarDetail.AUDIO, InfoBarDetail.VIDEO, InfoBarDetail.RESOLUTION, InfoBarDetail.FPS), changed.details())
    }

    @Test
    fun thePlacesAreChangedAndPutBackOnTv() {
        show(FormFactor.TV)
        picture("infobar-tv-default")
        press("infobar_logo")
        press("infobar_number")
        press("infobar_details", scroll = true)
        press("infobar_progress", scroll = true)
        assertEquals(SidePlace.RIGHT, prefs.logo)
        assertEquals(NumberPlace.AFTER, prefs.number)
        assertEquals(DetailsPlace.LINE, prefs.details)
        assertEquals(ProgressPlace.TOP, prefs.progress)
        picture("infobar-tv-changed")
        // Pick up the resolution, send it to the end, put it down.
        val first = rule.onNode(hasTestTag("reorder_0") and hasAnyAncestor(hasTestTag("infobar_detail_order")))
        first.performScrollTo()
        first.requestFocus()
        first.performKeyInput { pressKey(Key.DirectionCenter) }
        first.performKeyInput { pressKey(Key.DirectionRight) }
        rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitUntil(5_000) { prefs.detailOrder.lastOrNull() == InfoBarDetail.RESOLUTION }
        picture("infobar-tv-details")
        press("infobar_reset")
        assertEquals(InfoBarPrefs(), prefs)
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun aPhoneHasTheSameScreen() {
        show(FormFactor.PHONE)
        picture("infobar-phone")
        // An upright phone shows the video and sound details too.
        rule.onNodeWithTag("stream_badges", useUnmergedTree = true).assertExists()
        press("infobar_logo", scroll = true)
        assertEquals(SidePlace.RIGHT, prefs.logo)
    }

    @Test
    @Config(qualifiers = "w800dp-h1100dp-port-xhdpi")
    fun aTabletHasTheSameScreen() {
        show(FormFactor.PHONE)
        picture("infobar-tablet")
    }
}
