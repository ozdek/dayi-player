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
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarDetail
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.VodLayouts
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
import org.junit.Assert.assertTrue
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

    private fun rowTagOf(element: InfoBarElement) = "infobar_${element.name.lowercase()}"

    private fun tap(tag: String) {
        val node = rule.onNodeWithTag(tag)
        // The ready layouts and the rows are in the scrolling list; the dialog's choices are not.
        runCatching { node.performScrollTo() }
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    /** A tap that changes a setting: they are written off the main thread. */
    private fun press(tag: String) {
        val before = runBlocking { graph.settings.settings.first() }
        tap(tag)
        rule.waitUntil(5_000) { runBlocking { graph.settings.settings.first() } != before }
        rule.waitForIdle()
    }

    private fun place(element: InfoBarElement) = prefs.item(element).place

    /** OK on the control that has the remote's focus. */
    private fun key(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focused(tag: String) {
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag(tag).assertIsFocused() }.isSuccess }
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
        val changed = InfoBarPrefs(showSource = true, items = InfoBarPrefs.TWO_LINES)
            .moved(InfoBarElement.NEXT, InfoBarPlace.LINE3).aligned(InfoBarElement.NEXT, InfoBarAlign.MIDDLE)
        assertEquals(changed.layout(), InfoBarPrefs.decode(changed.encodeLayout(), true).layout())
        assertEquals(InfoBarPrefs(), InfoBarPrefs.decode(null, false))
        assertEquals(InfoBarElement.entries.size, changed.layout().map { it.element }.toSet().size)
        // Ready layouts put every element somewhere.
        listOf(InfoBarPrefs.DEFAULT, InfoBarPrefs.TWO_LINES, InfoBarPrefs.THREE_LINES).forEach { layout ->
            assertEquals(InfoBarElement.entries.size, layout.map { it.element }.toSet().size)
            layout.forEach { assertTrue("${it.element} ${it.place}", it.place in it.element.places) }
        }
    }

    @Test
    fun theOrderStoredByTheLastReleaseIsKept() {
        // What 0.9.85.1 wrote: the programme first, the logo on the right, no clock, the details on a line of their own.
        val old = InfoBarPrefs.decode("order=NOW,NAME,SOURCE,DETAILS,NEXT;logo=RIGHT;clock=OFF;number=AFTER;live=NAME;details=LINE;progress=TOP;detailOrder=AUDIO,VIDEO,RESOLUTION,FPS", true)
        fun at(element: InfoBarElement) = old.item(element).place
        assertEquals(InfoBarPlace.LINE1, at(InfoBarElement.NOW))
        assertEquals(InfoBarPlace.LINE2, at(InfoBarElement.NAME))
        assertEquals(InfoBarPlace.RIGHT_EDGE, at(InfoBarElement.LOGO))
        assertEquals(InfoBarPlace.OFF, at(InfoBarElement.CLOCK))
        assertEquals(InfoBarPlace.TOP, at(InfoBarElement.PROGRESS))
        assertEquals(listOf(InfoBarDetail.AUDIO, InfoBarDetail.VIDEO, InfoBarDetail.RESOLUTION, InfoBarDetail.FPS), old.details())
        val line = old.layout().filter { it.place == InfoBarPlace.LINE2 }.map { it.element }
        assertTrue(line.toString(), line.indexOf(InfoBarElement.NAME) < line.indexOf(InfoBarElement.NUMBER))
    }

    @Test
    fun everyElementIsPlacedWithTheRemoteOnTv() {
        show(FormFactor.TV)
        picture("infobar-tv-default")
        // The logo has the focus: OK opens it, "Where" asks for its place.
        focused("infobar_logo")
        key(Key.DirectionCenter)
        key(Key.DirectionDown)
        focused("infobar_where")
        key(Key.DirectionCenter)
        rule.onNodeWithTag("choice_Left edge").assertIsFocused()
        picture("infobar-tv-where")
        // Right edge is after the six lines.
        repeat(7) { key(Key.DirectionDown) }
        key(Key.DirectionCenter)
        rule.waitUntil(5_000) { place(InfoBarElement.LOGO) == InfoBarPlace.RIGHT_EDGE }
        focused("infobar_where")
        // The next programme goes beside the programme's name, at the right end of its line.
        tap("infobar_next")
        tap("infobar_where")
        press("choice_Line 3")
        focused("infobar_where")
        press("infobar_side")
        focused("infobar_side")
        press("infobar_side")
        focused("infobar_side")
        assertEquals(InfoBarPlace.LINE3, place(InfoBarElement.NEXT))
        assertEquals(InfoBarAlign.RIGHT, prefs.item(InfoBarElement.NEXT).align)
        picture("infobar-tv-changed")
        // Its order in the line: the resolution moves past the frame rate.
        tap("infobar_resolution")
        press("infobar_later")
        focused("infobar_later")
        assertEquals(listOf(InfoBarDetail.FPS, InfoBarDetail.RESOLUTION, InfoBarDetail.VIDEO, InfoBarDetail.AUDIO), prefs.details())
        // One detail alone can be turned off.
        tap("infobar_fps")
        tap("infobar_where")
        press("choice_Off")
        assertEquals(listOf(InfoBarDetail.RESOLUTION, InfoBarDetail.VIDEO, InfoBarDetail.AUDIO), prefs.details())
        press("infobar_reset")
        assertEquals(InfoBarPrefs(), prefs)
        press("infobar_two_lines")
        assertEquals(InfoBarPrefs.TWO_LINES, prefs.layout())
        picture("infobar-tv-two-lines")
        press("infobar_three_lines")
        assertEquals(InfoBarPrefs.THREE_LINES, prefs.layout())
        picture("infobar-tv-three-lines")
    }

    @Test
    fun theSourceNamesCanShareALineWithTheDetails() {
        show(FormFactor.TV)
        // Off by their setting: placing one turns it on, and leaves the other off.
        tap("infobar_playlist")
        tap("infobar_where")
        press("choice_Line 2")
        assertEquals(true, prefs.showSource)
        assertEquals(InfoBarPlace.LINE2, place(InfoBarElement.PLAYLIST))
        assertEquals(InfoBarPlace.OFF, place(InfoBarElement.GROUP))
        tap("infobar_group")
        tap("infobar_where")
        press("choice_Line 2")
        // In front of the video and sound details, the playlist first.
        fun line() = prefs.layout().filter { it.place == InfoBarPlace.LINE2 }.map { it.element }
        fun before(element: InfoBarElement, other: InfoBarElement) {
            tap(rowTagOf(element))
            repeat(12) { if (line().indexOf(element) > line().indexOf(other)) press("infobar_earlier") }
            tap(rowTagOf(element))
        }
        tap("infobar_group")
        before(InfoBarElement.PLAYLIST, InfoBarElement.RESOLUTION)
        before(InfoBarElement.GROUP, InfoBarElement.RESOLUTION)
        assertTrue(line().toString(), line().indexOf(InfoBarElement.PLAYLIST) < line().indexOf(InfoBarElement.GROUP))
        assertTrue(line().toString(), line().indexOf(InfoBarElement.GROUP) < line().indexOf(InfoBarElement.RESOLUTION))
        picture("infobar-tv-source")
    }

    @Test
    fun theFilmPlayerHasItsOwnTab() {
        show(FormFactor.TV)
        tap("layout_vod")
        picture("vodbar-tv-default")
        fun place(element: VodElement) = prefs.vodItem(element).place
        tap("vodbar_title")
        tap("infobar_where")
        press("choice_Top of the screen")
        assertEquals(InfoBarPlace.SCREEN, place(VodElement.TITLE))
        press("infobar_side")
        picture("vodbar-tv-changed")
        // The live bar is left as it was.
        assertEquals(InfoBarPrefs().layout(), prefs.layout())
        press("vodbar_classic")
        assertEquals(VodLayouts.CLASSIC, prefs.vodLayout())
        press("vodbar_with_poster")
        assertEquals(VodLayouts.POSTER, prefs.vodLayout())
        picture("vodbar-tv-poster")
        press("vodbar_default")
        assertEquals(InfoBarPrefs(), prefs)
    }

    @Test
    fun theFilmLayoutSurvivesBeingStored() {
        val changed = InfoBarPrefs(vodItems = VodLayouts.POSTER).let { it.copy(vodItems = it.vodLayout().reversed()) }
        assertEquals(changed.vodLayout(), InfoBarPrefs.decode(null, false, changed.encodeVodLayout()).vodLayout())
        listOf(VodLayouts.DEFAULT, VodLayouts.CLASSIC, VodLayouts.ALL_BELOW, VodLayouts.POSTER, VodLayouts.SIMPLE).forEach { layout ->
            assertEquals(VodElement.entries.size, layout.map { it.element }.toSet().size)
            layout.forEach { assertTrue("${it.element} ${it.place}", it.place in it.element.places) }
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun aPhoneHasTheFilmTab() {
        show(FormFactor.PHONE)
        tap("layout_vod")
        picture("vodbar-phone")
        press("vodbar_simple")
        assertEquals(VodLayouts.SIMPLE, prefs.vodLayout())
    }

    @Test
    @Config(qualifiers = "w800dp-h1100dp-port-xhdpi")
    fun aTabletHasTheFilmTab() {
        show(FormFactor.PHONE)
        tap("layout_vod")
        picture("vodbar-tablet")
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun aPhoneHasTheSameScreen() {
        show(FormFactor.PHONE)
        picture("infobar-phone")
        // An upright phone shows the video and sound details too.
        rule.onNodeWithTag("detail_audio", useUnmergedTree = true).assertExists()
        press("infobar_two_lines")
        picture("infobar-phone-two-lines")
        press("infobar_three_lines")
        picture("infobar-phone-three-lines")
        tap("infobar_logo")
        tap("infobar_where")
        press("choice_Off")
        assertEquals(InfoBarPlace.OFF, place(InfoBarElement.LOGO))
        assertTrue(rule.onAllNodesWithTag("infobar_places").fetchSemanticsNodes().isEmpty())
    }

    @Test
    @Config(qualifiers = "w800dp-h1100dp-port-xhdpi")
    fun aTabletHasTheSameScreen() {
        show(FormFactor.PHONE)
        press("infobar_two_lines")
        picture("infobar-tablet-two-lines")
    }
}
