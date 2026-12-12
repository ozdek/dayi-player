package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.sin

/**
 * A soft sine-like line on a dotted graticule, with two fainter traces behind it at lower amplitude. Raw samples change
 * too fast to draw calmly, so the line is a sum of five slowly drifting sines whose heights follow the (already
 * smoothed) low-to-high band levels: louder music, taller wave.
 */
internal fun DrawScope.drawOscilloscope(s: CalmState) {
    val inset = minOf(size.width, size.height) * 0.04f
    val left = inset; val top = inset
    val w = size.width - 2 * inset; val h = size.height - 2 * inset
    drawRoundRect(Color(0xFF1A1C22), Offset(left, top), Size(w, h), CornerRadius(inset), )
    drawRoundRect(CalmPalette.Grid, Offset(left, top), Size(w, h), CornerRadius(inset), style = Stroke(1.5f))
    val midY = top + h / 2f
    // Dotted graticule, a fixed colour for the whole session.
    val cols = 10; val rows = 6
    val dot = (minOf(w, h) / 220f).coerceAtLeast(1.2f)
    for (c in 1 until cols) for (r in 0..rows * 6) {
        val x = left + w * c / cols; val y = top + h * r / (rows * 6f)
        drawCircle(CalmPalette.Grid, if (c == cols / 2) dot * 1.1f else dot * 0.8f, Offset(x, y))
    }
    for (r in 1 until rows) for (c in 0..cols * 6) {
        val x = left + w * c / (cols * 6f); val y = top + h * r / rows
        drawCircle(CalmPalette.Grid, if (r == rows / 2) dot * 1.1f else dot * 0.8f, Offset(x, y))
    }
    var norm = 0f
    for (k in s.wave.indices) norm += 1f / (k + 1)
    val amp = h * 0.40f
    val strokeW = 2.6f * (minOf(w, h) / 400f).coerceIn(0.8f, 2f)
    fun trace(scale: Float, shift: Float, color: Color, width: Float) {
        val steps = 120
        val path = Path()
        for (i in 0..steps) {
            val x = i / steps.toFloat()
            var y = 0f
            for (k in s.wave.indices) y += s.wave[k] / (k + 1) * sin(2 * PI * (k + 1) * x * 0.75 + s.phase[k] + shift).toFloat()
            val p = Offset(left + x * w, midY - (y / norm).coerceIn(-1f, 1f) * amp * scale)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    trace(0.45f, 0.5f, CalmPalette.SkyFaint, strokeW * 0.7f)
    trace(0.7f, 0.25f, CalmPalette.SkyFaint, strokeW * 0.7f)
    trace(1f, 0f, CalmPalette.Sky, strokeW)
}
