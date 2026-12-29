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
    fun aNewDecoderPerChannelIsForAmlogicAndXgimiOnly() {
        assertTrue(needsNewDecoderPerChannel("c2.mtk.avc.decoder", "XGIMI"))
        assertTrue(needsNewDecoderPerChannel(null, "Xgimi"))
        assertTrue(needsNewDecoderPerChannel("c2.amlogic.avc.decoder", "onn"))
        assertFalse(needsNewDecoderPerChannel("c2.mtk.avc.decoder", "Amazon"))
        assertFalse(needsNewDecoderPerChannel(null, null))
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

    /** Report #59: one failure put every later channel on the software decoder, which dropped nine of ten 1080p frames. */
    @Test
    fun oneFailureStaysOnTheHardwareDecoder() {
        val choice = PictureDecoderChoice()
        choice.onChannelStart()
        assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onHardwareFailed("a", 1280, 720, 1_000))
        assertFalse(choice.softwareFor("a"))
        assertFalse(choice.softwareFor("b"))
    }

    @Test
    fun aSecondFailureGoesToSoftwareForThatChannelOnly() {
        val choice = PictureDecoderChoice()
        choice.onHardwareFailed("a", 1280, 720, 1_000)
        assertEquals(PictureDecoderChoice.Next.SOFTWARE, choice.onHardwareFailed("a", 1280, 720, 5_000))
        assertTrue(choice.softwareFor("a"))
        assertFalse(choice.softwareFor("b"))
    }

    @Test
    fun aPictureTooLargeOrOfUnknownSizeNeverGoesToSoftware() {
        for ((w, h) in listOf(1920 to 1080, 3840 to 2160, Format.NO_VALUE to Format.NO_VALUE)) {
            val choice = PictureDecoderChoice()
            choice.onHardwareFailed("a", w, h, 1_000)
            assertEquals(PictureDecoderChoice.Next.NOTHING, choice.onHardwareFailed("a", w, h, 5_000))
            assertFalse(choice.softwareFor("a"))
        }
    }

    @Test
    fun aFailureLongAfterTheLastOneIsTriedOnHardwareAgain() {
        val choice = PictureDecoderChoice()
        choice.onHardwareFailed("a", 1280, 720, 1_000)
        assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onHardwareFailed("a", 1280, 720, 3_600_000))
        choice.onChannelStart()
        assertEquals("a new channel starts afresh", PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onHardwareFailed("b", 1280, 720, 3_601_000))
    }

    @Test
    fun aFrozenPictureStartsAgainOnTheHardwareDecoderFirst() {
        val choice = PictureDecoderChoice()
        // Report #104: each time the guide opened, minutes apart; the channel started again plays on.
        assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onFrozenPicture("a", amlogic = false, nowMs = 0))
        assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onFrozenPicture("a", amlogic = false, nowMs = 60_000))
        assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onFrozenPicture("a", amlogic = false, nowMs = 120_000))
        assertFalse(choice.softwareFor("a"))
        assertEquals("it keeps freezing", PictureDecoderChoice.Next.SOFTWARE, choice.onFrozenPicture("a", amlogic = false, nowMs = 180_000))
        assertTrue(choice.softwareFor("a"))
        assertFalse(choice.softwareFor("b"))
    }

    @Test
    fun freezesFarApartNeverAddUp() {
        val choice = PictureDecoderChoice()
        repeat(10) { assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onFrozenPicture("a", amlogic = false, nowMs = it * 300_000L)) }
    }

    /** Report #240: the hardware decoder froze on every channel. */
    @Test
    fun aPictureFrozenAgainAtOnceIsOneChannelsUntilItHappensOnThree() {
        val choice = PictureDecoderChoice()
        fun freezeTwice(channel: String, nowMs: Long) {
            assertEquals(PictureDecoderChoice.Next.HARDWARE_AGAIN, choice.onFrozenPicture(channel, amlogic = false, nowMs = nowMs))
            assertEquals(PictureDecoderChoice.Next.SOFTWARE, choice.onFrozenPicture(channel, amlogic = false, nowMs = nowMs + 8_000))
        }
        freezeTwice("a", 0)
        freezeTwice("b", 30_000)
        assertTrue(choice.softwareFor("a"))
        assertFalse(choice.softwareFor("d"))
        freezeTwice("c", 60_000)
        assertTrue(choice.softwareFor("d"))

        val onAmlogic = PictureDecoderChoice()
        listOf("a", "b", "c").forEach { assertEquals(PictureDecoderChoice.Next.SOFTWARE, onAmlogic.onFrozenPicture(it, amlogic = true, nowMs = 0)) }
        assertFalse(onAmlogic.softwareFor("d"))
    }
}
