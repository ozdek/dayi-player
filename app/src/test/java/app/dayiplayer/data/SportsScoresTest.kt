package app.dayiplayer.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.core.match.Seen
import app.dayiplayer.core.sports.GameState
import app.dayiplayer.core.sports.Leagues
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Scores from ESPN's scoreboards (a local server here) on a Sunday afternoon in London, matched to the viewer's channels. */
@RunWith(AndroidJUnit4::class)
class SportsScoresTest {

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DayiPlayerDatabase::class.java)
        .allowMainThreadQueries().build()
    private val store = SettingsStore.forFile(
        File(ApplicationProvider.getApplicationContext<android.content.Context>().filesDir, "settings-scores-${System.nanoTime()}.preferences_pb"),
    )
    private val server = MockWebServer()
    /** What was asked, as "league|yyyyMMdd". */
    private val asked = CopyOnWriteArrayList<String>()
    /** Answers by "league|yyyyMMdd"; any other day has no games. */
    private val answers = HashMap<String, () -> MockResponse>()
    private var now = 1_795_964_400_000L // 2026-11-29T15:00:00Z, Sunday
    private var zone = TimeZone.getTimeZone("Europe/London")
    private val scores = SportsScores(db, OkHttpClient(), store, guideVersion = { 1L }, clock = { now }, zone = { zone }, country = { "GB" })
    private val espn = SportsEndpoints.espn
    private val cricket = SportsEndpoints.cricket
    private val shipped = SportsEndpoints.teams
    private val standings = SportsEndpoints.standings
    private val calendar = SportsEndpoints.calendar
    private val euroleague = SportsEndpoints.euroleague

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                if (url.encodedPath.startsWith("/standings/")) {
                    asked += "standings"
                    return answers["standings"]?.invoke() ?: MockResponse().setBody("{}")
                }
                if (url.encodedPath.startsWith("/calendar/")) {
                    val file = url.encodedPath.removePrefix("/calendar/")
                    asked += file
                    return answers[file]?.invoke() ?: MockResponse().setResponseCode(404)
                }
                if (url.encodedPath.startsWith("/euroleague/")) {
                    val path = url.encodedPath.removePrefix("/euroleague/")
                    asked += path
                    return answers[path]?.invoke() ?: MockResponse().setResponseCode(404)
                }
                val key = url.encodedPath.removePrefix("/espn/").removeSuffix("/scoreboard") + "|" + url.queryParameter("dates")
                asked += key
                return answers[key]?.invoke() ?: MockResponse().setBody("""{"events":[]}""")
            }
        }
        server.start()
        SportsEndpoints.espn = server.url("/espn").toString()
        SportsEndpoints.cricket = server.url("/espn/cricket/scorepanel").toString()
        SportsEndpoints.teams = { emptyList() } // ask the server; the shipped lists have their own test
        SportsEndpoints.standings = server.url("/standings").toString()
        SportsEndpoints.calendar = server.url("/calendar").toString()
        SportsEndpoints.euroleague = server.url("/euroleague").toString()
    }

    @After
    fun tearDown() {
        SportsEndpoints.espn = espn
        SportsEndpoints.cricket = cricket
        SportsEndpoints.teams = shipped
        SportsEndpoints.standings = standings
        SportsEndpoints.calendar = calendar
        SportsEndpoints.euroleague = euroleague
        server.shutdown()
        db.close()
    }

    @Test
    fun nothingIsAskedWhileScoresAreOff() = runBlocking {
        store.update { it.copy(sportsLeagues = setOf("soccer/eng.1"), sportsTeams = setOf("soccer/eng.1\u001F359\u001FArsenal")) }
        assertNull(scores.board(null, SportsDay.TODAY))
        assertNull(scores.board(null, SportsDay.TOMORROW))
        assertEquals("ESPN is never asked", 0, server.requestCount)
    }

    @Test
    fun aDayAsksItsEasternDatesOnceWhileFresh() = runBlocking {
        scoresOn("soccer/eng.1")
        // London's Sunday is Saturday 7 pm to Sunday 7 pm in New York; a game spanning both (a Test, a race weekend) comes back twice.
        val game = event("1", at = now + 90 * MIN, home = ARSENAL, away = CHELSEA)
        answers["soccer/eng.1|20261128"] = day(game)
        answers["soccer/eng.1|20261129"] = day(game)
        val board = scores.board(null, SportsDay.TODAY)!!
        assertEquals(listOf("soccer/eng.1|20261128", "soccer/eng.1|20261129"), asked.sorted())
        assertEquals("one card, not one per date", listOf("1"), board.leagues.single().second.map { it.game.id })
        assertFalse(board.failed)

        now += 10 * MIN
        scores.board(null, SportsDay.TODAY)
        assertEquals("still fresh", 2, asked.size)
        now += 6 * MIN
        scores.board(null, SportsDay.TODAY)
        assertEquals("today's date again after 15 minutes; Saturday's keeps", listOf("soccer/eng.1|20261128", "soccer/eng.1|20261129", "soccer/eng.1|20261129"), asked.sorted())
    }

    @Test
    fun aLiveGameIsAskedAgainAfterAMinute() = runBlocking {
        scoresOn("soccer/eng.1")
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in", detail = "30'"))
        val game = scores.board(null, SportsDay.TODAY)!!.leagues.single().second.single().game
        assertEquals(GameState.LIVE, game.state)
        assertEquals("30'", game.status)
        now += 30_000
        scores.board(null, SportsDay.TODAY)
        assertEquals(2, asked.size)
        now += 31_000
        scores.board(null, SportsDay.TODAY)
        assertEquals("only the day with the live game", listOf("soccer/eng.1|20261128", "soccer/eng.1|20261129", "soccer/eng.1|20261129"), asked.sorted())
    }

    @Test
    fun theChannelWhoseGuideNamesBothTeamsShowsIt() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports" to "$src:b", "Aurora News" to "$src:a", "Cobalt Movies" to "$src:c")
        db.epg().insertProgrammes(
            listOf(
                programme("$src:b", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea"),
                programme("$src:a", "Arsenal v Chelsea - Highlights", now - 40 * MIN),
                programme("$src:c", "Arsenal v Chelsea", now - 14 * HOUR), // ended long ago
            ),
        )
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        val board = scores.board(pid, SportsDay.TODAY)!!
        val game = board.leagues.single().second.single()
        assertEquals(listOf("Beacon Sports" to Seen.SURE), game.channels.map { it.channel.name to it.seen })
        assertEquals("the guide row leaves it out", setOf(game.channels.single().programme!!.id), board.seenProgrammes)
    }

    /** Tevium idea (0.7.4, on by default since 0.7.7): "Best quality first" lists a game's channels 4K, FHD, HD, untagged, SD. */
    @Test
    fun bestQualityFirstListsAGamesChannelsFrom4kDown() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports SD" to "$src:s", "Beacon Sports HD" to "$src:h", "Beacon Sports 4K" to "$src:k")
        db.epg().insertProgrammes(listOf("s", "h", "k").map { programme("$src:$it", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea") })
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        suspend fun names() = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single().channels.map { it.channel.name }
        assertEquals("on by default since 0.7.7", listOf("Beacon Sports 4K", "Beacon Sports HD", "Beacon Sports SD"), names())
        store.update { it.copy(sportsBestQuality = false) }
        assertEquals("off: the list's own order, at once, not after the 10-minute cache", listOf("Beacon Sports SD", "Beacon Sports HD", "Beacon Sports 4K"), names())
    }

    @Test
    fun aNetworkChannelShowingAnotherGameIsLeftOut() = runBlocking {
        scoresOn("football/nfl")
        val (pid, src) = playlist()
        channels(pid, "US: CBS (WCBS) New York" to "$src:ny", "CBS Miami" to "$src:mia", "CBS Sports Network" to "$src:cbssn")
        val kickoff = now + 60 * MIN
        db.epg().insertProgrammes(
            listOf(
                programme("$src:ny", "NFL Football", kickoff - 10 * MIN),
                // US guides put the matchup in the sub-title: this station has another game.
                programme("$src:mia", "NFL Football", kickoff - 10 * MIN, subtitle = "Jets at Dolphins"),
                programme("$src:cbssn", "NFL Football", kickoff - 10 * MIN),
            ),
        )
        answers["football/nfl|20261129"] = day(event("2", at = kickoff, home = CHARGERS, away = PATRIOTS, networks = listOf("CBS")))
        val game = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single()
        assertEquals(listOf("US: CBS (WCBS) New York" to Seen.MAYBE), game.channels.map { it.channel.name to it.seen })
    }

    @Test
    fun aFailedRefreshKeepsTheLastScores() = runBlocking {
        scoresOn("soccer/eng.1")
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in", detail = "30'"))
        assertFalse(scores.board(null, SportsDay.TODAY)!!.failed)
        answers["soccer/eng.1|20261129"] = { MockResponse().setResponseCode(503) }
        now += 61_000
        val board = scores.board(null, SportsDay.TODAY)!!
        assertTrue(board.failed)
        assertEquals("HTTP 503", board.problem?.message)
        assertEquals("30'", board.leagues.single().second.single().game.status)
    }

    @Test
    fun aDayThatFailedIsAskedAgainAfterAMinute() = runBlocking {
        scoresOn("soccer/eng.1")
        answers["soccer/eng.1|20261128"] = { MockResponse().setResponseCode(503) }
        assertTrue(scores.board(null, SportsDay.TODAY)!!.failed)
        answers.remove("soccer/eng.1|20261128")
        now += 61_000
        assertFalse("not 6 hours later, as for a past day that loaded", scores.board(null, SportsDay.TODAY)!!.failed)
    }

    @Test
    fun whenESPNCantBeReachedTheRestOfTheRoundIsLeftOut() = runBlocking {
        val leagues = listOf("eng.1", "esp.1", "ger.1", "ita.1", "fra.1", "tur.1", "ned.1", "por.1")
        scoresOn(*leagues.map { "soccer/$it" }.toTypedArray())
        leagues.forEach { l ->
            listOf("20261128", "20261129").forEach { d -> answers["soccer/$l|$d"] = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST) } }
        }
        val board = scores.board(null, SportsDay.TODAY)!!
        assertTrue(board.failed)
        assertTrue("no long wait for the other leagues: ${asked.distinct().size} of 16 asked", asked.distinct().size < 10)
    }

    @Test
    fun aSlowLeagueDoesNotHoldBackTheOthersGames() = runBlocking {
        scoresOn("soccer/eng.1", "soccer/esp.1")
        answers["soccer/eng.1|20261129"] = day(event("1", at = now + 2 * HOUR, home = ARSENAL, away = CHELSEA))
        answers["soccer/esp.1|20261129"] = { day(event("2", at = now + 3 * HOUR, home = CITY, away = BOURNEMOUTH))().setBodyDelay(2, java.util.concurrent.TimeUnit.SECONDS) }
        val boards = scores.boards(null, SportsDay.TODAY).toList().map { it!! }
        fun ids(b: SportsBoard) = b.leagues.flatMap { it.second }.map { it.game.id }.toSet()
        assertTrue("the quick league's game while the slow one loads", boards.any { it.loading && ids(it) == setOf("1") })
        assertFalse(boards.last().loading)
        assertEquals(setOf("1", "2"), ids(boards.last()))
    }

    @Test
    fun aGameShowsBeforeItsChannelIsFound() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, source) = playlist()
        channels(pid, "Beacon" to "$source:b")
        db.epg().insertProgrammes(listOf(programme("$source:b", "Arsenal v Chelsea", now - HOUR / 2)))
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - HOUR / 2, home = ARSENAL, away = CHELSEA, state = "in", detail = "30'"))
        val cards = scores.boards(pid, SportsDay.TODAY).toList().mapNotNull { b -> b!!.leagues.firstOrNull()?.second?.first() }
        assertEquals(NoChannel.LOOKING, cards.first().noChannel)
        assertTrue(cards.first().channels.isEmpty())
        assertEquals("Beacon", cards.last().channels.first().channel.name)
    }

    @Test
    fun theScheduleNamesTheNextRaceOfAQuietSeason() = runBlocking {
        scoresOn("racing/f1", "soccer/eng.1")
        val next = now + 100 * 24 * HOUR
        answers["racing/f1|2027"] = day("""{"id":"9","date":"${iso(next)}","name":"Test Grand Prix","competitions":[{"id":"91","date":"${iso(next)}","type":{"abbreviation":"Race"},"status":{"type":{"state":"pre","shortDetail":"Scheduled"}},"competitors":[]}]}""")
        val schedule = scores.schedule(null).toList().last()!!
        assertEquals(listOf("racing/f1", "soccer/eng.1"), schedule.picked.map { it.id }.sorted())
        val quiet = schedule.quiet.first { it.league.id == "racing/f1" }
        assertEquals(next / 60_000, quiet.next!!.startMs / 60_000)
        assertTrue("a race calendar comes by the month, not by each day", asked.none { it.startsWith("racing/f1|2026") && it.length > "racing/f1|202611".length })
    }

    @Test
    fun aFollowedTeamsGamesComeFirstFromEveryDay() = runBlocking {
        scoresOn("soccer/esp.1") // Arsenal's own league isn't even picked
        store.update { it.copy(sportsTeams = setOf("soccer/eng.1\u001F359\u001FArsenal")) }
        answers["soccer/eng.1|20261128"] = day(event("10", at = now - 24 * HOUR, home = ARSENAL, away = CHELSEA, state = "post", detail = "FT"))
        answers["soccer/eng.1|20261129"] = day(event("11", at = now + 2 * HOUR, home = CITY, away = BOURNEMOUTH))
        answers["soccer/uefa.champions|20261130"] = day(event("12", at = now + 24 * HOUR, home = BAYERN, away = ARSENAL))
        val board = scores.board(null, SportsDay.TODAY)!!
        assertEquals("tomorrow's Champions League game, then yesterday's result", listOf("12", "10"), board.mine.map { it.game.id })
        assertEquals(setOf("359"), board.mine.first().followed)
        assertTrue("its cups and Europe are asked too", asked.any { it.startsWith("soccer/eng.fa|") } && asked.any { it.startsWith("soccer/uefa.europa|") })
        assertEquals("rows are for the leagues picked", emptyList<String>(), board.leagues.map { it.first.id })

        val champions = board.mine.first()
        assertFalse("one follow covers every competition", scores.toggleFollow(champions.game, champions.game.away!!))
        assertEquals(emptySet<String>(), store.settings.first().sportsTeams)
        assertTrue(scores.toggleFollow(champions.game, champions.game.home!!))
        assertEquals(listOf(FollowedTeam("soccer/uefa.champions", "132", "Bayern Munich")), SportsScores.followed(store.settings.first()))
    }

    @Test
    fun aGameWithNoSetTimeKeepsItsEasternDayAndIsNotLookedUp() = runBlocking {
        zone = TimeZone.getTimeZone("America/Los_Angeles") // 07:00 on Sunday
        scoresOn("football/nfl")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports" to "$src:b")
        // Dated midnight in New York on Monday: 9 pm on Sunday in Los Angeles.
        val dated = now + 14 * HOUR
        db.epg().insertProgrammes(listOf(programme("$src:b", "Patriots at Chargers", dated - 30 * MIN)))
        answers["football/nfl|20261130"] = day(event("3", at = dated, home = CHARGERS, away = PATRIOTS, detail = "TBD", timeValid = false))
        assertEquals(emptyList<String>(), scores.board(pid, SportsDay.TODAY)!!.leagues.map { it.first.id })
        val game = scores.board(pid, SportsDay.TOMORROW)!!.leagues.single().second.single()
        assertEquals("TBD", game.game.status)
        assertEquals("not matched by a made-up time", emptyList<GameChannel>(), game.channels)
    }

    /** Review: a tournament is "in" all week, with nothing to update by the minute: its day keeps the usual 15 minutes. */
    @Test
    fun aTennisTournamentIsNotAskedAgainEveryMinute() = runBlocking {
        scoresOn("tennis/atp")
        answers["tennis/atp|20261129"] = day(tournament("339", from = now - 3 * 24 * HOUR, state = "in"))
        assertEquals(GameState.LIVE, scores.board(null, SportsDay.TODAY)!!.leagues.single().second.single().game.state)
        val first = asked.size
        now += 2 * MIN
        scores.board(null, SportsDay.TODAY)
        assertEquals("not again after a minute", first, asked.size)
    }

    /** Review: a tournament starts on a date (midnight in New York), which west of New York is still that day, not the evening before. */
    @Test
    fun aTournamentStartingTomorrowIsTomorrowsWestOfNewYork() = runBlocking {
        zone = TimeZone.getTimeZone("America/Los_Angeles") // 07:00 on Sunday
        scoresOn("tennis/atp")
        answers["tennis/atp|20261130"] = day(tournament("8013", from = now + 14 * HOUR)) // Monday 05:00Z: Sunday 21:00 here
        assertEquals(emptyList<String>(), scores.board(null, SportsDay.TODAY)!!.leagues.flatMap { it.second }.map { it.game.id })
        assertEquals(listOf("8013"), scores.board(null, SportsDay.TOMORROW)!!.leagues.single().second.map { it.game.id })
    }

    /** The channel picked in Choose a channel comes first, and OK plays it. */
    @Test
    fun aPickedChannelComesFirstAndSaysSo() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports" to "$src:b", "Cobalt Sports" to "$src:c")
        db.epg().insertProgrammes(listOf("b", "c").map { programme("$src:$it", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea") })
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        val before = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single()
        assertEquals(listOf("Beacon Sports", "Cobalt Sports"), before.channels.map { it.channel.name })
        assertEquals(listOf(Why.GUIDE, Why.GUIDE), before.channels.map { it.why })
        scores.rememberPick(before.game, null, before.channels[1].channel)
        val after = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single()
        assertEquals(listOf("Cobalt Sports" to Why.PICKED, "Beacon Sports" to Why.GUIDE), after.channels.map { it.channel.name to it.why })
    }

    /** The player's "This game": the game the playing channel shows, with its other channels. */
    @Test
    fun theGameOnAChannelIsFound() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports" to "$src:b", "Cobalt Sports" to "$src:c", "Aurora News" to "$src:a")
        db.epg().insertProgrammes(listOf("b", "c").map { programme("$src:$it", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea") })
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        val all = db.channels().allInPlaylist(pid).associateBy { it.name }
        val game = scores.gameOn(all.getValue("Beacon Sports"))!!
        assertEquals(listOf("Beacon Sports", "Cobalt Sports"), game.channels.map { it.channel.name })
        assertNull(scores.gameOn(all.getValue("Aurora News")))
    }

    /** A side's own (home or away market) network says so; a national one is the broadcaster the feed lists. */
    @Test
    fun aNetworkChannelSaysWhichBroadcasterItIs() = runBlocking {
        scoresOn("hockey/nhl")
        val (pid, src) = playlist()
        channels(pid, "CA: TSN 2" to "$src:t", "CA: Sportsnet" to "$src:s", "US: TSN 2" to "$src:u")
        answers["hockey/nhl|20261129"] = day(event("5", at = now + 60 * MIN, home = HABS, away = LEAFS, networks = listOf("SN"), teamNetworks = listOf("TSN2")))
        val game = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single()
        assertEquals(
            "not the US-tagged copy",
            listOf(Triple("CA: Sportsnet", Why.NETWORK, "SN"), Triple("CA: TSN 2", Why.TEAM, "TSN2")),
            game.channels.map { Triple(it.channel.name, it.why, it.network) }.sortedBy { it.first },
        )
    }

    @Test
    fun aGameWithoutChannelsSaysWhy() = runBlocking {
        scoresOn("hockey/nhl")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports" to "$src:b")
        db.channels().insertAll(listOf(channel(pid, "Hidden Sports", "$src:h", hidden = true)))
        db.epg().insertProgrammes(listOf(programme("$src:h", "NHL Hockey", now + 50 * MIN, subtitle = "Maple Leafs at Canadiens")))
        val bruins = Team("1", "Boston Bruins", "Bruins")
        val rangers = Team("13", "New York Rangers", "Rangers")
        val kings = Team("8", "Los Angeles Kings", "Kings")
        val ducks = Team("25", "Anaheim Ducks", "Ducks")
        answers["hockey/nhl|20261129"] = day(
            event("6", at = now + 60 * MIN, home = HABS, away = LEAFS),
            event("7", at = now + 60 * MIN, home = rangers, away = bruins, networks = listOf("MSG", "ESPN+")),
            event("8", at = now + 60 * MIN, home = ducks, away = kings),
        )
        val games = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.associateBy { it.game.id }
        assertEquals(NoChannel.HIDDEN, games.getValue("6").noChannel)
        assertEquals(NoChannel.NO_BROADCASTER, games.getValue("7").noChannel)
        assertEquals(NoChannel.NO_GUIDE, games.getValue("8").noChannel)
    }

    /** "TSN 1 4K / FHD / HD / SD" are one channel among the top suggestions; their other copies come after. */
    @Test
    fun qualityCopiesDontCrowdOutOtherChannels() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "TSN 1 SD" to "$src:1", "TSN 1 HD" to "$src:2", "TSN 1 FHD" to "$src:3", "TSN 1 4K" to "$src:4", "TSN 2" to "$src:5")
        db.epg().insertProgrammes((1..5).map { programme("$src:$it", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea") })
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        val names = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single().channels.map { it.channel.name }
        assertEquals(listOf("TSN 1 4K", "TSN 2", "TSN 1 FHD", "TSN 1 HD", "TSN 1 SD"), names)
    }

    /** Settings → Sports: channels of the viewer's countries first, and games looked for in the playlist chosen there. */
    @Test
    fun preferredCountriesAndPlaylistComeFirst() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "UK: Beacon Sports" to "$src:uk", "US: Beacon Sports" to "$src:us", "Aurora Sports" to "$src:a")
        db.epg().insertProgrammes(listOf("uk", "us", "a").map { programme("$src:$it", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea") })
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        store.update { it.copy(sports = it.sports.copy(countries = setOf("US"))) }
        val names = scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single().channels.map { it.channel.name }
        assertEquals("US: Beacon Sports", names.first())

        val other = db.playlists().insert(PlaylistEntity(name = "Q", type = PlaylistType.M3U_URL, url = "v"))
        db.channels().insertAll(listOf(channel(other, "Zinc Sports", "$src:uk")))
        store.update { it.copy(sports = it.sports.copy(playlistId = other)) }
        assertEquals(listOf("Zinc Sports"), scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single().channels.map { it.channel.name })
        store.update { it.copy(sports = it.sports.copy(playlistId = 999)) }
        assertEquals("a playlist that is gone: every playlist", 4, scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single().channels.size)
    }

    @Test
    fun channelsAreFoundInEveryPlaylistThatIsOn() = runBlocking {
        scoresOn("soccer/eng.1")
        val (pid, src) = playlist()
        channels(pid, "Beacon Sports" to "$src:b")
        val other = db.playlists().insert(PlaylistEntity(name = "Q", type = PlaylistType.M3U_URL, url = "v"))
        channels(other, "Zinc Sports" to "$src:z")
        db.epg().insertProgrammes(listOf("b", "z").map { programme("$src:$it", "Premier League", now - 40 * MIN, subtitle = "Arsenal v Chelsea") })
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        fun names(b: SportsBoard) = b.leagues.single().second.single().channels.map { it.channel.name }
        scores.warm(pid)
        assertEquals(listOf("Beacon Sports", "Zinc Sports"), names(scores.board(pid, SportsDay.TODAY)!!))
        val game = scores.board(other, SportsDay.TODAY)!!.leagues.single().second.single().game
        scores.rememberPick(game, null, db.channels().allInPlaylist(other).single())
        assertEquals("a pick from another playlist than the one in use", listOf("Zinc Sports", "Beacon Sports"), names(scores.board(pid, SportsDay.TODAY)!!))
        now += SportsPicks.KEEP_MS
        answers["soccer/eng.1|20261129"] = day(event("1", at = now - SportsPicks.KEEP_MS - 30 * MIN, home = ARSENAL, away = CHELSEA, state = "in"))
        assertTrue("forgotten hours later", scores.board(pid, SportsDay.TODAY)!!.leagues.single().second.single().channels.none { it.why == Why.PICKED })
    }

    /** Standings and a team's season: only with scores on, kept a while, none for a league without a table. */
    @Test
    fun standingsAndTeamSeasonsAreAskedOnlyWithScoresOn() = runBlocking {
        assertNull(scores.standings(Leagues.byId("hockey/nhl")!!))
        assertNull(scores.season("hockey/nhl", "10"))
        assertEquals(0, server.requestCount)
        scoresOn("hockey/nhl")
        answers["standings"] = { MockResponse().setBody("""{"children":[{"name":"East","standings":{"entries":[{"team":{"id":"10","displayName":"Montreal Canadiens"},"stats":[]}]}}]}""") }
        answers["hockey/nhl/teams/10/schedule|null"] = {
            MockResponse().setBody("""{"team":{"recordSummary":"18-12-8"},"events":[${event("9", at = now + HOUR, home = HABS, away = LEAFS)}]}""")
        }
        assertEquals(listOf("Montreal Canadiens"), scores.standings(Leagues.byId("hockey/nhl")!!)!!.groups.single().rows.map { it.team })
        scores.standings(Leagues.byId("hockey/nhl")!!)
        assertEquals("kept", 1, asked.count { it == "standings" })
        assertNull("a race has no table, and isn't asked", scores.standings(Leagues.byId("racing/f1")!!))
        val season = scores.season("hockey/nhl", "10")!!
        assertEquals("18-12-8", season.record)
        assertEquals(listOf("9"), season.games.map { it.id })
    }

    @Test
    fun aFootballTeamsSeasonHoldsItsPlayedAndItsComingGames() = runBlocking {
        scoresOn("soccer/tur.1")
        answers["soccer/tur.1/teams/3/schedule|null"] = {
            val coming = asked.size == 2 // the second look is for the coming games
            MockResponse().setBody("""{"events":[${if (coming) event("2", at = now + HOUR, home = HABS, away = LEAFS) else event("1", at = now - 48 * HOUR, home = HABS, away = LEAFS)}]}""")
        }
        assertEquals(listOf("1", "2"), scores.season("soccer/tur.1", "3")!!.games.map { it.id })
    }

    @Test
    fun motoGpComesFromItsYearsCalendarAskedOnce() = runBlocking {
        scoresOn("racing/motogp")
        answers["motogp/2026.json"] = {
            MockResponse().setBody("""{"races":[{"name":"Italy","sessions":{"sprint":"2026-11-29T14:45:00Z","race":"2026-11-30T13:00:00Z"}}]}""")
        }
        val today = scores.board(null, SportsDay.TODAY)!!.leagues.single().second.single().game
        assertEquals("Grand Prix of Italy · Sprint", today.title)
        assertEquals("by the clock", GameState.LIVE, today.state)
        assertEquals("Grand Prix of Italy · Race", scores.board(null, SportsDay.TOMORROW)!!.leagues.single().second.single().game.title)
        assertEquals("one file holds the year", listOf("motogp/2026.json"), asked.toList())
        now += 60 * MIN
        assertEquals(GameState.POST, scores.board(null, SportsDay.TODAY)!!.leagues.single().second.single().game.state)
    }

    @Test
    fun aSeasonNotPublishedYetHasTheAnnouncedRaceDays() = runBlocking {
        scoresOn("racing/motogp")
        now = 1_804_420_800_000L // 2027-03-07T12:00:00Z, the first race's day
        val board = scores.board(null, SportsDay.TODAY)!!
        assertEquals(listOf("motogp/2027.json"), asked.toList())
        val race = board.leagues.single().second.single().game
        assertEquals("Grand Prix of Thailand · Race", race.title)
        assertFalse("its hour isn't known", race.timeValid)
    }

    @Test
    fun aFollowedWomensClubAsksForWomensCompetitionsOnly() = runBlocking {
        scoresOn("soccer/eng.1")
        store.update { it.copy(sportsTeams = setOf("soccer/eng.w.1\u001F19973\u001FArsenal Women")) }
        scores.followedNow()
        val leagues = asked.map { it.substringBefore('|') }.toSet()
        assertTrue("$leagues", "soccer/eng.w.1" in leagues && "soccer/uefa.wchampions" in leagues)
        assertFalse("$leagues", "soccer/eng.fa" in leagues || "soccer/uefa.champions" in leagues || "soccer/fifa.wwc" in leagues)
    }

    @Test
    fun alertsWhileClosedAskEachLeagueOfTheFollowedTeamsOnceForTheirGames() = runBlocking {
        store.update { it.copy(sportsTeams = setOf("soccer/eng.1\u001F359\u001FArsenal")) }
        assertNull("scores off: nothing asked", scores.followedNow())
        assertEquals(0, server.requestCount)

        scoresOn("soccer/esp.1", "football/nfl") // the leagues picked aren't asked: only the followed team's
        store.update { it.copy(sportsTeams = setOf("soccer/eng.1\u001F359\u001FArsenal")) }
        answers["soccer/eng.1|20261129"] = day(
            event("1", at = now + 10 * MIN, home = ARSENAL, away = CHELSEA),
            event("2", at = now + 10 * MIN, home = CITY, away = BOURNEMOUTH),
        )
        assertEquals("the followed team's game only", listOf("1"), scores.followedNow()!!.map { it.id })
        assertTrue("today in New York only, once per league", asked.all { it.endsWith("|20261129") } && asked.size == asked.distinct().size)
        assertTrue("its cups and Europe too", "soccer/eng.1|20261129" in asked && asked.any { it.startsWith("soccer/uefa.champions|") })
        assertFalse(asked.any { it.startsWith("soccer/esp.1|") || it.startsWith("football/nfl|") })

        // 1 am in New York: yesterday's late games too.
        asked.clear()
        now = 1_796_018_400_000L // 2026-11-30T06:00:00Z = 01:00 in New York
        scores.followedNow()
        assertTrue(asked.any { it.endsWith("|20261129") } && asked.any { it.endsWith("|20261130") })

        answers["soccer/eng.1|20261130"] = { MockResponse().setResponseCode(500) }
        assertNull("a failed request: no look this time", scores.followedNow())
    }

    private fun channel(pid: Long, name: String, ref: String, hidden: Boolean = false) = ChannelEntity(
        playlistId = pid, stableKey = name, number = 99, name = name, groupName = null, logoUrl = null, streamUrl = "x$name",
        tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = ref, logoFallback = null,
        catchupDays = null, sortIndex = 99, syncStamp = 1, hidden = hidden,
    )

    private fun tournament(id: String, from: Long, state: String = "pre") =
        """{"id":"$id","date":"${iso(from)}","endDate":"${iso(from + 6 * 24 * HOUR)}","name":"ATP Finals","status":{"type":{"state":"$state"}}}"""

@Test
    fun theEuroLeagueComesFromItsOwnApiAWholeSeasonAtOnce() = runBlocking {
        scoresOn("basketball/euroleague")
        fun club(code: String, name: String) = """{"code":"$code","name":"$name","abbreviatedName":"$name"}"""
        fun game(n: Int, at: Long, played: Boolean, home: Int, away: Int) =
            """{"identifier":"E2026_$n","phaseType":{"code":"RS"},"round":$n,"played":$played,"utcDate":"${iso(at)}",
               "local":{"club":${club("ULK", "Fenerbahce")},"score":$home},"road":{"club":${club("BAR", "FC Barcelona")},"score":$away}}"""
        val games = listOf(game(17, now - 72 * HOUR, true, 90, 80), game(18, now + 90 * MIN, false, 0, 0), game(19, now + 200 * HOUR, false, 0, 0))
        answers["E2026/games"] = { MockResponse().setBody("""{"data":[${games.joinToString(",")}]}""") }
        answers["E2026/rounds/17/standings"] = {
            MockResponse().setBody("""[{"standings":[{"club":${club("ULK", "Fenerbahce")},"data":{"position":1,"gamesPlayed":17,"gamesWon":13,"gamesLost":4,"pointsFavour":1470,"pointsAgainst":1338}}]}]""")
        }

        val board = scores.board(null, SportsDay.TODAY)!!
        assertEquals("only today's game", listOf("el-E2026_18"), board.leagues.single().second.map { it.game.id })
        assertFalse(board.failed)
        assertEquals("Fenerbahçe", board.leagues.single().second.single().game.home!!.name)

        val season = scores.season("basketball/euroleague", "ULK")!!
        assertEquals("1-0", season.record)
        assertEquals(3, season.games.size)
        val row = scores.standings(Leagues.byId("basketball/euroleague")!!)!!.groups.single().rows.single()
        assertEquals(listOf("13", "4", ".765", "+132"), listOf(row.wins, row.losses, row.percent, row.difference))
        assertEquals("the season asked once for all three", listOf("E2026/games", "E2026/rounds/17/standings"), asked.toList())

        assertTrue(scores.toggleFollow(FollowedTeam("basketball/euroleague", "ULK", "Fenerbahçe")))
        assertEquals(listOf("el-E2026_18"), scores.followedNow()!!.map { it.id })
    }

    @Test
    fun aLeaguesTeamsAreAskedOnceAndFollowedFromTheList() = runBlocking {
        answers["soccer/tur.1/teams|null"] = { MockResponse().setBody(teamList("436" to "Fenerbahçe", "432" to "Galatasaray")) }
        val league = Leagues.byId("soccer/tur.1")!!
        assertNull("off: nothing is asked", scores.teams(league))
        assertEquals(0, server.requestCount)

        scoresOn("soccer/tur.1")
        val teams = scores.teams(league)!!
        assertEquals(listOf("Fenerbahçe", "Galatasaray"), teams.map { it.team.name })
        scores.teams(league)
        assertEquals("kept once had", 1, server.requestCount)
        assertEquals(listOf("Fenerbahçe"), teams.filter { it.matches("fenerbahce") }.map { it.team.name })
        assertFalse(teams.first().matches(" "))

        val club = teams.first().team
        assertTrue(scores.toggleFollow(club))
        assertEquals(setOf("soccer/tur.1\u001F436\u001FFenerbahçe"), store.settings.first().sportsTeams)
        // The same club picked from a European list stops it.
        assertFalse(scores.toggleFollow(club.copy(league = "soccer/uefa.europa")))
        assertEquals(emptySet<String>(), store.settings.first().sportsTeams)
    }

    @Test
    fun aTeamListThatFailsIsAskedAgain() = runBlocking {
        scoresOn("soccer/tur.1")
        answers["soccer/tur.1/teams|null"] = { MockResponse().setResponseCode(500) }
        val league = Leagues.byId("soccer/tur.1")!!
        assertNull(scores.teams(league))
        assertEquals("HTTP 500", scores.teamsProblem(league.id)?.message)
        answers.remove("soccer/tur.1/teams|null")
        answers["soccer/tur.1/teams|null"] = { MockResponse().setBody(teamList("432" to "Galatasaray")) }
        assertEquals(listOf("Galatasaray"), scores.teams(league)!!.map { it.team.name })
    }

    @Test
    fun aShippedTeamListIsReadWithoutAskingEspn() = runBlocking {
        SportsEndpoints.teams = shipped
        scoresOn("soccer/tur.1")
        val teams = scores.teams(Leagues.byId("soccer/tur.1")!!)!!
        assertTrue(teams.any { it.matches("galatasaray") })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aClubsOwnLeagueIsSearchedBeforeItsCupsAndEurope() {
        val ids = SportsScores.teamLeagues(AppSettings(), "GB").map { it.id }
        val firstCup = ids.indexOfFirst { it.startsWith("soccer/") && !it.last().isDigit() }
        assertTrue(ids.indexOf("soccer/tur.1") < firstCup)
        assertEquals("the picked ones lead", "soccer/eng.1", ids.first())
        assertFalse("college only when picked", "football/college-football" in ids)
        assertFalse("racing/f1" in ids)
        assertFalse("no team list at ESPN", ids.any { it.startsWith("cricket/") })
    }

    private fun teamList(vararg teams: Pair<String, String>) =
        """{"sports":[{"leagues":[{"teams":[${teams.joinToString(",") { """{"team":{"id":"${it.first}","displayName":"${it.second}"}}""" }}]}]}]}"""

        private suspend fun scoresOn(vararg leagues: String) = store.update { it.copy(sportsScores = true, sportsLeagues = leagues.toSet()) }

    private suspend fun playlist(): Pair<Long, Long> =
        db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = "u")) to
            db.epg().insertSource(EpgSourceEntity(url = "e", name = "E", origin = EpgOrigin.MANUAL))

    private suspend fun channels(pid: Long, vararg named: Pair<String, String>) = db.channels().insertAll(
        named.mapIndexed { i, (name, ref) ->
            ChannelEntity(
                playlistId = pid, stableKey = name, number = i + 1, name = name, groupName = null, logoUrl = null, streamUrl = "s$i",
                tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = ref, logoFallback = null,
                catchupDays = null, sortIndex = i + 1, syncStamp = 1,
            )
        },
    )

    /** Two hours from [start]. */
    private fun programme(ref: String, title: String, start: Long, subtitle: String? = null) = ProgrammeEntity(
        sourceId = ref.substringBefore(':').toLong(), epgRef = ref, startMs = start, stopMs = start + 2 * HOUR, title = title,
        subtitle = subtitle, generation = 0,
    )

    private class Team(val id: String, val name: String, val short: String = name)

    /** One game as a scoreboard has it, trimmed to what Dayi Player reads. */
    private fun event(
        id: String, at: Long, home: Team, away: Team, state: String = "pre", detail: String = "Scheduled",
        networks: List<String> = emptyList(), timeValid: Boolean = true, teamNetworks: List<String> = emptyList(),
    ) = """{"id":"$id","date":"${iso(at)}","name":"${away.name} at ${home.name}",
        "competitions":[{"timeValid":$timeValid,"status":{"type":{"state":"$state","shortDetail":"$detail"}},
        "competitors":[${side(home, "home")},${side(away, "away")}],
        "broadcasts":[{"market":"national","names":[${networks.joinToString { "\"$it\"" }}]},{"market":"home","names":[${teamNetworks.joinToString { "\"$it\"" }}]}]}]}"""

    private fun side(t: Team, at: String) =
        """{"homeAway":"$at","score":"0","team":{"id":"${t.id}","displayName":"${t.name}","shortDisplayName":"${t.short}"}}"""

    private fun day(vararg events: String): () -> MockResponse = { MockResponse().setBody("""{"events":[${events.joinToString(",")}]}""") }

    private fun iso(ms: Long) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))

    private companion object {
        const val MIN = 60_000L
        const val HOUR = 3_600_000L
        val ARSENAL = Team("359", "Arsenal")
        val CHELSEA = Team("363", "Chelsea")
        val CITY = Team("382", "Manchester City", "Man City")
        val BOURNEMOUTH = Team("349", "AFC Bournemouth", "Bournemouth")
        val BAYERN = Team("132", "Bayern Munich")
        val CHARGERS = Team("24", "Los Angeles Chargers", "Chargers")
        val PATRIOTS = Team("17", "New England Patriots", "Patriots")
        val HABS = Team("10", "Montreal Canadiens", "Canadiens")
        val LEAFS = Team("21", "Toronto Maple Leafs", "Maple Leafs")
    }
}
