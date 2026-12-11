package app.dayiplayer.core.radio

import org.junit.Test
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class RadioDetectorTest {
    @Test fun groupNamesMark() {
        assertTrue(RadioDetector.isRadio("Power", "Radyo", "http://x/live"))
        assertTrue(RadioDetector.isRadio("Kral", "TR | RADYOLAR", "http://x/live"))
        assertTrue(RadioDetector.isRadio("Europa", "Rádio PT", "http://x/live"))
    }
    @Test fun channelNamesMark() {
        assertTrue(RadioDetector.isRadio("Radio Paradise", null, "http://x/live"))
        assertTrue(RadioDetector.isRadio("Süper FM", null, "http://x/live"))
        assertTrue(RadioDetector.isRadio("Virgin 98.1 FM", null, "http://x/live"))
    }
    @Test fun streamLinksMark() {
        assertTrue(RadioDetector.isRadio("Jazz", "Music", "http://a.b/stream.mp3"))
        assertTrue(RadioDetector.isRadio("Jazz", "Music", "http://a.b/live.aac?x=1"))
    }
    @Test fun tvStaysTv() {
        assertFalse(RadioDetector.isRadio("TRT 1 HD", "Ulusal", "http://a.b/live/1.m3u8"))
        assertFalse(RadioDetector.isRadio("beIN Sports 1", "Spor", "http://a.b/live/2.ts"))
        assertFalse(RadioDetector.isRadio("Fox Life", "Entertainment", "http://a.b/3.m3u8"))
    }
}
