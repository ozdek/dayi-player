package app.dayiplayer.player

import androidx.media3.common.MimeTypes

/** Sound formats a device can take as they are (a bitstream over HDMI); all others are decoded to PCM first. */
internal fun needsDeviceFormats(mime: String?): Boolean = mime != null && (
    mime == MimeTypes.AUDIO_AC3 || mime == MimeTypes.AUDIO_E_AC3 || mime == MimeTypes.AUDIO_E_AC3_JOC ||
        mime == MimeTypes.AUDIO_AC4 || mime == MimeTypes.AUDIO_TRUEHD || mime.startsWith("audio/vnd.dts") ||
        mime.startsWith("audio/mha1") || mime.startsWith("audio/mhm1")
    )
