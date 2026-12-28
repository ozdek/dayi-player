package app.dayiplayer

import android.app.UiAutomation
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.printToLog
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.dayiplayer.data.SyncProgress
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The README screenshots, taken on the emulator with the test playlist (made-up channels and the
 * project's own test video and guide — no real broadcaster content). Runs only when asked:
 *   -Pandroid.testInstrumentationRunnerArguments.screenshots=true
 * Pictures land in /sdcard/dayiplayer-shots/ (pull them with adb).
 */
@RunWith(AndroidJUnit4::class)
class ReadmeScreenshots {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val fixtures = FixtureServer().start()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val graph get() = ApplicationProvider.getApplicationContext<DayiPlayerApp>().graph
    private val ui get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    @After
    fun tearDown() {
        // What was on the screen at the end, for reading a failure in the workflow's log.
        runCatching { rule.onAllNodes(isRoot()).printToLog("SCREEN", maxDepth = Int.MAX_VALUE) }
        scenario?.close()
        fixtures.shutdown()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(1_200)
        ui.executeShellCommand("mkdir -p /sdcard/dayiplayer-shots").close()
        ui.executeShellCommand("screencap -p /sdcard/dayiplayer-shots/$name.png").close()
        Thread.sleep(800)
    }

    private fun waitForVideoStart() {
        runCatching {
            rule.waitUntil(30_000) {
                var position = -1L
                InstrumentationRegistry.getInstrumentation().runOnMainSync { position = graph.player.engine.seekInfo()?.positionMs ?: -1L }
                val state = graph.player.engine.state.value
                state.isPlaying && state.retrying == 0 && position in 0..4_000
            }
        }
    }

    @Test
    fun takeReadmeScreenshots() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("screenshots") == "true")
        assumeTrue(InstrumentationRegistry.getArguments().getString("phone") != "true")

        // Welcome (no playlist yet).
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("welcome_screen") }
        shot("01-welcome")
        scenario?.close()

        runBlocking {
            val id = graph.playlists.addM3uUrl("My IPTV", fixtures.url("/list.m3u"), null, null)
            graph.playlists.sync(id).first { it is SyncProgress.Done || it is SyncProgress.Failed }
            graph.settings.update { it.copy(activePlaylistId = id, startFullscreen = false, library = it.library.copy(together = true)) }
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(15_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitUntil(10_000) { rule.textExists("Aurora News") }
        Remote.ok() // play the first channel in the preview
        rule.waitUntil(15_000) { graph.player.engine.state.value.isPlaying }
        Thread.sleep(2_000)
        shot("02-tv-guide")

        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("guide_groups") }
        shot("03-groups")
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("guide_rail") }
        shot("04-menu")
        // Right closes the menus: Back in the side menu asks to leave the app.
        repeat(2) { if (rule.onAllNodesWithTagExists("guide_rail") || rule.onAllNodesWithTagExists("guide_groups")) { Remote.right(); rule.waitForIdle() } }
        rule.waitUntil(3_000) { !rule.onAllNodesWithTagExists("guide_groups") }
        rule.waitForIdle()

        Remote.ok() // the playing channel: fullscreen
        rule.waitUntil(5_000) { !rule.onAllNodesWithTagExists("guide_screen") }
        waitForVideoStart() // the short test video starts over: not while it reconnects
        Remote.press(KeyEvent.KEYCODE_INFO)
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("zap_banner") }
        shot("05-fullscreen-info")

        Remote.back()
        Remote.ok()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("options_panel") }
        shot("06-player-options")

        // "More": everything that isn't in the short bar.
        repeat(10) {
            if (runCatching { rule.onNodeWithTag("option_more").assertIsFocused() }.isFailure) { Remote.right(); rule.waitForIdle() }
        }
        Remote.ok()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("more_panel") && rule.onAllNodesWithTagExists("option_channels") }
        shot("21-player-more")

        rule.onNodeWithTag("option_channels").requestFocusOnNode()
        rule.waitForIdle()
        Remote.ok() // "Channels"
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("channel_panel") }
        shot("07-channel-list")

        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("categories_rail") }
        repeat(14) { Remote.down() } // past Search, Sports and the groups
        Remote.ok() // Settings (last entry)
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("settings_screen") }
        shot("08-settings-general")
        rule.openSettingsPage("section_playlists")
        shot("09-settings-playlists")
        rule.openSettingsPage("section_theme")
        shot("10-settings-appearance")
        rule.openSettingsPage("section_player")
        shot("11-settings-playback")
        rule.openSettingsPage("section_about")
        shot("12-about")
    }

    /**
     * Movies & Series, Sports and the newer settings, on the Xtream test library: the Blender Foundation's open
     * films (CC-BY) with drawn posters, and the made-up channels. Run alone, after `pm clear`.
     */
    @Test
    fun takeNewFeatureScreenshots() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("screenshots") == "true")
        assumeTrue(InstrumentationRegistry.getArguments().getString("phone") != "true")
        xtreamLibrary()
        runBlocking { graph.settings.update { it.copy(library = it.library.copy(together = true)) } } // one page with Movies and Series tabs
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(15_000) { graph.player.engine.state.value.isPlaying }
        rule.waitForIdle()

        // Fullscreen → guide → its side menu → Movies & Series.
        Remote.right()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("rail_library") }
        rule.waitForIdle()
        rule.downToRail("rail_library")
        Remote.ok()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("library_resume_0") && rule.onAllNodesWithTagExists("library_hero_image") }
        Thread.sleep(6_000) // posters and the backdrop load (an http picture is tried over https first)
        shot("13-movies-series")
        Remote.down() // the posters of Recently added; the hero shows the highlighted film
        rule.waitForIdle()
        Thread.sleep(4_000)
        shot("14-movies-posters")
        Remote.up()

        // A film's page: backdrop, ratings, cast.
        rule.onNodeWithTag("library_search_input").performTextInput("Sintel")
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("library_item_0") }
        rule.onNodeWithTag("library_item_0").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("details_backdrop") && rule.textExists("Halina Reijn") }
        Thread.sleep(1_500)
        shot("15-film-page")
        Remote.back()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("library_screen") }

        // A series' page: seasons and episodes with their pictures.
        rule.onNodeWithTag("library_search_input").performTextClearance()
        rule.onNodeWithTag("library_tab_series").activate()
        rule.onNodeWithTag("library_search_input").performTextInput("Agent 327")
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("library_item_0") }
        rule.onNodeWithTag("library_item_0").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("series_episode_0") }
        Thread.sleep(1_500)
        shot("16-series-page")
        Remote.back()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("library_screen") }
        rule.onNodeWithTag("library_search_input").performTextClearance()
        rule.onNodeWithTag("library_tab_movies").activate()
        rule.waitForIdle()

        // Hide the groups you don't want (Left from the rows opens them; Manage groups is the first entry).
        // Coming back from the Series tab, Continue watching may be scrolled away: take the first card there is.
        val firstCards = listOf("library_resume_0", "library_row_because_item_0", "library_row_recent_item_0")
        rule.waitUntil(10_000) { firstCards.any { rule.onAllNodesWithTagExists(it) } }
        rule.onNodeWithTag(firstCards.first { rule.onAllNodesWithTagExists(it) }).requestFocusOnNode()
        Remote.left()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("library_drawer_manage") }
        rule.onNodeWithTag("library_drawer_manage").activate()
        rule.waitUntil(5_000) { !rule.onAllNodesWithTagExists("library_screen") }
        shot("17-library-groups")
        repeat(3) { if (!rule.onAllNodesWithTagExists("guide_screen")) { Remote.back(); rule.waitForIdle() } }

        // Sports from the guide's side menu, with scores on (the test server's made-up scoreboard) and a team followed.
        runBlocking { graph.settings.update { it.copy(sportsScores = true, sportsLeagues = setOf("soccer/eng.1")) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("rail_sports") }
        rule.onNodeWithTag("rail_sports").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("schedule_game_9001") }
        Thread.sleep(1_500)
        rule.waitForIdle()
        rule.onNodeWithTag("schedule_game_9001").requestFocusOnNode()
        Remote.longOk()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("sports_game_menu") }
        rule.waitForIdle()
        Remote.ok() // Follow Arsenal
        rule.waitUntil(10_000) { !rule.onAllNodesWithTagExists("sports_game_menu") }
        rule.onNodeWithTag("schedule_game_9001").requestFocusOnNode()
        // The test's clock stands still while the thread sleeps: move it on, so the "Following" note leaves and the page scrolls to the game.
        rule.mainClock.advanceTimeBy(4_000)
        rule.onNodeWithTag("sports_games").performScrollToIndex(0) // the followed game moved up, into My teams
        rule.waitForIdle()
        shot("18-sports")

        // The game's page, and the league's table.
        rule.onNodeWithTag("schedule_game_9001").requestFocusOnNode()
        Remote.longOk()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("sports_game_menu") && rule.textExists("Game details") }
        rule.onNodeWithTag("choice_Game details", useUnmergedTree = true).activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("game_part_line_ups") }
        Thread.sleep(1_500)
        shot("22-game-page")
        Remote.back()
        rule.waitUntil(5_000) { !rule.onAllNodesWithTagExists("game_details") }
        rule.onNodeWithTag("sports_tab_tables").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("standings_table") }
        rule.onNodeWithTag("standings_row_0").requestFocusOnNode()
        shot("23-standings")
        repeat(3) { if (!rule.onAllNodesWithTagExists("guide_screen")) { Remote.back(); rule.waitForIdle() } }

        // Settings → Theme and colours → App icon.
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(3_000) { rule.onAllNodesWithTagExists("rail_settings") }
        rule.onNodeWithTag("rail_settings").activate()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("settings_screen") }
        rule.openSettingsPage("section_theme")
        rule.waitForIdle()
        rule.onNodeWithTag("setting_app_icon_group").activate() // folded away
        rule.waitForIdle()
        rule.onNodeWithTag("app_icon_dark").performScrollTo() // the whole picker in view
        rule.onNodeWithTag("app_icon_retro").requestFocusOnNode()
        shot("19-app-icon")
        rule.openSettingsPage("section_sports")
        rule.waitForIdle()
        shot("20-settings-sports")
    }

    /** Phones: run with -e phone true -e screenshots true, on a 1080×2400 screen. */
    @Test
    fun takePhoneScreenshots() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("screenshots") == "true" && args.getString("phone") == "true" && args.getString("tablet") != "true")
        phoneHome()
        shot("phone-home")

        rule.onNodeWithTag("tab_guide").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("phone_guide_row_0") }
        Thread.sleep(2_000)
        shot("phone-guide")
        rule.onNodeWithTag("phone_guide_row_0").performTouchInput { click(Offset(width * 0.95f, height / 2f)) }
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("phone_programme_sheet") }
        shot("phone-programme")
        Remote.back()
        rule.waitUntil(5_000) { !rule.onAllNodesWithTagExists("phone_programme_sheet") }

        rule.onNodeWithTag("tab_library").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("library_resume_0") }
        Thread.sleep(6_000)
        shot("phone-library")
        rule.onNodeWithTag("tab_sports").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("schedule_game_9001") }
        Thread.sleep(2_000)
        shot("phone-sports")
        rule.onNodeWithTag("tab_settings").activate()
        rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("settings_screen") }
        shot("phone-settings")

        // Sideways: fullscreen video, a tap opens the options.
        rule.onNodeWithTag("tab_live").activate()
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("phone_home") }
        ui.setRotation(UiAutomation.ROTATION_FREEZE_90)
        try {
            rule.waitUntil(10_000) { !rule.onAllNodesWithTagExists("phone_home") }
            Thread.sleep(6_000) // the info bar leaves
            rule.onNodeWithTag("player_screen").performTouchInput { click() }
            rule.waitUntil(5_000) { rule.onAllNodesWithTagExists("options_panel") }
            shot("phone-options")
        } finally {
            ui.setRotation(UiAutomation.ROTATION_FREEZE_0)
        }
    }

    /** A tablet held upright: run with -e phone true -e tablet true -e screenshots true, on a 1200×1920 screen. */
    @Test
    fun takeTabletScreenshots() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("screenshots") == "true" && args.getString("tablet") == "true")
        phoneHome()
        shot("tablet-home")
    }

    private fun phoneHome() {
        xtreamLibrary()
        runBlocking { graph.settings.update { it.copy(startFullscreen = false, sportsScores = true, sportsLeagues = setOf("soccer/eng.1")) } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(15_000) { rule.onAllNodesWithTagExists("phone_home") }
        rule.waitUntil(10_000) { rule.onAllNodesWithTagExists("phone_channel_0") }
        rule.onNodeWithTag("phone_channel_0").activate()
        rule.waitUntil(15_000) { graph.player.engine.state.value.isPlaying }
        Thread.sleep(3_000)
    }

    /**
     * The Xtream test library (the Blender Foundation's open films, CC-BY, with drawn posters), the online extras and
     * the scores pointed at the test server, and two films half watched.
     */
    private fun xtreamLibrary() {
        fixtures.pretty = true
        app.dayiplayer.data.MetaEndpoints.tmdb = fixtures.url("/tmdb/3").trimEnd('/')
        app.dayiplayer.data.MetaEndpoints.tmdbImages = fixtures.url("/img").trimEnd('/')
        app.dayiplayer.data.MetaEndpoints.omdb = fixtures.url("/omdb").trimEnd('/')
        app.dayiplayer.data.SportsEndpoints.espn = fixtures.url("/espn")
        app.dayiplayer.data.SportsEndpoints.standings = fixtures.url("/espn")
        app.dayiplayer.data.SportsEndpoints.cricket = fixtures.url("/espn/cricket/scorepanel")
        val pid = runBlocking {
            val id = graph.playlists.addXtream("My IPTV", app.dayiplayer.core.xtream.XtreamCredentials(fixtures.url("/").trimEnd('/'), "u", "p"), preferHls = true)
            graph.playlists.sync(id).first { it is SyncProgress.Done || it is SyncProgress.Failed }
            graph.settings.update { it.copy(activePlaylistId = id, startFullscreen = true, tmdbKey = "good-key", omdbKey = "good-key",
                // Otherwise a playlist that is already there reads as an update, and the Telegram invitation covers the screen.
                seenVersion = BuildConfig.VERSION_NAME) }
            id
        }
        rule.waitUntil(20_000) { runBlocking { graph.library.count(pid).first() } == FixtureServer.LIBRARY_COUNT }
        runBlocking { // Continue watching: half of Sintel, the start of Tears of Steel
            fun film(id: Int, name: String) = app.dayiplayer.data.VodPlay(pid, "movie:$id", name, fixtures.url("/img/poster_$id.png"), fixtures.url("/movie/u/p/$id.m3u8"))
            graph.library.saveProgress(film(513, "Tears of Steel"), 140_000, 734_000, now = System.currentTimeMillis() - 3_600_000)
            graph.library.saveProgress(film(512, "Sintel"), 520_000, 888_000)
        }
    }
}

/** Gives [this] node the focus, as the remote would. */
private fun androidx.compose.ui.test.SemanticsNodeInteraction.requestFocusOnNode() =
    performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
