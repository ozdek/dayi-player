package app.dayiplayer.ui.library

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A banner draws one picture for a title, not the playlist's and then TMDB's over it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class HeroPictureTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var title by mutableStateOf("one")
    private var picture by mutableStateOf<String?>(null)
    private var settled by mutableStateOf(false)
    private var drawn: String? = null

    private fun show() {
        rule.setContent { drawn = heroPicture(title, picture, settled) }
        rule.waitForIdle()
    }

    private fun pass(ms: Long) {
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    @Test
    fun itWaitsForTheBetterPictureAndKeepsIt() {
        picture = "provider"
        show()
        assertEquals(null, drawn)
        picture = "tmdb"
        settled = true
        pass(100)
        assertEquals("tmdb", drawn)
        // The next title: the picture before stays until this one's is known.
        title = "two"; picture = null; settled = false
        pass(100)
        assertEquals("tmdb", drawn)
        picture = "second"; settled = true
        pass(100)
        assertEquals("second", drawn)
    }

    @Test
    fun aSlowLookUpLeavesThePictureThereIs() {
        picture = "provider"
        show()
        pass(2_000)
        assertEquals("provider", drawn)
        picture = "tmdb"; settled = true
        pass(100)
        assertEquals("provider", drawn)
    }

    @Test
    fun aTitleWithoutAPictureTakesTheOneThatComes() {
        show()
        pass(2_000)
        assertEquals(null, drawn)
        picture = "late"
        pass(100)
        assertEquals("late", drawn)
    }
}
