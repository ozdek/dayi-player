package app.dayiplayer.ui.components

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.theme.DayiPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FocusSurfaceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** A card coming back can be given the focus in the very frame that makes it: it must still grow. */
    @Test
    fun aCardFocusedAsItAppearsLooksFocused() = grows(atOnce = true)

    @Test
    fun aCardFocusedLaterLooksFocused() = grows(atOnce = false)

    private fun grows(atOnce: Boolean) {
        var later: FocusRequester? = null
        rule.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(InputMode.Keyboard) }
            val requester = remember { FocusRequester().also { later = it } }
            DayiPlayerTheme(app.dayiplayer.data.AppSettings()) {
                DisposableEffect(Unit) { if (atOnce) requester.requestFocus(); onDispose { } }
                FocusSurface(onClick = {}, modifier = Modifier.size(200.dp).focusRequester(requester).testTag("card"), scale = 1.1f) { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().testTag("inside")) }
            }
        }
        rule.waitForIdle()
        if (!atOnce) rule.runOnUiThread { later!!.requestFocus() }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        // Grown by a tenth, its top is above where the card was laid out.
        val top = rule.onNodeWithTag("inside", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
        assertTrue("top $top", top < 0f)
    }
}
