package app.dayiplayer.ui.search

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The channel results of Search: hundreds of matches draw only what is on screen, and the remote still reaches them all. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ChannelColumnsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(count: Int) {
        rule.setContent {
            LocalInputModeManager.current.requestInputMode(InputMode.Keyboard)
            ChannelColumns(count, LazyListState()) { i, modifier -> Box(modifier.size(240.dp, 60.dp).testTag("c_$i").focusable()) }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test
    fun onlyTheColumnsOnScreenAreDrawn() {
        show(300)
        rule.onNodeWithTag("c_0").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTag("c_30").fetchSemanticsNodes().size)
    }

    @Test
    fun downAndUpReachEveryChannel() {
        show(40)
        rule.onNodeWithTag("c_0").requestFocus()
        for (i in 1 until 40) {
            press(Key.DirectionDown)
            rule.onNodeWithTag("c_$i").assertIsFocused()
        }
        for (i in 38 downTo 0) {
            press(Key.DirectionUp)
            rule.onNodeWithTag("c_$i").assertIsFocused()
        }
    }
}
