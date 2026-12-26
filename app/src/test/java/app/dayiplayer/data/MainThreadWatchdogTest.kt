package app.dayiplayer.data

import org.junit.Assert.assertEquals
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
}
