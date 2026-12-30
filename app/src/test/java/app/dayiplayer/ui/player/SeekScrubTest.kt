package app.dayiplayer.ui.player

import app.dayiplayer.player.PlaybackEngine
import app.dayiplayer.player.SeekInfo
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeekScrubTest {

    private var info: SeekInfo? = SeekInfo(positionMs = 600_000, durationMs = TWO_HOURS, live = false)
    private val seeks = mutableListOf<Long>()
    private val engine = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(PlaybackEngine::class.java)) { _, method, args ->
        when (method.name) {
            "seekInfo" -> info
            "seekTo" -> { seeks += args!![0] as Long; Unit }
            else -> error(method.name)
        }
    } as PlaybackEngine

    @Test
    fun aPressSeeksTenSecondsWhenLetGo() = runTest {
        val scrub = SeekScrub(engine, backgroundScope) { currentTime }
        scrub.press(1)
        assertEquals("nothing is asked of the player while the key is down", emptyList<Long>(), seeks)
        scrub.release()
        assertEquals(listOf(610_000L), seeks)
        assertEquals(null, scrub.targetMs)
    }

    @Test
    fun aHeldKeyRunsThroughTheFilmAndSeeksOnce() = runTest {
        val scrub = SeekScrub(engine, backgroundScope) { currentTime }
        scrub.press(1)
        advanceTimeBy(9_000)
        scrub.press(1) // the key repeating by itself
        assertTrue("well past half an hour after 9 s: ${scrub.targetMs}", scrub.targetMs!! > 30 * 60_000L)
        advanceTimeBy(8_000)
        assertEquals("stops short of the end", TWO_HOURS - 5_000, scrub.targetMs)
        assertTrue(seeks.isEmpty())
        scrub.release()
        assertEquals(listOf(TWO_HOURS - 5_000), seeks)
    }

    @Test
    fun backStopsAtTheStart() = runTest {
        val scrub = SeekScrub(engine, backgroundScope) { currentTime }
        scrub.press(-1)
        advanceTimeBy(20_000)
        scrub.release()
        assertEquals(listOf(0L), seeks)
    }

    @Test
    fun nothingHappensWhereThereIsNothingToSeek() = runTest {
        info = null
        val scrub = SeekScrub(engine, backgroundScope) { currentTime }
        assertFalse(scrub.press(1))
        scrub.release()
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun aShortEpisodeIsNotCrossedInABlink() {
        assertEquals(33_000L, holdStepMs(20_000, null, durationMs = 22 * 60_000L))
        assertEquals(180_000L, holdStepMs(20_000, null, durationMs = TWO_HOURS))
        assertEquals(10_000L, holdStepMs(20_000, null, durationMs = 60_000))
    }

    private companion object {
        const val TWO_HOURS = 7_200_000L
    }
}
