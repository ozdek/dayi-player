package app.dayiplayer.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.dayiplayer.ui.theme.pageBackground
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The hole a page leaves for the video is where the video is on screen, also with the top bar above the page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-mdpi")
class VideoHoleTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var header by mutableStateOf(80)

    private fun picture(): Bitmap {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        return b
    }

    @Test
    fun theHoleStaysOnTheVideoUnderAHeader() {
        // On screen, in pixels (mdpi: one per dp).
        val video = Rect(600f, 100f, 900f, 260f)
        rule.setContent {
            // Red stands for the video surface under every screen.
            Column(Modifier.fillMaxSize().background(Color.Red)) {
                Box(Modifier.fillMaxWidth().height(header.dp))
                Box(Modifier.fillMaxSize().pageBackground({ video }))
            }
        }
        fun check() {
            val b = picture()
            val red = android.graphics.Color.RED
            for (y in listOf(101, 180, 258)) assertEquals("video at y=$y", red, b.getPixel(750, y))
            assertNotEquals("page under the video", red, b.getPixel(750, 270))
        }
        check()
        // The bar leaves and comes back, as in the TV guide.
        header = 0
        check()
        header = 80
        check()
    }
}
