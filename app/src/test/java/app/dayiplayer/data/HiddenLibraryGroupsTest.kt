package app.dayiplayer.data

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.db.LibraryGroup
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.VodMarkEntity
import app.dayiplayer.data.db.WatchProgressEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Movies & Series groups the viewer hid: gone from the rows, the grid and search; My list and Continue watching keep their titles. */
@RunWith(AndroidJUnit4::class)
class HiddenLibraryGroupsTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DayiPlayerDatabase::class.java)
        .allowMainThreadQueries().build()
    private val repo = LibraryRepository(db, OkHttpClient())
    private val vod = db.vod()

    @After
    fun tearDown() = db.close()

    /** Films Alpha (Action), Delta (Drama), Omega (no group); series Crime Show (Crime), Comedy Show (Comedy). */
    /** Reddit (n8th8n): live TV from an M3U link, films from an Xtream account: Movies & Series show the account's. */
    @Test
    fun moviesAndSeriesComeFromThePlaylistThatHasThem() = runBlocking {
        val m3u = db.playlists().insert(PlaylistEntity(name = "Live", type = PlaylistType.M3U_URL, url = "u", sortIndex = 0))
        val off = db.playlists().insert(PlaylistEntity(name = "Off", type = PlaylistType.XTREAM, xtreamServer = "http://o", xtreamUser = "u", xtreamPass = "p", sortIndex = 1, enabled = false))
        vod.upsertMoviesBlocking(listOf(MovieEntity(off, 1, "Old", null, null, null, "mp4", addedAt = null, sortIndex = 1, syncStamp = 1)))
        assertEquals("none (the one that's off doesn't count)", null, repo.libraryPlaylist(m3u).first())
        val films = seed()
        assertEquals(films, repo.libraryPlaylist(m3u).first())
        assertEquals(5, repo.shownCount(m3u).first())
        assertEquals(2, repo.shownSeriesCount(m3u).first())
        assertEquals("the one in use, when it has some", films, repo.libraryPlaylist(films).first())
    }

    /** Movies and Series as menu entries of their own: an empty one is left out, unless nothing loaded or its list failed. */
    @Test
    fun moviesAndSeriesHaveAnEntryEachWhenThereIsSomething() = runBlocking {
        val pid = seed()
        assertEquals(LibraryKinds(movies = true, series = true), repo.shownKinds(pid).first())
        vod.deleteSeries(pid)
        assertEquals("films only", LibraryKinds(movies = true, series = false), repo.shownKinds(pid).first())
        assertEquals("the series failed to load", LibraryKinds(movies = true, series = true), repo.shownKinds(pid, kotlinx.coroutines.flow.flowOf(setOf(pid))).first())
        val other = db.playlists().insert(PlaylistEntity(name = "Series only", type = PlaylistType.XTREAM, xtreamServer = "http://s", xtreamUser = "u", xtreamPass = "p", sortIndex = 2))
        assertEquals("nothing of its own: the films beside it", LibraryKinds(movies = true, series = false), repo.shownKinds(other).first())
        assertEquals("no playlist in use", LibraryKinds(), repo.shownKinds(null).first())
    }

    /** The menu's order: Series comes in after Movies in an order saved before it had its own entry. */
    @Test
    fun theMenuOrderKnowsBothWays() {
        val saved = listOf("rail_recordings", "rail_tv", "rail_library", "rail_radio")
        val apart = app.dayiplayer.ui.guide.orderedRailEntries(saved)
        assertEquals(listOf("Movies", "Series"), apart.filter { it.first in setOf("rail_library", "rail_series") }.map { it.second })
        assertEquals("rail_series", apart[apart.indexOfFirst { it.first == "rail_library" } + 1].first)
        val together = app.dayiplayer.ui.guide.orderedRailEntries(saved, libraryTogether = true)
        assertEquals(listOf("Movies & Series"), together.filter { it.first in setOf("rail_library", "rail_series") }.map { it.second })
    }

    /** "Mark season watched" counts each episode as watched, the season's last one last (the next comes after it). */
    @Test
    fun aSeasonMarkedWatchedCountsEveryEpisodeAsWatched() = runBlocking {
        val pid = seed()
        val p = db.playlists().get(pid)!!
        val s = vod.seriesItem(pid, 7)!!
        fun ep(id: Long, season: Int, n: Int) = app.dayiplayer.core.xtream.XtreamEpisode(id, season, n, "E$n", "mp4", null, null, 1500)
        repo.markWatched(p, s, listOf(ep(101, 1, 1), ep(102, 1, 2), ep(103, 1, 3)), now = 1_000)
        val rows = listOf(101L, 102L, 103L).map { vod.progress(pid, LibraryRepository.episodeKey(it))!! }
        assertTrue(rows.all { it.finished && it.seriesId == 7L })
        assertEquals("the last episode is the one watched last", LibraryRepository.episodeKey(103), vod.lastProgressOfSeries(pid, 7)!!.itemKey)
    }

    /** "Mark unwatched" takes the episodes off the watched list again, the others stay. */
    @Test
    fun anEpisodeMarkedUnwatchedIsForgotten() = runBlocking {
        val pid = seed()
        val p = db.playlists().get(pid)!!
        val s = vod.seriesItem(pid, 7)!!
        fun ep(id: Long, n: Int) = app.dayiplayer.core.xtream.XtreamEpisode(id, 1, n, "E$n", "mp4", null, null, 1500)
        repo.markWatched(p, s, listOf(ep(101, 1), ep(102, 2)), now = 1_000)
        repo.markUnwatched(p, listOf(ep(101, 1)))
        assertEquals(null, vod.progress(pid, LibraryRepository.episodeKey(101)))
        assertTrue(vod.progress(pid, LibraryRepository.episodeKey(102))!!.finished)
    }

    private suspend fun seed(): Long {
        val pid = db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.XTREAM, xtreamServer = "http://h", xtreamUser = "u", xtreamPass = "p"))
        vod.upsertMoviesBlocking(
            listOf(Triple(1L, "Alpha", "Action"), Triple(2L, "Delta", "Drama"), Triple(3L, "Omega", null)).map { (id, name, group) ->
                MovieEntity(pid, id, name, group, null, null, "mp4", addedAt = 40 - id * 10, sortIndex = id.toInt(), syncStamp = 1)
            },
        )
        vod.upsertSeriesBlocking(
            listOf(Triple(7L, "Crime Show", "Crime"), Triple(8L, "Comedy Show", "Comedy")).map { (id, name, group) ->
                SeriesEntity(pid, id, name, group, null, null, null, group, null, id.toInt(), 1, backdrop = "b$id")
            },
        )
        return pid
    }

    private suspend fun <T : Any> names(source: PagingSource<Int, T>, name: (T) -> String) =
        (source.load(PagingSource.LoadParams.Refresh(null, 100, false)) as PagingSource.LoadResult.Page).data.map(name)

    @Test
    fun aHiddenGroupLeavesTheRowsTheGridAndSearch() = runBlocking {
        val pid = seed()
        vod.addMark(VodMarkEntity(pid, "movie:1", LibraryRepository.MY_LIST, 1))
        vod.saveProgress(WatchProgressEntity(pid, "movie:1", "Alpha", null, 60_000, 600_000, 1))
        repo.setGroupsHidden(pid, series = false, names = listOf("Action"), hidden = true)

        assertEquals(listOf("Drama", null), vod.movieCategories(pid).first().map { it.name })
        assertEquals(listOf("Delta", "Omega"), names(vod.movies(pid, true, null, "", 0)) { it.name })
        assertEquals(listOf("Delta", "Omega"), vod.recentMovies(pid, 20).first().map { it.name })
        assertEquals(listOf("Delta", "Omega"), vod.moviesNamedLike(pid, "*a*").map { it.name })
        assertEquals(listOf("Delta", "Omega"), names(vod.movies(pid, true, null, SearchText.glob("a"), 0)) { it.name })
        // What the viewer picked keeps it.
        assertEquals(listOf("Alpha"), vod.markedMovies(pid, LibraryRepository.MY_LIST).first().map { it.name })
        assertEquals(listOf("movie:1"), repo.continueWatching(pid).first().map { it.progress.itemKey })
        assertEquals(
            listOf(LibraryGroup("Action", 1, true), LibraryGroup("Drama", 1, false), LibraryGroup(null, 1, false)),
            repo.groups(pid, series = false).first(),
        )

        repo.setGroupsHidden(pid, series = false, names = listOf("Action"), hidden = false)
        assertEquals(listOf("Action", "Drama", null), vod.movieCategories(pid).first().map { it.name })
        assertEquals(listOf("Alpha", "Delta", "Omega"), names(vod.movies(pid, true, null, "", 0)) { it.name })
    }

    /**
     * Discussion #177: "Hide adult films and series" takes the provider's marked titles and the ones named for adults out of
     * every list, also inside an ordinary group (Comedy), and a whole group for adults; turned off, they're back.
     */
    @Test
    fun adultTitlesLeaveEveryListWhileHidden() = runBlocking {
        val pid = seed()
        vod.upsertMoviesBlocking(
            listOf(
                MovieEntity(pid, 4, "Comedy XXX Night", "Comedy", null, null, "mp4", addedAt = 5, sortIndex = 4, syncStamp = 1),
                MovieEntity(pid, 5, "Plain Comedy", "Comedy", null, null, "mp4", addedAt = 4, sortIndex = 5, syncStamp = 1),
                MovieEntity(pid, 6, "Anything", "For Adults", null, null, "mp4", addedAt = 3, sortIndex = 6, syncStamp = 1),
                MovieEntity(pid, 9, "Flagged By Provider", "Drama", null, null, "mp4", addedAt = 2, sortIndex = 9, syncStamp = 1),
            ),
        )
        LibraryRepository.markAdult(db, pid, flaggedMovies = setOf(9L), flaggedSeries = emptySet(), stamp = 1)
        val all = listOf("Alpha", "Delta", "Omega", "Comedy XXX Night", "Plain Comedy", "Anything", "Flagged By Provider")
        assertEquals("off: all of them", all, names(vod.movies(pid, true, null, "", 0)) { it.name })

        repo.hideAdult(true)
        assertEquals(listOf("Alpha", "Delta", "Omega", "Plain Comedy"), names(vod.movies(pid, true, null, "", 0)) { it.name })
        assertEquals("inside Comedy too", listOf("Plain Comedy"), names(vod.movies(pid, false, "Comedy", "", 0)) { it.name })
        assertTrue("the group for adults is gone", vod.movieCategories(pid).first().none { it.name == "For Adults" })
        assertTrue(vod.recentMovies(pid, 20).first().none { it.name in setOf("Comedy XXX Night", "Anything", "Flagged By Provider") })
        assertEquals(emptyList<String>(), vod.moviesNamedLike(pid, "XXX").map { it.name })
        // The next library update keeps the provider's marks and the names' ones.
        LibraryRepository.markAdult(db, pid, flaggedMovies = setOf(9L), flaggedSeries = emptySet(), stamp = 2)
        assertEquals(listOf("Alpha", "Delta", "Omega", "Plain Comedy"), names(vod.movies(pid, true, null, "", 0)) { it.name })

        repo.hideAdult(false)
        assertEquals(all, names(vod.movies(pid, true, null, "", 0)) { it.name })
    }

    /** My list, favorites and Continue watching too: a child opens those first. Series are marked by title and by group. */
    @Test
    fun adultTitlesLeaveMyListAndContinueWatching() = runBlocking {
        val pid = seed()
        vod.upsertMoviesBlocking(listOf(MovieEntity(pid, 6, "Anything", "Yetişkin", null, null, "mp4", addedAt = 3, sortIndex = 6, syncStamp = 1)))
        vod.upsertSeriesBlocking(listOf(SeriesEntity(pid, 20, "Night 18+", "Crime", null, null, "9", "Crime", null, 20, 1, backdrop = "b", lastModified = 50)))
        for (key in listOf("movie:1", "movie:6")) vod.addMark(VodMarkEntity(pid, key, LibraryRepository.MY_LIST, 1))
        for (key in listOf("series:7", "series:20")) vod.addMark(VodMarkEntity(pid, key, LibraryRepository.MY_LIST, 1))
        vod.saveProgress(WatchProgressEntity(pid, "movie:1", "Alpha", null, 60_000, 600_000, 1))
        vod.saveProgress(WatchProgressEntity(pid, "movie:6", "Anything", null, 60_000, 600_000, 2))
        vod.saveProgress(WatchProgressEntity(pid, "episode:201", "Night 18+ · E1", null, 60_000, 600_000, 3, seriesId = 20))
        vod.saveProgress(WatchProgressEntity(pid, "episode:71", "Crime Show · E1", null, 60_000, 600_000, 4, seriesId = 7))
        suspend fun films() = vod.markedMovies(pid, LibraryRepository.MY_LIST).first().map { it.name }.toSet()
        suspend fun shows() = vod.markedSeries(pid, LibraryRepository.MY_LIST).first().map { it.name }.toSet()
        suspend fun watching() = repo.continueWatching(pid, now = 10).first().map { it.progress.itemKey }

        assertEquals(setOf("Alpha", "Anything"), films())
        assertEquals(listOf("episode:71", "episode:201", "movie:6", "movie:1"), watching())
        repo.hideAdult(true)
        assertEquals(setOf("Alpha"), films())
        assertEquals(setOf("Crime Show"), shows())
        assertEquals(listOf("episode:71", "movie:1"), watching())
        assertEquals(emptyList<String>(), vod.topRatedSeries(pid, 20).first().map { it.name })
        assertEquals(emptyList<String>(), vod.recentSeries(pid, 20).first().map { it.name })
        repo.hideAdult(false)
        assertEquals(setOf("Crime Show", "Night 18+"), shows())
        assertEquals(4, watching().size)
    }

    /** A list that didn't load keeps the provider's marks; one that did starts over. */
    @Test
    fun aFailedListKeepsItsAdultMarks() = runBlocking {
        val pid = seed()
        LibraryRepository.markAdult(db, pid, flaggedMovies = setOf(1L), flaggedSeries = setOf(7L), stamp = 1)
        repo.hideAdult(true)
        LibraryRepository.markAdult(db, pid, flaggedMovies = null, flaggedSeries = emptySet(), stamp = 2)
        assertEquals(listOf("Delta", "Omega"), names(vod.movies(pid, true, null, "", 0)) { it.name })
        assertEquals(2, vod.seriesCategories(pid).first().size)
        assertEquals(listOf("Crime Show", "Comedy Show"), names(vod.series(pid, true, null, "")) { it.name })
    }

    /** "Also search descriptions, cast and directors": a series is found by them too, name matches first, never a hidden one. */
    @Test
    fun seriesAreFoundByCastDirectorAndPlot() = runBlocking {
        val pid = db.playlists().insert(PlaylistEntity(name = "D", type = PlaylistType.XTREAM))
        fun show(id: Long, name: String, group: String, plot: String? = null, cast: String? = null, director: String? = null) =
            SeriesEntity(pid, id, name, group, null, plot, null, null, null, id.toInt(), 1, castNames = cast, director = director)
        vod.upsertSeriesBlocking(
            listOf(
                show(1, "Kurak Günler", "Dizi", plot = "Bir savcı kasabaya gelir"), show(2, "Savcı", "Dizi"), show(3, "Gece", "Dizi", cast = "Haluk Bilginer"),
                show(4, "Gündüz", "Dizi", director = "Çağan Irmak"), show(5, "Saklı", "Gizli", cast = "Haluk Bilginer"), show(6, "Ateş 18+", "Dizi", cast = "Haluk Bilginer"),
            ),
        )
        suspend fun find(text: String) = vod.findSeriesInDetails(pid, SearchText.glob(text)).map { it.name }
        assertEquals("name first, then the plot; Turkish letters or plain ones", listOf("Savcı", "Kurak Günler"), find("savci"))
        assertEquals(listOf("Gündüz"), find("cagan"))
        assertEquals(listOf("Gece", "Saklı", "Ateş 18+"), find("bilginer"))
        repo.setGroupsHidden(pid, series = true, listOf("Gizli"), hidden = true)
        LibraryRepository.markAdult(db, pid, flaggedMovies = emptySet(), flaggedSeries = emptySet(), stamp = 1)
        repo.hideAdult(true)
        assertEquals(listOf("Gece"), find("bilginer"))
        assertEquals("by name only otherwise", emptyList<String>(), vod.findSeries(pid, SearchText.glob("bilginer")).map { it.name })
    }

    @Test
    fun seriesGroupsAreTheirOwn() = runBlocking {
        val pid = seed()
        repo.setGroupsHidden(pid, series = true, names = listOf("Crime", "Drama"), hidden = true)

        assertEquals(listOf("Comedy"), vod.seriesCategories(pid).first().map { it.name })
        assertEquals(listOf("Comedy Show"), names(vod.series(pid, true, null, "")) { it.name })
        assertEquals(listOf("Comedy Show"), vod.heroSeries(pid, 6).first().map { it.name })
        assertEquals(listOf("Comedy Show"), vod.seriesNamedLike(pid, "*Show*").map { it.name })
        assertEquals(listOf("Comedy"), vod.seriesGenreValues(pid).first())
        assertEquals("a series group named like a film group hides no films", listOf("Action", "Drama", null), vod.movieCategories(pid).first().map { it.name })
    }

    @Test
    fun filmsWithoutAGroupCanBeHidden() = runBlocking {
        val pid = seed()
        repo.setGroupsHidden(pid, series = false, names = listOf(null), hidden = true)
        assertEquals(listOf("Action", "Drama"), vod.movieCategories(pid).first().map { it.name })
        assertEquals(listOf("Alpha", "Delta"), names(vod.movies(pid, true, null, "", 0)) { it.name })
    }

    @Test
    fun hideAllIsOneTransaction() = runBlocking {
        val pid = seed()
        // A write that fails half-way (made to here) must leave every group as it was.
        db.openHelper.writableDatabase.execSQL(
            "CREATE TEMP TRIGGER no_drama BEFORE INSERT ON vod_mark WHEN NEW.itemKey = 'mcat:Drama' BEGIN SELECT RAISE(ABORT, 'test'); END",
        )
        assertTrue(runCatching { repo.setGroupsHidden(pid, series = false, names = listOf("Action", "Drama", null), hidden = true) }.isFailure)
        assertEquals(listOf(false, false, false), repo.groups(pid, series = false).first().map { it.hidden })
    }

    @Test
    fun theMainSearchFindsFilmsAndSeriesOutsideHiddenGroups() = runBlocking {
        val pid = seed()
        assertEquals(listOf("Alpha", "Delta", "Omega"), vod.findMovies(pid, SearchText.glob("a")).map { it.name })
        assertEquals(listOf("Crime Show", "Comedy Show"), vod.findSeries(pid, SearchText.glob("show")).map { it.name })
        repo.setGroupsHidden(pid, series = false, names = listOf("Action"), hidden = true)
        repo.setGroupsHidden(pid, series = true, names = listOf("Comedy"), hidden = true)
        assertEquals(listOf("Delta", "Omega"), vod.findMovies(pid, SearchText.glob("a")).map { it.name })
        assertEquals(listOf("Crime Show"), vod.findSeries(pid, SearchText.glob("show")).map { it.name })
    }

    /** English letters find Turkish titles and back: "teskilat" finds "Teşkilat", "KIRMIZI" finds "Kırmızı". */
    @Test
    fun searchIgnoresTurkishAccentsAndCase() = runBlocking {
        val pid = db.playlists().insert(PlaylistEntity(name = "X", type = PlaylistType.M3U_URL, url = "u"))
        vod.upsertMoviesBlocking(listOf("Teşkilat", "Kırmızı Oda", "Çukur", "Other").mapIndexed { i, n -> MovieEntity(pid, i + 1L, n, null, null, null, "mp4", addedAt = null, sortIndex = i + 1, syncStamp = 1) })
        assertEquals(listOf("Teşkilat"), vod.findMovies(pid, SearchText.glob("teskilat")).map { it.name })
        assertEquals(listOf("Kırmızı Oda"), vod.findMovies(pid, SearchText.glob("KIRMIZI")).map { it.name })
        assertEquals(listOf("Çukur"), vod.findMovies(pid, SearchText.glob("cukur")).map { it.name })
        assertEquals(listOf("Çukur"), vod.findMovies(pid, SearchText.glob("ÇUKUR")).map { it.name })
        assertEquals(listOf("Other"), vod.findMovies(pid, SearchText.glob("oth")).map { it.name })
    }
}
