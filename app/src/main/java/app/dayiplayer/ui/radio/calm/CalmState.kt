package app.dayiplayer.ui.radio.calm

import app.dayiplayer.player.AudioLevels
import kotlin.math.PI
import kotlin.math.sin

/**
 * Everything the three visualisers draw, already smoothed. One instance per screen; [update] runs once per frame.
 * It follows the radio by itself: audio flowing means live, no data (stopped, buffering) fades over about a second
 * into a very slow breathing wave, and a stream whose samples cannot be read (not 16-bit PCM) shows a still slower
 * ambient wave instead of an error.
 */
internal class CalmState {
    val bands = FloatArray(AudioLevels.BANDS)
    /** Peak dots: rise with the bands, then sink very slowly (about 0.12 per second). */
    val peaks = FloatArray(AudioLevels.BANDS)
    /** Five slow wave components for the oscilloscope, 0..1. */
    val wave = FloatArray(WAVE_PARTS)
    val phase = FloatArray(WAVE_PARTS)
    val needleL = CalmSpring(0f)
    val needleR = CalmSpring(0f)
    /** 1 = audio is live, 0 = idle or ambient. */
    var live = 0f
        private set
    private var lastMs = 0L

    fun update(nowMs: Long, audio: Boolean = AudioLevels.fresh(), unreadable: Boolean = AudioLevels.unreadable) {
        val dt = if (lastMs == 0L) 16f else (nowMs - lastMs).toFloat().coerceIn(0f, 100f)
        lastMs = nowMs
        live = CalmMotion.ease(live, if (audio) 1f else 0f, dt, 0.03f)
        val t = nowMs / 1000.0
        // Breathing: idle ~ one breath per 9 s, ambient (unreadable stream) one per 14 s. Never above 0.1 Hz.
        val period = if (unreadable) 14.0 else 9.0
        val breath = (0.5 + 0.5 * sin(2 * PI * t / period)).toFloat()
        val src = AudioLevels.bands
        for (i in bands.indices) {
            val idle = 0.10f + 0.07f * (0.5f + 0.5f * sin(2 * PI * t / period + i * 0.3).toFloat()) * (0.6f + 0.4f * breath)
            val target = live * (src.getOrElse(i) { 0f }) + (1f - live) * idle
            bands[i] = CalmMotion.ease(bands[i], target, dt)
            peaks[i] = maxOf(bands[i], peaks[i] - dt / 1000f * 0.12f)
        }
        for (k in wave.indices) {
            val from = k * 6
            var s = 0f
            for (j in from until from + 6) s += bands[j]
            val idle = 0.22f + 0.12f * breath
            wave[k] = CalmMotion.ease(wave[k], live * (s / 6f) + (1f - live) * idle / (k + 1), dt)
            // Phases drift at 0.03–0.09 Hz, so the line glides rather than scrolls.
            phase[k] = ((phase[k] + dt / 1000f * (2f * PI.toFloat()) * (0.03f + 0.015f * k)) % (2f * PI.toFloat()))
        }
        val idleNeedle = 0.10f + 0.04f * breath
        needleL.step(live * AudioLevels.left + (1f - live) * idleNeedle, dt)
        needleR.step(live * AudioLevels.right + (1f - live) * idleNeedle, dt)
    }

    companion object { const val WAVE_PARTS = 5 }
}
