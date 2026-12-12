package app.dayiplayer.ui.radio

import app.dayiplayer.ui.radio.calm.CalmMotion
import app.dayiplayer.ui.radio.calm.CalmSpring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The visualisers must stay calm (WCAG 2.3.1: nothing may flash more than 3 times a second). */
class CalmMotionTest {
    /** A target flipping 0↔1 ten times a second (a hard kick pattern) must barely move the drawn value. */
    @Test
    fun fastTargetFlipsAreSmoothedAway() {
        var v = 0f
        var min = 1f
        var max = 0f
        for (frame in 0 until 600) {
            v = CalmMotion.ease(v, if ((frame / 3) % 2 == 0) 1f else 0f, 16.667f)
            if (frame > 120) { min = minOf(min, v); max = maxOf(max, v) }
        }
        assertTrue("swing ${max - min}", max - min < 0.25f)
    }

    @Test
    fun easingIsFrameRateIndependent() {
        var a = 0f
        repeat(60) { a = CalmMotion.ease(a, 1f, 16.667f) }
        var b = 0f
        repeat(30) { b = CalmMotion.ease(b, 1f, 33.333f) }
        assertEquals(a, b, 0.01f)
    }

    @Test
    fun springNeverOvershootsAndNeverJumps() {
        val s = CalmSpring(0f)
        var prev = 0f
        for (frame in 0 until 300) {
            val x = s.step(1f, 16.667f)
            assertTrue(x <= 1.01f)
            assertTrue("step ${x - prev}", x - prev < 0.05f)
            prev = x
        }
        assertEquals(1f, prev, 0.02f)
    }
}
