package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.sin

/**
 * A thin, slow, sine-like line. Raw samples change too fast to draw calmly, so the line is a sum of five slowly
 * drifting sines whose heights follow the (already smoothed) low-to-high band levels: louder music, taller wave.
 */
internal fun DrawScope.drawOscilloscope(s: CalmState) {
    val midY = size.height / 2f
    // Static graticule: the same colour for the whole session.
    for (i in 1..3) drawLine(CalmPalette.Grid, Offset(0f, size.height * i / 4f), Offset(size.width, size.height * i / 4f), 1f)
    for (i in 1..7) drawLine(CalmPalette.Grid, Offset(size.width * i / 8f, 0f), Offset(size.width * i / 8f, size.height), 1f)
    var norm = 0f
    for (k in s.wave.indices) norm += 1f / (k + 1)
    val amp = size.height * 0.42f
    val steps = 96
    val path = Path()
    for (i in 0..steps) {
        val x = i / steps.toFloat()
        var y = 0f
        for (k in s.wave.indices) y += s.wave[k] / (k + 1) * sin(2 * PI * (k + 1) * x * 0.75 + s.phase[k]).toFloat()
        val p = Offset(x * size.width, midY - (y / norm).coerceIn(-1f, 1f) * amp)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    drawPath(path, CalmPalette.Sky, style = Stroke(width = 2.5f * (size.minDimension / 400f).coerceIn(0.8f, 2f), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
