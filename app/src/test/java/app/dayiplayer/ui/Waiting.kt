package app.dayiplayer.ui

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.robolectric.Shadows.shadowOf

/**
 * `waitUntil`, with the main looper turned before every look.
 *
 * `waitUntil` itself only moves Compose's clock and sleeps. What another thread hands back to the main looper (a database
 * or settings read, a snapshot write made by the test) runs only when something idles that looper. A condition that reads
 * the screen does so by the way; one that reads a setting or the navigator never does, and waits for nothing until it
 * times out, on a busy machine only.
 */
fun ComposeTestRule.waitTurning(timeoutMillis: Long = 1_000, condition: () -> Boolean) = waitUntil(timeoutMillis) {
    shadowOf(Looper.getMainLooper()).idle()
    condition()
}
