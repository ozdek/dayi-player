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
    private val window = FloatArray(n) { (0.5 - 0.5 * cos(2 * PI * it / (n - 1))).toFloat() }
    private val re = FloatArray(n)
    private val im = FloatArray(n)
    private val mono = FloatArray(n)
    private var filled = 0
    private var channels = 2
    private var smooth = FloatArray(AudioLevels.BANDS)
    private var avgEnergy = 0f
    private var beatValue = 0f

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
            if (filled == n) { analyse(); filled = 0 }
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
            // dB-ish compression into 0..1.
            val v = (20f * kotlin.math.log10(peak / 8f + 1e-6f) + 40f) / 50f
            out[b] = v.coerceIn(0f, 1f)
            if (b < 4) bass += out[b]
        }
        for (b in out.indices) smooth[b] = if (out[b] > smooth[b]) out[b] else smooth[b] * 0.82f + out[b] * 0.18f
        avgEnergy = avgEnergy * 0.95f + bass * 0.05f
        beatValue = if (bass > avgEnergy * 1.35f && bass > 0.6f) 1f else beatValue * 0.85f
        AudioLevels.bands = smooth.copyOf()
        AudioLevels.level = (rms * 4f).coerceIn(0f, 1f)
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
    override fun onReset() { filled = 0; smooth = FloatArray(AudioLevels.BANDS); avgEnergy = 0f; beatValue = 0f }
}
