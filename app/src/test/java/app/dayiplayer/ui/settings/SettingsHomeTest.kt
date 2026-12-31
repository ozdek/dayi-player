package app.dayiplayer.ui.settings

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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.data.OpenSubtitlesPrefs
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AccentColor
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.BackgroundKind
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.I18n
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.ThemeState
import app.dayiplayer.ui.theme.pageBackground
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * Settings with a remote and by touch: categories, pages, help and search. With SETTINGS_SHOTS set to a folder it also
 * saves pictures of the screens there.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SettingsHomeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val nav = Navigator(Screen.Settings)
    private val settings get() = runBlocking { graph.settings.settings.first() }

    @After
    fun tearDown() {
        SettingsPlace.open(Section.PLAYLISTS) // the first card has the focus again
        SettingsPlace.close()
        SettingsPlace.query = ""
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    private fun show(device: FormFactor = FormFactor.TV, language: String = "en", change: (AppSettings) -> AppSettings = { it }) {
        I18n.use(RuntimeEnvironment.getApplication(), language)
        runBlocking { graph.settings.update { change(it).copy(language = language) } }
        rule.setContent {
            // A TV has no touch mode: in it no card takes the focus.
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(settings)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { SettingsFrame(s, phone = device == FormFactor.PHONE) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = try { rule.waitTurning(5_000, what) } catch (e: Throwable) {
        val now = rule.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "?" } }
        throw AssertionError("focus is on $now, page ${SettingsPlace.page}, row ${SettingsPlace.row}, touch ${rule.activity.window.decorView.isInTouchMode}", e)
    }
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun search(words: String) { rule.runOnUiThread { SettingsPlace.query = words }; rule.waitForIdle() }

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
    fun aCardOpensItsPageAndBackReturnsToTheCard() {
        show()
        waitFor { focused("section_playlists") }
        press(Key.DirectionLeft)
        waitFor { focused("category_live") }
        assertTrue("only the open category's pages", exists("section_playlists") && !exists("section_audio"))
        press(Key.DirectionDown)
        waitFor { focused("category_playback") && exists("section_audio") }
        press(Key.DirectionRight)
        waitFor { focused("section_player") }
        press(Key.DirectionRight)
        waitFor { focused("section_audio") }
        press(Key.DirectionLeft, 2)
        waitFor { focused("category_playback") }
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        waitFor { focused("section_info_bar") }
        press(Key.DirectionLeft)
        waitFor { focused("category_playback") }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        waitFor { focused("section_audio") }
        press(Key.DirectionCenter)
        waitFor { focused("setting_audio_lang") }
        rule.onNodeWithTag("settings_help").assertIsDisplayed()
        back()
        waitFor { focused("section_audio") }
        assertTrue(exists("category_live"))
    }

    /** A page that holds two shows both, and its rows and their pickers work as before. */
    @Test
    fun aPageOfTwoKeepsBothHalves() {
        show()
        rule.runOnUiThread { SettingsPlace.open(Section.AUDIO, "setting_subs_all") }
        waitFor { focused("setting_subs_all") }
        assertTrue(exists("setting_audio_lang"))
        press(Key.DirectionCenter)
        waitFor { settings.subtitlesForAll }
        rule.onNodeWithTag("settings_help_value", useUnmergedTree = true).assertTextContains("Now: On")
    }

    /** Reddit (Cool_Preference4053, 7 Dec 2026): Left from a page's settings goes to the open page, not to one beside the row. */
    @Test
    fun leftAndUpFromTheRowsGoToTheOpenPagesPill() {
        show()
        rule.runOnUiThread { SettingsPlace.open(Section.AUDIO, "setting_subs_all") }
        waitFor { focused("setting_subs_all") }
        press(Key.DirectionDown, 3)
        press(Key.DirectionLeft)
        waitFor { focused("section_audio") }
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        waitFor { exists("setting_info_bar_layout") }
        assertTrue("the focus stays on the pills", focused("section_info_bar"))
        press(Key.DirectionDown)
        assertTrue(focused("setting_info_bar_layout"))
    }

    @Test
    fun openSubtitlesIsSetUpOnTheSubtitlesPage() {
        show(language = "tr")
        rule.runOnUiThread { SettingsPlace.open(Section.AUDIO, "setting_opensubtitles_guide") }
        waitFor { focused("setting_opensubtitles_guide") }
        shot("tv-subtitles")
        press(Key.DirectionCenter)
        waitFor { exists("opensubtitles_guide_text") }
        shot("tv-subtitles-guide")
        press(Key.DirectionDown)
        shot("tv-subtitles-down")
        rule.onNodeWithTag("setting_opensubtitles_password").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists("opensubtitles_dialog") }
        back()
        waitFor { !exists("opensubtitles_dialog") }
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun openSubtitlesIsSetUpOnAPhone() {
        show(FormFactor.PHONE, language = "tr") { it.copy(openSubtitles = OpenSubtitlesPrefs("k", "izleyici", "x")) }
        rule.runOnUiThread { SettingsPlace.open(Section.AUDIO) }
        rule.waitForIdle()
        rule.onNodeWithTag("setting_opensubtitles_guide").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists("opensubtitles_guide_text") }
        rule.onNodeWithTag("setting_opensubtitles_test").performScrollTo()
        shot("phone-opensubtitles")
    }

    @Test
    fun withTheAppsOwnKeyOnlyTheAccountIsAskedFor() {
        val before = app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey
        app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey = "app-key"
        try {
            show(language = "tr")
            rule.runOnUiThread { SettingsPlace.open(Section.AUDIO, "setting_opensubtitles_guide") }
            waitFor { focused("setting_opensubtitles_guide") }
            press(Key.DirectionCenter)
            waitFor { exists("opensubtitles_guide_text") }
            org.junit.Assert.assertFalse(exists("setting_opensubtitles_key"))
            org.junit.Assert.assertTrue(exists("setting_opensubtitles_user"))
            press(Key.DirectionDown)
            shot("tv-subtitles-app-key")
        } finally {
            app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey = before
        }
    }

    @Test
    fun aSearchResultOpensItsRow() {
        show()
        search("subtitle backgr")
        assertTrue(exists("result_setting_subtitle_background"))
        rule.onNodeWithTag("result_setting_subtitle_background").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { focused("setting_subtitle_background") }
        rule.onNodeWithText("Subtitles sent as pictures keep their own look.").assertIsDisplayed()
        back()
        waitFor { focused("result_setting_subtitle_background") }
        back()
        waitFor { exists("category_look") }
        search("qzxw")
        rule.onNodeWithTag("settings_no_results").assertIsDisplayed()
    }

    /** A list that takes the page's place (the languages) gives the focus back to its row. */
    @Test
    fun theFocusReturnsToARowThatOpenedAList() {
        show()
        rule.runOnUiThread { SettingsPlace.open(Section.GENERAL) }
        waitFor { focused("setting_language") }
        press(Key.DirectionCenter)
        waitFor { exists("language_dialog") }
        back()
        waitFor { focused("setting_language") }
    }

    /** The home page's sections: moved and turned off with a remote, the focus staying on the button. */
    @Test
    fun theHomeSectionsAreMovedAndTurnedOff() {
        show(language = "tr")
        nav.replaceAll(Screen.Settings)
        rule.runOnUiThread { SettingsPlace.open(Section.MENUS) }
        waitFor { exists("setting_home_sections") }
        rule.onNodeWithTag("setting_home_sections").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { nav.current == Screen.HomeSections }
    }

    private fun showSections(device: FormFactor, name: String) {
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        runBlocking {
            graph.settings.update {
                it.copy(language = "tr", menu = it.menu.copy(home = app.dayiplayer.data.HomeSections().add(app.dayiplayer.data.HomeList(7, "Hafta sonu"))))
            }
        }
        val start = settings
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(start)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) { HomeSectionsScreen() }
                }
            }
        }
        waitFor { exists("home_section_continue") }
        shot("$name-sections")
        rule.onNodeWithTag("home_down_continue").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.onNodeWithTag("home_down_continue").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { settings.menu.home.ids().take(2) == listOf("favorites", "continue") }
        if (device == FormFactor.TV) waitFor { focused("home_down_continue") }
        rule.onNodeWithTag("home_section_favorites").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { !settings.menu.home.isOn("favorites") }
        rule.onNodeWithTag("home_remove_list:7").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { settings.menu.home.lists.isEmpty() }
        rule.onNodeWithTag("home_list_field").performScrollTo()
        shot("$name-sections-end")
    }

    @Test
    fun theSectionsPageOnATv() = showSections(FormFactor.TV, "tv")

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun theSectionsPageOnAPhone() = showSections(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun theSectionsPageOnATablet() = showSections(FormFactor.TABLET, "tablet")

    /** The TV guide is hidden from the menus with the other sections; the guide screen itself stays on. */
    @Test
    fun theTvGuideIsAmongTheMenuSwitches() {
        show(language = "tr")
        rule.runOnUiThread { SettingsPlace.open(Section.MENUS) }
        waitFor { exists("setting_show_guide") }
        rule.onNodeWithTag("setting_show_guide").performSemanticsAction(SemanticsActions.RequestFocus)
        waitFor { focused("setting_show_guide") }
        press(Key.DirectionCenter)
        waitFor { !settings.menu.guide }
        assertTrue(settings.guideScreen)
        shot("tv-menus-guide-off")
    }

    @Test
    fun everyPageOpensOnATv() {
        show(language = "tr")
        Section.entries.forEach { s ->
            rule.runOnUiThread { SettingsPlace.open(s) }
            waitFor { rule.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty() && exists("settings_help") }
            shot("tv-page-${s.tag}")
            rule.runOnUiThread { SettingsPlace.close() }
            rule.waitForIdle()
        }
        shot("tv-home")
        search("saat")
        shot("tv-search")
    }

    /** The network folder's rows come with its switch; each is typed in a dialog, and the password never shows. */
    @Test
    fun theNetworkFolderIsSetWithARemote() {
        show(language = "tr")
        rule.runOnUiThread { SettingsPlace.open(Section.ARCHIVE, "setting_nas") }
        waitFor { focused("setting_nas") }
        assertTrue(!exists("setting_nas_host"))
        press(Key.DirectionCenter)
        waitFor { settings.nas.nasEnabled && exists("setting_nas_host") }
        press(Key.DirectionDown, 6)
        assertTrue(focused("setting_nas_test"))
        press(Key.DirectionCenter)
        rule.onNodeWithText("Önce sunucuyu ve paylaşılan klasörü ayarlayın.").assertExists()
        press(Key.DirectionUp)
        assertTrue(focused("setting_nas_password"))
        press(Key.DirectionCenter)
        waitFor { exists("setting_nas_dialog") }
        shot("tv-network-folder-behind")
        rule.onNodeWithText("İptal").performClick()
        waitFor { focused("setting_nas_password") }
        runBlocking { graph.settings.update { it.copy(nas = it.nas.copy(nasHost = "nas.local", nasShare = "Kayıtlar", nasFolder = "TV", nasUser = "viewer", nasPass = "hidden-1")) } }
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("hidden-1", substring = true)).fetchSemanticsNodes().isEmpty())
        shot("tv-network-folder")
    }

    /** A cloud backup's code shows while the server has it; another device's is typed in a dialog, and asked about first. */
    @Test
    fun aCloudBackupShowsItsCodeAndTakesAnother() {
        show(language = "tr") { it.copy(cloudBackupCode = "ABCDEFGHJKMN", cloudBackupUntil = System.currentTimeMillis() + 3_600_000) }
        rule.runOnUiThread { SettingsPlace.open(Section.SYNC, "backup_now") }
        waitFor { focused("backup_now") }
        rule.onNodeWithTag("backup_cloud_code").assertTextContains("ABCD-EFGH-JKMN")
        press(Key.DirectionDown, 4)
        assertTrue(focused("backup_code"))
        shot("tv-cloud-backup")
        press(Key.DirectionCenter)
        waitFor { exists("restore_code_dialog") }
        rule.onNodeWithTag("restore_code_go").performClick()
        assertTrue("nothing typed yet", exists("restore_code_dialog"))
        rule.runOnUiThread { runBlocking { graph.settings.update { it.copy(cloudBackupUntil = System.currentTimeMillis() - 1) } } }
        waitFor { !exists("backup_cloud_code") }
    }

    @Test
    fun theThemesKeepTheirLook() {
        show(language = "tr")
        for (theme in listOf(AppTheme.FROSTED_GLASS, AppTheme.TELETEXT, AppTheme.LIQUID_GLASS, AppTheme.BURGUNDY)) {
            runBlocking { graph.settings.update { it.withTheme(theme) } }
            rule.waitForIdle()
            shot("tv-home-${theme.name.lowercase()}")
            rule.runOnUiThread { SettingsPlace.open(Section.AUDIO, "setting_subs_all") }
            waitFor { focused("setting_subs_all") }
            shot("tv-page-${theme.name.lowercase()}")
            rule.runOnUiThread { SettingsPlace.close() }
        }
    }

    /** The viewer's own background shows behind every theme; what a phone sends is put there at once. */
    @Test
    fun aBackgroundOfTheViewersOwn() {
        show(language = "tr") { it.withTheme(AppTheme.LIQUID_GLASS) }
        rule.runOnUiThread { SettingsPlace.open(Section.THEME, "setting_background") }
        waitFor { focused("setting_background") }
        shot("background-theme")
        press(Key.DirectionDown)
        assertTrue("down goes to the pictures", BackgroundKind.entries.any { focused("background_${it.name.lowercase()}") })
        rule.onNodeWithTag("background_colour").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { settings.backgroundKind == BackgroundKind.COLOUR && exists("setting_background_style") }
        val context = RuntimeEnvironment.getApplication()
        fun sent(vararg fields: Pair<String, String>) = runBlocking { useSentBackground(context, graph, mapOf(*fields)) }
        assertTrue(sent("colour" to "#2f7a4f"))
        assertEquals(0xFF2F7A4F.toInt(), settings.backgroundColour)
        rule.waitForIdle()
        shot("background-colour-glass")
        assertTrue("not a colour", !sent("colour" to "red"))
        assertTrue("not a photo", !sent("photo" to "data:image/jpeg;base64,aGVsbG8="))
        assertEquals("a bad photo changes nothing", BackgroundKind.COLOUR, settings.backgroundKind)
        val photo = System.getenv("SETTINGS_PHOTO")?.let { File(it).readBytes() } ?: java.io.ByteArrayOutputStream().also { out ->
            android.graphics.Bitmap.createBitmap(640, 360, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFDD8844.toInt()) }.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
        }.toByteArray()
        assertTrue(sent("photo" to "data:image/jpeg;base64," + android.util.Base64.encodeToString(photo, android.util.Base64.NO_WRAP)))
        waitFor { settings.backgroundKind == BackgroundKind.PHOTO && ThemeState.palette.backdrop?.picture != null && exists("setting_background_blur") }
        for (theme in listOf(AppTheme.LIQUID_GLASS, AppTheme.FROSTED_GLASS, AppTheme.DARK, AppTheme.TELETEXT)) {
            runBlocking { graph.settings.update { it.withTheme(theme) } }
            rule.waitForIdle()
            Thread.sleep(300); rule.waitForIdle()
            shot("background-photo-${theme.name.lowercase()}")
        }
        runBlocking { graph.settings.update { it.withTheme(AppTheme.LIQUID_GLASS).copy(backgroundBlur = 2, backgroundPlacement = app.dayiplayer.data.BackgroundPlacement.WHOLE) } }
        Thread.sleep(500); rule.waitForIdle()
        rule.runOnUiThread { SettingsPlace.close() }
        rule.waitForIdle()
        shot("background-photo-home-blurred")
        rule.runOnUiThread { SettingsPlace.open(Section.THEME) }
        waitFor { exists("setting_background_remove") }
        rule.onNodeWithTag("setting_background_remove").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { settings.backgroundKind == BackgroundKind.THEME && settings.backgroundPhoto == 0L }
        assertTrue(!exists("setting_background_remove"))
    }

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun aPhoneShowsTilesAndKeepsTheHelpInTheRows() {
        show(FormFactor.PHONE, "tr")
        shot("phone-home")
        rule.onNodeWithTag("section_audio").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists("setting_subs_all") }
        shot("phone-subtitles")
        assertTrue("no help panel", !exists("settings_help"))
        rule.onNodeWithTag("settings_back").performClick()
        waitFor { exists("section_audio") }
        search("altyazi arka")
        shot("phone-search")
        rule.onNodeWithTag("result_setting_subtitle_background").performClick()
        waitFor { exists("setting_subtitle_background") }
        rule.onNodeWithTag("setting_subtitle_background").assertIsDisplayed()
        shot("phone-found")
        back(); back()
        waitFor { exists("section_theme") }
        Section.entries.forEach { s ->
            rule.runOnUiThread { SettingsPlace.open(s) }
            rule.waitForIdle()
            assertEquals(s, SettingsPlace.page)
            shot("phone-page-${s.tag}")
            rule.runOnUiThread { SettingsPlace.close() }
        }
    }

    /** A tablet has no focus to explain: the rows keep their help lines, and a sideways phone gets three columns. */
    @Test
    @Config(qualifiers = "w800dp-h400dp-land-xhdpi")
    fun aWideTouchScreenShowsColumnsAndHelpInTheRows() {
        show(FormFactor.TABLET, "tr")
        shot("wide-home")
        rule.onNodeWithTag("category_playback").performSemanticsAction(SemanticsActions.OnClick)
        rule.onNodeWithTag("section_audio").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists("setting_subs_all") }
        assertTrue(!exists("settings_help"))
        shot("wide-subtitles")
    }

    @Test
    fun withTheAppsOwnKeyTheApiKeysPageLeavesOpenSubtitlesOut() {
        val before = app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey
        app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey = "app-key"
        try {
            show(FormFactor.TV, language = "tr")
            rule.runOnUiThread { SettingsPlace.open(Section.API_KEYS) }
            waitFor { exists("apikeys_guide") }
            assertTrue(exists("apikeys_omdb"))
            org.junit.Assert.assertFalse(exists("apikeys_opensubtitles"))
            org.junit.Assert.assertFalse("OpenSubtitles" in Section.API_KEYS.hint)
            org.junit.Assert.assertTrue(searchSettings("opensubtitles", true).none { it.section == Section.API_KEYS })
            rule.waitForIdle()
            shot("tv-apikeys-app-key")
        } finally {
            app.dayiplayer.data.MetaEndpoints.openSubtitlesAppKey = before
        }
    }

    /** Simkl sits at the end of the API keys page, with Dayı Player's own client ID unless the viewer enters one. */
    private fun trackerRows(device: FormFactor, name: String) {
        show(device, "tr")
        rule.runOnUiThread { SettingsPlace.open(Section.API_KEYS) }
        waitFor { exists("apikeys_guide") }
        rule.onNodeWithTag("setting_simkl_client_id").performScrollTo().assertIsDisplayed()
        rule.waitForIdle()
        shot("$name-trackers")
        rule.onNodeWithTag("setting_simkl_client_id").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists("tracker_client_id_dialog") }
        shot("$name-simkl-client-id")
        back()
        waitFor { !exists("tracker_client_id_dialog") }
        assertTrue("connected rows only once connected", !exists("setting_simkl_disconnect"))
    }

    @Test
    fun trackersOnATv() = trackerRows(FormFactor.TV, "tv")

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun trackersOnAPhone() = trackerRows(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun trackersOnATablet() = trackerRows(FormFactor.TABLET, "tablet")

    /** The accent colour is picked from a list with a sample of each colour. */
    private fun accentList(device: FormFactor, name: String) {
        show(device, "tr") { it.copy(accent = AccentColor.THEME) }
        rule.runOnUiThread { SettingsPlace.open(Section.THEME, "setting_accent") }
        waitFor { exists("setting_accent") }
        if (device == FormFactor.TV) { waitFor { focused("setting_accent") }; press(Key.DirectionCenter) }
        else rule.onNodeWithTag("setting_accent").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { exists("accent_dialog") }
        shot("$name-accent-list")
        rule.onNodeWithTag("choice_Temanın rengi").assertIsDisplayed()
        if (device == FormFactor.TV) {
            waitFor { focused("choice_Temanın rengi") }
            // The list is a window of its own, so the keys go to what is focused in it.
            rule.onNodeWithTag("choice_Temanın rengi").performKeyInput { pressKey(Key.DirectionDown) }
            waitFor { focused("choice_Beyaz") }
            rule.onNodeWithTag("choice_Beyaz").performKeyInput { pressKey(Key.DirectionCenter) }
        } else rule.onNodeWithTag("choice_Beyaz").performSemanticsAction(SemanticsActions.OnClick)
        waitFor { !exists("accent_dialog") && settings.accent == AccentColor.WHITE }
        if (device == FormFactor.TV) waitFor { focused("setting_accent") }
        shot("$name-accent-white")
    }

    @Test
    fun accentListOnATv() = accentList(FormFactor.TV, "tv")

    @Test
    @Config(qualifiers = "w400dp-h860dp-port-xhdpi")
    fun accentListOnAPhone() = accentList(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w800dp-h1200dp-port-xhdpi")
    fun accentListOnATablet() = accentList(FormFactor.TABLET, "tablet")
}
