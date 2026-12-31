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
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarDetail
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.InfoBarSize
import app.dayiplayer.data.LayoutSpot
import app.dayiplayer.data.LayoutStep
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.VodLayouts
import app.dayiplayer.data.put
import app.dayiplayer.data.sized
import app.dayiplayer.data.spot
import app.dayiplayer.data.stepped
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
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

/** The player layout: its places, and the editor on a TV, a phone and a tablet. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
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
        // A long list of choices only composes what is on screen.
        if (tag.startsWith("choice_") && rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty()) {
            rule.onNode(hasScrollToNodeAction() and (hasAnyAncestor(hasTestTag("infobar_places")) or hasAnyAncestor(hasTestTag("element_menu"))))
                .performScrollToNode(hasTestTag(tag))
        }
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
        rule.waitTurning(5_000) { runBlocking { graph.settings.settings.first() } != before }
        rule.waitForIdle()
    }

    private fun place(element: InfoBarElement) = prefs.item(element).place

    /** OK on the control that has the remote's focus. */
    private fun key(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun focused(tag: String) {
        rule.waitTurning(5_000) { runCatching { rule.onNodeWithTag(tag).assertIsFocused() }.isSuccess }
    }

    private fun picture(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(folder, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun spot(element: InfoBarElement) = prefs.item(element).spot

    private fun longPress(tag: String) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnLongClick)
        rule.waitForIdle()
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    /** A finger holds the chip and lets go in the middle of the spot. */
    private fun dragTo(chip: String, spot: String) {
        val from = rule.onNodeWithTag(chip).fetchSemanticsNode().boundsInRoot
        val to = rule.onNodeWithTag(spot, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
        val before = runBlocking { graph.settings.settings.first() }
        rule.onNodeWithTag(chip).performTouchInput {
            down(center)
            advanceEventTime(800)
            moveTo(to - from.topLeft)
            up()
        }
        rule.waitTurning(5_000) { rule.waitForIdle(); runBlocking { graph.settings.settings.first() } != before }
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
    fun theSizeAndTheScreenPlacesSurviveBeingStored() {
        val changed = InfoBarPrefs(
            items = InfoBarPrefs.DEFAULT.put(InfoBarElement.CLOCK, LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.RIGHT))
                .put(InfoBarElement.LOGO, LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT))
                .sized(InfoBarElement.CLOCK, InfoBarSize.LARGE),
        )
        val read = InfoBarPrefs.decode(changed.encodeLayout(), false)
        assertEquals(changed.layout(), read.layout())
        assertEquals(InfoBarSize.LARGE, read.item(InfoBarElement.CLOCK).size)
        assertTrue(read.usesScreen)
        assertTrue(!InfoBarPrefs().usesScreen)
    }

    @Test
    fun theArrowsWalkTheScreen() {
        var bar = InfoBarPrefs().layout()
        fun step(element: InfoBarElement, way: LayoutStep): Boolean {
            val (spot, before) = bar.stepped(element, way, element.places) ?: return false
            bar = bar.put(element, spot, before)
            return true
        }
        fun at(element: InfoBarElement) = bar.first { it.element == element }.spot
        // The logo goes up from its column: halfway down, then the top, and along the top to the right.
        step(InfoBarElement.LOGO, LayoutStep.UP)
        assertEquals(LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT), at(InfoBarElement.LOGO))
        step(InfoBarElement.LOGO, LayoutStep.UP)
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.LEFT), at(InfoBarElement.LOGO))
        assertTrue(!step(InfoBarElement.LOGO, LayoutStep.UP))
        step(InfoBarElement.LOGO, LayoutStep.RIGHT)
        step(InfoBarElement.LOGO, LayoutStep.RIGHT)
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.RIGHT), at(InfoBarElement.LOGO))
        // The progress bar has no place around the screen.
        repeat(8) { step(InfoBarElement.PROGRESS, LayoutStep.UP) }
        assertEquals(InfoBarPlace.TOP, at(InfoBarElement.PROGRESS).place)
        // Every element can be hidden with the arrows.
        InfoBarElement.entries.forEach { e ->
            repeat(30) { if (at(e).place != InfoBarPlace.OFF) step(e, LayoutStep.DOWN) }
            assertEquals(e.name, InfoBarPlace.OFF, at(e).place)
        }
    }

    @Test
    fun anElementIsMovedSizedAndHiddenWithTheRemote() {
        show(FormFactor.TV)
        picture("duzen-tv-canli")
        focused("infobar_logo")
        key(Key.DirectionCenter)
        focused("layout_holder")
        key(Key.DirectionUp)
        key(Key.DirectionUp)
        picture("duzen-tv-tasinirken")
        val before = runBlocking { graph.settings.settings.first() }
        key(Key.DirectionCenter)
        rule.waitTurning(5_000) { rule.waitForIdle(); runBlocking { graph.settings.settings.first() } != before }
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.LEFT), spot(InfoBarElement.LOGO))
        focused("infobar_logo")
        // Back leaves it where it was.
        key(Key.DirectionCenter)
        focused("layout_holder")
        key(Key.DirectionRight)
        back()
        focused("infobar_logo")
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.LEFT), spot(InfoBarElement.LOGO))
        // Holding OK: the size.
        longPress("infobar_logo")
        picture("duzen-tv-menu")
        press("choice_Large")
        assertEquals(InfoBarSize.LARGE, prefs.item(InfoBarElement.LOGO).size)
        focused("infobar_logo")
        longPress("infobar_clock")
        tap("choice_Move to…")
        picture("duzen-tv-tasi")
        press("choice_Top right")
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.RIGHT), spot(InfoBarElement.CLOCK))
        picture("duzen-tv-ustte")
        longPress("infobar_clock")
        press("choice_Hide")
        assertEquals(InfoBarPlace.OFF, place(InfoBarElement.CLOCK))
        longPress("infobar_clock")
        press("choice_Show")
        assertEquals(InfoBarPlace.RIGHT_EDGE, place(InfoBarElement.CLOCK))
        // The progress bar has no size.
        longPress("infobar_progress")
        rule.onNodeWithTag("choice_Large").assertDoesNotExist()
        back()
        press("layout_reset")
        assertEquals(InfoBarPrefs().layout(), prefs.layout())
    }

    @Test
    fun aHiddenSourceNameTurnsItsSettingOn() {
        show(FormFactor.TV)
        longPress("infobar_playlist")
        tap("choice_Move to…")
        press("choice_Line 2 · Left")
        assertEquals(true, prefs.showSource)
        assertEquals(InfoBarPlace.LINE2, place(InfoBarElement.PLAYLIST))
        assertEquals(InfoBarPlace.OFF, place(InfoBarElement.GROUP))
    }

    @Test
    fun theReadyLayoutsAndTheCopyBetweenPlayers() {
        show(FormFactor.TV)
        tap("layout_presets")
        press("choice_Two lines")
        assertEquals(InfoBarPrefs.TWO_LINES, prefs.layout())
        picture("duzen-tv-iki-satir")
        tap("layout_vod")
        picture("duzen-tv-film")
        tap("layout_presets")
        press("choice_As before")
        assertEquals(VodLayouts.CLASSIC, prefs.vodLayout())
        tap("layout_presets")
        press("choice_With poster")
        assertEquals(VodLayouts.POSTER, prefs.vodLayout())
        picture("duzen-tv-film-afis")
        // The live bar is left as it was.
        assertEquals(InfoBarPrefs.TWO_LINES, prefs.layout())
        press("layout_copy")
        assertEquals(spot(InfoBarElement.NAME), prefs.vodItem(VodElement.TITLE).spot)
        assertEquals(spot(InfoBarElement.NOW), prefs.vodItem(VodElement.EPISODE_NAME).spot)
        press("layout_reset")
        assertEquals(VodLayouts.DEFAULT, prefs.vodLayout())
        longPress("vodbar_title")
        tap("choice_Move to…")
        press("choice_Middle left")
        assertEquals(LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT), prefs.vodItem(VodElement.TITLE).spot)
        tap("layout_live")
        press("layout_copy")
        assertEquals(LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT), spot(InfoBarElement.NAME))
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
    fun aPhoneDragsAndTaps() {
        show(FormFactor.PHONE)
        picture("duzen-telefon-canli")
        dragTo("infobar_clock", "spot_SCREEN_RIGHT")
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.RIGHT), spot(InfoBarElement.CLOCK))
        dragTo("infobar_logo", "spot_SIDES_LEFT")
        assertEquals(LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT), spot(InfoBarElement.LOGO))
        picture("duzen-telefon-suruklenmis")
        tap("infobar_logo")
        press("choice_Hide")
        assertEquals(InfoBarPlace.OFF, place(InfoBarElement.LOGO))
        tap("layout_vod")
        picture("duzen-telefon-film")
        dragTo("vodbar_title", "spot_SCREEN_MIDDLE")
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.MIDDLE), prefs.vodItem(VodElement.TITLE).spot)
    }

    @Test
    @Config(qualifiers = "w800dp-h1100dp-port-xhdpi")
    fun aTabletDragsAndTaps() {
        show(FormFactor.PHONE)
        dragTo("infobar_name", "spot_SCREEN_LEFT")
        assertEquals(LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.LEFT), spot(InfoBarElement.NAME))
        picture("duzen-tablet-canli")
        tap("layout_vod")
        picture("duzen-tablet-film")
    }
}
