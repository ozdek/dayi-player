package app.dayiplayer.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What the radio visualisers read. Written on the audio thread; every value is already smoothed
 * (the equivalent of an AnalyserNode with smoothingTimeConstant 0.92) and sits in 0..1.
 */
object AudioLevels {
    const val BANDS = 32
    @Volatile var bands = FloatArray(BANDS)
    /** Left / right loudness for the VU meter (mono sources feed both). */
    @Volatile var left = 0f
    @Volatile var right = 0f
    @Volatile var lastUpdateMs = 0L
    /** True when the current audio format cannot be read (not 16-bit PCM): the visualisers show their ambient wave. */
    @Volatile var unreadable = false
    fun fresh(nowMs: Long = System.currentTimeMillis()) = nowMs - lastUpdateMs < 400
}

/**
 * Passes the sound through untouched while listening to it: every 1024 frames a small FFT gives band levels for
 * the visualisers. Like a Web Audio AnalyserNode the magnitudes are smoothed over time (0.92, within the calm
 * 0.88–0.92 range) and mapped from decibels, so sudden hits never reach the screen as jumps. 16-bit PCM only
 * (what the plain-stereo sink uses); other formats are left alone and the visualisers show their ambient wave.
 * Needs no microphone permission: it reads the player's own samples.
 */
@UnstableApi
class AudioLevelProcessor : BaseAudioProcessor() {
    private val n = 1024
    private companion object {
        const val SMOOTHING = 0.92f
        const val RANGE_DB = 48f
    }
    private val window = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val mono = FloatArray(n)
    private var filled = 0
    private var channels = 2
    private val mag = FloatArray(AudioLevels.BANDS)
    private var sqL = 0f
    private var sqR = 0f
    private var count = 0
    private var ref = -40f
    private var left = 0f
    private var right = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) { AudioLevels.unreadable = true; return AudioProcessor.AudioFormat.NOT_SET }
        AudioLevels.unreadable = false
        channels = max(1, inputAudioFormat.channelCount)
        filled = 0
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val view = inputBuffer.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        while (view.remaining() >= 2 * channels) {
            var sum = 0f
            var l = 0f
            var r = 0f
            for (c in 0 until channels) {
                val v = view.short / 32768f
                sum += v
                if (c == 0) l = v
                if (c == 1) r = v
            }
            if (channels == 1) r = l
            sqL += l * l; sqR += r * r; count++
            mono[filled++] = sum / channels
            if (filled == n) {
                analyse()
                // 50% overlap: keep the newest half so the display updates twice as often (~86 per second at 44.1 kHz).
                System.arraycopy(mono, n / 2, mono, 0, n / 2)
                filled = n / 2
            }
        }
        // Pass the audio through unchanged.
        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    private fun analyse() {
        for (i in 0 until n) { re[i] = mono[i] * window[i]; im[i] = 0f }
        fft()
        // Log-spaced bands from ~40 Hz up to ~12 kHz (bin width = sampleRate / n).
        val rate = if (inputAudioFormat.sampleRate > 0) inputAudioFormat.sampleRate else 44100
        val binHz = rate.toFloat() / n
        val lo = 40f
        val hi = min(12000f, rate / 2f - 1f)
        val db = FloatArray(AudioLevels.BANDS)
        var frameMax = -120f
        for (b in 0 until AudioLevels.BANDS) {
            val f0 = lo * Math.pow((hi / lo).toDouble(), b.toDouble() / AudioLevels.BANDS).toFloat()
            val f1 = lo * Math.pow((hi / lo).toDouble(), (b + 1).toDouble() / AudioLevels.BANDS).toFloat()
            val i0 = max(1, (f0 / binHz).toInt())
            val i1 = max(i0 + 1, (f1 / binHz).toInt())
            var peak = 0f
            for (i in i0 until min(i1, n / 2)) peak = max(peak, sqrt(re[i] * re[i] + im[i] * im[i]))
            // A full-scale sine has amplitude 1.0 after the Hann window: peak / (n/4). The smoothing is applied to the
            // linear magnitude, as an AnalyserNode does, before it becomes decibels.
            mag[b] = SMOOTHING * mag[b] + (1f - SMOOTHING) * (peak / (n / 4f))
            // Music falls ~3 dB per octave towards the treble: tilt the highs up so the bands are comparable.
            db[b] = 20f * kotlin.math.log10(mag[b] + 1e-7f) + b * 0.5f
            if (db[b] > frameMax) frameMax = db[b]
        }
        // Slow gain reference: follows the loudest band gently (up 5% a step, down 0.02 dB a step), so loud and quiet
        // tracks both use the range without the picture ever being rescaled suddenly.
        ref = if (frameMax > ref) ref + (frameMax - ref) * 0.05f else max(-40f, ref - 0.02f)
        val out = FloatArray(AudioLevels.BANDS) { ((db[it] - (ref - RANGE_DB)) / RANGE_DB).coerceIn(0f, 1f) }
        // VU: RMS of the hop per channel, smoothed the same way; -50 dB..0 dB maps to 0..1.
        val cnt = max(1, count)
        val l = sqrt(sqL / cnt)
        val r = sqrt(sqR / cnt)
        sqL = 0f; sqR = 0f; count = 0
        left = SMOOTHING * left + (1f - SMOOTHING) * l
        right = SMOOTHING * right + (1f - SMOOTHING) * r
        AudioLevels.bands = out
        AudioLevels.left = ((20f * kotlin.math.log10(left + 1e-7f) + 50f) / 50f).coerceIn(0f, 1f)
        AudioLevels.right = ((20f * kotlin.math.log10(right + 1e-7f) + 50f) / 50f).coerceIn(0f, 1f)
        AudioLevels.lastUpdateMs = System.currentTimeMillis()
    }

    private fun fft() {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    override fun onFlush() { filled = 0 }
    override fun onReset() { filled = 0; mag.fill(0f); sqL = 0f; sqR = 0f; count = 0; left = 0f; right = 0f; ref = -40f }
}
