package app.dayiplayer.ui.phone

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performScrollTo
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.BarSide
import app.dayiplayer.data.MenuSections
import app.dayiplayer.data.UpdateState
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.update.Release
import app.dayiplayer.data.update.UpdateChecker
import app.dayiplayer.ui.AppRoot
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.components.UpdatePrompt
import app.dayiplayer.ui.forcedFormFactor
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app on phones and tablets: the menu stays at the foot of every screen. SETTINGS_SHOTS saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-port-xhdpi")
class BottomMenuTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val language = System.getenv("SHOTS_LANGUAGE") ?: "en"

    @After
    fun tearDown() {
        forcedFormFactor = null
        PhoneHomeView.current = PhoneView.CHANNELS
        app.dayiplayer.ui.library.LibraryTab.pick(false)
        UpdatePrompt.release = null
        app.dayiplayer.ui.settings.SettingsPlace.close()
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    private fun show(device: FormFactor, change: (AppSettings) -> AppSettings = { it }) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(
                PlaylistEntity(name = "Example", type = PlaylistType.XTREAM, lastSyncAt = System.currentTimeMillis()),
            )
            graph.db.channels().insertAll(listOf(ChannelEntity(playlistId = pid, stableKey = "one", number = 1, name = "Channel One", groupName = null, logoUrl = null, streamUrl = "http://example.invalid/1", tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = "1:one", logoFallback = null, catchupDays = null, sortIndex = 0, syncStamp = 0)))
            graph.db.vod().upsertMoviesBlocking(List(12) { MovieEntity(pid, it + 1L, "Film ${it + 1}", "Drama", null, null, "mp4", null, it, 1) })
            graph.db.vod().upsertSeriesBlocking(List(6) { SeriesEntity(pid, it + 1L, "Show ${it + 1}", "Drama", null, null, null, listOf("Drama, Crime", "Comedy")[it % 2], null, it, 1) })
            // With the radio's background video off the visualiser draws every frame and the test never goes idle.
            graph.settings.update { it.copy(radioBackgroundVideo = true, activePlaylistId = pid, language = language, seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME) }
            graph.settings.update(change)
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) { CompositionLocalProvider(LocalGraph provides graph) { AppRoot() } }
        }
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private val topButtons = listOf("tab_search", "tab_settings", "tab_assistant")

    private fun tab(tag: String) {
        // A phone has Search, Settings and the assistant at the top of the home page only (without one, of the Live screen).
        if (forcedFormFactor == FormFactor.PHONE && tag in topButtons) {
            rule.waitTurning(15_000) { exists("phone_bottom_bar") }
            if (!exists(tag)) tab(if (exists("tab_home")) "tab_home" else "tab_live")
        }
        rule.waitTurning(15_000) { exists(tag) }
        // Nothing scrolls to them.
        val button = forcedFormFactor == FormFactor.PHONE && tag in topButtons
        rule.onNodeWithTag(tag).apply { if (!button) performScrollTo() }.performClick()
        rule.waitForIdle()
        assertTrue("menu after $tag", exists(menuTag()))
    }

    /** Phones have the menu at the foot, tablets in the top bar. */
    /** Clicks the row itself: scrolled only just into view it is still under the floating bar, where a tap is the bar's. */
    private fun scrollAndClick(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }

    private fun menuTag() = if (forcedFormFactor == FormFactor.PHONE) "phone_bottom_bar" else "home_top_menu"


    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        Thread.sleep(1500) // lists and posters arrive from the database
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun everyTab(prefix: String) {
        // In the top bar Search and Settings are the header's buttons.
        val top = forcedFormFactor == FormFactor.TABLET
        val names = listOf("tab_series", "tab_library", "tab_home", "tab_radio", "tab_sports", "tab_radar", "tab_recordings", if (top) "home_search" else "tab_search", if (top) "home_settings" else "tab_settings", "tab_guide")
        for (name in names) {
            if (top && (name == "home_search" || name == "home_settings")) {
                rule.onNodeWithTag(name).performClick()
                rule.waitForIdle()
                assertTrue("menu after $name", exists(menuTag()))
            } else tab(name)
            shot("$prefix-${name.removePrefix("tab_")}")
        }
    }

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    /** Back from a menu section goes to Home, and leaving from there asks. */
    private fun backFromASectionAsksOnHome(device: FormFactor) {
        show(device) { it.copy(showHome = true) }
        rule.waitTurning(15_000) { exists(menuTag()) }
        for (section in listOf("tab_series", "tab_library", "tab_radio")) {
            tab(section)
            back()
            rule.waitTurning(15_000) { exists("home_screen") }
            assertTrue(!exists("exit_yes"))
        }
        back()
        rule.waitTurning(15_000) { exists("exit_yes") }
    }

    @Test
    fun backFromASectionOnAPhoneAsksOnHome() = backFromASectionAsksOnHome(FormFactor.PHONE)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun backFromASectionOnATabletAsksOnHome() = backFromASectionAsksOnHome(FormFactor.TABLET)

    /** The Live screen is the bottom of the stack: Back there goes on to Home, not out of the app. */
    @Test
    fun backOnAPhonesLiveScreenGoesHome() {
        show(FormFactor.PHONE) { it.copy(showHome = true) }
        rule.waitTurning(15_000) { exists("phone_bottom_bar") && exists("tab_live") }
        tab("tab_live")
        back()
        rule.waitTurning(15_000) { exists("home_screen") }
        back()
        rule.waitTurning(15_000) { exists("exit_yes") }
    }

    @Test
    fun withoutAHomePageBackFromASectionGoesToLiveThenAsks() {
        show(FormFactor.PHONE) { it.copy(showHome = false) }
        rule.waitTurning(15_000) { exists("phone_bottom_bar") }
        tab("tab_series")
        back()
        assertTrue(!exists("exit_yes"))
        back()
        rule.waitTurning(15_000) { exists("exit_yes") }
    }

    @Test
    fun aPhoneKeepsTheMenuOnEveryScreen() {
        show(FormFactor.PHONE)
        everyTab("menu-phone")
        tab("tab_live")
    }

    /** Settings → Menus and groups → Show the TV guide off: no entry in the phone's bar or the header's, the guide screen stays. */
    private fun noGuideEntry(device: FormFactor) {
        // Start on the home page: in the guide the bar keeps the entry of the page on view.
        show(device) { it.copy(menu = it.menu.copy(guide = false), showHome = true, startOnHome = true) }
        rule.waitTurning(15_000) { exists(menuTag()) && exists("tab_live") }
        assertTrue(!exists("tab_guide"))
    }

    @Test
    fun aPhoneWithTheGuideHiddenHasNoGuideTab() = noGuideEntry(FormFactor.PHONE)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletWithTheGuideHiddenHasNoGuideTab() = noGuideEntry(FormFactor.TABLET)

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvWithTheGuideHiddenHasNoGuideTab() = noGuideEntry(FormFactor.TV)

    /** The guide screen turned off altogether (Language and start-up) has no entry either. */
    @Test
    fun aPhoneWithTheGuideScreenOffHasNoGuideTab() {
        show(FormFactor.PHONE) { it.copy(guideScreen = false) }
        rule.waitTurning(15_000) { exists("phone_bottom_bar") && exists("tab_live") }
        assertTrue(!exists("tab_guide"))
    }

    @Test
    fun thePagesUnderTheTabsKeepTheMenu() {
        show(FormFactor.PHONE)
        tab("tab_settings")
        scrollAndClick("section_theme")
        rule.waitForIdle()
        shot("menu-phone-settings-page")
        assertTrue(exists("phone_bottom_bar"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() } // back to the categories
        rule.waitForIdle()
        rule.onNodeWithTag("section_theme").assertExists()
        tab("tab_library")
        rule.waitTurning(10_000) { rule.onAllNodesWithText("Film 1").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText("Film 1")[0].performClick()
        rule.waitForIdle()
        shot("menu-phone-movie")
        assertTrue(exists("phone_bottom_bar"))
    }

    private fun aGenreOnTheSeriesPageShowsItsSeries(prefix: String) {
        tab("tab_series")
        rule.waitTurning(10_000) { exists("library_genres_button") }
        rule.onNodeWithTag("library_genres_button").performClick()
        val comedy = hasText("Comedy") and hasAnyAncestor(hasTestTag("library_drawer"))
        rule.waitTurning(10_000) { rule.onAllNodes(comedy).fetchSemanticsNodes().isNotEmpty() }
        shot("genres-$prefix")
        rule.onNode(comedy).performClick()
        rule.waitTurning(10_000) { exists("library_all_screen") && rule.onAllNodesWithText("Show 2").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithText("Show 1").fetchSemanticsNodes().isEmpty())
        assertTrue(exists(menuTag()))
        shot("genres-$prefix-picked")
    }

    @Test
    fun aPhoneShowsTheGenresOnTheSeriesPage() {
        show(FormFactor.PHONE)
        aGenreOnTheSeriesPageShowsItsSeries("phone")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletShowsTheGenresOnTheSeriesPage() {
        show(FormFactor.TABLET)
        aGenreOnTheSeriesPageShowsItsSeries("tablet-upright")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletHeldSidewaysShowsTheGenresOnTheSeriesPage() {
        show(FormFactor.TABLET)
        aGenreOnTheSeriesPageShowsItsSeries("tablet")
        rule.onNodeWithTag("library_groups").performClick() // the groups over it: as wide as anywhere, not most of the screen
        rule.waitTurning(10_000) { exists("library_drawer") }
        val width = rule.onNodeWithTag("library_drawer").fetchSemanticsNode().size.width / rule.density.density
        assertTrue("$width dp", width <= 360f)
    }

    private fun text(value: String) = rule.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()

    /** No row of groups, playlist button or view buttons on an upright screen, whatever the setting. */
    private fun assertOnlyGroupsAndSearch() {
        assertTrue(exists("phone_groups_list") && exists("phone_channel_search"))
        assertTrue(!exists("phone_view_guide") && !exists("phone_view_channels") && !exists("phone_group_chips") && !exists("phone_playlist_chip"))
    }

    /** The guide keeps its Groups button; Back returns to the channels. */
    @Test
    fun theGuideFromTheMenuGoesBackToTheChannels() {
        show(FormFactor.PHONE)
        tab("tab_guide")
        rule.waitTurning(10_000) { exists("phone_guide") && exists("phone_groups_list") && exists("phone_channel_search") }
        shot("list-buttons-phone-guide")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitTurning(10_000) { exists("phone_channel_list") }
    }

    private fun noListButtons(s: AppSettings) = s.copy(menu = s.menu.copy(listButtons = false))

    @Test
    fun aPhoneShowsTheButtonsAboveTheChannelList() {
        show(FormFactor.PHONE)
        rule.waitTurning(15_000) { exists("phone_channel_0") }
        assertOnlyGroupsAndSearch()
        shot("list-buttons-phone-on")
    }

    @Test
    fun aPhoneCanHideTheButtonsAndKeepsGroupsAndSearch() {
        show(FormFactor.PHONE, ::noListButtons)
        rule.waitTurning(15_000) { exists("phone_channel_0") && exists("phone_groups_list") }
        assertOnlyGroupsAndSearch()
        shot("list-buttons-phone-off")
        rule.onNodeWithTag("phone_groups_list").performClick()
        rule.waitTurning(10_000) { exists("phone_groups_dialog") }
        rule.onNodeWithTag("phone_groups_search").assertExists()
    }

    @Test
    fun theSearchButtonStillSearchesWithoutTheButtons() {
        show(FormFactor.PHONE, ::noListButtons)
        rule.waitTurning(15_000) { exists("phone_channel_search") }
        rule.onNodeWithTag("phone_channel_search").performClick()
        rule.waitTurning(10_000) { exists("phone_channel_search_field") }
    }

    /** The guide tab of the bottom menu shows the guide; Back returns to the channels, as their button is gone. */
    @Test
    fun theGuideIsStillReachedFromTheMenuWithoutTheButtons() {
        show(FormFactor.PHONE, ::noListButtons)
        tab("tab_guide")
        rule.waitTurning(10_000) { !exists("phone_channel_list") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitTurning(10_000) { exists("phone_channel_list") }
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletCanHideTheButtons() {
        show(FormFactor.TABLET, ::noListButtons)
        rule.waitTurning(15_000) { exists("phone_channel_0") && exists("phone_groups_list") }
        assertOnlyGroupsAndSearch()
        shot("list-buttons-tablet-off")
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletShowsOnlyGroupsAndSearch() {
        show(FormFactor.TABLET)
        rule.waitTurning(15_000) { exists("phone_channel_0") && exists("phone_groups_list") }
        assertOnlyGroupsAndSearch()
        shot("list-buttons-tablet-on")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun theTvGuideShowsItsTabs() {
        show(FormFactor.TV)
        rule.waitTurning(15_000) { exists("guide_screen") && text(app.dayiplayer.ui.t("This channel")) }
        shot("list-buttons-tv-on")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun theTvGuideCanHideItsTabs() {
        show(FormFactor.TV, ::noListButtons)
        rule.waitTurning(15_000) { exists("guide_screen") && text("Channel One") }
        assertTrue(!text(app.dayiplayer.ui.t("This channel")))
        shot("list-buttons-tv-off")
    }

    private fun hidden(s: AppSettings) = s.copy(showHome = false, showSports = false, menu = MenuSections(radar = false, radio = false, library = false, recordings = false))

    @Test
    fun hiddenSectionsLeaveAPhonesMenuAndComeBack() {
        show(FormFactor.PHONE)
        tab("tab_radio")
        for (name in listOf("tab_series", "tab_library")) rule.waitTurning(15_000) { exists(name) }
        runBlocking(Dispatchers.IO) { graph.settings.update(::hidden) }
        rule.waitTurning(10_000) { !exists("tab_library") && !exists("tab_series") }
        assertTrue("the open section keeps its tab", exists("tab_radio"))
        tab("tab_search")
        rule.waitTurning(10_000) { !exists("tab_radio") }
        assertTrue(!exists("search_radar") && !exists("tab_home") && !exists("tab_radar") && !exists("tab_recordings") && !exists("tab_sports"))
        shot("sections-phone-hidden")
        runBlocking(Dispatchers.IO) { graph.settings.update { it.copy(showHome = true, showSports = true, menu = MenuSections()) } }
        rule.waitTurning(10_000) { exists("tab_radio") && exists("tab_library") && exists("tab_series") && exists("tab_home") && exists("search_radar") && exists("tab_radar") && exists("tab_recordings") && exists("tab_sports") }
    }

    /** The menu has every section the order in Settings lists: one added to the order alone fails here. */
    @Test
    fun everySectionOfTheOrderHasATab() {
        show(FormFactor.PHONE) { it.copy(aiService = app.dayiplayer.data.ai.AiService.GEMINI) }
        val tabs = listOf("tab_live", "tab_home", "tab_guide", "tab_sports", "tab_radar", "tab_radio", "tab_library", "tab_series", "tab_recordings")
        rule.waitTurning(15_000) { tabs.all(::exists) }
        for (rail in app.dayiplayer.ui.guide.railOrder(emptyList())) {
            val tab = if (rail == "rail_tv") "tab_live" else rail.replace("rail_", "tab_")
            // Search, Settings, the account and the assistant are at the top of the home page.
            if (tab !in topButtons && rail != "rail_account") assertTrue("no tab for $rail", exists(tab))
        }
        tab("tab_home")
        rule.waitTurning(15_000) { (topButtons + "home_account").all(::exists) }
        tab("tab_assistant")
    }

    @Test
    fun onlyAPhonesHomePageHasTheTopButtons() {
        show(FormFactor.PHONE) { it.copy(startFullscreen = false, aiService = app.dayiplayer.data.ai.AiService.GEMINI) }
        rule.waitTurning(15_000) { exists("phone_live_title") }
        assertTrue(!exists("phone_top_bar"))
        shot("top-live")
        for (name in listOf("guide", "library", "series", "sports")) {
            tab("tab_$name")
            assertTrue(name, !exists("phone_top_bar") && !exists("home_account"))
            shot("top-$name")
        }
        tab("tab_home")
        rule.waitTurning(15_000) { (topButtons + "home_account").all(::exists) }
        val bar = rule.onNodeWithTag("phone_bottom_bar").fetchSemanticsNode().boundsInRoot
        for (name in topButtons) assertTrue(name, rule.onNodeWithTag(name).fetchSemanticsNode().boundsInRoot.bottom < bar.top)
        // The bar floats: clear of the screen's edges.
        assertTrue(bar.left > 0f)
        shot("top-home")
        tab("tab_settings")
        assertTrue(!exists("phone_top_bar"))
        shot("top-settings")
        tab("tab_search")
        assertTrue(!exists("phone_top_bar") && !exists("phone_live_title"))
        tab("tab_home")
        rule.onNodeWithTag("home_account").performClick()
        rule.waitTurning(10_000) { exists("home_account_dialog") }
    }

    /** With the home page turned off the Live screen keeps a way to Settings, Search and the accounts. */
    @Test
    fun withoutAHomePageTheTopButtonsAreBesideTheLiveTitle() {
        show(FormFactor.PHONE) { it.copy(startFullscreen = false, showHome = false, aiService = app.dayiplayer.data.ai.AiService.GEMINI) }
        rule.waitTurning(15_000) { exists("phone_live_title") && (topButtons + "home_account").all(::exists) }
        shot("top-live-no-home")
        rule.onNodeWithTag("home_account").performClick()
        rule.waitTurning(10_000) { exists("home_account_dialog") }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitTurning(10_000) { !exists("home_account_dialog") }
        tab("tab_settings")
        rule.waitTurning(10_000) { exists("section_menus") }
    }

    /** On a narrow phone the row's entries are smaller and all still fit. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun aNarrowPhonesTopRowFits() {
        show(FormFactor.PHONE) { it.copy(startFullscreen = false, aiService = app.dayiplayer.data.ai.AiService.GEMINI) }
        tab("tab_home")
        rule.waitTurning(15_000) { (topButtons + "home_account").all(::exists) }
        val width = rule.onNodeWithTag("home_header").fetchSemanticsNode().boundsInRoot.right
        for (name in topButtons + "home_account") assertTrue(name, rule.onNodeWithTag(name).fetchSemanticsNode().boundsInRoot.right <= width)
        shot("top-narrow")
    }

    /** A tablet held upright has the phone's Live screen under its own top bar: no title there. */
    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletHasNoLiveTitle() {
        show(FormFactor.TABLET) { it.copy(startFullscreen = false) }
        rule.waitTurning(15_000) { exists("phone_home") }
        assertTrue(!exists("phone_live_title") && !exists("phone_top_bar"))
        shot("top-tablet-upright")
    }

    /** A town with its weather already known: no request goes out. */
    private fun withWeather(s: AppSettings, bottom: Boolean, side: BarSide?): AppSettings {
        val place = app.dayiplayer.data.WeatherPlace("Sampletown", 10.0, 20.0)
        app.dayiplayer.data.Weather::class.java.getDeclaredField("kept").apply { isAccessible = true }.set(
            null, Triple(place.encode() + app.dayiplayer.data.Weather.fahrenheit(), System.currentTimeMillis(), app.dayiplayer.data.WeatherNow(21, app.dayiplayer.data.Sky.CLEAR, true)),
        )
        return s.copy(startFullscreen = false, menu = s.menu.copy(weatherPlace = place.encode(), dayBottom = bottom, daySide = side))
    }

    private fun box(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    fun aPhonesWeatherAndDateGoToTheBottomOrTheLeft() {
        show(FormFactor.PHONE) { withWeather(it, bottom = false, side = BarSide.LEFT) }
        tab("tab_home")
        rule.waitTurning(15_000) { exists("home_header") && exists("tab_search") && exists("home_weather") }
        assertTrue("left of the buttons", box("phone_day").right <= box("tab_search").left)
        shot("day-phone-left")
        runBlocking { graph.settings.update { it.copy(menu = it.menu.copy(dayBottom = true, daySide = null)) } }
        rule.waitTurning(10_000) { box("phone_day").top > box("home_header").bottom }
        assertTrue("above the bar", box("phone_day").bottom <= box("phone_bottom_bar").top + 1f)
        shot("day-phone-bottom")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletsWeatherAndDateGoToTheBottomOrTheLeft() {
        show(FormFactor.TABLET) { withWeather(it, bottom = false, side = BarSide.LEFT) }
        tab("tab_home")
        rule.waitTurning(15_000) { exists("home_day") && exists("home_weather") }
        assertTrue("before the menu", box("home_day").right <= box("home_top_menu").left)
        shot("day-tablet-left")
        runBlocking { graph.settings.update { it.copy(menu = it.menu.copy(dayBottom = true, daySide = null)) } }
        rule.waitTurning(10_000) { box("home_day").top > box("home_header").bottom }
        assertTrue("at the right", box("home_day").left > box("home_header").center.x)
        shot("day-tablet-bottom")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvsWeatherClockAndDateGoUnderThePageBesideTheBottomBar() {
        show(FormFactor.TV) { withWeather(atTheBottom(it), bottom = true, side = BarSide.LEFT) }
        backToTheTopBar()
        rule.waitTurning(15_000) { exists("home_day") && exists("home_weather") && exists("home_bottom_menu") }
        assertTrue("under the header", box("home_day").top > box("home_header").bottom)
        assertTrue("left of the bar", box("home_day").right <= box("home_bottom_menu").left)
        shot("day-tv-bottom-left")
        // Nothing else down there: the day alone, at the right.
        runBlocking { graph.settings.update { it.copy(menu = it.menu.copy(tvBottom = null, daySide = null)) } }
        rule.waitTurning(10_000) { !exists("home_bottom_menu") && box("home_day").left > box("home_header").center.x }
        shot("day-tv-bottom")
    }

    /** Every button can be moved: what is at the top leaves the bottom bar, and the other way round. */
    @Test
    fun theViewerChoosesWhatIsAtTheTopAndAtTheBottom() {
        show(FormFactor.PHONE) {
            it.copy(startFullscreen = false, menu = it.menu.copy(phoneTop = setOf("radar", "live", "account"), phoneTopSide = BarSide.RIGHT))
        }
        rule.waitTurning(15_000) { exists("tab_search") && exists("tab_settings") }
        // On the Live screen (with a home page) there are no top buttons; the bar has what is not at the top.
        assertTrue(!exists("phone_top_bar") && !exists("tab_radar") && !exists("tab_live") && !exists("home_account"))
        shot("places-bottom")
        tab("tab_home")
        rule.waitTurning(15_000) { exists("home_header") && exists("tab_radar") }
        val row = hasAnyAncestor(hasTestTag("phone_top_bar"))
        for (name in listOf("tab_live", "tab_radar", "home_account")) rule.onNodeWithTag(name).assert(row)
        for (name in listOf("tab_search", "tab_settings")) rule.onNodeWithTag(name).assert(hasAnyAncestor(hasTestTag("phone_bottom_bar")))
        val header = rule.onNodeWithTag("home_header").fetchSemanticsNode().boundsInRoot
        val last = rule.onNodeWithTag("tab_radar").fetchSemanticsNode().boundsInRoot
        assertTrue("at the right end: ${header.right} ${last.right}", header.right - last.right < 4f)
        shot("places-top-right")
    }

    /** More buttons than fit beside the date take a row of their own, which scrolls. */
    @Test
    fun manyTopButtonsTakeARowOfTheirOwn() {
        val many = setOf("live", "guide", "search", "sports", "radar", "radio", "settings", "account")
        show(FormFactor.PHONE) { it.copy(startFullscreen = false, menu = it.menu.copy(phoneTop = many)) }
        tab("tab_home")
        rule.waitTurning(15_000) { exists("home_header") && exists("tab_radar") }
        val header = rule.onNodeWithTag("home_header").fetchSemanticsNode().boundsInRoot
        val row = rule.onNodeWithTag("phone_top_bar").fetchSemanticsNode().boundsInRoot
        assertTrue(row.left - header.left < 4f && row.right <= header.right)
        shot("places-many")
        rule.onNodeWithTag("home_account").performScrollTo().performClick()
        rule.waitTurning(10_000) { exists("home_account_dialog") }
    }

    /** Without a home page the top buttons are beside the Live title, on the chosen side. */
    @Test
    fun withoutAHomePageTheChosenButtonsAreBesideTheLiveTitle() {
        show(FormFactor.PHONE) {
            it.copy(showHome = false, startFullscreen = false, menu = it.menu.copy(phoneTop = setOf("search", "account"), phoneTopSide = BarSide.LEFT))
        }
        rule.waitTurning(15_000) { exists("phone_live_header") && exists("tab_search") && exists("tab_settings") }
        rule.onNodeWithTag("tab_settings").assert(hasAnyAncestor(hasTestTag("phone_bottom_bar")))
        val title = rule.onNodeWithTag("phone_live_title").fetchSemanticsNode().boundsInRoot
        val search = rule.onNodeWithTag("tab_search").fetchSemanticsNode().boundsInRoot
        assertTrue(search.left >= title.right && search.left < title.right + 40f)
        shot("places-live-left")
        rule.onNodeWithTag("home_account").performClick()
        rule.waitTurning(10_000) { exists("home_account_dialog") }
    }

    @Test
    fun theTopButtonsCanBeInTheMiddle() {
        show(FormFactor.PHONE) { it.copy(startFullscreen = false, menu = it.menu.copy(phoneTop = setOf("search", "account"), phoneTopSide = BarSide.CENTER)) }
        tab("tab_home")
        rule.waitTurning(15_000) { exists("home_header") && exists("tab_search") }
        val row = rule.onNodeWithTag("phone_top_bar").fetchSemanticsNode().boundsInRoot
        val header = rule.onNodeWithTag("home_header").fetchSemanticsNode().boundsInRoot
        assertTrue("clear of both ends: $row in $header", row.left - header.left > 60f && header.right - row.right > 60f)
        shot("places-top-center")
    }

    @Test
    fun theButtonsAreMovedInSettings() {
        app.dayiplayer.ui.settings.SettingsPlace.close()
        show(FormFactor.PHONE)
        tab("tab_settings")
        scrollAndClick("section_menus")
        rule.waitTurning(10_000) { exists("setting_bar_places") }
        rule.onNodeWithTag("setting_day_side").performScrollTo()
        shot("places-setting")
        scrollAndClick("setting_bar_places")
        rule.waitTurning(10_000) { exists("place_radar") }
        assertTrue(!exists("place_home"))
        shot("places-page")
        scrollAndClick("place_radar")
        rule.waitTurning(10_000) { "radar" in graph.settings.latest.menu.phoneTop.orEmpty() && !exists("tab_radar") }
        assertTrue("search" in graph.settings.latest.menu.phoneTop.orEmpty())
        scrollAndClick("place_search")
        rule.waitTurning(10_000) { exists("tab_search") }
    }

    @Test
    fun thePhonesOrderScreenIsNotNamedAfterATopBar() {
        app.dayiplayer.ui.settings.SettingsPlace.close()
        show(FormFactor.PHONE)
        tab("tab_settings")
        scrollAndClick("section_menus")
        rule.waitTurning(10_000) { exists("setting_order_rail") }
        rule.onNodeWithTag("setting_order_rail").performScrollTo().assert(hasText(I18n.t("Button order")))
        shot("account-menu-order")
    }

    private fun openButtonOrder() {
        app.dayiplayer.ui.settings.SettingsPlace.close()
        tab("tab_settings")
        scrollAndClick("section_menus")
        rule.waitTurning(10_000) { exists("setting_order_rail") }
        scrollAndClick("setting_order_rail")
        rule.waitTurning(10_000) { exists("reorder_1") }
    }

    private fun saved() = runBlocking { graph.settings.settings.first() }

    /** Picks the first entry up, moves it one place on and puts it down. */
    private fun moveFirstOn() {
        rule.onNodeWithTag("reorder_0").performClick()
        rule.waitTurning(10_000) { exists("reorder_down") }
        rule.onNodeWithTag("reorder_down").performClick()
        // The row itself: on a narrow screen its middle is one of the arrows.
        rule.onNodeWithTag("reorder_1").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    @Test
    fun aPhonesTopButtonsAndBottomBarAreOrderedApart() {
        show(FormFactor.PHONE)
        openButtonOrder()
        assertTrue(exists("order_bar_top_buttons") && exists("order_bar_bottom"))
        shot("order-phone-top")
        moveFirstOn()
        rule.waitTurning(10_000) { saved().railOrder.isNotEmpty() }
        val order = saved().railOrder
        assertTrue(order.toString(), order.indexOf("rail_settings") < order.indexOf("rail_search"))
        assertTrue("the bottom bar is as it was", order.indexOf("rail_tv") < order.indexOf("rail_home"))
        rule.onNodeWithTag("order_bar_bottom").performClick()
        rule.waitTurning(10_000) { rule.onNodeWithTag("reorder_0").fetchSemanticsNode().let { hasText("Live").matches(it) } }
        shot("order-phone-bottom")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletsHeaderButtonsCanBeReordered() {
        show(FormFactor.TABLET) { it.copy(startFullscreen = false, menu = it.menu.copy(tvBottom = setOf("radio", "sports"))) }
        rule.waitTurning(15_000) { exists("home_settings") }
        rule.onNodeWithTag("home_settings").performClick()
        rule.waitTurning(10_000) { exists("section_menus") }
        scrollAndClick("section_menus")
        rule.waitTurning(10_000) { exists("setting_order_rail") }
        scrollAndClick("setting_order_rail")
        rule.waitTurning(10_000) { exists("order_bar_top_menu") && exists("order_bar_top_buttons") && exists("order_bar_bottom") }
        shot("order-tablet-menu")
        rule.onNodeWithTag("order_bar_top_buttons").performClick()
        rule.waitTurning(10_000) { hasText("Settings").matches(rule.onNodeWithTag("reorder_0").fetchSemanticsNode()) }
        moveFirstOn()
        rule.waitTurning(10_000) { saved().menu.headerOrder.firstOrNull() == "rail_search" }
        shot("order-tablet-buttons")
        assertTrue(saved().railOrder.isEmpty())
        rule.waitTurning(10_000) { box("home_search").left < box("home_settings").left }
        rule.onNodeWithTag("rail_order_reset").performClick()
        rule.waitTurning(10_000) { saved().menu.headerOrder.isEmpty() && box("home_settings").left < box("home_search").left }
    }

    @Test
    fun reorderingOneBarLeavesTheOthersInPlace() {
        org.junit.Assert.assertEquals(
            listOf("c", "b", "a", "d"),
            app.dayiplayer.ui.settings.reordered(listOf("a", "b", "c", "d"), listOf("c", "a")),
        )
    }

    @Test
    fun theViewersOrderOfTheMenuIsThePhonesToo() {
        show(FormFactor.PHONE) { it.copy(railOrder = listOf("rail_radar", "rail_tv")) }
        rule.waitTurning(15_000) { exists("tab_radar") && exists("tab_live") }
        fun left(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x
        assertTrue(left("tab_radar") < left("tab_live"))
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun theViewersOrderIsTheTopBarsHomeIncluded() {
        show(FormFactor.TV) { it.copy(startFullscreen = false, railOrder = listOf("rail_radar", "rail_tv", "rail_home")) }
        backToTheTopBar()
        rule.waitTurning(15_000) { exists("tab_radar") && exists("tab_live") && exists("tab_home") }
        fun left(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x
        assertTrue(left("tab_radar") < left("tab_live"))
        assertTrue(left("tab_live") < left("tab_home"))
    }

    @Test
    fun theOrderScreenListsTheTopBarAsItIs() {
        app.dayiplayer.ui.settings.SettingsPlace.close() // another test may have left a page open
        show(FormFactor.TABLET) { it.copy(menu = it.menu.copy(radio = false)) }
        rule.waitTurning(15_000) { exists("home_settings") }
        rule.onNodeWithTag("home_settings").performClick()
        rule.waitTurning(10_000) { exists("section_menus") }
        scrollAndClick("section_menus")
        rule.waitTurning(10_000) { exists("setting_order_rail") }
        rule.onNodeWithTag("setting_order_rail").performScrollTo().performClick()
        // Home first, as in the bar; no Search (the header's button) and nothing that is turned off.
        rule.waitTurning(10_000) { exists("reorder_1") }
        rule.onNodeWithTag("reorder_0").assert(hasText("Home"))
        rule.onNodeWithTag("reorder_1").assert(hasText("Live"))
        assertTrue(rule.onAllNodesWithText("Radio").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun aHiddenHomePageIsNotTheStartPageEither() {
        show(FormFactor.PHONE) { it.copy(startOnHome = true, showHome = false) }
        rule.waitTurning(15_000) { exists("tab_live") }
        rule.waitForIdle()
        assertTrue(!exists("tab_home"))
    }

    @Test
    fun theSectionsAreTurnedOffInSettings() {
        show(FormFactor.PHONE)
        tab("tab_settings")
        scrollAndClick("section_menus")
        rule.waitTurning(10_000) { exists("setting_show_recordings") }
        rule.onNodeWithTag("setting_show_recordings").performScrollTo()
        shot("sections-phone-settings")
        // One at a time: a section that leaves the menus redraws the page, and the next tap must not land while it does.
        val shown = listOf<Pair<String, (AppSettings) -> Boolean>>(
            "home" to { it.showHome }, "radar" to { it.showRadar }, "radio" to { it.showRadio },
            "library" to { it.showLibrary }, "recordings" to { it.showRecordings },
        )
        for ((name, on) in shown) {
            scrollAndClick("setting_show_$name")
            rule.waitTurning(10_000) { !on(graph.settings.latest) }
            rule.waitForIdle()
        }
        rule.waitTurning(10_000) { !exists("tab_radio") && !exists("tab_library") && !exists("tab_home") }
    }

    private val newer = Release("9.9.9", "https://example.invalid/app.apk", 3, "- Faster channel changes\n- A new page")

    /** A newer version is known and the viewer answered "Later" just now; its APK is already here. */
    private fun postponed(s: AppSettings): AppSettings {
        val context = RuntimeEnvironment.getApplication()
        runBlocking { graph.updates.note(newer) }
        UpdateChecker.folder(context).mkdirs()
        File(UpdateChecker.folder(context), "Dayi Player-9.9.9.apk").writeBytes(ByteArray(3))
        val now = System.currentTimeMillis()
        return s.copy(startFullscreen = false, update = UpdateState(lastCheck = now, later = newer.version, laterAt = now))
    }

    /** The mark opens the question again, with the APK ready; Later closes it and the mark stays. */
    private fun theMarkOpensTheUpdate(tag: String, prefix: String) {
        rule.waitTurning(15_000) { exists(tag) }
        assertTrue("not asked by itself", !exists("update_dialog"))
        shot("update-$prefix-menu")
        rule.onNodeWithTag(tag).performClick()
        rule.waitTurning(10_000) { exists("update_dialog") && exists("update_ready") }
        shot("update-$prefix-ready")
        rule.onNodeWithTag("update_later").performClick()
        rule.waitTurning(10_000) { !exists("update_dialog") }
        assertTrue(exists(tag))
        runBlocking(Dispatchers.IO) { graph.settings.update { it.copy(checkUpdates = false) } }
        rule.waitTurning(10_000) { !exists(tag) }
    }

    @Test
    fun aPhonesMenuShowsTheNewVersion() {
        show(FormFactor.PHONE, ::postponed)
        theMarkOpensTheUpdate("tab_update", "phone")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletsAccountButtonShowsTheNewVersion() {
        show(FormFactor.TABLET, ::postponed)
        theAccountWindowOpensTheUpdate("tablet")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun aTvsAccountButtonShowsTheNewVersion() {
        show(FormFactor.TV, ::postponed)
        backToTheTopBar()
        theAccountWindowOpensTheUpdate("tv")
    }

    /** The account button opens its window, which has the new version on it. */
    private fun theAccountWindowOpensTheUpdate(prefix: String) {
        rule.waitTurning(15_000) { exists("home_account") }
        assertTrue("not asked by itself", !exists("update_dialog"))
        rule.onNodeWithTag("home_account").performClick()
        rule.waitTurning(10_000) { exists("home_account_update") }
        shot("update-$prefix-menu")
        rule.onNodeWithTag("home_account_update").performClick()
        rule.waitTurning(10_000) { exists("update_dialog") && exists("update_ready") }
        shot("update-$prefix-ready")
        rule.onNodeWithTag("update_later").performClick()
        rule.waitTurning(10_000) { !exists("update_dialog") }
    }

    /** Back walks from the guide's channels to its groups, then to the home page's top bar. */
    private fun backToTheTopBar() = repeat(4) {
        Thread.sleep(1000)
        rule.waitForIdle()
        if (!exists("home_top_menu")) rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun hiddenSectionsLeaveATvsTopBar() {
        show(FormFactor.TV) { it.copy(startFullscreen = false) }
        backToTheTopBar()
        rule.waitTurning(15_000) { exists("tab_recordings") && exists("tab_radio") && exists("tab_library") && exists("tab_home") }
        shot("sections-tv")
        // Not from the home page: a page that is open keeps its tab on the bar.
        rule.onNodeWithTag("tab_guide").performClick()
        rule.waitTurning(10_000) { exists("guide_screen") }
        runBlocking(Dispatchers.IO) { graph.settings.update(::hidden) }
        rule.waitTurning(10_000) { !exists("tab_recordings") && !exists("tab_radio") && !exists("tab_library") && !exists("tab_home") }
        assertTrue(exists("home_settings") && exists("tab_live"))
        shot("sections-tv-hidden")
    }

    @Test
    fun theRadiosFullScreenHasNoMenu() {
        show(FormFactor.PHONE)
        tab("tab_radio")
        rule.onNodeWithTag("radio_full").performClick()
        rule.waitForIdle()
        assertTrue(!exists("phone_bottom_bar"))
    }

    @Test
    @Config(qualifiers = "w600dp-h960dp-port-xhdpi")
    fun anUprightTabletKeepsTheMenuOnEveryScreen() {
        show(FormFactor.TABLET)
        everyTab("menu-tablet-upright")
        tab("tab_live")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletHeldSidewaysKeepsTheMenuOnEveryScreen() {
        show(FormFactor.TABLET)
        everyTab("menu-tablet")
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvHasNoBottomMenu() {
        show(FormFactor.TV)
        rule.waitForIdle()
        Thread.sleep(1000)
        rule.waitForIdle()
        assertTrue(!exists("phone_bottom_bar"))
    }

    private fun within(tag: String, bar: String) = rule.onAllNodes(hasTestTag(tag) and hasAnyAncestor(hasTestTag(bar))).fetchSemanticsNodes().isNotEmpty()

    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes()
        .any { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } }

    private fun atTheBottom(s: AppSettings) =
        s.copy(startFullscreen = false, menu = s.menu.copy(tvBottom = setOf("radio", "settings", "account"), tvTopSide = BarSide.LEFT))

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvHasABottomBarWithWhatTheViewerMovedThere() {
        show(FormFactor.TV, ::atTheBottom)
        backToTheTopBar()
        rule.waitTurning(15_000) { exists("home_bottom_menu") && exists("tab_radio") }
        for (tag in listOf("tab_radio", "tab_settings", "home_account")) assertTrue("$tag at the bottom", within(tag, "home_bottom_menu"))
        assertTrue("Settings left the header", !exists("home_settings"))
        assertTrue("Search stays in the header", exists("home_search"))
        // As with a remote: the focus on the entry, OK, and it stays there while the page opens.
        rule.onNodeWithTag("tab_radio").performSemanticsAction(SemanticsActions.RequestFocus)
        fun press(key: androidx.compose.ui.input.key.Key) {
            rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performKeyInput { pressKey(key) }
            rule.waitForIdle()
        }
        press(androidx.compose.ui.input.key.Key.DirectionCenter)
        rule.waitTurning(15_000) { focused("tab_radio") }
        shot("tv_bottom_bar")
        // Up leaves the bottom bar for the page, Down and Back both return to the page's own entry.
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        assertTrue("Up leaves the bottom bar", !focused("tab_radio"))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitTurning(15_000) { focused("tab_radio") }
        press(androidx.compose.ui.input.key.Key.DirectionUp)
        repeat(6) { if (!focused("tab_radio")) press(androidx.compose.ui.input.key.Key.DirectionDown) }
        assertTrue("Down reaches the bottom bar", focused("tab_radio"))
        rule.onNodeWithTag("tab_settings").performClick()
        rule.waitTurning(15_000) { exists("bar_places") || rule.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty() }
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    fun aTvKeepsItsTopBarTogetherWhereTheViewerPutsIt() {
        app.dayiplayer.ui.settings.SettingsPlace.close()
        // A short menu, so the sides are far apart.
        val moved = setOf("guide", "sports", "radar", "radio", "recordings", "assistant")
        show(FormFactor.TV) { it.copy(startFullscreen = false, menu = it.menu.copy(tvBottom = moved)) }
        backToTheTopBar()
        fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        fun settled(side: BarSide?) {
            runBlocking { graph.settings.update { it.copy(menu = it.menu.copy(tvTopSide = side)) } }
            rule.waitTurning(10_000) { graph.settings.latest.menu.tvTopSide == side }
            rule.waitForIdle()
        }
        // Unset: the menu in the middle, the account button by the clock.
        val standard = bounds("home_account").right
        for (side in BarSide.entries) {
            settled(side)
            // The setting is read before the page has moved to it: the menu can be there a frame or two before the buttons.
            runCatching { rule.waitTurning(10_000) { bounds("home_settings").left - bounds("home_top_menu").right in 0f..60f } }
            val pill = bounds("home_top_menu")
            val first = bounds("home_settings")
            assertTrue("$side: the buttons stay next to the menu: $pill $first", first.left - pill.right in 0f..60f)
            shot("tv_top_${side.name.lowercase()}")
        }
        // With the remote: from the menu to the buttons, in the middle too.
        settled(BarSide.CENTER)
        rule.onNodeWithTag("tab_home").performSemanticsAction(SemanticsActions.RequestFocus)
        repeat(8) {
            if (!focused("home_settings")) {
                rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionRight) }
                rule.waitForIdle()
            }
        }
        assertTrue("Right reaches the buttons", focused("home_settings"))
        shot("tv_top_center_focus")
        settled(BarSide.LEFT)
        val left = bounds("home_account").right
        settled(BarSide.CENTER)
        val center = bounds("home_account").right
        settled(BarSide.RIGHT)
        val right = bounds("home_account").right
        assertTrue("$left $center $right $standard", left < center && center < right && right == standard)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletMovesItsButtonsInSettings() {
        app.dayiplayer.ui.settings.SettingsPlace.close()
        show(FormFactor.TABLET) { it.copy(startFullscreen = false) }
        rule.waitTurning(15_000) { exists("home_top_menu") }
        assertTrue("no bottom bar until something is moved", !exists("home_bottom_menu"))
        rule.onNodeWithTag("home_settings").performClick()
        rule.waitTurning(15_000) { exists("section_menus") }
        scrollAndClick("section_menus")
        rule.waitTurning(15_000) { exists("setting_bar_places") }
        scrollAndClick("setting_bar_places")
        rule.waitTurning(15_000) { exists("place_search") }
        scrollAndClick("place_search")
        rule.waitTurning(15_000) { within("tab_search", "home_bottom_menu") }
        assertTrue("Search left the header", !exists("home_search"))
        shot("tablet_bar_places")
        rule.onNodeWithTag("bar_places_reset").performClick()
        rule.waitTurning(15_000) { !exists("home_bottom_menu") && exists("home_search") }
    }
}
