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

/** What the radio visualiser reads: smoothed band levels (0..1), overall level and a beat pulse. Written on the audio thread. */
object AudioLevels {
    const val BANDS = 24
    @Volatile var bands = FloatArray(BANDS)
    @Volatile var level = 0f
    /** 1 on a beat, falling back to 0. */
    @Volatile var beat = 0f
    @Volatile var lastUpdateMs = 0L
    fun fresh(nowMs: Long = System.currentTimeMillis()) = nowMs - lastUpdateMs < 400
}

/**
 * Passes the sound through untouched while listening to it: every 1024 frames a small FFT gives band levels for
 * the visualiser. 16-bit PCM only (what the plain-stereo sink uses); other formats are left alone and the
 * visualiser falls back to its own animation. Needs no microphone permission: it reads the player's own samples.
 */
@UnstableApi
class AudioLevelProcessor : BaseAudioProcessor() {
    private val n = 1024
    private companion object { const val RANGE_DB = 42f }
    private val window = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val mono = FloatArray(n)
    private var filled = 0
    private var channels = 2
    private var smooth = FloatArray(AudioLevels.BANDS)
    private var avgEnergy = 0f
    private var beatValue = 0f
    private var ref = -42f
    private var prevBass = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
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
            for (c in 0 until channels) sum += view.short / 32768f
            mono[filled++] = sum / channels
            if (filled == n) {
                analyse()
                // 50% overlap: keep the newest half so the display updates twice as often (~86 fps at 44.1 kHz).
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
        var rms = 0f
        for (i in 0 until n) { re[i] = mono[i] * window[i]; im[i] = 0f; rms += mono[i] * mono[i] }
        rms = sqrt(rms / n)
        fft()
        val out = FloatArray(AudioLevels.BANDS)
        val raw = FloatArray(AudioLevels.BANDS)
        var frameMax = -120f
        // Log-spaced bands from ~40 Hz up to ~12 kHz (bin width = sampleRate / n).
        val rate = if (inputAudioFormat.sampleRate > 0) inputAudioFormat.sampleRate else 44100
        val binHz = rate.toFloat() / n
        val lo = 40f
        val hi = min(12000f, rate / 2f - 1f)
        var bass = 0f
        for (b in 0 until AudioLevels.BANDS) {
            val f0 = lo * Math.pow((hi / lo).toDouble(), b.toDouble() / AudioLevels.BANDS).toFloat()
            val f1 = lo * Math.pow((hi / lo).toDouble(), (b + 1).toDouble() / AudioLevels.BANDS).toFloat()
            val i0 = max(1, (f0 / binHz).toInt())
            val i1 = max(i0 + 1, (f1 / binHz).toInt())
            var peak = 0f
            for (i in i0 until min(i1, n / 2)) peak = max(peak, sqrt(re[i] * re[i] + im[i] * im[i]))
            // Amplitude of a full-scale sine is 1.0 after the Hann window (coherent gain 0.5, n/2 bins): peak / (n/4).
            // Music falls ~3 dB per octave towards the treble, so tilt the highs up to make all bands comparable.
            val db = 20f * kotlin.math.log10(peak / (n / 4f) + 1e-7f) + b * 0.5f
            raw[b] = db
            if (db > frameMax) frameMax = db
        }
        // Auto gain: reference follows the recent peak (fast up, slow down) so loud and quiet tracks both use the
        // full 0..1 range instead of sitting at 100%. The floor stops silence from being boosted into noise.
        ref = max(max(frameMax, -42f), ref - 0.12f)
        for (b in 0 until AudioLevels.BANDS) {
            val x = ((raw[b] - (ref - RANGE_DB)) / RANGE_DB).coerceIn(0f, 1f)
            out[b] = x * x * (1.6f - 0.6f * x) // gentle expansion: quiet bands stay low, peaks stand out
            if (b < 4) bass += out[b]
        }
        bass /= 4f
        // Fast attack, quick decay.
        for (b in out.indices) smooth[b] = if (out[b] > smooth[b]) smooth[b] + (out[b] - smooth[b]) * 0.85f else smooth[b] * 0.62f + out[b] * 0.38f
        avgEnergy = avgEnergy * 0.96f + bass * 0.04f
        beatValue = if (bass > avgEnergy * 1.3f && bass > 0.3f && bass > prevBass) 1f else beatValue * 0.8f
        prevBass = bass
        AudioLevels.bands = smooth.copyOf()
        AudioLevels.level = ((20f * kotlin.math.log10(rms + 1e-7f) + 50f) / 40f).coerceIn(0f, 1f)
        AudioLevels.beat = beatValue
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
    override fun onReset() { filled = 0; smooth = FloatArray(AudioLevels.BANDS); avgEnergy = 0f; beatValue = 0f; ref = -42f; prevBass = 0f }
}
