package app.dayiplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetSpeedTest {
    @Test
    fun firstSampleOnlySetsTheBaseline() {
        assertEquals(0.0, SpeedSmoother().add(5_000_000, 1.0), 0.0)
    }

    @Test
    fun steadyStreamReadsItsRate() {
        val s = SpeedSmoother()
        s.add(0, 1.0)
        assertEquals(2_000_000.0, s.add(2_000_000, 1.0), 0.0)
        assertEquals(2_000_000.0, s.add(4_000_000, 1.0), 0.0)
    }

    @Test
    fun aBurstIsSmoothedNotJumped() {
        val s = SpeedSmoother()
        s.add(0, 1.0); s.add(1_000_000, 1.0)
        val after = s.add(1_000_000 + 10_000_000, 1.0)
        assertTrue(after > 1_000_000 && after < 10_000_000)
    }

    @Test
    fun speedTextHasOneDecimal() {
        assertTrue(speedText(5_240_000.0).let { it.startsWith("41.9") && it.endsWith("Mb/s") })
    }
}
