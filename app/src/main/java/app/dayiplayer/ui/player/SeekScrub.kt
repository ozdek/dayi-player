package app.dayiplayer.ui.player

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.dayiplayer.player.PlaybackEngine
import app.dayiplayer.player.SeekInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A held arrow starts moving on its own after this long, then steps this often. */
private const val HOLD_AFTER_MS = 400L
private const val HOLD_EVERY_MS = 200L

/** A film stops this far before its end, so a long hold doesn't run into the next episode. */
private const val END_ROOM_MS = 5_000L

/**
 * Left/Right on the remote: while the key is held only [targetMs] moves, faster the longer it is held, and the
 * player seeks once, when the key is let go. Seeking at every step made it load again several times a
 * second and get stuck.
 */
internal class SeekScrub(
    private val engine: PlaybackEngine,
    private val scope: CoroutineScope,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    /** Where the hold has got to; null when no key is held. */
    var targetMs: Long? by mutableStateOf(null)
        private set

    /** Counts the seeks made, so the bar reads the new place at once. */
    var seeks: Int by mutableIntStateOf(0)
        private set

    private var holding: Job? = null
    private var direction = 0

    /**
     * An arrow went down ([to] -1 back, 1 ahead); the key's own repeats change nothing. [onStep] runs at each
     * step. False where there is nothing to seek through.
     */
    fun press(to: Int, archiveSkipSec: Int? = null, onStep: () -> Unit = {}): Boolean {
        if (to == direction && holding != null) return true
        release()
        if (engine.seekInfo() == null) return false
        direction = to
        val since = now()
        fun step(): Boolean {
            val info = engine.seekInfo() ?: return false
            val from = targetMs ?: info.positionMs
            val by = holdStepMs(now() - since, archiveSkipSec, info.durationMs)
            targetMs = (from + to * by).coerceIn(0L, lastPlace(info, from))
            onStep()
            return true
        }
        step()
        holding = scope.launch {
            delay(HOLD_AFTER_MS)
            while (step()) delay(HOLD_EVERY_MS)
        }
        return true
    }

    /** The key was let go (or the focus went elsewhere): go there. */
    fun release() {
        holding?.cancel()
        holding = null
        val to = targetMs ?: return
        engine.seekTo(to)
        targetMs = null
        seeks++
    }

    private fun lastPlace(info: SeekInfo, from: Long): Long =
        if (info.live) info.durationMs else maxOf(from, info.durationMs - END_ROOM_MS).coerceIn(0L, info.durationMs)
}

@Composable
internal fun rememberSeekScrub(engine: PlaybackEngine): SeekScrub {
    val scope = rememberCoroutineScope()
    return remember(engine) { SeekScrub(engine, scope) }
}
