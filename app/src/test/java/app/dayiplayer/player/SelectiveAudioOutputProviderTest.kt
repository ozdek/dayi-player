package app.dayiplayer.player

import androidx.media3.common.MimeTypes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Report #50: the device's sound abilities are asked only for formats that can be passed through. */
class SelectiveAudioOutputProviderTest {
    @Test
    fun bitstreamFormatsAskTheDeviceOthersDoNot() {
        listOf(MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC, MimeTypes.AUDIO_AC4, MimeTypes.AUDIO_TRUEHD, MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD)
            .forEach { assertTrue(it, SelectiveAudioOutputProvider.needsDeviceFormats(it)) }
        listOf(MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2, MimeTypes.AUDIO_OPUS, MimeTypes.AUDIO_RAW, null)
            .forEach { assertFalse(it ?: "null", SelectiveAudioOutputProvider.needsDeviceFormats(it)) }
    }
}
