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

class WatchStatsTest {

    @Test
    fun evenFramesGiveNoUnevenOrRepeated() {
        val w = WatchStats(everyMs = 30_000)
        w.begin(0, 0, 0)
        (0 until 50).forEach { w.onFrame(it * 40_000L) }
        val line = w.summary(30_000, 15_000_000, 3, 4_000, "c2.dec", 1920, 1080, force = false)!!
        // 15 MB in 30 s = 4.0 Mb/s
        assertEquals("Watched 30 s · 1920×1080 · c2.dec · 4.0 Mb/s · 50 frames shown, 3 dropped · frame gap avg 40.0 ms, max 40 ms · 0 uneven, 0 repeated stamps · buffer 4.0 s", line)
    }

    @Test
    fun repeatedStampsAndUnevenGapsAreCounted() {
        val w = WatchStats(everyMs = 1_000)
        w.begin(0, 0, 0)
        // 40, 40, then two frames with one stamp (0), then an 80 ms gap
        listOf(0L, 40_000, 80_000, 80_000, 160_000).forEach { w.onFrame(it) }
        val line = w.summary(2_000, 0, 0, 0, null, 0, 0, force = false)!!
        assertEquals("Watched 2 s · 0.0 Mb/s · 5 frames shown, 0 dropped · frame gap avg 53.3 ms, max 80 ms · 1 uneven, 1 repeated stamps · buffer 0.0 s", line)
    }

    @Test
    fun noLineBeforeItsTimeOrBeforeTheFirstFrame() {
        val w = WatchStats(everyMs = 30_000)
        assertNull(w.summary(40_000, 0, 0, 0, null, 0, 0, force = true)) // nothing began
        w.begin(0, 0, 0)
        assertNull(w.summary(10_000, 0, 0, 0, null, 0, 0, force = false))
        assertNull(w.summary(2_000, 0, 0, 0, null, 0, 0, force = true)) // under 3 s: not worth a line
        w.reset()
        assertNull(w.summary(40_000, 0, 0, 0, null, 0, 0, force = true))
    }

    @Test
    fun dropLinesAreCapped() {
        val w = WatchStats(maxDropLines = 2)
        assertEquals(listOf(true, true, false), List(3) { w.mayNoteDrop() })
        w.reset()
        assertEquals(true, w.mayNoteDrop())
    }
}
