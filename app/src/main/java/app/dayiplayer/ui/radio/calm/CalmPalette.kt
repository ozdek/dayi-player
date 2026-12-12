package app.dayiplayer.ui.radio.calm

import androidx.compose.ui.graphics.Color

/**
 * The calm radio palette. Matte and desaturated: no pure black, no pure white, no neon. Colours are fixed for the
 * whole session: nothing on screen ever changes brightness or opacity, only shapes move (WCAG 2.3.1).
 */
internal object CalmPalette {
    val Background = Color(0xFF16181D)   // matte anthracite
    val Panel = Color(0xFF1C1E24)
    val Grid = Color(0xFF2A2D35)         // graticule and dial ticks, barely lighter than the panel
    val Label = Color(0xFF8A8F99)
    val Sage = Color(0xFF7FA99B)         // spectrum bars
    val Amber = Color(0xFFCFA578)        // VU needles
    val Sky = Color(0xFF7B9ACC)          // oscilloscope line, VU scale
}
