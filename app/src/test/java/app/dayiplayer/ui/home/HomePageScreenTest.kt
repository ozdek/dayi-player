package app.dayiplayer.ui.home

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
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.FavoriteEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.db.WatchProgressEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.TopBarFrame
import app.dayiplayer.ui.TopBarState
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The home page with made-up titles: the banner takes the focus, the rows follow, and the account window opens and
 * closes. With HOME_SHOTS set to a folder it also saves pictures there.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomePageScreenTest {
    /**
     * Runs what is still queued on the main looper once the screen is gone. Robolectric drops it between tests, and
     * Compose's main dispatcher, which is kept, then waits for it for ever: later screen tests never redraw.
     */
    @get:Rule(order = 0)
    val drain = object : org.junit.rules.ExternalResource() {
        override fun after() = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    /** Not the rule's own dispatcher: after a database read it composes on in that thread, while the test thread reads the screen. */
    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>(StandardTestDispatcher())

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val nav = Navigator(Screen.Home)

    private fun poster(name: String, color: Int): String {
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "$name.png")
        val picture = android.graphics.Bitmap.createBitmap(200, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(picture)
        canvas.drawColor(color)
        canvas.drawCircle(100f, 110f, 60f, android.graphics.Paint().apply { this.color = 0x55FFFFFF })
        file.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        return "file://${file.absolutePath}"
    }

    private fun seed() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        val pid = graph.db.playlists().insert(
            PlaylistEntity(name = "Example list", type = PlaylistType.M3U_FILE, lastSyncAt = System.currentTimeMillis()),
        )
        val channels = listOf("Aurora News", "Beacon Sports", "Cedar Kids").mapIndexed { i, name ->
            ChannelEntity(
                playlistId = pid, stableKey = "k$i", number = i + 1, name = name, groupName = "Example", logoUrl = null,
                streamUrl = "http://example.invalid/$i", tvgId = null, tvgName = null, userAgent = null, referrer = null,
                epgRef = null, logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1,
            )
        }
        graph.db.channels().insertAll(channels)
        channels.forEach { graph.channels.toggleFavorite(pid, it.stableKey) }
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        val colors = intArrayOf(0xFF7A3B5E.toInt(), 0xFF2F6A7A.toInt(), 0xFF6A5A2F.toInt(), 0xFF3B4F8A.toInt(), 0xFF2F7A4F.toInt(), 0xFF8A3B3B.toInt())
        val films = listOf("The Glass Harbour", "Northern Lights Road", "A Quiet Orchard", "Paper Kites", "The Last Ferry", "Copper Hill")
        graph.db.vod().upsertMoviesBlocking(
            films.mapIndexed { i, name -> MovieEntity(pid, i + 1L, name, "Example", poster("film$i", colors[i]), "7.4", "mp4", now - i * day, i, 1) },
        )
        val series = listOf("Harbour Lane", "Station Nine", "The Allotment", "Night Shift", "Old Maps")
        graph.db.vod().upsertSeriesBlocking(
            series.mapIndexed { i, name ->
                SeriesEntity(pid, i + 1L, name, "Example", poster("series$i", colors[(i + 2) % 6]), "A small town, a long winter and a family that keeps its secrets well.",
                    "8.1", "Drama", "2026", i, 1, lastModified = now - i * 2 * day)
            },
        )
        graph.db.vod().saveProgress(WatchProgressEntity(pid, "movie:3", "A Quiet Orchard", poster("go", colors[2]), 1_500_000, 6_000_000, now))
        graph.settings.update { it.copy(activePlaylistId = pid, menu = it.menu.copy(weatherPlace = null)) }
        pid
    }

    private fun show(device: FormFactor, language: String = "tr") {
        I18n.use(RuntimeEnvironment.getApplication(), language)
        seed()
        val start = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(start)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        if (device == FormFactor.PHONE) HomeScreen() else TopBarFrame(upright = false, video = false) { HomeScreen() }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @After
    fun reset() {
        TopBarState.holding = false
        TopBarState.asked = false
        TopBarState.focused = false
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000, what)

    private fun shot(name: String) {
        val folder = System.getenv("HOME_SHOTS") ?: return
        // Pictures are read off the main thread.
        repeat(4) { Thread.sleep(300); rule.waitForIdle() }
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** The TV page opens on Home in the menu; Down is the banner. */
    private fun showAtBanner() {
        show(FormFactor.TV)
        waitFor { focused("tab_home") && exists("home_hero") }
        press(Key.DirectionDown)
        waitFor { focused("hero_play") }
    }

    /** One press at a time, as a slow hand goes up: the banner is whole again, not only its buttons. */
    @Test
    fun goingUpToTheBannerShowsTheWholeOfIt() {
        showAtBanner()
        fun top() = rule.onNodeWithTag("home_hero").getUnclippedBoundsInRoot().top
        val whole = top()
        repeat(3) { press(Key.DirectionDown) }
        repeat(8) { if (!focused("hero_play")) press(Key.DirectionUp) }
        waitFor { focused("hero_play") }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEquals(whole, top())
    }

    @Test
    fun aRemoteStartsOnHomeInTheMenuAndReachesEveryRow() {
        show(FormFactor.TV)
        waitFor { focused("tab_home") && exists("home_hero") }
        shot("tv-home")
        press(Key.DirectionDown)
        waitFor { focused("hero_play") }
        press(Key.DirectionDown)
        shot("tv-down-1")
        press(Key.DirectionDown)
        shot("tv-down-2")
        press(Key.DirectionDown)
        shot("tv-down-3")
        press(Key.DirectionDown)
        waitFor { (0..4).any { focused("home_new_series_$it") } }
        shot("tv-down-4")
        repeat(6) { press(Key.DirectionUp) }
        press(Key.DirectionUp)
        shot("tv-top")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    fun aLongNameAtTheEndOfAFullBarMovesNoIcon() {
        show(FormFactor.TV)
        runBlocking {
            graph.settings.update {
                it.copy(aiService = app.dayiplayer.data.ai.AiService.entries.last(), menu = it.menu.copy(radar = true, radio = true, recordings = true, assistant = true))
            }
        }
        waitFor { focused("tab_home") && exists("tab_assistant") && exists("home_hero") }
        fun bounds(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
        val home = bounds("tab_home")
        repeat(14) { if (!focused("tab_assistant")) press(Key.DirectionRight) }
        waitFor { focused("tab_assistant") }
        assertEquals(home, bounds("tab_home"))
        // The name is wider than its button, and whole.
        assertTrue(bounds("top_name").width > bounds("tab_assistant").width)
    }

    @Test
    fun theTvPageHasItsBarAtTheTopAndBackGoesToIt() {
        show(FormFactor.TV)
        waitFor { focused("tab_home") && exists("home_hero") }
        // The sections that are on; Search and Settings are the buttons beside them.
        assertTrue(exists("tab_live") && exists("tab_guide"))
        assertTrue(!exists("tab_settings") && !exists("tab_search"))
        shot("tv-menu")
        press(Key.DirectionDown)
        waitFor { focused("hero_play") }
        back()
        waitFor { focused("tab_home") }
        // One name is shown, under the entry the remote is on; no icon moves and the bar keeps its size for it.
        fun bounds(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
        val guide = bounds("tab_guide")
        val home = bounds("top_name")
        press(Key.DirectionRight)
        shot("tv-menu-live")
        assertTrue(bounds("top_name").center.x > home.center.x)
        repeat(3) { if (!focused("tab_guide")) press(Key.DirectionRight) }
        // The box widens for the name around the same middle.
        assertEquals(guide.center, bounds("tab_guide").center)
        shot("tv-menu-guide")
        repeat(8) { press(Key.DirectionRight) }
        shot("tv-menu-end")
        repeat(8) { if (!focused("tab_guide")) press(Key.DirectionLeft) }
        press(Key.DirectionCenter)
        rule.waitTurning(10_000) { nav.current == Screen.Guide }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun backOnAPhonesHomePageAsksToExit() = backLeaves(FormFactor.PHONE)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun backOnATabletsHomePageAsksToExit() = backLeaves(FormFactor.TABLET)

    /** The live TV screen is under the home page: Back must not go there first. */
    private fun backLeaves(device: FormFactor) {
        // What the app itself has behind the page's own handlers: one step down the stack.
        nav.replaceAll(Screen.Player)
        nav.push(Screen.Home)
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.addCallback(object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { nav.back() }
            })
        }
        show(device, "en")
        waitFor { exists("home_hero") }
        back()
        waitFor { exists("home_exit") }
        assertEquals(Screen.Home, nav.current)
        back()
        waitFor { !exists("home_exit") }
        assertTrue(!rule.activity.isFinishing)
        // Without the question, Back closes the app at once.
        runBlocking { graph.settings.update { it.copy(confirmExit = false) } }
        rule.waitTurning(10_000) { back(); rule.activity.isFinishing }
        assertEquals(Screen.Home, nav.current)
    }

    @Test
    fun backOnTheBarAsksToExit() {
        // Behind the page's own handlers: what a Back that leaves reaches.
        var left = false
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.addCallback(object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { left = true }
            })
        }
        show(FormFactor.TV)
        waitFor { focused("tab_home") && exists("home_hero") }
        // On the home page's entry Back asks; Back again stays on the page.
        back()
        waitFor { exists("home_exit") }
        back()
        waitFor { !exists("home_exit") && focused("tab_home") }
        // From the page, the first Back goes to the bar, the next one asks, and its yes closes the app.
        press(Key.DirectionDown)
        waitFor { focused("hero_play") }
        back()
        waitFor { focused("tab_home") }
        assertTrue(!exists("home_exit"))
        back()
        waitFor { exists("home_exit") && focused("exit_yes") }
        assertTrue(!left && !rule.activity.isFinishing)
        press(Key.DirectionCenter)
        rule.waitTurning(10_000) { rule.activity.isFinishing }
        assertTrue(!left)
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun aRemoteTurnsTheBanner() {
        showAtBanner()
        waitFor { exists("hero_dot_on_0") }
        // Right past the last button turns it on, the focus staying put.
        press(Key.DirectionRight, 2)
        waitFor { focused("hero_info") && exists("hero_dot_on_1") }
        press(Key.DirectionRight)
        waitFor { focused("hero_info") && exists("hero_dot_on_2") }
        shot("tv-paged")
        press(Key.DirectionLeft)
        waitFor { focused("hero_play") && exists("hero_dot_on_2") }
        press(Key.DirectionLeft)
        waitFor { focused("hero_play") && exists("hero_dot_on_1") }
        press(Key.DirectionLeft)
        waitFor { exists("hero_dot_on_0") }
        press(Key.DirectionLeft)
        assertTrue(focused("hero_play"))
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun aSwipeTurnsTheBannerOnAPhone() {
        show(FormFactor.PHONE)
        waitFor { exists("hero_dot_on_0") }
        rule.onNodeWithTag("home_hero").performTouchInput { swipeLeft() }
        waitFor { exists("hero_dot_on_1") }
        shot("phone-paged")
        rule.onNodeWithTag("home_hero").performTouchInput { swipeRight() }
        waitFor { exists("hero_dot_on_0") }
    }

    @Test
    fun theBannerHasNoFrameAndItsPictureRunsBehindTheHeader() {
        showAtBanner()
        waitFor { exists("home_hero_art") }
        val art = rule.onNodeWithTag("home_hero_art").fetchSemanticsNode().boundsInRoot
        val banner = rule.onNodeWithTag("home_hero").fetchSemanticsNode().boundsInRoot
        val page = rule.onNodeWithTag("home_screen").fetchSemanticsNode().boundsInRoot
        assertEquals(page.left, art.left, 1f)
        assertEquals(page.width, art.width, 1f)
        // The top bar's header is over the page, and the picture reaches the screen's top behind it.
        assertEquals(0f, art.top, 1f)
        assertEquals(banner.bottom, art.bottom, 1f)
    }

    @Test
    fun aHiddenSectionIsNotInTheMenu() {
        runBlocking { graph.settings.update { it.copy(showSports = false, guideScreen = false) } }
        show(FormFactor.TV)
        waitFor { exists("home_top_menu") && exists("tab_live") }
        assertTrue(!exists("tab_sports") && !exists("tab_guide"))
    }

    /** A TMDB answer as the app keeps it, so the row needs no network. */
    private fun cache(path: String, json: String, at: Long = System.currentTimeMillis()) = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
        for (language in listOf("en-US", "tr-TR")) graph.db.vod().cache(app.dayiplayer.data.db.MetaCacheEntity("tmdb_home", "$path|$language||1", json, at))
    }

    /** The viewer's sections: the banner off, a TMDB list and their own list first, favorites off. */
    private fun arrange() {
        cache("movie/popular", """{"results":[{"id":1,"title":"Northern Lights Road"},{"id":2,"title":"Paper Kites"},{"id":3,"title":"Not In The Playlist"}]}""")
        cache("list/7", """{"name":"Weekend","total_pages":1,"items":[{"id":4,"media_type":"tv","name":"Station Nine"},{"id":5,"title":"Copper Hill"}]}""")
        runBlocking {
            graph.settings.update {
                var home = app.dayiplayer.data.HomeSections().add(app.dayiplayer.data.HomeList(7, "Weekend"))
                    .toggle("banner").toggle("favorites").toggle("tmdb_popular_films")
                repeat(30) { home = home.move("tmdb_popular_films", -1) }
                repeat(30) { home = home.move("list:7", -1) }
                home = home.move("list:7", 1)
                it.copy(tmdbKey = "key", menu = it.menu.copy(home = home))
            }
        }
    }

    private fun arranged(device: FormFactor, name: String) {
        arrange()
        show(device)
        waitFor { exists("home_tmdb_popular_films_0") && exists("home_list:7_0") }
        assertTrue(!exists("home_hero") && !exists("home_favorites_0"))
        val films = rule.onNodeWithTag("home_tmdb_popular_films_0").getUnclippedBoundsInRoot()
        val list = rule.onNodeWithTag("home_list:7_0").getUnclippedBoundsInRoot()
        assertTrue(films.top < list.top)
        shot(name)
    }

    @Test
    fun theViewersSectionsOnATv() = arranged(FormFactor.TV, "tv-arranged")

    @Test
    fun anOldTmdbListShowsWhileTmdbCannotBeReachedAndTheRowIsKept() {
        arrange()
        // Both lists are long out of date, and nothing answers.
        cache("movie/popular", """{"results":[{"id":1,"title":"Northern Lights Road"}]}""", at = 0)
        val tmdb = app.dayiplayer.data.MetaEndpoints.tmdb
        app.dayiplayer.data.MetaEndpoints.tmdb = "http://127.0.0.1:1"
        try {
            show(FormFactor.TV)
            waitFor { exists("home_tmdb_popular_films_0") }
            fun kept() = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                graph.library.savedHomeRow(listOf(graph.settings.latest.activePlaylistId!!), "tmdb_popular_films")
            }
            waitFor { kept().isNotEmpty() }
        } finally {
            app.dayiplayer.data.MetaEndpoints.tmdb = tmdb
        }
    }

    /** Simkl's trending films as the app keeps them, and that row first, with the account's row above it. */
    private fun arrangeSimkl() {
        val kept = File(RuntimeEnvironment.getApplication().noBackupFilesDir, "trackers/trending_movies.json")
        kept.parentFile!!.mkdirs()
        kept.writeText("""[{"title":"Northern Lights Road","ids":{}},{"title":"Not In The Playlist","ids":{}},{"title":"Paper Kites","ids":{}}]""")
        runBlocking {
            graph.settings.update {
                var home = app.dayiplayer.data.HomeSections().toggle("banner").toggle("favorites").toggle("simkl_trending_films")
                repeat(30) { home = home.move("simkl_trending_films", -1) }
                it.copy(menu = it.menu.copy(home = home))
            }
        }
    }

    private fun simkl(device: FormFactor, name: String) {
        arrangeSimkl()
        show(device)
        waitFor { exists("home_simkl_trending_films_1") }
        assertTrue(!exists("home_simkl_trending_films_2"))
        shot(name)
    }

    @Test
    fun simklsTrendingFilmsOnATv() = simkl(FormFactor.TV, "tv-simkl")

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun simklsTrendingFilmsOnAPhone() = simkl(FormFactor.PHONE, "phone-simkl")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun simklsTrendingFilmsOnATablet() = simkl(FormFactor.TABLET, "tablet-simkl")

    @Test
    fun aSimklWatchlistRowShowsWhatThePlaylistHasAndEmptiesWithTheList() {
        val pid = seed()
        fun film(name: String) = app.dayiplayer.data.Media(title = name, year = null, tmdb = null, imdb = null, show = false, season = null, episode = null)
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            val section = app.dayiplayer.data.HomeSections.SIMKL_FILMS
            var rows = emptyMap<String, List<Any>>()
            listRows(graph, listOf(pid), listOf(section), listOf(film("Paper Kites"), film("Not There"), film("Copper Hill")), rows) { rows = it }
            assertEquals(listOf("Paper Kites", "Copper Hill"), rows[section]!!.map { (it as MovieEntity).name })
            listRows(graph, listOf(pid), listOf(section), emptyList(), emptyMap()) { rows = it }
            assertTrue(rows[section]!!.isEmpty())
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun theViewersSectionsOnAPhone() = arranged(FormFactor.PHONE, "phone-arranged")

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun theViewersSectionsOnATablet() = arranged(FormFactor.TABLET, "tablet-arranged")

    @Test
    fun theAccountWindowOpensAndCloses() {
        showAtBanner()
        press(Key.DirectionUp)
        repeat(12) { if (!focused("home_account")) press(Key.DirectionRight) }
        assertTrue(focused("home_account"))
        press(Key.DirectionCenter)
        waitFor { exists("home_account_dialog") }
        shot("tv-account")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor { !exists("home_account_dialog") && focused("home_account") }
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun onAPhone() {
        show(FormFactor.PHONE)
        waitFor { exists("home_hero") && rule.onAllNodesWithText("A Quiet Orchard").fetchSemanticsNodes().isNotEmpty() }
        shot("phone-home")
    }

    @Test
    @Config(qualifiers = "w384dp-h740dp-port-xhdpi")
    fun theContinueWatchingRowIsInSightWhenAPhoneOpensTheHomePage() {
        show(FormFactor.PHONE)
        waitFor { exists("home_hero") && exists("library_resume_0") }
        val card = rule.onNodeWithTag("library_resume_0").getUnclippedBoundsInRoot()
        val page = rule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("card ends at ${card.bottom}, page at ${page.bottom}", card.bottom <= page.bottom)
    }

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun onATablet() {
        show(FormFactor.TABLET)
        waitFor { exists("home_hero") && rule.onAllNodesWithText("A Quiet Orchard").fetchSemanticsNodes().isNotEmpty() }
        shot("tablet-home")
    }
}
