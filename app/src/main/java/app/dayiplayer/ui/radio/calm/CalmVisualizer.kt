package app.dayiplayer.ui.radio.calm

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlinx.coroutines.isActive

/** Names of the tabs: the four visualisers (the order of [CalmVisualizer]'s `mode`), then [SCENERY_MODE], which RadioScreen draws itself. */
internal val CALM_MODES = listOf("Spectrum", "Bars", "Oscilloscope", "VU Meter", "Scenery")

/** The index of the Scenery tab (fires, nature, landscapes), see SceneryVisualizer. */
internal const val SCENERY_MODE = 4

/**
 * The radio's visualiser. It needs no tap: it reads the player's own audio (see AudioLevels) and starts moving the
 * moment sound plays; with no sound (stopped, buffering) or unreadable audio it breathes slowly instead, never going blank.
 */
@Composable
fun CalmVisualizer(mode: Int, modifier: Modifier = Modifier, transparent: Boolean = false) {
    val state = remember { CalmState() }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (isActive) androidx.compose.runtime.withFrameMillis { ms -> state.update(ms); frame = ms }
    }
    Canvas(modifier) {
        frame // redraw every frame
        if (!transparent) drawRect(CalmPalette.Background) // transparent: the radio's background video shows through
        clipRect {
            when (mode) {
                0 -> drawSpectrum(state)
                1 -> drawBars(state)
                2 -> drawOscilloscope(state)
                else -> drawVuMeters(state)
            }
        }
    }
}
