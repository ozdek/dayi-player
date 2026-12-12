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
    val Sage = Color(0xFF86A996)         // low end of spectrum, LED strips
    val Amber = Color(0xFFD0A576)        // high end of spectrum, last LEDs
    val Sky = Color(0xFF7B9ACC)          // oscilloscope line
    val SkyFaint = Color(0xFF3B475E)     // the two secondary oscilloscope traces
    val Track = Color(0xFF23262E)        // empty pill / dot / LED slots
    val Housing = Color(0xFF22252B)      // VU meter bezel
    val Cream = Color(0xFFE6DFCB)        // VU face: warm and muted, deliberately not white
    val CreamEdge = Color(0xFFCFC7B0)
    val Needle = Color(0xFF2B2E35)       // dark needle and hub on the cream face
    val ScaleSage = Color(0xFF7C9A86)    // VU scale (calm zone)
    val ScaleAmber = Color(0xFFBE8F55)   // VU scale (last zone)

    /** Sage at 0 to amber at 1. Used by height or position only: the colour of a given spot never changes over time. */
    fun ramp(t: Float): Color = androidx.compose.ui.graphics.lerp(Sage, Amber, t.coerceIn(0f, 1f))
}
