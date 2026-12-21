package app.dayiplayer.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Reports #50, #53, #54: the Amlogic H.264 hardware decoder driver panicked the whole box. */
@RunWith(AndroidJUnit4::class)
class AmlogicGuardTest {
    private fun rendererError(mime: String, code: Int) = ExoPlaybackException.createForRenderer(
        IllegalStateException("decoder"), "MediaCodecRenderer", 0,
        Format.Builder().setSampleMimeType(mime).build(), C.FORMAT_HANDLED, false, code,
    )

    @Test
    fun onlyAmlogicDecodersAreWatched() {
        assertTrue(isAmlogicDecoder("c2.amlogic.avc.decoder"))
        assertTrue(isAmlogicDecoder("OMX.amlogic.avc.decoder.awesome"))
        assertFalse(isAmlogicDecoder("c2.qti.avc.decoder"))
        assertFalse(isAmlogicDecoder("c2.android.avc.decoder"))
        assertFalse(isAmlogicDecoder(null))
    }

    @Test
    fun aPictureDecoderThatFailsIsToldFromASoundDecoderAndFromTheNetwork() {
        assertTrue(videoDecoderFailed(rendererError(MimeTypes.VIDEO_H264, PlaybackException.ERROR_CODE_DECODING_FAILED)))
        assertTrue(videoDecoderFailed(rendererError(MimeTypes.VIDEO_H264, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)))
        assertFalse(videoDecoderFailed(rendererError(MimeTypes.AUDIO_AAC, PlaybackException.ERROR_CODE_DECODING_FAILED)))
        assertFalse(videoDecoderFailed(PlaybackException("x", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
    }

    @Test
    fun aBurstOfDroppedFramesIsToldFromAFewSlowOnes() {
        // Report #54, 10:50:21: 50 + 142 + 50 + 129 + 50 + 50 + 50 frames within about a second.
        val burst = DropBurstWatch()
        val fired = listOf(50, 142, 50, 129).map { burst.onDropped(1_000L, it) }
        assertEquals(listOf(false, false, false, true), fired)

        val slow = DropBurstWatch()
        assertFalse(slow.onDropped(0, 40))
        assertFalse("the window moved on: earlier drops no longer count", slow.onDropped(6_000, 280))
        assertFalse(slow.onDropped(12_000, 290))
    }

    @Test
    fun aChannelChangedAtOnceWaitsOnlyTheRestOfTheGap() {
        assertEquals(0L, zapWaitMs(null, 10_000))
        assertEquals(1_000L, zapWaitMs(10_000, 10_500))
        assertEquals(0L, zapWaitMs(10_000, 11_600))
        assertEquals(1_500L, zapWaitMs(10_000, 10_000))
    }
}
