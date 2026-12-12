package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.max

/** 32 soft-edged bars in one matte colour. No peak-hold lines, no glow, no gradient animation. */
internal fun DrawScope.drawSpectrum(s: CalmState) {
    val n = s.bands.size
    val pad = size.width * 0.04f
    val slot = (size.width - 2 * pad) / n
    val w = slot * 0.62f
    val top = size.height * 0.08f
    val usable = size.height - top - size.height * 0.08f
    for (i in 0 until n) {
        val h = max(w, s.bands[i].coerceIn(0f, 1f) * usable)
        drawRoundRect(
            CalmPalette.Sage,
            Offset(pad + i * slot + (slot - w) / 2f, size.height - size.height * 0.08f - h),
            Size(w, h),
            CornerRadius(w / 2f),
        )
    }
}
