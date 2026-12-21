package app.dayiplayer.player

import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

/** Report #58: a 4K HDR channel looked blue on a TV without HDR; the viewer is told, and only then. */
@RunWith(AndroidJUnit4::class)
class HdrSupportTest {
    private fun hevc(space: Int = Format.NO_VALUE, transfer: Int = Format.NO_VALUE) = Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H265)
        .setColorInfo(ColorInfo.Builder().setColorSpace(space).setColorTransfer(transfer).build()).build()

    @Test
    fun hdrIsReadFromTheStreamsColours() {
        assertEquals("HDR10", HdrSupport.kindOf(hevc(C.COLOR_SPACE_BT2020, C.COLOR_TRANSFER_ST2084)))
        assertEquals("HLG", HdrSupport.kindOf(hevc(C.COLOR_SPACE_BT2020, C.COLOR_TRANSFER_HLG)))
        assertEquals("broadcast HLG that names only BT.2020", "BT.2020", HdrSupport.kindOf(hevc(C.COLOR_SPACE_BT2020)))
        assertEquals("Dolby Vision", HdrSupport.kindOf(Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).build()))
    }

    @Test
    fun ordinaryAndUnknownPicturesAreNotHdr() {
        assertNull(HdrSupport.kindOf(hevc(C.COLOR_SPACE_BT709, C.COLOR_TRANSFER_SDR)))
        assertNull(HdrSupport.kindOf(hevc(C.COLOR_SPACE_BT2020, C.COLOR_TRANSFER_SDR)))
        assertNull(HdrSupport.kindOf(hevc()))
        assertNull(HdrSupport.kindOf(Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()))
    }

    @Test
    fun theNoticeNeedsHdrVideoAndAScreenKnownToTakeNone() {
        assertTrue(HdrSupport.mismatch("HLG", emptyList()))
        assertFalse("an HDR TV", HdrSupport.mismatch("HLG", listOf(2)))
        assertFalse("a device that doesn't say", HdrSupport.mismatch("HLG", null))
        assertFalse("an ordinary channel", HdrSupport.mismatch(null, emptyList()))
    }
}
