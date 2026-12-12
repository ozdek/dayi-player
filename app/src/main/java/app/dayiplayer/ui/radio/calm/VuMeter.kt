package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val SWEEP = 100f // degrees, centred on straight up

/** Two analog dials (left, right) with heavy needles. The scale is one calm colour: no red zone, no peak lamp. */
internal fun DrawScope.drawVuMeters(s: CalmState) {
    val gap = size.width * 0.04f
    val w = (size.width - gap * 3) / 2f
    val h = min(size.height * 0.9f, w * 0.8f)
    val y = (size.height - h) / 2f
    translate(gap, y) { dial(Size(w, h), s.needleL.x) }
    translate(gap * 2 + w, y) { dial(Size(w, h), s.needleR.x) }
}

private fun DrawScope.dial(box: Size, level: Float) {
    drawRoundRect(CalmPalette.Panel, Offset.Zero, box, CornerRadius(box.width * 0.04f))
    val pivot = Offset(box.width / 2f, box.height * 0.92f)
    val radius = box.height * 0.78f
    val stroke = (box.width / 180f).coerceAtLeast(1.5f)
    fun at(deg: Float, r: Float): Offset {
        val a = (deg - 90f) * PI.toFloat() / 180f
        return Offset(pivot.x + cos(a) * r, pivot.y + sin(a) * r)
    }
    // Scale arc and 11 ticks.
    drawArc(CalmPalette.Sky, -90f - SWEEP / 2f, SWEEP, false, Offset(pivot.x - radius, pivot.y - radius), Size(radius * 2, radius * 2), style = Stroke(stroke))
    for (i in 0..10) {
        val deg = -SWEEP / 2f + SWEEP * i / 10f
        val long = i % 5 == 0
        drawLine(CalmPalette.Sky, at(deg, radius), at(deg, radius * (if (long) 0.86f else 0.92f)), stroke * (if (long) 1.6f else 1f))
    }
    // The needle: a single amber line on a matte hub.
    val deg = -SWEEP / 2f + SWEEP * level.coerceIn(0f, 1f)
    drawLine(CalmPalette.Amber, at(deg, radius * 0.12f), at(deg, radius * 0.95f), stroke * 2f, StrokeCap.Round)
    drawCircle(CalmPalette.Grid, radius * 0.09f, pivot)
    drawCircle(CalmPalette.Amber, radius * 0.04f, pivot)
}
