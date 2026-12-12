package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.floor
import kotlin.math.min

private fun DrawScope.roundDot(c: Offset, w: Float, h: Float, color: androidx.compose.ui.graphics.Color) =
    drawRoundRect(color, Offset(c.x - w / 2f, c.y - h / 2f), Size(w, h), CornerRadius(min(w, h) / 2f))

/**
 * Dot-matrix spectrum: one column per band, rows of small rounded dots. Sage at the bottom turning to warm amber at
 * the top; empty slots stay as dim dots. The colour belongs to the row, never to time, and the topmost dot grows in
 * smoothly instead of appearing, so nothing blinks.
 */
internal fun DrawScope.drawSpectrum(s: CalmState) {
    val n = s.bands.size
    val pad = size.width * 0.03f
    val slot = (size.width - 2 * pad) / n
    val rows = 22
    val padY = size.height * 0.04f
    val cell = (size.height - 2 * padY) / rows
    val dw = min(slot * 0.66f, cell * 1.05f)
    val dh = min(cell * 0.72f, dw)
    for (i in 0 until n) {
        val cx = pad + (i + 0.5f) * slot
        val lit = s.bands[i].coerceIn(0f, 1f) * rows
        val full = floor(lit).toInt()
        val part = lit - full
        for (r in 0 until rows) {
            val cy = size.height - padY - (r + 0.5f) * cell
            val color = CalmPalette.ramp(r / (rows - 1f))
            when {
                r < full -> roundDot(Offset(cx, cy), dw, dh, color)
                r == full && part > 0.05f -> roundDot(Offset(cx, cy), dw * (0.4f + 0.6f * part), dh * (0.4f + 0.6f * part), color)
                else -> roundDot(Offset(cx, cy), dw * 0.8f, dh * 0.8f, CalmPalette.Track)
            }
        }
    }
}

/** Rounded pill bars with a sage-to-amber gradient (fixed to the bar's height) and a small peak dot above each. */
internal fun DrawScope.drawBars(s: CalmState) {
    val n = s.bands.size
    val pad = size.width * 0.04f
    val slot = (size.width - 2 * pad) / n
    val w = slot * 0.6f
    val top = size.height * 0.07f
    val bottom = size.height * 0.93f
    val usable = bottom - top
    val ramp = androidx.compose.ui.graphics.Brush.verticalGradient(
        0f to CalmPalette.Amber, 0.55f to CalmPalette.ramp(0.45f), 0.8f to CalmPalette.Sage, 1f to CalmPalette.Sage,
        startY = top, endY = bottom,
    )
    for (i in 0 until n) {
        val x = pad + i * slot + (slot - w) / 2f
        drawRoundRect(CalmPalette.Track, Offset(x, top), Size(w, usable), CornerRadius(w / 2f))
        val h = maxOf(w, s.bands[i].coerceIn(0f, 1f) * usable)
        drawRoundRect(ramp, Offset(x, bottom - h), Size(w, h), CornerRadius(w / 2f))
        val py = bottom - maxOf(w, s.peaks[i].coerceIn(0f, 1f) * usable) - w * 0.9f
        drawCircle(CalmPalette.Amber, w * 0.14f, Offset(x + w / 2f, py))
    }
}
