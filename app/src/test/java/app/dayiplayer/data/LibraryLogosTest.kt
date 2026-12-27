package app.dayiplayer.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.components.LibraryLogos
import app.dayiplayer.ui.components.logoCandidates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 24/7 channels without a logo take the picture of the film or series they are named after. */
@RunWith(AndroidJUnit4::class)
class LibraryLogosTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DayiPlayerDatabase::class.java).allowMainThreadQueries().build()

    @After
    fun tearDown() = db.close()

    private fun channel(pid: Long, name: String, group: String? = null, logo: String? = null) = ChannelEntity(
        playlistId = pid, stableKey = name, number = 1, name = name, groupName = group, logoUrl = logo, streamUrl = "s",
        tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null,
        sortIndex = 1, syncStamp = 1,
    )

    private suspend fun playlist() = db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = "u"))

    private suspend fun series(pid: Long, id: Long, name: String, cover: String?) =
        db.vod().upsertSeriesBlocking(listOf(SeriesEntity(pid, id, name, null, cover, null, null, null, null, 0, 1)))

    private suspend fun movie(pid: Long, id: Long, name: String, poster: String?) =
        db.vod().upsertMoviesBlocking(listOf(MovieEntity(pid, id, name, null, poster, null, "mp4", null, 0, 1)))

    @Test
    fun aStockPictureGivesWayToThePoster() = runBlocking {
        val pid = playlist()
        val stock = "http://pictures/m"
        val rows = listOf("7/24 Alpha", "7/24 Alpha HD", "7/24 Beta", "7/24 Gamma").map { channel(pid, it, logo = stock) }
        db.channels().insertAll(rows + channel(pid, "7/24 Delta", logo = "https://pictures/delta"))
        series(pid, 1, "Alpha", "https://pictures/alpha")
        series(pid, 2, "Delta", "https://pictures/series-delta")

        val posters = LibraryLogos.read(db, LibraryLogos.wanted(db.channels().alwaysOnRows().first()))

        assertEquals(listOf("https://pictures/alpha", "https://pictures/m", stock), logoCandidates(rows[0], false, emptyMap(), posters))
        assertEquals("no poster: the stock picture stays", listOf("https://pictures/m", stock), logoCandidates(rows[2], false, emptyMap(), posters))
        assertEquals("its own logo stays first", "https://pictures/delta", logoCandidates(channel(pid, "7/24 Delta", logo = "https://pictures/delta"), false, emptyMap(), posters).first())
        assertEquals("two titles are not enough", emptySet<String>(), LibraryLogos.wanted(db.channels().alwaysOnRows().first().filter { "Gamma" !in it.name }).stock)
    }

    @Test
    fun aChannelTakesThePictureOfItsTitle() = runBlocking {
        val live = playlist()
        val account = playlist()
        db.channels().insertAll(listOf(channel(live, "7/24 Alpha HD"), channel(live, "Beta", group = "24/7 Films"), channel(live, "Gamma")))
        series(account, 1, "Alpha (2003)", "https://pictures/series-alpha")
        movie(account, 2, "Alpha", "https://pictures/film-alpha")
        movie(account, 3, "Beta", "https://pictures/film-beta")
        movie(account, 4, "Gamma", "https://pictures/film-gamma")
        movie(live, 5, "Beta", null)

        val posters = LibraryLogos.read(db, LibraryLogos.wanted(db.channels().alwaysOnRows().first()))

        assertEquals("the series before the film", "https://pictures/series-alpha", posters.find(channel(live, "7/24 Alpha HD")))
        assertEquals("https://pictures/film-beta", posters.find(channel(live, "Beta", group = "24/7 Films")))
        assertNull("not a 24/7 channel", posters.find(channel(live, "Gamma")))
        assertEquals(
            "the playlist's own logo is tried first",
            listOf("https://pictures/own", "https://pictures/series-alpha"),
            listOf(
                logoCandidates(channel(live, "7/24 Alpha HD", logo = "https://pictures/own"), false, emptyMap(), posters),
                logoCandidates(channel(live, "7/24 Alpha HD"), false, emptyMap(), posters),
            ).map { it.first() },
        )
    }
}
