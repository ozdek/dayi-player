package app.dayiplayer.ui.radio.calm

import kotlin.math.pow

/**
 * The only way a visualiser value reaches the screen: eased towards its target a little every frame, and for
 * needles run through a critically damped spring. Nothing here can jump, so a kick drum never makes the picture
 * flash or flicker faster than about once a second (far under the 3 Hz limit of WCAG 2.3.1).
 */
internal object CalmMotion {
    /** Per-frame exponential smoothing factor at 60 fps (the spec allows 0.08–0.12). */
    const val LERP = 0.1f
    private const val FRAME_MS = 1000f / 60f

    /** Moves [cur] towards [target]; frame-rate independent (the same speed at 30, 60 or 120 fps). */
    fun ease(cur: Float, target: Float, dtMs: Float, factor: Float = LERP): Float {
        val k = 1f - (1f - factor).pow(dtMs.coerceIn(0f, 100f) / FRAME_MS)
        return cur + (target - cur) * k
    }
}

/** A critically damped spring (no overshoot, no wobble): a heavy, fluid needle. [omega] is in rad/s; lower is heavier. */
internal class CalmSpring(var x: Float = 0f, private val omega: Float = 3.5f) {
    private var v = 0f
    fun step(target: Float, dtMs: Float): Float {
        var left = dtMs.coerceIn(0f, 100f) / 1000f
        while (left > 0f) {
            val h = minOf(left, 0.008f)
            val a = omega * omega * (target - x) - 2f * omega * v
            v += a * h
            x += v * h
            left -= h
        }
        return x
    }
}
