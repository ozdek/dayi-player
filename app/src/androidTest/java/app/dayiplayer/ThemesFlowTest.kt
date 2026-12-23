package app.dayiplayer

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.BackgroundKind
import app.dayiplayer.data.BackgroundStyle
import app.dayiplayer.data.SyncProgress
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.forcedFormFactor
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.paletteOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Settings → Theme and colours → Theme, with the remote. With `screenshots=true`, pictures of every theme land in /sdcard/dayiplayer-shots/. */
@RunWith(AndroidJUnit4::class)
class ThemesFlowTest {

    @get:Rule
    val rule = createEmptyComposeRule()

    private val fixtures = FixtureServer().start()
    private var scenario: ActivityScenario<MainActivity>? = null
    private val graph get() = ApplicationProvider.getApplicationContext<DayiPlayerApp>().graph
    private val screenshots = InstrumentationRegistry.getArguments().getString("screenshots") == "true"

    @Before
    fun aPlaylist() = runBlocking {
        val id = graph.playlists.addM3uUrl("My IPTV", fixtures.url("/list.m3u"), null, null)
        graph.playlists.sync(id).first { it is SyncProgress.Done || it is SyncProgress.Failed }
        graph.settings.update { it.copy(activePlaylistId = id, startFullscreen = false, theme = AppTheme.DARK, accent = AccentColor.CYAN) }
    }

    @After
    fun tearDown() {
        scenario?.close()
        forcedFormFactor = FormFactor.TV
        runBlocking { graph.settings.update { it.copy(theme = AppTheme.DARK, accent = AccentColor.CYAN, backgroundKind = BackgroundKind.THEME) } }
        fixtures.shutdown()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        if (!screenshots) return
        Thread.sleep(1_200)
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        ui.executeShellCommand("mkdir -p /sdcard/dayiplayer-shots").close()
        ui.executeShellCommand("screencap -p /sdcard/dayiplayer-shots/$name.png").close()
        Thread.sleep(1_200)
    }

