package app.dayiplayer.ui.library

import app.dayiplayer.core.xtream.XtreamEpisode
import app.dayiplayer.data.LibraryRepository
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.data.Media
import app.dayiplayer.data.Paused
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The series page's Play: where the viewer goes on. */
class SeriesStartTest {
    private val episodes = (1..3).map { XtreamEpisode(it.toLong(), 1, it, "E$it", "mp4", null, null, 1500) }

    private fun watched(id: Long, at: Long, finished: Boolean, updated: Long) =
        WatchProgressEntity(1, LibraryRepository.episodeKey(id), "E$id", null, at, 1_500_000, updated, seriesId = 7, finished = finished)

    @Test fun nothingWatchedStartsAtTheFirst() {
        assertEquals(SeriesStart(episodes[0], 0, resume = false, next = false), seriesStart(episodes, emptyList()))
    }

    @Test fun stoppedInOneResumesIt() {
        assertEquals(SeriesStart(episodes[1], 60_000, resume = true, next = false), seriesStart(episodes, listOf(watched(1, 0, true, 1), watched(2, 60_000, false, 2))))
    }

    @Test fun finishedOneGoesToTheNext() {
        assertEquals(SeriesStart(episodes[2], 0, resume = false, next = true), seriesStart(episodes, listOf(watched(2, 1_500_000, true, 5), watched(1, 30_000, false, 1))))
    }

    @Test fun allSeenStartsAgain() {
        assertEquals(SeriesStart(episodes[0], 0, resume = false, next = false), seriesStart(episodes, listOf(watched(3, 1_500_000, true, 9))))
    }

    @Test fun noEpisodesNoPlay() {
        assertNull(seriesStart(emptyList(), emptyList()))
    }

    @Test fun watchedOnSimklSinceThenMovesOn() {
        assertEquals(SeriesStart(episodes[2], 0, resume = false, next = true), seriesStart(episodes, listOf(watched(1, 30_000, false, 1)), setOf(1 to 1, 1 to 2), 3_600_000))
        assertEquals(SeriesStart(episodes[1], 0, resume = false, next = true), seriesStart(episodes, emptyList(), setOf(1 to 1), 3_600_000))
    }

    @Test fun whatWasWatchedHereAfterSimklStays() {
        assertEquals(SeriesStart(episodes[0], 30_000, resume = true, next = false), seriesStart(episodes, listOf(watched(1, 30_000, false, 7_200_000)), setOf(1 to 1, 1 to 2), 3_600_000))
    }

    @Test fun pausedOnSimklResumesThere() {
        val timed = episodes.map { it.copy(durationSec = 1000) }
        val pause = Paused(Media(show = true, title = "X", year = null), 1, 2, 30f, 3_600_000)
        assertEquals(SeriesStart(timed[1], 300_000, resume = true, next = false), seriesStart(timed, listOf(watched(1, 30_000, false, 1)), paused = pause))
        // Played here after that pause: this device knows best.
        assertEquals(seriesStart(timed, listOf(watched(1, 30_000, false, 7_200_000))), seriesStart(timed, listOf(watched(1, 30_000, false, 7_200_000)), paused = pause))
    }
}
