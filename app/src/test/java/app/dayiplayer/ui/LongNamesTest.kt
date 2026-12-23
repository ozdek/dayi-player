package app.dayiplayer.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.CategoryRow
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.guide.FocusBlock
import app.dayiplayer.ui.guide.GuideHeader
import app.dayiplayer.ui.guide.GuideRow
import app.dayiplayer.ui.guide.GroupsColumn
import app.dayiplayer.ui.guide.groupEntries
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Names too long for their place: the selected one scrolls, or takes a second line. With
 * SETTINGS_SHOTS set to a folder it also saves pictures there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LongNamesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val groups = listOf("DIAMANT SPORTS ULTRA HD RAW" to 23, "DIAMANT EXTREME SPORTS UHD" to 118, "UEFA Champions League 2027" to 78, "ULUSAL" to 42)
        .map { (name, n) -> CategoryRow(name, n) }
    private val names = listOf("Diamant 2 PLUS UHD Buffer Free Sports International", "Diamant 3 PLUS UHD Buffer Free Sports International", "TRT 1")
    private fun channel(i: Int, name: String) = ChannelEntity(
        playlistId = 1, stableKey = name, number = i + 1, name = name, groupName = null, logoUrl = null, streamUrl = "http://x/$i", tvgId = null, tvgName = null,
        userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1,
    )

    private fun show(s: AppSettings, selected: Int = 1) {
        rule.mainClock.autoAdvance = false // with it on, the test clock cancels endless animations
        rule.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(InputMode.Keyboard) } // a TV has no touch mode
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides FormFactor.TV) {
                    Row(Modifier.fillMaxSize().pageBackground({ null })) {
                        GroupsColumn("5G", entries = groupEntries(groups, emptyList(), 1), selected = Category.Group(groups[selected].name!!), onPick = {}, onSwitch = {}, onLeft = {}, onRight = {})
                        Column(Modifier.padding(16.dp)) {
                            GuideHeader(0, HOUR, HOUR / 2, 380.dp, "Today  ·  " + groups[1].name)
                            names.forEachIndexed { i, n ->
                                GuideRow(
                                    channel(i, n), emptyList(), 0, HOUR, 1, 380.dp,
                                    isPlaying = false, showNumber = true, focused = if (i == 1) FocusBlock(0, HOUR, null) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
        pass(500)
        rule.onNodeWithTag("group_" + groups[selected].name).performSemanticsAction(SemanticsActions.RequestFocus)
        pass(500)
        rule.onNodeWithTag("group_" + groups[selected].name).assertIsFocused()
    }

    private fun pass(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }

    private fun picture(name: String): Bitmap {
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        System.getenv("SETTINGS_SHOTS")?.let { dir -> File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return b
    }

    /** Whether anything in this part of the screen (dp) differs. */
    private fun differs(a: Bitmap, b: Bitmap, left: Int, right: Int): Boolean = !part(a, left, right).contentEquals(part(b, left, right))

    private fun part(b: Bitmap, left: Int, right: Int): IntArray {
        val w = (right - left) * 2
        return IntArray(w * b.height).also { b.getPixels(it, 0, w, left * 2, 0, w, b.height) }
    }

    @Test
    fun theSelectedNamesScroll() {
        show(AppSettings())
        val before = picture("names-scroll-start")
        pass(3_500)
        val after = picture("names-scroll-moved")
        assertTrue("the group's name moves", differs(before, after, 0, 268))
        assertTrue("the channel's name moves", differs(before, after, 284, 534))
    }

    @Test
    fun namesOnTwoLinesStayStill() {
        show(AppSettings(twoLineNames = true, twoLineGroups = true))
        val before = picture("names-two-lines")
        pass(3_500)
        assertFalse(differs(before, picture("names-two-lines-later"), 0, 960))
    }

    @Test
    fun eachIsSetOnItsOwn() {
        show(AppSettings(twoLineGroups = true))
        val before = picture("names-two-line-groups")
        pass(3_500)
        val after = picture("names-two-line-groups-later")
        assertFalse("groups stay still", differs(before, after, 0, 268))
        assertTrue("channels still scroll", differs(before, after, 284, 534))
    }

    @Test
    fun nothingMovesWithAnimationsOff() {
        show(AppSettings(animations = false))
        val before = picture("names-still")
        pass(3_500)
        assertFalse(differs(before, picture("names-still-later"), 0, 960))
    }

    /** A name that fits (ULUSAL) stays where it is. */
    @Test
    fun aShortNameStaysStill() {
        show(AppSettings(), selected = 3)
        val before = picture("names-short")
        pass(3_500)
        assertFalse(differs(before, picture("names-short-later"), 0, 268))
    }

    private companion object { const val HOUR = 3_600_000L }
}
