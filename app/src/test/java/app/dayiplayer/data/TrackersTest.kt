package app.dayiplayer.data

import app.dayiplayer.core.meta.Kind
import android.content.Context
import app.dayiplayer.core.meta.TmdbHit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Simkl: connecting with a code, tokens, scrobbles, history, the lists and what matches the library. */
@RunWith(AndroidJUnit4::class)
class TrackersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = MockWebServer()
    private val routes = HashMap<String, (RecordedRequest) -> MockResponse>()
    private val seen = CopyOnWriteArrayList<RecordedRequest>()
    private var now = 1_800_000_000_000L
    private val settings = SettingsStore.forFile(File(context.filesDir, "trackers-${System.nanoTime()}.preferences_pb"))
    private val dir = File(context.filesDir, "trackers-${System.nanoTime()}")
    private val base: String
    private val trackers: Trackers
    private val simklId = "test-simkl-id"

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                val path = request.path.orEmpty()
                val key = routes.keys.sortedByDescending { it.length }.firstOrNull { path.startsWith(it) }
                return key?.let { routes.getValue(it)(request) } ?: MockResponse().setResponseCode(404)
            }
        }
        server.start()
        base = server.url("/").toString().trimEnd('/')
        trackers = newTrackers()
        // A client ID of the viewer's own.
        runBlocking { settings.update { Tracker.SIMKL.withClientId(it, simklId) } }
    }

    private fun newTrackers() = Trackers(OkHttpClient(), settings, dir, "1.0", simklApi = "$base/simkl", now = { now }, lockMs = 10, simklData = "$base/data")

    @After
    fun tearDown() { server.shutdown() }

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)
    private fun answer(body: String, code: Int = 200): (RecordedRequest) -> MockResponse = { json(body, code) }
    private fun requests(prefix: String) = seen.filter { it.path.orEmpty().startsWith(prefix) }
    private fun RecordedRequest.json() = JSONObject(body.clone().readUtf8())
    private fun RecordedRequest.form() = body.clone().readUtf8().split('&').associate { java.net.URLDecoder.decode(it.substringBefore('='), "UTF-8") to java.net.URLDecoder.decode(it.substringAfter('='), "UTF-8") }

    private fun connected(tracker: Tracker, access: String = "at", refresh: String? = "rt", expires: Long = now + 7 * 86_400_000L) = runBlocking {
        settings.update { tracker.withAccount(it, TrackerAccount(access, refresh, expires, "me", tracker.clientId(it))) }
    }

    private suspend fun account(tracker: Tracker) = tracker.account(settings.settings.first())

    /** A pull's routes: one film watched, and two episodes of a series being watched. */
    private fun simklLists(all: String = "a") {
        routes["/simkl/sync/playback"] = answer("""[{"progress":42.5,"paused_at":"2026-01-02T03:04:05Z","type":"episode","episode":{"season":1,"number":3},"show":{"title":"Breaking Bad","year":2008,"ids":{"tmdb":"1396"}}},""" +
            """{"progress":10,"paused_at":"2026-01-01T00:00:00Z","type":"movie","movie":{"title":"Heat","year":1995,"ids":{"tmdb":"949"}}}]""")
        routes["/simkl/sync/activities"] = answer("""{"all":"x","movies":{"all":"$all"},"tv_shows":{"all":"b"}}""")
        routes["/simkl/sync/all-items/movies"] = answer("""{"movies":[{"status":"completed","movie":{"title":"Heat","year":1995,"ids":{"tmdb":"949","imdb":"tt0113277"}}}]}""")
        routes["/simkl/sync/all-items/shows"] = answer("""{"shows":[{"status":"watching","show":{"title":"Breaking Bad","year":2008,"ids":{"tmdb":"1396"}},"seasons":[{"number":1,"episodes":[{"number":1},{"number":2}]}]}]}""")
    }

    @Test
    fun simklConnectsAskingToWriteAndShowsThePageWithTheCode() = runBlocking {
        routes["/simkl/oauth2/device"] = answer("""{"device_code":"d","user_code":"9AKD-PQAJ","verification_uri":"https://simkl.com/pin","verification_uri_complete":"https://simkl.com/pin?user_code=9AKD-PQAJ","expires_in":900,"interval":5}""")
        val polls = AtomicInteger()
        routes["/simkl/oauth2/token"] = {
            when (polls.incrementAndGet()) {
                1 -> json("""{"error":"authorization_pending","error_description":"not yet"}""", 400)
                2 -> json("""{"error":"slow_down"}""", 400)
                else -> json("""{"access_token":"simkl_at_x","token_type":"Bearer","expires_in":604800,"refresh_token":"simkl_rt_y","scope":"media:read media:write"}""")
            }
        }
        routes["/simkl/users/settings"] = answer("""{"user":{"name":"jane"},"account":{"id":1}}""")
        val code = trackers.start(Tracker.SIMKL)
        assertEquals("https://simkl.com/pin", code.url)
        assertEquals("https://simkl.com/pin?user_code=9AKD-PQAJ", code.qrUrl)
        val asked = requests("/simkl/oauth2/device").single().form()
        assertEquals(simklId, asked["client_id"])
        assertEquals("scrobbling and Mark watched write", "media:read media:write", asked["scope"])
        assertEquals(PollResult.WAITING, trackers.poll(Tracker.SIMKL, code))
        assertEquals(PollResult.SLOW_DOWN, trackers.poll(Tracker.SIMKL, code))
        assertEquals(PollResult.CONNECTED, trackers.poll(Tracker.SIMKL, code))
        val poll = requests("/simkl/oauth2/token").last().form()
        assertEquals("urn:ietf:params:oauth:grant-type:device_code", poll["grant_type"])
        assertEquals("d", poll["device_code"])
        assertEquals("jane", account(Tracker.SIMKL)!!.user)
        val who = requests("/simkl/users/settings").single()
        assertTrue(who.path, who.path!!.contains("client_id=$simklId") && who.path!!.contains("app-name=dayi-player") && who.path!!.contains("app-version=1.0"))
        assertEquals("Bearer simkl_at_x", who.getHeader("Authorization"))
        routes["/simkl/oauth2/token"] = answer("""{"error":"expired_token"}""", 400)
        assertEquals(PollResult.EXPIRED, trackers.poll(Tracker.SIMKL, code))
        routes["/simkl/oauth2/token"] = answer("""{"error":"invalid_client"}""", 401)
        assertEquals(PollResult.FAILED, trackers.poll(Tracker.SIMKL, code))
    }

    @Test
    fun theViewersOwnClientIdIsUsedAndChangingItNeedsConnectingAgain() = runBlocking {
        settings.update { Tracker.SIMKL.withClientId(it, " mine ") }
        routes["/simkl/oauth2/device"] = answer("""{"device_code":"d","user_code":"C","verification_uri":"https://simkl.com/pin","expires_in":600,"interval":5}""")
        trackers.start(Tracker.SIMKL)
        assertEquals("mine", requests("/simkl/oauth2/device").single().form()["client_id"])
        connected(Tracker.SIMKL)
        assertEquals(setOf(Tracker.SIMKL), trackers.connected.first())
        settings.update { Tracker.SIMKL.withClientId(it, "another") }
        assertNull("made with another client ID", account(Tracker.SIMKL))
        assertEquals(emptySet<Tracker>(), trackers.connected.first())
    }

    @Test
    fun simklConnectsWithDayiPlayersOwnClientId() = runBlocking {
        settings.update { Tracker.SIMKL.withClientId(it, null) }
        val id = Tracker.SIMKL.clientId(settings.settings.first())
        assertTrue(id != simklId && id.isNotEmpty())
        routes["/simkl/oauth2/device"] = answer("""{"device_code":"d","user_code":"X","verification_uri":"https://simkl.com/pin","expires_in":900,"interval":5}""")
        trackers.start(Tracker.SIMKL)
        assertEquals(id, requests("/simkl/oauth2/device").single().form()["client_id"])
    }

    @Test
    fun markUnwatchedTakesItOutThereAndHere() = runBlocking {
        connected(Tracker.SIMKL)
        simklLists()
        routes["/simkl/sync/history/remove"] = answer("{}")
        trackers.pull(force = true)
        val show = Media("Breaking Bad", 2008, 1396, show = true)
        trackers.markUnwatched(listOf(Media("Heat", 1995, 949), show.copy(season = 1, episode = 2)))
        val sent = requests("/simkl/sync/history/remove").single().json()
        assertEquals("Heat", sent.getJSONArray("movies").getJSONObject(0).getString("title"))
        val season = sent.getJSONArray("shows").getJSONObject(0).getJSONArray("seasons").getJSONObject(0)
        assertEquals("only that episode", 2, season.getJSONArray("episodes").getJSONObject(0).getInt("number"))
        for (all in listOf(trackers, newTrackers())) {
            val state = all.states.first().getValue(Tracker.SIMKL)
            assertFalse(state.movieWatched("Heat", 1995, 949, null))
            assertEquals(setOf(1 to 1), state.episodesWatched("Breaking Bad", 2008, 1396, null))
        }
    }

    @Test
    fun unwatchingWhatWaitedOfflineSendsOnlyTheLastWord() = runBlocking {
        connected(Tracker.SIMKL)
        routes["/simkl/sync/history"] = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        val film = Media("Heat", 1995, 949)
        trackers.markWatched(listOf(film))
        trackers.markUnwatched(listOf(film))
        routes["/simkl/sync/history"] = answer("{}", 201)
        routes["/simkl/sync/history/remove"] = answer("{}")
        simklLists()
        val before = seen.size
        trackers.pull(force = true)
        assertEquals(listOf("/simkl/sync/history/remove"), seen.drop(before).mapNotNull { it.path?.substringBefore('?') }.filter { "history" in it })
    }

    @Test
    fun tokensAreRefreshedADayBeforeTheyRunOut() = runBlocking {
        connected(Tracker.SIMKL, access = "old", refresh = "r1", expires = now + 12 * 3_600_000L)
        routes["/simkl/oauth2/token"] = answer("""{"access_token":"new","token_type":"Bearer","expires_in":604800,"refresh_token":"r2"}""")
        routes["/simkl/scrobble/start"] = answer("{}", 201)
        trackers.scrobble("start", Media("Heat", 1995), 1f)
        val refresh = requests("/simkl/oauth2/token").single().form()
        assertEquals("r1", refresh["refresh_token"])
        assertEquals("refresh_token", refresh["grant_type"])
        assertEquals(simklId, refresh["client_id"])
        assertEquals("Bearer new", requests("/simkl/scrobble/start").single().getHeader("Authorization"))
        val a = account(Tracker.SIMKL)!!
        assertEquals("the new refresh token is kept", "r2", a.refresh)
        assertEquals(now + 604_800_000, a.expiresAtMs)
        assertFalse("tokens stay out of text", "new" in a.toString().removePrefix("TrackerAccount"))
    }

    @Test
    fun aSignInEndedOnTheWebsiteIsForgotten() = runBlocking {
        connected(Tracker.SIMKL, expires = now + 1_000)
        routes["/simkl/oauth2/token"] = answer("""{"error":"invalid_grant","error_description":"session not found"}""", 400)
        trackers.scrobble("start", Media("Heat", 1995), 1f)
        assertNull(account(Tracker.SIMKL))
        assertTrue("nothing sent without a token", requests("/simkl/scrobble").isEmpty())
    }

    @Test
    fun a401RefreshesTheTokenOnceAndTriesAgain() = runBlocking {
        connected(Tracker.SIMKL, access = "old", refresh = "r1")
        routes["/simkl/oauth2/token"] = answer("""{"access_token":"new","refresh_token":"r2","expires_in":604800}""")
        val tries = AtomicInteger()
        routes["/simkl/scrobble/pause"] = { if (tries.incrementAndGet() == 1) MockResponse().setResponseCode(401) else json("{}", 201) }
        trackers.scrobble("pause", Media("Heat", 1995), 40f)
        assertEquals(listOf("Bearer old", "Bearer new"), requests("/simkl/scrobble/pause").map { it.getHeader("Authorization") })
    }

    @Test
    fun scrobblesSendTheIdsTheEpisodeAndTheProgress() = runBlocking {
        connected(Tracker.SIMKL)
        routes["/simkl/scrobble/"] = answer("{}", 201)
        trackers.scrobble("start", Media("Carrie", 2013, 133805, "tt1939659"), 12.345f)
        trackers.scrobble("stop", Media("Breaking Bad", 2008, show = true, season = 1, episode = 3), 100f)
        val film = requests("/simkl/scrobble/start").single().json()
        assertEquals("Carrie", film.getJSONObject("movie").getString("title"))
        assertEquals(2013, film.getJSONObject("movie").getInt("year"))
        assertEquals(133805L, film.getJSONObject("movie").getJSONObject("ids").getLong("tmdb"))
        assertEquals("tt1939659", film.getJSONObject("movie").getJSONObject("ids").getString("imdb"))
        assertEquals(12.35, film.getDouble("progress"), 0.0001)
        val episode = requests("/simkl/scrobble/stop").single()
        assertTrue("Simkl's app parameters", episode.path!!.contains("client_id=$simklId"))
        assertEquals(simklId, episode.getHeader("simkl-api-key"))
        val e = episode.json()
        assertEquals("Breaking Bad", e.getJSONObject("show").getString("title"))
        assertEquals(1, e.getJSONObject("episode").getInt("season"))
        assertEquals(3, e.getJSONObject("episode").getInt("number"))
        assertEquals(100.0, e.getDouble("progress"), 0.0)
        assertFalse("no movie with an episode", e.has("movie"))
    }

    @Test
    fun nothingIsSentBeforeAnAccountIsConnected() = runBlocking {
        trackers.scrobble("start", Media("Heat", 1995), 5f)
        trackers.markWatched(listOf(Media("Heat", 1995)))
        trackers.pull(force = true)
        assertTrue(seen.toString(), seen.isEmpty())
    }

    @Test
    fun anOfflineStopPastEightyPercentGoesToTheHistoryWithTheNextPull() = runBlocking {
        connected(Tracker.SIMKL)
        routes["/simkl/scrobble/stop"] = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) }
        trackers.scrobble("stop", Media("Heat", 1995, 949), 92f) // never throws: playback goes on
        trackers.scrobble("stop", Media("Ronin", 1998), 30f) // not watched: not kept
        routes["/simkl/sync/history"] = answer("""{"added":{"movies":1,"episodes":0}}""", 201)
        simklLists()
        trackers.pull(force = true)
        val sent = requests("/simkl/sync/history").single().json()
        assertEquals(1, sent.getJSONArray("movies").length())
        assertEquals("Heat", sent.getJSONArray("movies").getJSONObject(0).getString("title"))
        now += 16 * 60_000L
        trackers.pull()
        assertEquals("sent once", 1, requests("/simkl/sync/history").size)
        // Nothing moved: one small call, nothing fetched again.
        assertEquals(1, requests("/simkl/sync/all-items/movies").size)
        // Asked again within 15 minutes: not even that.
        trackers.pull()
        assertEquals(2, requests("/simkl/sync/activities").size)
        // Kept on the device: another start of Dayı Player shows it before any pull.
        assertEquals(1, newTrackers().states.first().getValue(Tracker.SIMKL).watchedMovies.size)
    }

    @Test
    fun markWatchedSendsFilmsAndEachSeriesOnceWithItsEpisodes() = runBlocking {
        connected(Tracker.SIMKL)
        routes["/simkl/sync/history"] = answer("{}", 201)
        val show = Media("Breaking Bad", 2008, 1396, show = true)
        trackers.markWatched(listOf(Media("Heat", 1995), show.copy(season = 1, episode = 1), show.copy(season = 1, episode = 2), show.copy(season = 2, episode = 1)))
        val body = requests("/simkl/sync/history").single().json()
        assertEquals(1, body.getJSONArray("movies").length())
        val shows = body.getJSONArray("shows")
        assertEquals(1, shows.length())
        val seasons = shows.getJSONObject(0).getJSONArray("seasons")
        assertEquals(2, seasons.length())
        assertEquals(1, seasons.getJSONObject(0).getInt("number"))
        assertEquals(2, seasons.getJSONObject(0).getJSONArray("episodes").length())
        assertEquals(1396L, shows.getJSONObject(0).getJSONObject("ids").getLong("tmdb"))
    }

    @Test
    fun simklsWatchlistIsWhatIsPlannedAndTheRestIsWatched() = runBlocking {
        connected(Tracker.SIMKL)
        routes["/simkl/sync/activities"] = answer("""{"all":"x","movies":{"all":"a"},"tv_shows":{"all":"b"}}""")
        routes["/simkl/sync/all-items/movies"] = answer(
            """{"movies":[{"status":"plantowatch","movie":{"title":"Dune","year":2021,"ids":{"simkl":1,"tmdb":"438631"}}},""" +
                """{"status":"completed","movie":{"title":"Carrie","year":2013,"ids":{"imdb":"tt1939659","tmdb":null}}},{"status":"dropped","movie":{"title":"Cats","year":2019,"ids":{}}}]}""",
        )
        routes["/simkl/sync/playback"] = answer("null")
        routes["/simkl/sync/all-items/shows"] = answer(
            """{"shows":[{"status":"plantowatch","show":{"title":"Charmed","year":1998,"ids":{"tmdb":"1981"}}},""" +
                """{"status":"watching","show":{"title":"The Walking Dead","year":2010,"ids":{}},"seasons":[{"number":1,"episodes":[{"number":2},{"number":3}]}]}]}""",
        )
        trackers.pull(force = true)
        val state = trackers.states.first().getValue(Tracker.SIMKL)
        assertEquals(listOf(Media("Dune", 2021, 438631), Media("Charmed", 1998, 1981, show = true)), state.watchlist)
        assertEquals("completed only; a null TMDB id is none", listOf(Media("Carrie", 2013, null, "tt1939659")), state.watchedMovies)
        assertEquals(setOf(1 to 2, 1 to 3), state.episodesWatched("The Walking Dead (2010)", null, null, null))
        val shows = requests("/simkl/sync/all-items/shows").single().path!!
        assertTrue(shows, "extended=full" in shows && "include_all_episodes=yes" in shows && "client_id=$simklId" in shows)

        // An empty library comes as null.
        routes["/simkl/sync/activities"] = answer("""{"all":"y","movies":{"all":"c"},"tv_shows":{"all":"d"}}""")
        routes["/simkl/sync/all-items/movies"] = answer("null")
        routes["/simkl/sync/all-items/shows"] = answer("null")
        trackers.pull(force = true)
        assertTrue(trackers.states.first().getValue(Tracker.SIMKL).watchlist.isEmpty())
    }

    @Test
    fun listsThatFailToLoadKeepTheOldOnes() = runBlocking {
        connected(Tracker.SIMKL)
        simklLists()
        trackers.pull(force = true)
        simklLists(all = "moved")
        routes["/simkl/sync/all-items/shows"] = answer("""{"error":"server"}""", 503)
        trackers.pull(force = true)
        val state = trackers.states.first().getValue(Tracker.SIMKL)
        assertEquals("the lists from before stay, with their activity (asked again next time)", setOf(1 to 1, 1 to 2), state.episodesWatched("Breaking Bad", 2008, null, null))
        assertFalse("moved" in state.fingerprint)
    }

    @Test
    fun disconnectingEndsTheSignInAndForgetsTheLists() = runBlocking {
        connected(Tracker.SIMKL, access = "simkl_at", refresh = "simkl_rt")
        simklLists()
        File(dir, "trakt.json").apply { parentFile?.mkdirs() }.writeText("{}")
        trackers.pull(force = true)
        assertTrue(File(dir, "simkl.json").exists())
        assertFalse("left by a version with Trakt", File(dir, "trakt.json").exists())
        routes["/simkl/oauth2/revoke"] = answer("{}")
        trackers.disconnect(Tracker.SIMKL)
        assertEquals("simkl_rt", requests("/simkl/oauth2/revoke").single().form()["token"])
        assertNull(account(Tracker.SIMKL))
        assertFalse(File(dir, "simkl.json").exists())
        assertTrue(trackers.states.first().isEmpty())
        // Offline: forgotten all the same.
        connected(Tracker.SIMKL)
        server.shutdown()
        trackers.disconnect(Tracker.SIMKL)
        assertNull(account(Tracker.SIMKL))
    }

    @Test
    fun titlesMatchByIdFirstThenByNameAndYear() {
        val office = Media("The Office", 2005, 2316, "tt0386676", show = true)
        assertTrue(office.matches("EN - The Office (2005)", null, null, null))
        assertTrue("a year one off", office.matches("The Office", 2006, null, null))
        assertFalse("the British one", office.matches("The Office", 2001, null, null))
        assertTrue("by TMDB id, whatever the name", office.matches("Das Büro", null, 2316, null))
        assertFalse("another TMDB id is another title", office.matches("The Office", 2005, 999, null))
        assertTrue("by IMDb id", office.matches("x", null, null, "tt0386676"))
        assertTrue("no year on either side", Media("Heat", null).matches("Heat", null, null, null))
    }

    @Test
    fun whatWasFetchedSurvivesBeingSaved() {
        val state = TrackerState(
            "a|b", listOf(Media("Dune", 2021, 438631), Media("Charmed", 1998, show = true)), listOf(Media("Heat", 1995, null, "tt0113277")),
            listOf(Media("Breaking Bad", 2008, 1396, show = true) to setOf(TrackerState.code(1, 1), TrackerState.code(12, 345))),
        )
        assertEquals(state, TrackerState.decode(state.encode()))
        assertEquals(setOf(1 to 1, 12 to 345), state.episodesWatched("Breaking Bad", null, 1396, null))
    }

    @Test
    fun onlyActivityThatChangesTheListsCounts() {
        fun pause(at: String) = Trackers.fingerprint(JSONObject("""{"movies":{"all":"m","playback":"$at"}}"""))
        assertFalse(pause("1") == pause("2"))
        fun simkl(anime: String, shows: String) = Trackers.fingerprint(JSONObject("""{"all":"x$anime","anime":{"all":"$anime"},"tv_shows":{"all":"$shows"}}"""))
        assertEquals(simkl("1", "s"), simkl("2", "s"))
        assertFalse(simkl("1", "s") == simkl("1", "t"))
    }

    @Test
    fun aTitleTheServiceDoesNotKnowIsSaidAndNotSentAgainUntilItIsMatched() = runBlocking {
        connected(Tracker.SIMKL)
        routes["/simkl/scrobble/"] = { r -> if ("133805" in r.body.clone().readUtf8()) json("{}", 201) else json("""{"error":"id_err"}""", 404) }
        val unknown = Media("Günah Tohumu", 2013)
        trackers.scrobble("start", unknown, 0f)
        assertEquals(Trackers.Told(unknown, false), trackers.told.value[Tracker.SIMKL])
        trackers.scrobble("pause", unknown, 40f)
        assertTrue("the same answer again would be no use", requests("/simkl/scrobble/pause").isEmpty())
        val matched = unknown.copy(tmdb = 133805)
        trackers.scrobble("start", matched, 40f)
        trackers.scrobble("stop", matched, 95f)
        assertEquals(Trackers.Told(matched, true), trackers.told.value[Tracker.SIMKL])
        assertEquals(1, requests("/simkl/scrobble/stop").size)
    }

    @Test
    fun simklsLockIsWaitedOut() = runBlocking {
        connected(Tracker.SIMKL)
        val tries = AtomicInteger()
        routes["/simkl/scrobble/pause"] = { if (tries.incrementAndGet() == 1) json("""{"error":"RATE_LIMIT"}""", 400) else json("{}", 201) }
        trackers.scrobble("pause", Media("Heat", 1995), 40f)
        assertEquals(2, requests("/simkl/scrobble/pause").size)
        assertTrue(trackers.told.value.getValue(Tracker.SIMKL).known)
    }

    @Test
    fun simklsSearchGivesTheTitlesWithATmdbNumber() = runBlocking {
        assertNull("not connected", trackers.search(show = false, "carrie"))
        connected(Tracker.SIMKL)
        routes["/simkl/search/movie"] = answer("""[{"title":"Carrie","year":2013,"ids":{"simkl_id":1,"tmdb":"133805"}},{"title":"Carrie: The Musical","ids":{"simkl_id":2}}]""")
        assertEquals(listOf(TmdbHit(133805, "Carrie", 2013, null)), trackers.search(show = false, " carrie "))
        assertEquals("carrie", requests("/simkl/search/movie").single().requestUrl!!.queryParameter("q"))
        routes["/simkl/search/tv"] = answer("[]")
        routes["/simkl/search/anime"] = answer("""[{"title":"Naruto","year":2002,"ids":{"tmdb":"46260"}}]""")
        assertEquals("a series may be an anime there", listOf(46260L), trackers.search(show = true, "naruto")?.map { it.id })
    }

    @Test
    fun pausedTitlesAreReadAndKept() = runBlocking {
        connected(Tracker.SIMKL)
        simklLists()
        trackers.pull(force = true)
        val state = newTrackers().states.first().getValue(Tracker.SIMKL)
        val episode = state.pausedAt(true, "Breaking Bad", 2008, null, null)!!
        assertEquals(Triple(1, 3, 42.5f), Triple(episode.season, episode.episode, episode.percent))
        assertEquals(10f, state.pausedAt(false, "Heat", 1995, null, null)!!.percent)
    }

    @Test
    fun trendingIsAPublicFileKeptForSomeHoursAndWhenOffline() = runBlocking {
        routes["/data/discover/trending/anime/week_100.json"] = answer(
            """[{"title":"Made Up Saga","title_romaji":"Tsukutta","anime_type":"tv","release_date":"10/03/2026","ids":{"tmdb":"11"},"genres":["Action"]},
                {"title":"Made Up Film","anime_type":"movie","ids":{}},
                {"title":"Not For This Page","anime_type":"tv","ids":{"tmdb":"12"},"genres":["Hentai"]}]""",
        )
        val found = trackers.trending(HomeSections.SIMKL_TRENDING_ANIME)!!
        assertEquals(listOf("Made Up Saga", "Tsukutta", "Made Up Film"), found.map { it.title })
        assertEquals(listOf(11L, 11L, -2L), found.map { it.id })
        assertEquals(listOf(Kind.TV, Kind.TV, Kind.MOVIE), found.map { it.kind })
        assertEquals(2026, found.first().year)
        val asked = requests("/data/").single()
        assertNull(asked.getHeader("Authorization"))
        assertTrue("client_id=$simklId" in asked.path!!)
        // Still fresh: not asked again. Later and out of reach: the kept one.
        assertEquals(found, trackers.trending(HomeSections.SIMKL_TRENDING_ANIME))
        assertEquals(1, requests("/data/").size)
        now += 7 * 3_600_000L
        routes.clear()
        assertEquals(found, trackers.trending(HomeSections.SIMKL_TRENDING_ANIME))
        assertEquals(2, requests("/data/").size)
        assertNull(trackers.trending(HomeSections.SIMKL_TRENDING_FILMS))
    }
}
