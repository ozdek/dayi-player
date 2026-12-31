package app.dayiplayer.ui.search

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.SportsEndpoints
import app.dayiplayer.data.SportsPick
import app.dayiplayer.data.SportsPicks
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.EpgChannelEntity
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.AppRoot
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.forcedFormFactor
import app.dayiplayer.ui.phone.PhoneHomeView
import app.dayiplayer.ui.phone.PhoneView
import app.dayiplayer.ui.phone.Rotation
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A user: "I find a game in Sports Mode and play it; Back goes to the channel list instead of Sports Mode." The whole app, on each device. */
@OptIn(ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class BackToSportsTest {
    /** Not the rule's own dispatcher: after a database read it goes on in that thread, and the player wants the main one. */
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>(StandardTestDispatcher())

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val server = MockWebServer()
    private val espn = SportsEndpoints.espn
    private val standings = SportsEndpoints.standings

    /** The upright phone was turned (a test's window can't be). */
    private var sideways by mutableStateOf(false)

    /** A game that is on now, between two made-up sides. */
    private fun game(id: Int): String {
        val at = Instant.now().minusSeconds(60L * id).toString()
        fun side(team: Int, where: String) =
            """{"homeAway":"$where","team":{"id":"$team","displayName":"Test Club $team","shortDisplayName":"Club $team"},"score":{"displayValue":"0"}}"""
        return """{"id":"$id","date":"$at","name":"Test Club v Test Club","competitions":[{"id":"$id","date":"$at","timeValid":true,"status":{"type":{"state":"in","shortDetail":"12'"}},"competitors":[${side(id, "home")},${side(id + 1, "away")}]}]}"""
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setBody("""{"events":[${if ("tur.1" in request.requestUrl!!.encodedPath) listOf(3, 13, 15).joinToString(",") { game(it) } else ""}]}""")
        }
        server.start()
        val url = server.url("/").toString().removeSuffix("/")
        SportsEndpoints.espn = url
        SportsEndpoints.standings = url
    }

    @After
    fun tearDown() {
        forcedFormFactor = null
        SportsMode.on = false
        PhoneHomeView.current = PhoneView.CHANNELS
        Rotation.fullscreen(rule.activity, on = false)
        Rotation.release()
        Rotation.uprightFullscreen.value = false
        SportsEndpoints.espn = espn
        SportsEndpoints.standings = standings
        server.shutdown()
    }

    /** Dayi Player started, with a channel for each game; it opens in Sports Mode or, without [mode], as usual and then Sports. */
    private fun start(device: FormFactor, mode: Boolean, guide: Boolean = false) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        runBlocking(Dispatchers.IO) {
            val list = graph.db.playlists().insert(PlaylistEntity(name = "Test", type = PlaylistType.M3U_URL, url = "u", lastSyncAt = System.currentTimeMillis()))
            graph.db.channels().insertAll(
                listOf(3, 13, 15).map {
                    ChannelEntity(
                        playlistId = list, stableKey = "c$it", number = it, name = "Channel $it", groupName = "G", logoUrl = null, streamUrl = "file:///nothing/$it", tvgId = null, tvgName = null,
                        userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null, sortIndex = it, syncStamp = 1,
                    )
                },
            )
            if (guide) {
                // A sport on now in the TV guide, on a channel of its own.
                val source = graph.db.epg().insertSource(EpgSourceEntity(url = "e", name = "E", origin = EpgOrigin.MANUAL))
                graph.db.channels().insertAll(
                    listOf(
                        ChannelEntity(
                            playlistId = list, stableKey = "g", number = 20, name = "Test Sports", groupName = "G", logoUrl = null, streamUrl = "file:///nothing/g", tvgId = "a", tvgName = null,
                            userAgent = null, referrer = null, epgRef = "$source:a", logoFallback = null, catchupDays = null, sortIndex = 20, syncStamp = 1,
                        ),
                    ),
                )
                graph.db.epg().insertChannels(listOf(EpgChannelEntity(source, "a", "Test Sports", null)))
                val now = System.currentTimeMillis()
                graph.db.epg().insertProgrammes(listOf(ProgrammeEntity(sourceId = source, epgRef = "$source:a", startMs = now - 1_800_000, stopMs = now + 5_400_000, title = "Test Team v Test Side", description = null, category = "Sports", generation = 0)))
            }
            val until = System.currentTimeMillis() + 86_400_000
            graph.settings.update { s ->
                s.copy(
                    activePlaylistId = list, seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME, sportsScores = true, sportsLeagues = setOf("soccer/tur.1"),
                    sports = s.sports.copy(mode = mode, picks = listOf(3, 13, 15).map { SportsPicks.encode(SportsPick("$it", null, list, "c$it", until)) }.toSet()),
                )
            }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            val input = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { input.requestInputMode(InputMode.Keyboard) }
            val held = LocalConfiguration.current
            val config = if (!sideways) held else android.content.res.Configuration(held).apply {
                orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
                screenWidthDp = held.screenHeightDp
                screenHeightDp = held.screenWidthDp
            }
            CompositionLocalProvider(LocalGraph provides graph, LocalConfiguration provides config) { DayiPlayerTheme(s) { AppRoot() } }
        }
        rule.waitForIdle()
        if (!mode) {
            waitFor("the start") { exists("player_screen") || exists("phone_bottom_bar") || exists("home_top_menu") || exists("guide_screen") }
            rule.runOnUiThread { runBlocking { graph.openScreen.emit(Screen.Sports) } }
        }
        waitFor("the games") { exists("schedule_game_13") }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun waitFor(what: String, check: () -> Boolean) = try {
        rule.waitTurning(15_000) { check() }
    } catch (e: Throwable) {
        shot("failed")
        throw AssertionError("waited for $what", e)
    }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun playing() = graph.player.current.value?.name

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "back-$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** The second game played with the remote and opened fullscreen, then Back: the same game has the focus again. */
    private fun withTheRemote(mode: Boolean) {
        start(FormFactor.TV, mode)
        waitFor("the first game's focus") { focused("schedule_game_15") }
        press(if (mode) Key.DirectionDown else Key.DirectionRight) // two columns on the usual page
        waitFor("the game's focus") { focused("schedule_game_13") }
        press(Key.DirectionCenter)
        waitFor("the channel") { playing() == "Channel 13" }
        press(Key.DirectionCenter)
        waitFor("fullscreen") { exists("player_screen") && !exists("sports_games") }
        repeat(3) { if (exists("player_screen")) back() } // the banner goes first
        waitFor("the game again") { focused("schedule_game_13") }
        assertEquals("Channel 13", playing())
        assertEquals(mode, exists("sports_mode_all"))
    }

    @Test
    fun sportsModeOnATv() = withTheRemote(mode = true)

    @Test
    fun theSportsPageOnATv() = withTheRemote(mode = false)

    /** Played from the game's own page: that page is open again. */
    @Test
    fun aGamesPageOnATv() {
        start(FormFactor.TV, mode = false)
        rule.onNodeWithTag("schedule_game_13").performSemanticsAction(SemanticsActions.OnLongClick)
        rule.waitForIdle()
        rule.onNodeWithText("Game details").performClick()
        waitFor("the game's page") { exists("game_watch") }
        rule.onNodeWithTag("game_watch").performClick()
        waitFor("the channel") { playing() == "Channel 13" }
        rule.waitForIdle()
        if (!exists("player_screen")) rule.onNodeWithTag("game_watch").performClick()
        waitFor("fullscreen") { exists("player_screen") && !exists("game_watch") }
        repeat(3) { if (exists("player_screen")) back() }
        waitFor("the game's page again") { exists("game_watch") }
        back()
        waitFor("the games") { exists("schedule_game_13") && !exists("game_watch") }
    }

    /** The same by touch. */
    private fun byTouch(device: FormFactor, mode: Boolean) {
        start(device, mode)
        rule.onNodeWithTag("schedule_game_13").performClick()
        waitFor("the channel") { playing() == "Channel 13" }
        rule.waitForIdle()
        // An upright phone has no picture on the usual page: the first tap leads to the video.
        if (exists("schedule_game_13")) rule.onNodeWithTag("schedule_game_13").performClick()
        waitFor("the video") { !exists("schedule_game_13") }
        // Upright, the screen turns: the video would else sit over the channel list.
        val upright = rule.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
        if (upright) assertTrue("turned sideways", Rotation.buttonFullscreen)
        if (Rotation.buttonFullscreen) { // the screen turns, as Dayi Player asked
            sideways = true
            waitFor("the video sideways") { exists("player_screen") }
        }
        back()
        if (exists("player_screen") && Rotation.buttonFullscreen) back() // the banner goes first
        if (!Rotation.buttonFullscreen) sideways = false
        rule.waitForIdle()
        waitFor("the games again") { exists("schedule_game_13") }
        assertEquals(mode, exists("sports_mode_all"))
        assertFalse("still held sideways", Rotation.buttonFullscreen || Rotation.uprightFullscreen.value)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun sportsModeOnAPhone() = byTouch(FormFactor.PHONE, mode = true)

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun sportsModeOnAPhoneHeldSideways() = byTouch(FormFactor.PHONE, mode = true)

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun theSportsPageOnAPhone() = byTouch(FormFactor.PHONE, mode = false)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun sportsModeOnATablet() = byTouch(FormFactor.TABLET, mode = true)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun theSportsPageOnATablet() = byTouch(FormFactor.TABLET, mode = false)

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun theSportsPageOnAnUprightTablet() = byTouch(FormFactor.TABLET, mode = false)

    /** A sport channel of the TV guide: Back returns to its card, not to the games above. */
    private fun fromTheGuide(mode: Boolean) {
        start(FormFactor.TV, mode, guide = true)
        val card = if (mode) "sports_mode_live_tv" else "sports_now_0"
        if (mode) {
            rule.onNodeWithTag(card).performSemanticsAction(SemanticsActions.OnClick)
            waitFor("the channels") { exists("sports_live_tv_channel_2") }
        } else {
            // The page puts the focus on a game shortly after the games show; later than that, it would take it from the card.
            waitFor("the first game's focus") { focused("schedule_game_15") }
            rule.onNodeWithTag("sports_games").performScrollToNode(hasTestTag(card))
            waitFor("the guide's card") { exists(card) }
        }
        val target = if (mode) "sports_live_tv_channel_2" else card
        rule.onNodeWithTag(target).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        waitFor("its focus") { focused(target) }
        press(Key.DirectionCenter)
        waitFor("the channel") { playing() != null }
        rule.waitForIdle()
        if (!exists("player_screen") || exists("sports_screen")) press(Key.DirectionCenter)
        waitFor("fullscreen") { exists("player_screen") && !exists("sports_screen") }
        repeat(3) { if (exists("player_screen") && !exists("sports_screen")) back() }
        waitFor("the same place again") { focused(target) }
    }

    @Test
    fun theGuidesCardOnATv() = fromTheGuide(mode = false)

    @Test
    fun sportsModesLiveTvOnATv() = fromTheGuide(mode = true)

    private fun open(screen: Screen) {
        rule.runOnUiThread { runBlocking { graph.openScreen.emit(screen) } }
        rule.waitForIdle()
    }

    /** A channel stopped on a page without video stays stopped on Sports and Radar, and comes back in the guide. */
    @Test
    fun sportsAndRadarStartNothing() {
        start(FormFactor.TV, mode = false)
        waitFor("the first game's focus") { focused("schedule_game_15") }
        press(Key.DirectionCenter)
        waitFor("the channel") { playing() != null }
        val name = playing()
        open(Screen.Recordings)
        waitFor("the stop") { playing() == null }
        open(Screen.Sports)
        assertNull(playing())
        open(Screen.Radar)
        assertNull(playing())
        open(Screen.Guide)
        waitFor("the channel again") { playing() == name }
    }

    @Test
    fun aScreenPlayedOverTimeAndAgainIsOpenOnlyOnce() {
        val nav = Navigator(Screen.Player)
        nav.push(Screen.Sports)
        nav.playOver()
        assertEquals(listOf(Screen.Player, Screen.Sports, Screen.Player), nav.entries.toList())
        nav.push(Screen.Guide)
        nav.push(Screen.Sports)
        nav.playOver()
        assertEquals(listOf(Screen.Player, Screen.Sports, Screen.Player), nav.entries.toList())
        nav.back()
        assertEquals(Screen.Sports, nav.current)
    }
}