    @Test
    fun aThemePickedInSettingsColoursTheAppAndComesBackAfterARestart() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("phone") != "true")
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitUntil(30_000) { rule.textExists("Aurora News") }
        // A profile from an earlier test looks like an update, which invites to the Telegram channel once.
        if (rule.onAllNodesWithTagExists("telegram_close")) rule.onNodeWithTag("telegram_close").activate()
        for (theme in if (screenshots) AppTheme.entries else listOf(AppTheme.FOREST)) {
            runBlocking { graph.settings.update { it.withTheme(theme) } }
            rule.waitUntil(30_000) { Tokens.Background == paletteOf(theme).background }
            shot("guide-${theme.name.lowercase()}")
            if (screenshots && theme >= AppTheme.FROSTED_GLASS) {
                Remote.left()
                rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_groups") }
                shot("groups-${theme.name.lowercase()}")
                Remote.right()
                rule.waitUntil(30_000) { !rule.onAllNodesWithTagExists("guide_groups") }
            }
        }
        runBlocking { graph.settings.update { it.copy(theme = AppTheme.DARK, accent = AccentColor.CYAN) } }

        Remote.left()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_groups") }
        rule.waitForIdle()
        Remote.left()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("rail_settings") }
        rule.onNodeWithTag("rail_settings").activate()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("settings_screen") }
        rule.openSettingsPage("section_theme")
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("setting_theme") }
        rule.onNodeWithTag("setting_theme").activate()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("theme_burgundy") }
        rule.onNodeWithTag("setting_theme").performSemanticsAction(SemanticsActions.RequestFocus)
        Remote.down() // into the picker
        rule.waitForIdle()
        shot("settings-picker")
        rule.onNodeWithTag("theme_burgundy").activate()
        rule.waitUntil(30_000) { Tokens.Background == paletteOf(AppTheme.BURGUNDY).background }
        assertEquals("its accent comes along", paletteOf(AppTheme.BURGUNDY).accent, Tokens.Cyan)
        shot("settings-burgundy")
        if (screenshots) for (theme in listOf(AppTheme.FROSTED_GLASS, AppTheme.TELETEXT, AppTheme.LIQUID_GLASS)) {
            rule.onNodeWithTag("theme_${theme.name.lowercase()}").activate()
            rule.waitUntil(30_000) { Tokens.Background == paletteOf(theme).background }
            shot("settings-${theme.name.lowercase()}")
            rule.onNodeWithTag("theme_burgundy").activate()
            rule.waitUntil(30_000) { Tokens.Background == paletteOf(AppTheme.BURGUNDY).background }
        }

        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_screen") }
        assertEquals(paletteOf(AppTheme.BURGUNDY).background, Tokens.Background)
    }

    /** A colour, then a picture that comes with the app, behind the guide and Settings, with the remote. */
    @Test
    fun aBackgroundOfTheViewersOwnShowsBehindTheGuide() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("phone") != "true")
        runBlocking { graph.settings.update { it.withTheme(AppTheme.LIQUID_GLASS) } }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitUntil(30_000) { rule.textExists("Aurora News") }
        if (rule.onAllNodesWithTagExists("telegram_close")) rule.onNodeWithTag("telegram_close").activate()
        runBlocking { graph.settings.update { it.copy(backgroundKind = BackgroundKind.COLOUR, backgroundColour = 0xFF7E1F45.toInt(), backgroundStyle = BackgroundStyle.LIGHTS) } }
        rule.waitUntil(30_000) { ThemeState.palette.backdrop?.wash != paletteOf(AppTheme.LIQUID_GLASS).backdrop?.wash }
        shot("background-guide-colour")
        runBlocking { graph.settings.update { it.copy(backgroundKind = BackgroundKind.HILLS) } }
        rule.waitUntil(30_000) { ThemeState.palette.backdrop?.picture != null }
        for (theme in if (screenshots) listOf(AppTheme.LIQUID_GLASS, AppTheme.FROSTED_GLASS, AppTheme.DARK, AppTheme.TELETEXT) else listOf(AppTheme.DARK)) {
            runBlocking { graph.settings.update { it.withTheme(theme) } }
            rule.waitForIdle()
            shot("background-guide-hills-${theme.name.lowercase()}")
        }
        Remote.left()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_groups") }
        shot("background-groups")

        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("guide_screen") }
        rule.waitUntil(30_000) { ThemeState.palette.backdrop?.picture != null }
    }

    /** The same picker by touch, on a phone's narrower page. */
    @Test
    fun aThemeIsPickedByTouchOnAPhone() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("phone") == "true") // needs an upright screen
        forcedFormFactor = FormFactor.PHONE
        scenario = ActivityScenario.launch(MainActivity::class.java)
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("tab_settings") }
        rule.onNodeWithTag("tab_settings").performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("settings_screen") }
        rule.openSettingsPage("section_theme")
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("setting_theme") }
        rule.onNodeWithTag("setting_theme").performClick()
        rule.waitUntil(30_000) { rule.onAllNodesWithTagExists("theme_purple") }
        rule.onNodeWithTag("theme_purple").performScrollTo().performClick()
        rule.waitUntil(30_000) { Tokens.Background == paletteOf(AppTheme.PURPLE).background }
        shot("phone-settings")
        if (!screenshots) return
        for (theme in listOf(AppTheme.FROSTED_GLASS, AppTheme.TELETEXT, AppTheme.LIQUID_GLASS)) {
            runBlocking { graph.settings.update { it.withTheme(theme) } }
            rule.waitUntil(30_000) { Tokens.Background == paletteOf(theme).background }
            shot("phone-settings-${theme.name.lowercase()}")
        }
        for (theme in listOf(AppTheme.FROSTED_GLASS, AppTheme.TELETEXT, AppTheme.LIQUID_GLASS)) {
            runBlocking { graph.settings.update { it.withTheme(theme) } }
            for (tab in listOf("live", "guide")) {
                rule.onNodeWithTag("tab_$tab").performClick()
                shot("phone-$tab-${theme.name.lowercase()}")
            }
        }
    }
}
