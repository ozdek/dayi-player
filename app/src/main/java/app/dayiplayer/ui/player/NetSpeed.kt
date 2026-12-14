package app.dayiplayer.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.dayiplayer.player.PlaybackEngine
import app.dayiplayer.ui.tf
import kotlinx.coroutines.delay

/** Smooths per-second byte counts into a speed that doesn't flicker (exponential average). */
class SpeedSmoother(private val weight: Double = 0.3) {
    private var last = -1L
    private var average = 0.0

    /** Takes the total bytes loaded so far and the seconds since the last call; returns bytes per second. */
    fun add(totalBytes: Long, seconds: Double): Double {
        if (last >= 0 && seconds > 0) {
            val rate = (totalBytes - last).coerceAtLeast(0) / seconds
            average = if (average == 0.0) rate else average + weight * (rate - average)
        }
        last = totalBytes
        return average
    }
}

/** "41.6 Mb/s" (megabits, 1 Mb = 1,000,000 bits, so 8 bits per byte read). */
fun speedText(bytesPerSecond: Double): String = tf("%s Mb/s", "%.1f".format(bytesPerSecond * 8 / 1_000_000.0))

/** The text for the player's network speed readout, refreshed about once a second; null when switched off. */
@Composable
fun rememberNetSpeed(engine: PlaybackEngine, enabled: Boolean): String? {
    var text by remember(engine, enabled) { mutableStateOf<String?>(null) }
    if (!enabled) return null
    LaunchedEffect(engine, enabled) {
        val smoother = SpeedSmoother()
        var at = System.nanoTime()
        smoother.add(engine.networkBytes(), 0.0)
        delay(400) // a first reading soon after the info line opens
        while (true) {
            val now = System.nanoTime()
            text = speedText(smoother.add(engine.networkBytes(), (now - at) / 1e9))
            at = now
            delay(1_000)
        }
    }
    return text
}
