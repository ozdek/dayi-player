package app.dayiplayer.ui.player

import app.dayiplayer.player.PlaybackStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsLinesTest {
    private val stats = PlaybackStats(videoCodec = "HEVC", width = 3840, height = 2160, frameRate = 23.976f, audioCodec = "EAC3", audioChannels = 6, sampleRate = 48000, bandwidthKbps = 25_000, decoder = "c2.qti.hevc.decoder")

    @Test
    fun connectionLineCarriesTheMegabyteSpeed() {
        val lines = statsLines(stats, "3.1 MB/s").toMap()
        assertEquals("25.0 Mbps · 3.1 MB/s", lines.getValue("Connection"))
    }

    @Test
    fun decoderLineShowsOnlyWhenKnown() {
        assertTrue(statsLines(stats).any { it.first == "Decoder" && it.second == "c2.qti.hevc.decoder" })
        assertTrue(statsLines(stats.copy(decoder = null)).none { it.first == "Decoder" })
    }

    @Test
    fun speedAloneStillFillsAnUnknownBandwidth() {
        assertEquals("1.0 MB/s", statsLines(PlaybackStats(), "1.0 MB/s").toMap().getValue("Connection"))
        assertEquals("—", statsLines(PlaybackStats()).toMap().getValue("Connection"))
    }
}
