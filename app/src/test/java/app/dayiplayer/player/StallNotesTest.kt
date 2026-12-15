package app.dayiplayer.player

import app.dayiplayer.player.StallNotes.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StallNotesTest {

    @Test
    fun theStartOfAChannelIsNotAStall() {
        val n = StallNotes()
        n.onBufferingStart(Reading(0, 0, 0, 0))
        assertNull(n.onBufferingEnd(Reading(1_500, 2_000, 1_000_000, 0), "dec", 1920, 1080))
    }

    @Test
    fun aStallAfterPlayingGetsOneLine() {
        val n = StallNotes()
        n.onPlaying()
        n.onBufferingStart(Reading(10_000, 300, 5_000_000, 4))
        val line = n.onBufferingEnd(Reading(12_400, 3_000, 6_200_000, 16), "c2.qti.avc.decoder", 1920, 1080)
        // 1.2 MB in 2.4 s = 4.0 Mb/s
        assertEquals("Stalled 2.4 s · buffer was 0.3 s, now 3.0 s · 4.0 Mb/s during · 12 frames dropped · 1920×1080 · c2.qti.avc.decoder", line)
        assertNull(n.onBufferingEnd(Reading(13_000, 3_000, 6_300_000, 16), null, 0, 0)) // not stalled any more
    }

    @Test
    fun shortStallsAndFloodsAreLeftOut() {
        val n = StallNotes(maxPerChannel = 2, minStallMs = 200)
        n.onPlaying()
        n.onBufferingStart(Reading(0, 0, 0, 0))
        assertNull(n.onBufferingEnd(Reading(100, 0, 0, 0), null, 0, 0))
        repeat(2) { i ->
            n.onBufferingStart(Reading(1_000L * (i + 1), 0, 0, 0))
            assertEquals(true, n.onBufferingEnd(Reading(1_000L * (i + 1) + 500, 0, 0, 0), null, 0, 0) != null)
        }
        n.onBufferingStart(Reading(5_000, 0, 0, 0))
        assertNull(n.onBufferingEnd(Reading(6_000, 0, 0, 0), null, 0, 0))
    }

    @Test
    fun aNewConnectionStartsOver() {
        val n = StallNotes()
        n.onPlaying()
        n.reset()
        n.onBufferingStart(Reading(0, 0, 0, 0))
        assertNull(n.onBufferingEnd(Reading(1_000, 0, 0, 0), null, 0, 0))
    }
}
