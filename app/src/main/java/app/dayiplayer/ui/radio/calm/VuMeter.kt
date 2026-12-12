package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val SWEEP = 100f   // degrees, centred on straight up
private const val AMBER_FROM = 0.72f // the last quarter of the scale is the amber zone

/**
 * Two analog dials with a muted cream face in a dark housing: a sage scale that turns amber at the end, tick marks, a
 * dark needle on a dark hub. Under them, two LED strips (green to amber). No red, no peak lamp, no pure white.
 */
internal fun DrawScope.drawVuMeters(s: CalmState) {
    val gap = size.width * 0.04f
    val w = (size.width - gap * 3) / 2f
    val ledH = size.height * 0.07f
    val h = min(size.height * 0.62f, w * 0.72f)
    val total = h + ledH * 2.6f + gap * 0.6f
    val y = (size.height - total) / 2f
    translate(gap, y) { dial(Size(w, h), s.needleL.x) }
    translate(gap * 2 + w, y) { dial(Size(w, h), s.needleR.x) }
    translate(gap, y + h + gap * 0.6f) { ledStrip(Size(w, ledH), s.needleL.x) }
    translate(gap, y + h + gap * 0.6f + ledH * 1.5f) { ledStrip(Size(w, ledH), s.needleR.x) }
    translate(gap * 2 + w, y + h + gap * 0.6f) { ledStrip(Size(w, ledH), s.needleR.x) }
    translate(gap * 2 + w, y + h + gap * 0.6f + ledH * 1.5f) { ledStrip(Size(w, ledH), s.needleL.x) }
}

private fun DrawScope.ledStrip(box: Size, level: Float) {
    val n = 16
    val slot = box.width / n
    val w = slot * 0.62f
    for (i in 0 until n) {
        val lit = (level.coerceIn(0f, 1f) * n - i).coerceIn(0f, 1f)
        val color = CalmPalette.ramp(((i / (n - 1f)) - 0.45f) / 0.5f)
        val x = i * slot + (slot - w) / 2f
        drawRoundRect(CalmPalette.Track, Offset(x, 0f), Size(w, box.height), CornerRadius(w / 2f))
        if (lit > 0.05f) drawRoundRect(color, Offset(x, box.height * (1f - lit) / 2f), Size(w, box.height * lit), CornerRadius(w / 2f))
    }
}

private fun DrawScope.dial(box: Size, level: Float) {
    val r = box.width * 0.05f
    drawRoundRect(CalmPalette.Housing, Offset.Zero, box, CornerRadius(r))
    val m = box.width * 0.045f
    val face = Offset(m, m); val faceSize = Size(box.width - 2 * m, box.height - 2 * m)
    drawRoundRect(CalmPalette.Cream, face, faceSize, CornerRadius(r * 0.6f))
    val pivot = Offset(box.width / 2f, box.height * 1.02f)
    val radius = box.height * 0.80f
    val stroke = (box.width / 150f).coerceAtLeast(1.5f)
    fun at(deg: Float, rad: Float): Offset {
        val a = (deg - 90f) * PI.toFloat() / 180f
        return Offset(pivot.x + cos(a) * rad, pivot.y + sin(a) * rad)
    }
    val start = -90f - SWEEP / 2f
    val arcR = radius * 0.80f
    val tl = Offset(pivot.x - arcR, pivot.y - arcR); val sz = Size(arcR * 2, arcR * 2)
    clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(face.x, face.y, face.x + faceSize.width, face.y + faceSize.height, CornerRadius(r * 0.6f))) }) {
        // Sage arc, then the amber zone at the end.
        drawArc(CalmPalette.ScaleSage, start, SWEEP * AMBER_FROM, false, tl, sz, style = Stroke(stroke * 1.6f))
        drawArc(CalmPalette.ScaleAmber, start + SWEEP * AMBER_FROM, SWEEP * (1f - AMBER_FROM), false, tl, sz, style = Stroke(stroke * 2.4f))
        for (i in 0..20) {
            val t = i / 20f
            val deg = -SWEEP / 2f + SWEEP * t
            val major = i % 5 == 0
            val c: Color = if (t >= AMBER_FROM) CalmPalette.ScaleAmber else CalmPalette.ScaleSage
            drawLine(c, at(deg, radius * 0.92f), at(deg, radius * (if (major) 1.04f else 0.98f)), stroke * (if (major) 1.7f else 1f))
        }
        // The needle: dark, thin, on a dark half-round hub.
        val deg = -SWEEP / 2f + SWEEP * level.coerceIn(0f, 1f)
        drawLine(CalmPalette.Needle, at(deg, radius * 0.28f), at(deg, radius * 1.0f), stroke * 1.8f, StrokeCap.Round)
        drawCircle(CalmPalette.Needle, radius * 0.30f, pivot)
    }
}
