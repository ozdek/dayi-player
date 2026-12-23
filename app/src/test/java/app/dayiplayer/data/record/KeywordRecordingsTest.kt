package app.dayiplayer.data.record

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.DayiPlayerApp
import app.dayiplayer.data.ProgrammeHit
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.FavoriteEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.data.db.RecordingEntity
import app.dayiplayer.data.db.RecordingStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Record by keyword: which titles count, and one recording per programme however many channels show it. */
@RunWith(AndroidJUnit4::class)
class KeywordRecordingsTest {
    private val app = ApplicationProvider.getApplicationContext<DayiPlayerApp>()
    private val db get() = app.graph.db
    private val h = 3_600_000L

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    private fun channel(key: String, ref: String = "1:$key", playlist: Long = 1, index: Int = 0, group: String? = null) = ChannelEntity(
        playlistId = playlist, stableKey = key, number = 1, name = key, groupName = group, logoUrl = null, streamUrl = "s$key",
        tvgId = key, tvgName = null, userAgent = null, referrer = null, epgRef = ref, logoFallback = null,
        catchupDays = null, sortIndex = index, syncStamp = 0,
    )

    private fun hit(key: String, title: String, start: Long, episode: String? = null, stop: Long = start + h, playlist: Long = 1) =
        ProgrammeHit(ProgrammeEntity(sourceId = 1, epgRef = "1:$key", startMs = start, stopMs = stop, title = title, episode = episode, generation = 0), channel(key, playlist = playlist))

    private fun recording(title: String, start: Long, status: String, key: String = "x") =
        RecordingEntity(playlistId = 1, stableKey = key, channelName = key, title = title, startMs = start, stopMs = start + h, status = status)

    @Test
    fun wordsMatchWhateverTheirCaseAccentsAndEndings() {
        assertTrue(KeywordRecordings.matches("galatasaray", "Süper Lig: GALATASARAY - Fenerbahçe"))
        assertTrue(KeywordRecordings.matches("Galatasaray", "Galatasaraylılar"))
        assertTrue(KeywordRecordings.matches("besiktas", "Beşiktaş'ın Maçı"))
        assertTrue(KeywordRecordings.matches("INGILTERE", "İngiltere Ligi"))
        assertTrue("every word, in any order", KeywordRecordings.matches("fenerbahce galatasaray", "Galatasaray - Fenerbahçe"))
        assertFalse(KeywordRecordings.matches("galatasaray besiktas", "Galatasaray - Fenerbahçe"))
        assertFalse("not inside a word", KeywordRecordings.matches("saray", "Galatasaray"))
        assertTrue(KeywordRecordings.matches("f1", "F1: Monaco"))
        assertFalse("short words are whole words", KeywordRecordings.matches("f1", "F16 Pilotları"))
        assertTrue(KeywordRecordings.matches("新闻", "晚间新闻联播"))
        assertFalse(KeywordRecordings.matches(" - ", "a - b"))
    }

    @Test
    fun tooShortKeywordsAreRefused() {
        assertEquals("Formula 1", KeywordRecordings.clean("  Formula   1 "))
        assertNull(KeywordRecordings.clean("  "))
        assertNull(KeywordRecordings.clean("a!"))
        assertEquals("新闻", KeywordRecordings.clean("新闻"))
    }

    @Test
    fun aProgrammeOnSeveralChannelsIsBookedOnceOnTheBest() = runBlocking {
        val hits = listOf(hit("best", "Derby", 2 * h), hit("other", "Derby", 2 * h + 5 * 60_000), hit("other", "Derby", 9 * h))
        assertEquals(listOf("best" to 2 * h, "other" to 9 * h), KeywordRecordings.toBook(hits, emptyList(), 0).map { it.channel.stableKey to it.programme.startMs })
    }

    @Test
    fun whatIsBookedCancelledOrStartedIsLeftAlone() = runBlocking {
        val existing = listOf(recording("Derby", 2 * h, RecordingStatus.CANCELLED), recording("Cup", 4 * h, RecordingStatus.SCHEDULED))
        val hits = listOf(hit("a", "Derby", 2 * h), hit("a", "Cup", 4 * h), hit("a", "On now", -h, stop = h))
        assertEquals(emptyList<ProgrammeHit>(), KeywordRecordings.toBook(hits, existing, 0))
    }

    @Test
    fun anEpisodeRecordedBeforeIsNotRecordedAgain() = runBlocking {
        val existing = listOf(recording("Show · S1E1", -50 * h, RecordingStatus.DONE))
        val hits = listOf(hit("a", "Show", 2 * h, "S1E1"), hit("a", "Show", 4 * h, "S1E2"), hit("a", "Show", 8 * h, "S1E2"))
        assertEquals(listOf(4 * h), KeywordRecordings.toBook(hits, existing, 0).map { it.programme.startMs })
    }

    @Test
    fun noMoreAtOnceThanTheAccountAllows() = runBlocking {
        val existing = listOf(recording("Other", 2 * h, RecordingStatus.SCHEDULED))
        val hits = listOf(hit("a", "One", 2 * h), hit("b", "Two", 2 * h), hit("c", "Two", 2 * h, playlist = 2), hit("a", "Three", 3 * h))
        assertEquals(listOf("c", "a"), KeywordRecordings.toBook(hits, existing, 0, limitOf = { 1 }).map { it.channel.stableKey })
        assertEquals(listOf("One", "Two", "Three"), KeywordRecordings.toBook(hits, existing, 0, limitOf = { 2 }).map { it.programme.title })
        assertEquals("both playlists on one account", listOf("Three"), KeywordRecordings.toBook(hits, existing, 0, accountOf = { "x" }, limitOf = { 1 }).map { it.programme.title })
    }

    @Test
    fun theHourlyPassBooksOnTheFavouriteAndSkipsHiddenAndLockedChannels() = runBlocking {
        val now = System.currentTimeMillis()
        val pid = db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = "u"))
        val sid = db.epg().insertSource(EpgSourceEntity(url = "g", name = "G", origin = EpgOrigin.MANUAL))
        db.channels().insertAll(
            listOf("locked", "hidden", "first", "fav").mapIndexed { i, k -> channel(k, "$sid:$k", pid, i).let { if (k == "hidden") it.copy(hidden = true) else it } } + channel("late", "$sid:late", pid, 9),
        )
        db.favorites().insert(FavoriteEntity(pid, "fav", 0, 0))
        db.epg().insertProgrammes(
            listOf("locked", "hidden", "first", "fav").map { ProgrammeEntity(sourceId = sid, epgRef = "$sid:$it", startMs = now + h, stopMs = now + 2 * h, title = "Galatasaray - Fenerbahçe", generation = 0) } +
                ProgrammeEntity(sourceId = sid, epgRef = "$sid:locked", startMs = now + 5 * h, stopMs = now + 6 * h, title = "Galatasaray Gündemi", generation = 0) +
                ProgrammeEntity(sourceId = sid, epgRef = "$sid:late", startMs = now + 60 * h, stopMs = now + 61 * h, title = "Galatasaray Arşivi", generation = 0),
        )
        app.graph.settings.update { it.copy(recordKeywords = setOf("galatasaray"), pinHash = "x", lockedChannels = setOf("$pid:locked")) }
        repeat(2) { SeriesRecordings.bookDue(app, now) }
        assertEquals(listOf("fav" to now + h), db.recordings().listActive().map { it.stableKey to it.startMs })
    }
}
