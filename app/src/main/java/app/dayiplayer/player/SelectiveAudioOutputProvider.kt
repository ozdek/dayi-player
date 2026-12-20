package app.dayiplayer.player

import android.content.Context
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import app.dayiplayer.data.EventLog

/**
 * "Audio passthrough" asks the device which sound formats its HDMI/audio chain takes (Media3 probes the audio system and keeps
 * listening to it), and it did so for every stream, also plain AAC or MP2 that is decoded to PCM anyway. On a box whose audio
 * HAL is patched (a Magisk lossless-audio module), report #50 (onn 4K Pro) had the whole system restart shortly after such
 * channel changes. Here the device is asked only for the formats that can really be passed through (Dolby, DTS, TrueHD...);
 * every other stream gets the same plain PCM output as with "Audio passthrough" off.
 */
@UnstableApi
class SelectiveAudioOutputProvider(
    context: Context,
    private val note: (String) -> Unit = { EventLog.note("Audio", it) },
) : AudioOutputProvider {

    /** No context: fixed stereo-PCM abilities, nothing asked of the device. */
    private val plain = AudioTrackAudioOutputProvider.Builder(null).build()

    /** With a context: the device's real abilities, asked only when this provider is used (and kept up to date from then on). */
    private val full = AudioTrackAudioOutputProvider.Builder(context).build()

    private var lastNote = ""

    override fun getFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport =
        pick(formatConfig.format.sampleMimeType).getFormatSupport(formatConfig)

    override fun getOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig {
        val format = formatConfig.format
        val viaDevice = needsDeviceFormats(format.sampleMimeType)
        val config = (if (viaDevice) full else plain).getOutputConfig(formatConfig)
        // One line per change of output, for reports (a restart after changing channels left nothing to go on).
        val line = (if (viaDevice) "device asked for formats" else "plain PCM, device not asked") +
            " · in ${format.sampleMimeType} ${format.channelCount} ch ${format.sampleRate} Hz" +
            " · out encoding ${config.encoding}, ${config.sampleRate} Hz, channel mask ${config.channelMask}" +
            (if (config.isOffload) ", offload" else "") + (if (config.isTunneling) ", tunnelled" else "")
        if (line != lastNote) { lastNote = line; note(line) }
        return config
    }

    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput =
        (if (Util.isEncodingLinearPcm(config.encoding)) plain else full).getAudioOutput(config)

    override fun addListener(listener: AudioOutputProvider.Listener) {
        plain.addListener(listener)
        full.addListener(listener)
    }

    override fun removeListener(listener: AudioOutputProvider.Listener) {
        plain.removeListener(listener)
        full.removeListener(listener)
    }

    override fun release() {
        plain.release()
        full.release()
    }

    private fun pick(mime: String?): AudioOutputProvider = if (needsDeviceFormats(mime)) full else plain

    companion object {
        /** Formats a device can take as they are (a bitstream over HDMI); all others are decoded to PCM first. */
        fun needsDeviceFormats(mime: String?): Boolean = mime != null && (
            mime == MimeTypes.AUDIO_AC3 || mime == MimeTypes.AUDIO_E_AC3 || mime == MimeTypes.AUDIO_E_AC3_JOC ||
                mime == MimeTypes.AUDIO_AC4 || mime == MimeTypes.AUDIO_TRUEHD || mime.startsWith("audio/vnd.dts") ||
                mime.startsWith("audio/mha1") || mime.startsWith("audio/mhm1")
            )
    }
}
