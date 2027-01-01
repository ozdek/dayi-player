package app.dayiplayer.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.core.meta.Kind
import app.dayiplayer.core.meta.Ratings
import app.dayiplayer.data.sync.SyncHarness
import app.dayiplayer.data.sync.text
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Scores from OMDb and MDBList, and film information in another language than the app's. */
@RunWith(AndroidJUnit4::class)
class MetaRatingsTest {
    private val h = SyncHarness()
    private val settings = SettingsStore.forFile(File.createTempFile("settings", ".preferences_pb").apply { delete() })
    private val meta = MetaRepository(h.db, h.http, settings, "DayiPlayer-test")

    @Before
    fun setUp() {
        MetaEndpoints.tmdb = h.url("/tmdb")
        MetaEndpoints.omdb = h.url("/omdb")
        MetaEndpoints.mdblist = h.url("/mdblist")
        h.routes["/omdb/?apikey=o&i=tt0000002"] = {
            text("""{"Response":"True","imdbRating":"7.4","Ratings":[{"Source":"Metacritic","Value":"66/100"}]}""")
        }
        h.routes["/mdblist/imdb/movie/tt0000002?apikey=m"] = {
            text("""{"ratings":[{"source":"imdb","value":7.1},{"source":"popcorn","value":81},{"source":"letterboxd","value":3.6}]}""")
        }
        // The same film as the app (Turkish) and the information (German) name it.
        for ((lang, title, story) in listOf(Triple("tr", "Deneme Filmi", "Türkçe"), Triple("de", "Testfilm", "Deutsch"))) {
            h.routes["/tmdb/search/movie?api_key=t&language=$lang&query=Deneme+Filmi"] = {
                text("""{"results":[{"id":5,"title":"$title","original_title":"Test Film","release_date":"2010-01-01"},{"id":6,"title":"Other","release_date":"2010-01-01"}]}""")
            }
            h.routes["/tmdb/movie/5?api_key=t&language=$lang&append_to_response=credits,recommendations,external_ids,release_dates"] = {
                text("""{"id":5,"title":"$title","original_title":"Test Film","release_date":"2010-01-01","overview":"$story"}""")
            }
        }
    }

    @After
    fun tearDown() {
        MetaEndpoints.tmdb = "https://api.themoviedb.org/3"
        MetaEndpoints.omdb = "https://www.omdbapi.com"
        MetaEndpoints.mdblist = "https://api.mdblist.com"
        h.close()
    }

    @Test
    fun scoresComeFromBothAndOmdbGoesFirst() = runBlocking {
        assertNull(meta.ratings(Kind.MOVIE, "tt0000002"))
        assertEquals("no key, nothing sent", 0, h.server.requestCount)
        settings.update { it.copy(online = OnlinePrefs(omdbKey = "o", mdblistKey = "m")) }
        assertEquals(Ratings("7.4", null, "66", "81%", "3.6", null), meta.ratings(Kind.MOVIE, "tt0000002"))
        settings.update { it.copy(online = OnlinePrefs(mdblistKey = "m")) }
        assertEquals(Ratings("7.1", null, null, "81%", "3.6", null), meta.ratings(Kind.MOVIE, "tt0000002"))
    }

    @Test
    fun theStoryIsInTheInformationsLanguageAndTheNameStillFound() = runBlocking {
        settings.update { it.copy(language = "tr", tmdbKey = "t", online = OnlinePrefs(infoLanguage = "de")) }
        assertEquals("Deutsch", meta.titleInfo(Kind.MOVIE, "Deneme Filmi", 2010)?.overview)
        settings.update { it.copy(online = OnlinePrefs()) }
        assertEquals("Türkçe", meta.titleInfo(Kind.MOVIE, "Deneme Filmi", 2010)?.overview)
    }
}
