package app.dayiplayer.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The same film in several qualities or playlists: found as copies, with a normal quality one to start on. */
@RunWith(AndroidJUnit4::class)
class LibraryCopiesTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DayiPlayerDatabase::class.java)
        .allowMainThreadQueries().build()

    @After
    fun tearDown() = db.close()

    private fun film(playlist: Long, id: Long, name: String) =
        MovieEntity(playlist, id, name, null, null, null, "mp4", addedAt = null, sortIndex = id.toInt(), syncStamp = 1)

    @Test
    fun aLookThatStartedFinishesWhenTheScreenIsLeft() = runBlocking {
        val a = db.playlists().insert(PlaylistEntity(name = "A", type = PlaylistType.XTREAM, xtreamServer = "http://x", xtreamUser = "u", xtreamPass = "p", sortIndex = 0))
        db.vod().upsertMoviesBlocking(listOf(film(a, 1, "Alpha"), film(a, 2, "Alpha 4K")))
        val screen = launch(start = CoroutineStart.UNDISPATCHED) { LibraryCopies(db).refresh(listOf(a)) }
        screen.cancelAndJoin()
        withTimeout(5_000) { while (db.vod().movieCopies(a, 1, listOf(a)).size < 2) delay(10) }
    }

    @Test
    fun aLookWaitsWhileAFilmPlays() = runBlocking {
        val a = db.playlists().insert(PlaylistEntity(name = "A", type = PlaylistType.XTREAM, xtreamServer = "http://x", xtreamUser = "u", xtreamPass = "p", sortIndex = 0))
        db.vod().upsertMoviesBlocking(listOf(film(a, 1, "Alpha"), film(a, 2, "Alpha 4K")))
        val copies = LibraryCopies(db)
        copies.filmPlaying.value = true
        val look = launch { copies.refresh(listOf(a)) }
        delay(500)
        assertTrue(look.isActive)
        assertTrue(db.vod().movieCopies(a, 1, listOf(a)).isEmpty())
        copies.filmPlaying.value = false
        withTimeout(5_000) { look.join() }
        assertEquals(2, db.vod().movieCopies(a, 1, listOf(a)).size)
    }

    @Test
    fun copiesAreFoundInThePickedPlaylistsOnly() = runBlocking {
        fun playlist(name: String, at: Int) = PlaylistEntity(name = name, type = PlaylistType.XTREAM, xtreamServer = "http://x", xtreamUser = "u", xtreamPass = "p", sortIndex = at)
        val a = db.playlists().insert(playlist("A", 0))
        val b = db.playlists().insert(playlist("B", 1))
        db.vod().upsertMoviesBlocking(
            listOf(
                film(a, 1, "Alpha (2020)"), film(a, 2, "Alpha (2020) 4K"), film(a, 3, "Alpha (1990)"), film(a, 4, "Delta"),
                film(b, 1, "Alpha (2020) FHD"),
            ),
        )
        val copies = LibraryCopies(db)
        copies.refresh(listOf(a, b))
        val both = db.vod().movieCopies(a, 1, listOf(a, b)).map { it.playlistId to it.streamId }.toSet()
        assertEquals(setOf(a to 1L, a to 2L, b to 1L), both)
        assertTrue("a film of its own", db.vod().movieCopies(a, 4, listOf(a, b)).isEmpty())
        copies.refresh(listOf(a))
        assertEquals(setOf(1L, 2L), db.vod().movieCopies(a, 1, listOf(a)).map { it.streamId }.toSet())
        assertTrue("normal quality before 4K", LibraryCopies.preference("Alpha FHD") > LibraryCopies.preference("Alpha 4K"))
    }
}
