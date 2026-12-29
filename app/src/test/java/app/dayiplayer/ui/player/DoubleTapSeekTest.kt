package app.dayiplayer.ui.player

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import app.dayiplayer.AppGraph
import app.dayiplayer.ui.theme.DayiPlayerTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The double tap on the players of phones and tablets. With SETTINGS_SHOTS set it also saves a picture. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w860dp-h400dp-land-xhdpi")
class DoubleTapSeekTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** What the taps did, in order: "-" back, "+" forward, "tap" an ordinary tap. */
    private val did = mutableListOf<String>()
    private var forwardPossible = true
    private var addsUp = true
    private lateinit var seek: DoubleTapSeek

    private fun show() {
        val settings = AppGraph(RuntimeEnvironment.getApplication()).settings
        rule.setContent {
            DayiPlayerTheme(settings.latest) {
                seek = rememberDoubleTapSeek(
                    canSeek = { forward -> !forward || forwardPossible },
                    onSeek = { forward -> did += if (forward) "+" else "-"; addsUp },
                    onTap = { did += "tap" },
                )
                Box(Modifier.fillMaxSize().background(Color(0xFF23303C)).testTag("video").seekTaps(seek)) { DoubleTapSeekHint(seek) }
            }
        }
        rule.mainClock.autoAdvance = false
    }

    private fun tap(at: Float) {
        rule.onNodeWithTag("video").performTouchInput { down(Offset(width * at, height / 2f)); up() }
        rule.mainClock.advanceTimeBy(100)
    }

    private fun pause() = rule.mainClock.advanceTimeBy(1_500)
    private fun hint() = rule.onAllNodesWithTag("double_tap_seek", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aDoubleTapAtASideSeeksAndMoreTapsAddUp() {
        show()
        tap(0.1f); tap(0.1f)
        assertEquals(listOf("-"), did)
        tap(0.1f); tap(0.1f)
        assertEquals(listOf("-", "-", "-"), did)
        assertEquals(false to 30, seek.shown)
        assert(hint())
        picture("double-tap-back")
        pause()
        assert(!hint())
        tap(0.9f); tap(0.9f)
        assertEquals(true to 10, seek.shown)
        assertEquals(listOf("-", "-", "-", "+"), did)
    }

    @Test
    fun aSingleTapStillTaps() {
        show()
        tap(0.9f)
        assertEquals(emptyList<String>(), did) // it waits for a second one
        pause()
        assertEquals(listOf("tap"), did)
        tap(0.5f) // the middle answers at once
        assertEquals(listOf("tap", "tap"), did)
    }

    @Test
    fun aSideThatCannotSeekTapsAtOnce() {
        forwardPossible = false
        show()
        tap(0.9f); tap(0.9f)
        assertEquals(listOf("tap", "tap"), did)
    }

    @Test
    fun oneTapOnEachSideIsTwoTaps() {
        show()
        tap(0.1f); tap(0.9f)
        pause()
        assertEquals(listOf("tap", "tap"), did)
    }

    @Test
    fun goingIntoTheArchiveDoesNotAddUp() {
        addsUp = false
        show()
        tap(0.1f); tap(0.1f); tap(0.1f)
        assertEquals(listOf("-"), did)
        assert(!hint())
        pause()
        assertEquals(listOf("-", "tap"), did)
    }

    private fun picture(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.mainClock.advanceTimeByFrame()
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(folder, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
