package app.dayiplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainThreadWatchdogTest {

    @Test
    fun theSecondLookGoesRightUnderTheFirst() {
        val first = "[main RUNNABLE] < A.a:1\n[worker RUNNABLE] < B.b:2\n"
        assertEquals(
            "[main RUNNABLE] < A.a:1\n1 s later, still not answering: [main BLOCKED] < C.c:3\n[worker RUNNABLE] < B.b:2\n",
            MainThreadWatchdog.withSecondLook(first, "[main BLOCKED] < C.c:3\n", answered = false),
        )
    }

    @Test
    fun aMainThreadThatCameBackIsSaidSo() {
        assertEquals(
            "[main RUNNABLE]\n1 s later, answering again: [main RUNNABLE]\n",
            MainThreadWatchdog.withSecondLook("[main RUNNABLE]\n", "[main RUNNABLE]\n", answered = true),
        )
    }

    @Test
    fun theLengthGoesAheadOfTheStacks() {
        val length = MainThreadWatchdog.length(7_400L, answered = true)
        assertEquals("answering again after about 7s", length)
        assertEquals(
            "main thread has not answered for 5s (dump 1)\n$length\n[main RUNNABLE] < A.a:1\n",
            MainThreadWatchdog.withLength("main thread has not answered for 5s (dump 1)\n[main RUNNABLE] < A.a:1\n", length),
        )
        assertEquals("still not answering after 11s", MainThreadWatchdog.length(11_000L, answered = false))
    }

    @Test
    fun theGuideSaysHowMuchItHolds() {
        val rows = listOf(GuideLoad.Row().apply { tiles = 4; programmes = 30 }, GuideLoad.Row().apply { tiles = 3; programmes = 12 })
        rows.forEach(GuideLoad::show)
        try {
            assertEquals("guide on screen: 2 rows, 7 programme tiles, 42 programmes in those rows", GuideLoad.describe())
        } finally {
            rows.forEach(GuideLoad::hide)
        }
        assertNull(GuideLoad.describe())
    }
}
