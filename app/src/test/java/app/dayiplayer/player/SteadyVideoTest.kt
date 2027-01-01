package app.dayiplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerWatchTest {
    @Test
    fun aThreadThatAnswersIsFine() {
        val w = AnswerWatch()
        for (t in 0L..60_000 step 250) assertFalse(w.onSample(t) { it() })
        assertEquals(0, w.silentMs(60_000))
    }

    @Test
    fun aHungOneIsToldOnceAndThenAfresh() {
        val w = AnswerWatch()
        val told = (0L..11_000 step 250).filter { t -> w.onSample(t) {} }
        assertEquals(listOf(6_000L), told)
    }

    @Test
    fun aLateAnswerIsAnAnswer() {
        val w = AnswerWatch()
        var answer: () -> Unit = {}
        w.onSample(0) { answer = it }
        assertEquals(5_000, w.silentMs(5_000))
        answer()
        assertEquals(0, w.silentMs(5_000))
        assertFalse(w.onSample(6_000) { it() })
        assertTrue(w.silentMs(7_000) == 0L)
    }

    /** Report 703: slow at its first start, but its tracks and decoder had just been told. */
    @Test
    fun aThreadHeardFromInAnotherWayIsNotHung() {
        val w = AnswerWatch()
        assertFalse(w.onSample(0) {})
        w.reset()
        assertFalse(w.onSample(6_000) {})
        assertEquals(0, w.silentMs(6_000))
    }
}

class LatePictureTest {
    /** GitHub #224, 1.6.3: a decoder slower than 25 pictures a second was never let catch up, and played in slow motion. */
    @Test
    fun aPictureHalfASecondLateIsLeftToMedia3() {
        assertTrue("a little late, 40 ms after the last one", showThoughLate(-100_000, 50_000))
        assertFalse("the last one was just shown", showThoughLate(-100_000, 20_000))
        assertFalse("in time", showThoughLate(-10_000, 50_000))
        assertFalse("so late that Media3 goes on at the next key frame", showThoughLate(-600_000, 50_000))
    }

    @Test
    fun aNewSizeGetsANewDecoderOnTheChipsThatNeedIt() {
        assertTrue(listOf("c2.amlogic.avc.decoder", "OMX.amlogic.avc.decoder.awesome2", "OMX.Nvidia.h264.decode", "c2.android.avc.decoder").all(::needsNewDecoderForSize))
        assertTrue(listOf("OMX.MTK.VIDEO.DECODER.AVC", "c2.mtk.avc.decoder", "OMX.rk.video_decoder.avc").none(::needsNewDecoderForSize))
    }
}

class OwnRefreshTest {
    private val refresh = OwnRefresh()

    /** The refreshes (counted from 0) that pictures meant for [wanted] go to on a screen of 60 Hz; null: left out. */
    private fun shown(vararg wanted: Int, ns: Long = 16_666_667L) = wanted.map { w -> refresh.place(1_000_000_000L + w * ns, ns)?.let { ((it - 1_000_000_000L + ns / 2) / ns).toInt() } }

    /** Report 634: both halves of an interlaced picture had the same time. 25 of them a second at 60 Hz are 2 or 3 refreshes apart. */
    @Test
    fun theSecondOfTwoWithTheSameTimeTakesTheNextRefresh() {
        assertEquals(listOf(0, 1, 2, 3, 5, 6, 7, 8), shown(0, 0, 2, 2, 5, 5, 7, 7))
    }

    /** Reports 622, 625: now and then two fall together, and the next refresh is free. */
    @Test
    fun oneThatFallsOnTheLastOnesRefreshMovesOn() {
        assertEquals(listOf(0, 1, 2, 3, 4), shown(0, 1, 1, 3, 4))
    }

    /** 120 pictures a second on 60 Hz: half of them still go, and the picture never falls behind by more than one refresh. */
    @Test
    fun thoseTheScreenHasNoRoomForAreLeftOut() {
        val wanted = (0 until 60).flatMap { listOf(it, it) }
        val at = shown(*wanted.toIntArray())
        assertEquals("the 60 refreshes, and the one it is behind", 61, at.count { it != null })
        assertTrue(at.filterNotNull().zipWithNext().all { (a, b) -> b == a + 1 })
        wanted.zip(at).forEach { (w, a) -> assertTrue("$w at $a", a == null || a - w in 0..1) }
    }

    @Test
    fun anotherPlaceInTheStreamStartsAfresh() {
        shown(100, 101)
        assertEquals(listOf(null, 3, 4), shown(2, 3, 4))
        refresh.reset()
        assertEquals(listOf(1, 2), shown(1, 2))
    }

    /** A screen that doesn't say how fast it is: as Media3 does it. */
    @Test
    fun withoutTheScreensRateOnlyTheSameTimeIsLeftOut() {
        assertEquals(5L, refresh.place(5, 0))
        assertNull(refresh.place(5, 0))
        assertEquals(6L, refresh.place(6, 0))
    }
}
