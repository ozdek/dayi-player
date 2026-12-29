package app.dayiplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import app.dayiplayer.ui.components.Text
import app.dayiplayer.ui.tf
import app.dayiplayer.ui.theme.Tokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One double tap, and each tap that follows it, moves this far. */
internal const val DOUBLE_TAP_SEEK_MS = 10_000L
private const val SECOND_TAP_MS = 300L
private const val ADD_UP_MS = 800L

/**
 * Phones and tablets, as on YouTube: a double tap on the left third of the picture goes back, on the right third
 * forward, and more taps there add up. Where that side can't seek (and in the middle) a tap acts at once, as before.
 */
internal class DoubleTapSeek(private val scope: CoroutineScope) {
    /** Whether the picture can move that way now. */
    var canSeek: (forward: Boolean) -> Boolean = { false }

    /** Moves it; false when further taps must not add to this one (live TV just went into the archive). */
    var onSeek: (forward: Boolean) -> Boolean = { true }

    /** An ordinary single tap. */
    var onTap: () -> Unit = {}

    /** What the picture shows of the run of taps: the side and the seconds so far. */
    var shown by mutableStateOf<Pair<Boolean, Int>?>(null)
        private set

    private var waiting: Job? = null
    private var waitingSide: Boolean? = null
    private var run: Job? = null
    private var runSide: Boolean? = null

    fun tap(x: Float, width: Int) {
        val side = when {
            x < width / 3f -> false
            x > width * 2f / 3f -> true
            else -> null
        }?.takeIf { canSeek(it) }
        if (side != null && side == runSide) return seek(side)
        endRun()
        val first = waiting?.takeIf { it.isActive }
        if (first != null) {
            first.cancel()
            waiting = null
            if (side != null && side == waitingSide) return seek(side)
            onTap() // the earlier tap was a single one after all
        }
        if (side == null) return onTap()
        waitingSide = side
        waiting = scope.launch {
            delay(SECOND_TAP_MS)
            onTap()
        }
    }

    private fun seek(forward: Boolean) {
        val before = shown?.takeIf { it.first == forward && runSide == forward }?.second ?: 0
        val more = onSeek(forward)
        run?.cancel()
        if (!more) { runSide = null; shown = null; return }
        runSide = forward
        shown = forward to before + (DOUBLE_TAP_SEEK_MS / 1000).toInt()
        run = scope.launch {
            delay(ADD_UP_MS)
            runSide = null
            shown = null
        }
    }

    private fun endRun() {
        run?.cancel()
        runSide = null
        shown = null
    }
}

@Composable
internal fun rememberDoubleTapSeek(canSeek: (forward: Boolean) -> Boolean, onSeek: (forward: Boolean) -> Boolean, onTap: () -> Unit): DoubleTapSeek {
    val scope = rememberCoroutineScope()
    return remember { DoubleTapSeek(scope) }.also {
        it.canSeek = canSeek
        it.onSeek = onSeek
        it.onTap = onTap
    }
}

/** The video's taps go through [seek]. */
internal fun Modifier.seekTaps(seek: DoubleTapSeek): Modifier = pointerInput(seek) { detectTapGestures(onTap = { seek.tap(it.x, size.width) }) }

/** "⏪ 20 s" on the side that was double-tapped. It takes no touches. */
@Composable
internal fun DoubleTapSeekHint(seek: DoubleTapSeek, modifier: Modifier = Modifier) {
    val (forward, seconds) = seek.shown ?: return
    Box(modifier.fillMaxSize().padding(horizontal = 40.dp), contentAlignment = if (forward) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            Modifier.background(Tokens.Scrim, Tokens.Shape).padding(horizontal = 16.dp, vertical = 10.dp).testTag("double_tap_seek"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(if (forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind, contentDescription = null, tint = Tokens.Text, modifier = Modifier.size(32.dp))
            Text(tf("%d s", seconds), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
        }
    }
}
