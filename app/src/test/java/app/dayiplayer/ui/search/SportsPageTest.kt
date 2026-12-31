package app.dayiplayer.ui.search

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.SportsEndpoints
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.ProgrammeEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Sports page: days, sports, a game's own page and Sports Mode, with a remote and by touch. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SportsPageTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    private val standings = SportsEndpoints.standings
    private val calendar = SportsEndpoints.calendar
    private val nav = Navigator(Screen.Sports)
    private val today = LocalDate.now()

    /** A game [days] from today at [hour], between two made-up sides. */
    private fun game(id: Int, days: Int, hour: Int): String {
        val done = days < 0
        val at = today.plusDays(days.toLong()).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant()
        fun side(team: Int, where: String, score: Int) =
            """{"homeAway":"$where","winner":${done && score > 1},"team":{"id":"$team","displayName":"Test Club $team","shortDisplayName":"Club $team"}${if (done) ""","score":{"displayValue":"$score"}""" else ""}}"""
        val status = """{"type":{"state":"${if (done) "post" else "pre"}","shortDetail":"${if (done) "FT" else "Scheduled"}"}}"""
        return """{"id":"$id","date":"$at","name":"Test Club v Test Club","competitions":[{"id":"$id","date":"$at","timeValid":true,"status":$status,"competitors":[${side(id % 90, "home", 2)},${side(id % 90 + 1, "away", 1)}]}]}"""
    }

    /** What the scoreboard of a league has in the month or on the day asked for. */
    private fun scoreboard(path: String, dates: String): String {
        if ("racing/f1" in path) { // the next race is months away
            val at = today.plusDays(76).atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant()
            val race = """{"id":"9","date":"$at","name":"Test Grand Prix","competitions":[{"id":"91","date":"$at","type":{"abbreviation":"Race"},"status":{"type":{"state":"pre","shortDetail":"Scheduled"}},"competitors":[]}]}"""
            return """{"events":[${if (at.toString().startsWith(dates)) race else ""}]}"""
        }
        val games = when {
            "tur.1" in path -> mapOf(-1 to listOf(11), 0 to listOf(3, 13, 15), 1 to listOf(21), 3 to listOf(31, 33))
            "nba" in path -> mapOf(0 to listOf(41), 2 to listOf(43))
            else -> emptyMap()
        }
        val events = games.flatMap { (days, ids) ->
            val date = today.plusDays(days.toLong()).format(DateTimeFormatter.BASIC_ISO_DATE)
            if (date.startsWith(dates)) ids.mapIndexed { i, id -> game(id, days, 17 + i) } else emptyList()
        }
        return """{"events":[${events.joinToString(",")}]}"""
    }

    /** A year of the MotoGP calendar: a sprint today, the race tomorrow. */
    private fun raceYear(path: String): String {
        fun at(days: Long) = today.plusDays(days).atTime(23, 30).atZone(ZoneId.systemDefault()).toInstant()
        val sessions = listOf("sprint" to at(0), "race" to at(1)).filter { "/motogp/${it.second.toString().take(4)}.json" in path }
        return """{"races":[{"name":"Italy","sessions":{${sessions.joinToString(",") { (k, v) -> "\"$k\":\"$v\"" }}}}]}"""
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                if ("/calendar/" in url.encodedPath) return MockResponse().setBody(raceYear(url.encodedPath))
                return MockResponse().setBody(scoreboard(url.encodedPath, url.queryParameter("dates").orEmpty()))
            }
        }
        server.start()
        val url = server.url("/").toString().removeSuffix("/")
        SportsEndpoints.espn = url
        SportsEndpoints.standings = url
        SportsEndpoints.calendar = "$url/calendar"
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/tur.1", "basketball/nba"), sportsTeams = setOf("soccer/tur.1\u001F3\u001FTest Club 3")) } }
        runBlocking { graph.settings.settings.first() }
    }

    @After
    fun tearDown() {
        SportsMode.on = false
        SportsEndpoints.espn = espn
        SportsEndpoints.standings = standings
        SportsEndpoints.calendar = calendar
        server.shutdown()
    }

    private fun show(device: FormFactor) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SportsScreen() }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun says(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun todayOpensFirstAndTheStripLeadsToTheOtherDays() {
        show(FormFactor.TV)
        // The followed team's game is first, and has the focus.
        waitFor { focused("schedule_game_3") && exists("schedule_game_13") && exists("schedule_game_41") }
        shot("tv-games")
        // To the next day, with its one game.
        press(Key.DirectionUp)
        waitFor { focused("schedule_day_0") }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        waitFor { exists("schedule_game_21") && !exists("schedule_game_13") }
        press(Key.DirectionDown)
        waitFor { focused("schedule_game_21") }
        // A day without any says so.
        rule.onNodeWithTag("schedule_day_5").performClick()
        waitFor { exists("schedule_empty") }
        rule.onNodeWithTag("schedule_day_-1").performClick()
        waitFor { exists("schedule_game_11") }
        shot("tv-games-yesterday")
    }

    @Test
    fun aSportChipLeavesOnlyItsGames() {
        show(FormFactor.TV)
        waitFor { exists("schedule_sport_Basketball") && exists("schedule_game_41") }
        rule.onNodeWithTag("schedule_sport_Basketball").performClick()
        waitFor { exists("schedule_game_41") && !exists("schedule_game_13") }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun onAPhone() {
        show(FormFactor.PHONE)
        waitFor { exists("schedule_game_13") && exists("schedule_game_41") }
        shot("phone-games")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun onATablet() {
        show(FormFactor.TABLET)
        waitFor { exists("schedule_game_13") && exists("schedule_game_41") }
        shot("tablet-games")
    }

    /** A channel on, without a real player behind it. */
    private fun playing() {
        val field = graph.player.javaClass.getDeclaredField("_current").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(graph.player) as MutableStateFlow<ChannelEntity?>).value = ChannelEntity(
            playlistId = 1, stableKey = "a", number = 1, name = "Test channel", groupName = null, logoUrl = null, streamUrl = "s",
            tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null, sortIndex = 1, syncStamp = 1,
        )
    }

    /** The picture's width and height in dp, with a channel on. */
    private fun picture(device: FormFactor, name: String): Pair<Float, Float> {
        playing()
        show(device)
        waitFor { exists("schedule_game_13") && exists("sports_picture") }
        shot(name)
        val size = rule.onNodeWithTag("sports_picture").fetchSemanticsNode().size
        val density = rule.activity.resources.displayMetrics.density
        return size.width / density to size.height / density
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun anUprightTabletHasThePictureOnTop() {
        val (width, height) = picture(FormFactor.TABLET, "tablet-upright-picture")
        assertTrue("$width x $height", width > 700 && height > 380)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletsPictureGrowsWithItsScreen() {
        val (width, height) = picture(FormFactor.TABLET, "tablet-picture")
        assertTrue("$width x $height", width in 370f..400f && height > 200)
    }

    @Test
    fun aTvsPictureStaysSmall() {
        val (width, _) = picture(FormFactor.TV, "tv-picture")
        assertTrue("$width", width in 222f..226f)
    }

    /** A sport between seasons (Formula 1 in winter) keeps its chip and says when it goes on, on every device. */
    private fun aSportBetweenSeasons(device: FormFactor, name: String) {
        runBlocking { graph.settings.update { it.copy(sportsLeagues = it.sportsLeagues.orEmpty() + "racing/f1") } }
        show(device)
        waitFor { exists("schedule_game_13") && exists("schedule_quiet") && says("next Test Grand Prix") }
        shot(name)
    }

    @Test
    fun aSportBetweenSeasonsSaysWhenItGoesOn() {
        aSportBetweenSeasons(FormFactor.TV, "tv-games-quiet")
        rule.onNodeWithTag("schedule_sport_Motorsport").performClick()
        waitFor { !exists("schedule_game_13") && says("next Test Grand Prix") }
        shot("tv-games-quiet-racing")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun andOnAPhone() = aSportBetweenSeasons(FormFactor.PHONE, "phone-games-quiet")

    /** MotoGP, which ESPN lacks, is on the page like any sport, and its session has a page. */
    private fun motoGp(device: FormFactor, name: String) {
        runBlocking { graph.settings.update { it.copy(sportsLeagues = it.sportsLeagues.orEmpty() + "racing/motogp") } }
        show(device)
        waitFor { exists("schedule_sport_Motorsport") && exists("schedule_game_13") }
        rule.onNodeWithTag("schedule_sport_Motorsport").performClick()
        waitFor { !exists("schedule_game_13") && says("Grand Prix of Italy") }
        shot(name)
        // Held: OK on a coming session sets a reminder.
        rule.onNodeWithText("Grand Prix of Italy", substring = true).performSemanticsAction(SemanticsActions.OnLongClick)
        waitFor { says("Game details") }
        rule.onNodeWithText("Game details").performClick()
        waitFor { exists("game_details") }
        shot("$name-page")
    }

    @Test
    fun motoGpOnTv() = motoGp(FormFactor.TV, "tv-motogp")

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun motoGpOnAPhone() = motoGp(FormFactor.PHONE, "phone-motogp")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun motoGpOnATablet() = motoGp(FormFactor.TABLET, "tablet-motogp")

    /** A finished game opens its own page over the list; Back returns to the game. */
    private fun aGameHasItsPage(device: FormFactor, name: String) {
        show(device)
        waitFor { exists("schedule_game_13") }
        rule.onNodeWithTag("schedule_day_-1").performClick()
        waitFor { exists("schedule_game_11") }
        rule.onNodeWithTag("schedule_game_11").performClick()
        waitFor { exists("game_details") && exists("game_back") && says("Club 11") }
        shot(name)
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { !exists("game_details") }
    }

    @Test
    fun aGameHasItsPageOnTv() = aGameHasItsPage(FormFactor.TV, "tv-game")

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun aGameHasItsPageOnAPhone() = aGameHasItsPage(FormFactor.PHONE, "phone-game")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aGameHasItsPageOnATablet() = aGameHasItsPage(FormFactor.TABLET, "tablet-game")

    /** Sports Mode shows today's games beside the picture, and the whole page behind a button. */
    private fun sportsMode(device: FormFactor, name: String) {
        SportsMode.on = true
        show(device)
        waitFor { exists("sports_mode") && exists("schedule_game_13") }
        shot(name)
        rule.onNodeWithTag("sports_mode_all").performClick()
        waitFor { !exists("sports_mode") && exists("schedule_day_1") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { exists("sports_mode") }
    }

    @Test
    fun sportsModeOnTv() = sportsMode(FormFactor.TV, "tv-mode")

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun sportsModeOnAPhone() = sportsMode(FormFactor.PHONE, "phone-mode")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun sportsModeOnATablet() = sportsMode(FormFactor.TABLET, "tablet-mode")

    @Test
    fun withScoresOffItSaysSo() {
        runBlocking { graph.settings.update { it.copy(sportsScores = false) } }
        show(FormFactor.TV)
        waitFor { says("Settings") }
    }

    /** Without scores the TV guide's games are the page: the focus starts on the first, also when they come after the page. */
    @Test
    fun withScoresOffTheGuidesFirstGameHasTheFocus() {
        runBlocking {
            val list = graph.db.playlists().insert(PlaylistEntity(name = "Test", type = PlaylistType.M3U_URL, url = "u"))
            val guide = graph.db.epg().insertSource(EpgSourceEntity(url = "e", name = "E", origin = EpgOrigin.MANUAL))
            graph.db.channels().insertAll(
                listOf(
                    ChannelEntity(
                        playlistId = list, stableKey = "a", number = 1, name = "Test Sports", groupName = "G", logoUrl = null, streamUrl = "u", tvgId = null, tvgName = null,
                        userAgent = null, referrer = null, epgRef = "$guide:a", logoFallback = null, catchupDays = null, sortIndex = 1, syncStamp = 1,
                    ),
                ),
            )
            val now = System.currentTimeMillis()
            graph.db.epg().insertProgrammes(
                listOf(ProgrammeEntity(sourceId = guide, epgRef = "$guide:a", startMs = now - 1_800_000, stopMs = now + 5_400_000, title = "Test Club 1 v Test Club 2", category = "Sports", generation = 0)),
            )
            graph.settings.update { it.copy(sportsScores = false, activePlaylistId = list) }
            graph.settings.settings.first { it.activePlaylistId == list }
        }
        show(FormFactor.TV)
        waitFor { focused("sports_now_0") }
        shot("tv-games-guide")
    }
}
