package app.dayiplayer.ui.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.AppTheme
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.InfoBarElement
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.LayoutSpot
import app.dayiplayer.data.put
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.EpgChannelEntity
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.ProgrammeEntity
import app.dayiplayer.data.chosenBar
import app.dayiplayer.player.SeekInfo
import app.dayiplayer.ui.AppRoot
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.forcedFormFactor
import app.dayiplayer.ui.phone.Rotation
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What opens over a live channel: the short bar, "More" and the sound panel, in the whole app and on each device. */
@OptIn(ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LivePlayerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>(StandardTestDispatcher())

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }

    @After
    fun tearDown() {
        forcedFormFactor = null
        Rotation.fullscreen(rule.activity, on = false)
        Rotation.release()
        Rotation.uprightFullscreen.value = false
    }

    /** Dayi Player started on a channel with a guide and an archive. */
    private fun start(device: FormFactor, change: (AppSettings) -> AppSettings = { it }) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        runBlocking(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val list = graph.db.playlists().insert(PlaylistEntity(name = "Test", type = PlaylistType.M3U_URL, url = "u", lastSyncAt = now))
            val guide = graph.db.epg().insertSource(EpgSourceEntity(url = "g", name = "Guide", origin = EpgOrigin.MANUAL))
            graph.db.channels().insertAll(
                (1..3).map {
                    ChannelEntity(
                        playlistId = list, stableKey = "c$it", number = it, name = "Test Channel $it", groupName = "General", logoUrl = null, streamUrl = "http://127.0.0.1:9/live/$it.ts", tvgId = "c$it", tvgName = null,
                        userAgent = null, referrer = null, epgRef = "$guide:c$it", logoFallback = null, catchupType = "shift", catchupDays = 3, sortIndex = it, syncStamp = 1,
                    )
                },
            )
            // The start matches the channels to the guide again.
            graph.db.epg().insertChannels((1..3).map { EpgChannelEntity(guide, "c$it", "Test Channel $it", null) })
            graph.db.epg().insertProgrammes(
                (1..3).flatMap { c ->
                    listOf("Morning Magazine" to -90L, "Evening News" to -30L, "The Long Road" to 30L).map { (title, from) ->
                        ProgrammeEntity(sourceId = guide, epgRef = "$guide:c$c", startMs = now + from * 60_000, stopMs = now + (from + 60) * 60_000, title = title, generation = 0)
                    }
                },
            )
            graph.settings.update { s -> change(s.copy(activePlaylistId = list, seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME)) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            val input = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { input.requestInputMode(InputMode.Keyboard) }
            CompositionLocalProvider(LocalGraph provides graph) { DayiPlayerTheme(s) { AppRoot() } }
        }
        waitFor("the start") { exists("player_screen") || exists("guide_screen") || exists("phone_home") }
        if (exists("phone_home")) return
        // A TV and a tablet start on the guide.
        if (!exists("player_screen")) rule.runOnUiThread { runBlocking { graph.openScreen.emit(Screen.Player) } }
        waitFor("the video") { exists("player_screen") && graph.player.current.value != null }
    }

    private fun nodes(tag: String, unmerged: Boolean = false) = rule.onAllNodesWithTag(tag, useUnmergedTree = unmerged).fetchSemanticsNodes()
    private fun exists(tag: String) = nodes(tag).isNotEmpty()
    private fun focused(tag: String) = nodes(tag).any { it.config.getOrElse(SemanticsProperties.Focused) { false } }
    private fun waitFor(what: String, check: () -> Boolean) = try {
        // Saves resume on the main thread, which is this one: it is idled on every look, not only after the press.
        rule.waitTurning(8_000) { rule.waitForIdle(); check() }
    } catch (e: Throwable) {
        shot("failed")
        throw AssertionError("waited for $what", e)
    }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun tags(vararg tags: String) = tags.filter(::exists)

    private fun shot(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File(folder, "player-$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Elements placed around the screen stand there, away from the bar. */
    private fun aroundTheScreen(s: AppSettings): AppSettings {
        val items = s.infoBar.layout()
            .put(InfoBarElement.NAME, LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.LEFT))
            .put(InfoBarElement.CLOCK, LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.RIGHT))
            .put(InfoBarElement.NOW, LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.MIDDLE))
            .put(InfoBarElement.LOGO, LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT))
            .put(InfoBarElement.NEXT, LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.RIGHT))
        return s.copy(infoBar = s.infoBar.copy(items = items))
    }

    private fun checkTheZones(name: String) {
        waitFor("the zones") { exists("zone_top") && exists("zone_left") && exists("zone_right") }
        rule.waitForIdle()
        shot(name)
        val top = nodes("zone_top").first().boundsInRoot
        val bar = nodes("infobar_fields").first().boundsInRoot
        assertTrue("the top zones stay above the bar: $top $bar", top.bottom <= bar.top)
    }

    @Test
    fun theZonesAroundTheScreenOnATv() {
        start(FormFactor.TV, ::aroundTheScreen)
        openWithTheRemote()
        checkTheZones("zones-tv")
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun theZonesAroundTheScreenOnAPhone() {
        start(FormFactor.PHONE, ::aroundTheScreen)
        if (!exists("options_panel")) rule.onNodeWithTag("player_screen").performClick()
        waitFor("the controls") { exists("options_panel") }
        checkTheZones("zones-phone")
    }

    private fun openWithTheRemote() {
        if (!exists("options_panel")) press(Key.Menu)
        waitFor("the bar") { exists("options_panel") && focused("option_playpause") }
    }

    @Test
    fun theShortBarOnATv() {
        start(FormFactor.TV)
        openWithTheRemote()
        waitFor("the programme") { exists("option_from_start") }
        shot("tv")
        assertTrue("More is in the bar", exists("option_more"))
        assertFalse("the guide is behind More", exists("option_guide"))
        var steps = 0
        while (!focused("option_more") && steps++ < 10) press(Key.DirectionRight)
        assertTrue("reached with the remote", focused("option_more"))
        assertTrue("within $BAR_SLOTS presses: $steps", steps <= BAR_SLOTS)

        press(Key.DirectionCenter)
        waitFor("More") { exists("more_panel") }
        waitFor("a focused option") { rule.onAllNodesWithTag("option_guide").fetchSemanticsNodes().isNotEmpty() }
        shot("tv-more")
        assertEquals(listOf("option_channels", "option_settings", "option_sleep"), tags("option_channels", "option_settings", "option_sleep"))
        back()
        waitFor("the bar again, on More") { !exists("more_panel") && focused("option_more") }
        back()
        waitFor("only the video") { !exists("options_panel") }
    }

    @Test
    fun theSoundPanelOnATv() {
        start(FormFactor.TV)
        openWithTheRemote()
        var steps = 0
        while (!focused("option_sound") && steps++ < 10) press(Key.DirectionRight)
        press(Key.DirectionCenter)
        waitFor("the sound panel") { exists("sound_panel") }
        rule.waitForIdle()
        shot("tv-sound")
        back()
        waitFor("the bar again, on the sound") { !exists("sound_panel") && focused("option_sound") }
    }

    /** An option chosen under More gives the focus back there. */
    @Test
    fun anOptionUnderMoreComesBackToMore() {
        start(FormFactor.TV)
        openWithTheRemote()
        var steps = 0
        while (!focused("option_more") && steps++ < 10) press(Key.DirectionRight)
        press(Key.DirectionCenter)
        waitFor("More") { exists("option_display") }
        rule.onNodeWithTag("option_display").performClick()
        waitFor("the picture's choices") { !exists("more_panel") }
        back()
        waitFor("More again") { focused("option_display") }
    }

    /** Left goes in (video, channels, groups), Back steps one out; a further Left in the groups does nothing. */
    @Test
    fun leftGoesInAndBackStepsOutOnATv() {
        start(FormFactor.TV)
        press(Key.DirectionLeft)
        fun focusIn(tag: String) = rule.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        waitFor("the channel list") { focusIn("channel_panel") && !exists("categories_rail") }
        press(Key.DirectionLeft)
        waitFor("the groups") { focusIn("categories_rail") }
        press(Key.DirectionLeft)
        assertTrue("still in the groups", exists("categories_rail"))
        assertFalse("not the guide", exists("guide_screen"))
        back()
        waitFor("the channel list again") { exists("channel_panel") && !exists("categories_rail") }
        back()
        waitFor("only the video") { !exists("channel_panel") && !exists("categories_rail") && exists("player_screen") }
        assertFalse(exists("guide_screen"))
    }

    @Test
    fun theArchiveOnATv() {
        start(FormFactor.TV)
        val now = System.currentTimeMillis()
        rule.runOnUiThread {
            graph.player.playCatchup(graph.player.current.value!!, runBlocking(Dispatchers.IO) { graph.db.playlists().get(graph.player.current.value!!.playlistId) }, "Morning Magazine", now - 90 * 60_000, now - 30 * 60_000)
        }
        waitFor("the archive") { graph.player.catchup.value != null }
        rule.waitForIdle()
        if (!exists("options_panel")) press(Key.Menu)
        waitFor("the way back to live") { exists("option_live") }
        shot("tv-archive")
    }

    /** The viewer's own order decides what the bar holds; what they hid is nowhere. */
    @Test
    fun theViewersOwnCardsOnATv() {
        start(FormFactor.TV) { it.copy(optionCards = listOf("option_playpause", "option_sleep", "option_settings") + (it.optionCards - setOf("option_playpause", "option_sleep", "option_settings")), hiddenOptionCards = setOf("option_multiview")) }
        openWithTheRemote()
        assertEquals(listOf("option_sleep", "option_settings"), tags("option_sleep", "option_settings", "option_multiview"))
    }

    @Test
    fun teletextOnATv() {
        start(FormFactor.TV) { it.copy(theme = AppTheme.TELETEXT) }
        openWithTheRemote()
        shot("tv-teletext")
    }

    /** The programmes beside the channel list under a finger: › shows a channel's without tuning, an aired one plays from the archive. */
    private fun programmesByTouch(device: FormFactor, name: String, preview: Boolean) {
        start(device) { it.copy(listPreview = preview) }
        if (!exists("options_panel")) rule.onNodeWithTag("player_screen").performClick()
        waitFor("the controls") { exists("options_panel") }
        rule.onNodeWithTag("option_channels").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("the list and its programmes") { exists("channel_panel") && exists("channel_programme_archive") }
        val tuned = graph.player.current.value!!.stableKey
        val second = nodes("phone_channel_programmes", unmerged = true).indices.sortedBy { nodes("phone_channel_programmes", unmerged = true)[it].boundsInRoot.top }[1]
        rule.onAllNodesWithTag("phone_channel_programmes", useUnmergedTree = true)[second].performClick()
        rule.mainClock.advanceTimeBy(1_000)
        waitFor("that channel's programmes") { exists("channel_programme_archive") }
        rule.waitForIdle()
        shot(name)
        assertEquals("› doesn't switch the channel", tuned, graph.player.current.value!!.stableKey)
        val screen = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val column = nodes("channel_programmes").single().boundsInRoot
        assertTrue("the programmes are on the screen: $column $screen", column.right <= screen.right && column.width > 0f)
        if (preview) {
            val about = nodes("channel_programme_about_wide").firstOrNull()?.boundsInRoot
            if (about != null) assertTrue("the description is beside them: $column $about", column.right <= about.left)
        }
        rule.onNodeWithTag("channel_programme_archive").performClick()
        waitFor("the archive of the picked channel") { graph.player.catchup.value != null && graph.player.current.value?.stableKey == "c2" }
    }

    @Test
    @Config(qualifiers = "w832dp-h384dp-land-xxhdpi")
    fun programmesBesideTheListOnAPhone() = programmesByTouch(FormFactor.PHONE, "phone-programmes", preview = true)

    @Test
    @Config(qualifiers = "w832dp-h384dp-land-xxhdpi")
    fun programmesBesideTheListOnAPhoneWithoutTheWindow() = programmesByTouch(FormFactor.PHONE, "phone-programmes-full", preview = false)

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    fun programmesBesideTheListOnASmallPhone() = programmesByTouch(FormFactor.PHONE, "phone-programmes-small", preview = true)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun programmesBesideTheListOnATablet() = programmesByTouch(FormFactor.TABLET, "tablet-programmes", preview = true)

    @Test
    @Config(qualifiers = "w384dp-h832dp-port-xxhdpi")
    fun noProgrammesBesideTheListOnAnUprightPhone() {
        app.dayiplayer.ui.phone.Rotation.uprightFullscreen.value = true
        try {
            start(FormFactor.PHONE)
            if (!exists("options_panel")) rule.onNodeWithTag("player_screen").performClick()
            waitFor("the controls") { exists("options_panel") }
            rule.onNodeWithTag("option_channels").performSemanticsAction(SemanticsActions.OnClick)
            waitFor("the list") { exists("channel_panel") }
            rule.waitForIdle()
            shot("phone-upright-list")
            assertTrue("no squeezed column", !exists("channel_programmes"))
        } finally {
            app.dayiplayer.ui.phone.Rotation.uprightFullscreen.value = false
        }
    }

    @Test
    @Config(qualifiers = "w384dp-h832dp-port-xxhdpi")
    fun programmesBelowTheVideoOnAnUprightPhone() {
        start(FormFactor.PHONE)
        waitFor("the list") { exists("phone_channel_programmes") }
        val second = nodes("phone_channel_programmes", unmerged = true).indices.sortedBy { nodes("phone_channel_programmes", unmerged = true)[it].boundsInRoot.top }[1]
        rule.onAllNodesWithTag("phone_channel_programmes", useUnmergedTree = true)[second].performClick()
        rule.mainClock.advanceTimeBy(1_000)
        waitFor("that channel's programmes") { rule.onAllNodes(androidx.compose.ui.test.hasText("Morning Magazine")).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        shot("phone-upright-programmes")
        rule.onNode(androidx.compose.ui.test.hasText("Morning Magazine")).performClick()
        waitFor("its card") { exists("phone_programme_sheet") }
        rule.waitForIdle()
        shot("phone-upright-card")
        rule.onNode(androidx.compose.ui.test.hasText("Watch") and androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag("phone_programme_sheet"))).performSemanticsAction(SemanticsActions.OnClick)
        waitFor("the archive of the picked channel") { graph.player.catchup.value != null && graph.player.current.value?.stableKey == "c2" }
    }

    private fun byTouch(device: FormFactor, name: String) {
        start(device)
        if (!exists("options_panel")) rule.onNodeWithTag("player_screen").performClick()
        waitFor("the controls") { exists("options_panel") }
        waitFor("the programme") { exists("option_from_start") }
        rule.waitForIdle()
        shot(name)
        assertEquals(listOf("touch_back", "option_playpause", "option_channels"), tags("touch_back", "option_playpause", "option_channels"))
        assertEquals("play is there once", 1, nodes("option_playpause").size)
        rule.onNodeWithTag("option_more").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("More") { exists("more_panel") }
        rule.waitForIdle()
        shot("$name-more")
        assertTrue(exists("option_guide"))
        back()
        waitFor("the controls again") { exists("options_panel") && !exists("more_panel") }
        rule.onNodeWithTag("option_sound").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("the sound panel") { exists("sound_panel") }
        rule.waitForIdle()
        shot("$name-sound")
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun aPhoneHeldSideways() = byTouch(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTablet() = byTouch(FormFactor.TABLET, "tablet")

    private fun focusOn(tag: String) {
        var steps = 0
        while (!focused(tag) && steps++ < 12) press(Key.DirectionRight)
        assertTrue("$tag reached", focused(tag))
    }

    /** OK held down, as on a remote. */
    private fun holdOk() {
        rule.onRoot().performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(1_200); keyUp(Key.DirectionCenter) }
        rule.waitForIdle()
    }

    private fun saved() = runBlocking { graph.settings.settings.first() }
    /** The menu closes once the choice is saved. */
    private fun choose(label: String) {
        rule.onNodeWithTag("choice_$label").performClick()
        waitFor("$label taken") { !exists("choice_$label") }
    }

    @Test
    fun aHeldCardMovesToMoreAndBackOnATv() {
        start(FormFactor.TV)
        openWithTheRemote()
        focusOn("option_sound")
        holdOk()
        waitFor("the card's menu") { exists("button_menu") }
        assertFalse("holding does not press", exists("sound_panel"))
        shot("tv-hold")
        choose("Move to More")
        waitFor("the bar without it") { exists("options_panel") && !exists("button_menu") && !exists("option_sound") }
        focusOn("option_more")
        press(Key.DirectionCenter)
        waitFor("More") { exists("more_panel") && exists("option_sound") }
        rule.onNodeWithTag("option_sound").performSemanticsAction(SemanticsActions.OnLongClick)
        waitFor("its menu") { exists("button_menu") }
        shot("tv-more-hold")
        choose("Add to the bar")
        if (exists("button_replace")) {
            shot("tv-replace")
            choose("Cancel")
        }
        waitFor("back under More or in the bar") { !exists("button_menu") && !exists("button_replace") }
        waitFor("back in the bar") { "option_sound" in (saved().chosenBar() ?: emptySet()) }
    }

    private fun openTheButtonsScreen() {
        rule.runOnUiThread { runBlocking { graph.openScreen.emit(Screen.OptionCards) } }
        waitFor("the screen") { exists("option_cards") && exists("button_option_sound") }
        rule.waitForIdle()
    }

    @Test
    fun theButtonsScreenOnATv() {
        start(FormFactor.TV)
        openTheButtonsScreen()
        shot("tv-buttons")
        rule.onNodeWithTag("button_option_sound").performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        waitFor("saved under More") { "option_sound" !in (saved().chosenBar() ?: setOf("option_sound")) }
        assertFalse("option_sound" in saved().hiddenOptionCards)
        shot("tv-buttons-moved")
        rule.onNodeWithTag("cards_reset").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        waitFor("as before") { saved().chosenBar() == null }
    }

    private fun buttonsByTouch(device: FormFactor, name: String) {
        start(device)
        openTheButtonsScreen()
        shot("$name-buttons")
        rule.onNodeWithTag("button_option_sound").performSemanticsAction(SemanticsActions.OnClick)
        waitFor("the menu") { exists("button_menu") }
        choose("Hide")
        waitFor("saved as hidden") { "option_sound" in saved().hiddenOptionCards }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun theButtonsScreenOnAPhone() = buttonsByTouch(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun theButtonsScreenOnATablet() = buttonsByTouch(FormFactor.TABLET, "tablet")

    /** A finger holds a button and carries it to "Hidden". */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aDraggedButtonOnATablet() {
        start(FormFactor.TABLET)
        openTheButtonsScreen()
        val from = rule.onNodeWithTag("button_option_record").fetchSemanticsNode().boundsInRoot
        val to = rule.onNodeWithTag("buttons_section_2").fetchSemanticsNode().boundsInRoot.center - from.topLeft
        rule.onNodeWithTag("button_option_record").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveTo(to)
            up()
        }
        rule.waitForIdle()
        waitFor("saved as hidden") { "option_record" in saved().hiddenOptionCards }
        assertFalse("a drag is not a tap", exists("button_menu"))
    }

    private fun holdByTouch(device: FormFactor, name: String) {
        start(device)
        if (!exists("options_panel")) rule.onNodeWithTag("player_screen").performClick()
        waitFor("the controls") { exists("options_panel") && exists("option_sound") }
        rule.onNodeWithTag("option_sound").performSemanticsAction(SemanticsActions.OnLongClick)
        waitFor("the card's menu") { exists("button_menu") }
        rule.waitForIdle()
        shot("$name-hold")
        choose("Move to More")
        waitFor("moved") { "option_sound" !in (saved().chosenBar() ?: setOf("option_sound")) }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun aHeldCardOnAPhone() = holdByTouch(FormFactor.PHONE, "phone")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aHeldCardOnATablet() = holdByTouch(FormFactor.TABLET, "tablet")

    private fun items(vararg tags: String) = tags.map { OptionItem(it, it, null) {} }
    private fun Pair<List<OptionItem>, List<OptionItem>>.tags() = first.map { it.tag } to second.map { it.tag }

    @Test
    fun backToLiveIsAlwaysInTheBarAndTheLastChannelsNever() {
        val (bar, more) = splitOptions(items("option_playpause", "option_recent_1", "option_sound", "option_record", "option_live"), slots = 3).tags()
        assertEquals(listOf("option_playpause", "option_sound", "option_live"), bar)
        assertEquals(listOf("option_recent_1", "option_record"), more)
    }

    /** Every option is somewhere: an upright phone has the favourite in its bar, the others at the top. */
    @Test
    fun noOptionIsLostOnATouchScreen() {
        val all = items("option_playpause", "option_favorite", "option_pip", "option_channels", "option_sound")
        assertEquals(listOf("option_sound") to emptyList<String>(), splitTouchOptions(all, pills = true, wide = true).tags())
        assertEquals(listOf("option_favorite", "option_sound") to emptyList<String>(), splitTouchOptions(all, pills = true, wide = false).tags())
    }

    @Test
    fun everyOptionHasItsGroupUnderMore() {
        val groups = moreGroups(items("option_guide", "option_sleep", "option_zoom", "option_favorite", "option_recent_1"))
        assertEquals(listOf("Channel", "Picture", "Time", "Go to"), groups.map { it.first })
        assertEquals(5, groups.sumOf { it.second.size })
    }

    @Test
    fun howFarBehindLiveThePictureIs() {
        val now = 1_800_000_000_000L
        val min = 60_000L
        assertTrue(liveState(null, null, now).live)
        assertTrue(liveState(SeekInfo(60 * min, 60 * min, live = true), null, now).live)
        assertEquals(LiveState(behindMin = 5), liveState(SeekInfo(55 * min, 60 * min, live = true, rewound = true), null, now))
        assertEquals(LiveState(archive = true, behindMin = 40), liveState(SeekInfo(10 * min, 60 * min, live = false), now - 50 * min, now))
        assertEquals(LiveState(archive = true), liveState(SeekInfo(0, 60 * min, live = false), now - 24 * 60 * min, now))
        assertEquals(LiveState(archive = true), liveState(null, now - 50 * min, now))
    }

    /** Back pressed again and again from live TV: video, guide, groups, then the home page with the focus on its tab. */
    @Test
    fun backFromLiveTvEndsOnTheHomePage() {
        start(FormFactor.TV) { it.copy(startFullscreen = true) }
        // The banner closes first when it is up, and a slow machine can bring it up again in between: press until the guide is there.
        repeat(5) {
            if (!exists("guide_screen")) {
                back()
                runCatching { rule.waitTurning(2_000) { rule.waitForIdle(); exists("guide_screen") } }
            }
        }
        waitFor("guide_screen") { exists("guide_screen") }
        back() // the groups
        waitFor("the groups") { exists("group_All channels") }
        back()
        waitFor("tab_home") { exists("tab_home") }
        rule.waitTurning(5_000) { focused("tab_home") }
        assertTrue(!exists("guide_screen"))
        back()
        waitFor("home_exit") { exists("home_exit") }
    }
}
