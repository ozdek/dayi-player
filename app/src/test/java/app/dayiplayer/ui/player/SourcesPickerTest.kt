package app.dayiplayer.ui.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import app.dayiplayer.AppGraph
import app.dayiplayer.data.PlaylistChannel
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sources: another playlist's channel linked by hand and taken out again, with a remote and by touch. With SETTINGS_SHOTS set to a folder it also saves pictures there. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SourcesPickerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private lateinit var own: ChannelEntity
    private lateinit var other: ChannelEntity
    private lateinit var locked: ChannelEntity
    private var closed = false

    @Before
    fun setUp() = runBlocking {
        val home = playlist("Home")
        val second = playlist("Second")
        own = channel(home, "News One")
        channel(second, "News One (Raw)")
        other = channel(second, "World News 1")
        locked = channel(second, "World News 2")
    }

    private suspend fun playlist(name: String) = graph.db.playlists().insert(PlaylistEntity(name = name, type = PlaylistType.M3U_URL, url = "http://$name"))
    private suspend fun channel(pid: Long, name: String): ChannelEntity {
        graph.db.channels().insertAll(
            listOf(
                ChannelEntity(
                    playlistId = pid, stableKey = name, number = 1, name = name, groupName = "News", logoUrl = null, streamUrl = "s", tvgId = null, tvgName = null,
                    userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null, sortIndex = 1, syncStamp = 1,
                ),
            ),
        )
        return graph.db.channels().byKey(pid, name)!!
    }

    private fun show(device: FormFactor, canAdd: Boolean = true) {
        rule.setContent {
            val mode = LocalInputModeManager.current
            if (device == FormFactor.TV) remember { mode.requestInputMode(InputMode.Keyboard) }
            var open by remember { mutableStateOf(true) }
            DayiPlayerTheme(graph.settings.latest) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Settings), LocalFormFactor provides device) {
                    Box(Modifier.fillMaxSize().pageBackground({ null })) {
                        // As in PlayerScreen, whose Back closes the list itself.
                        BackHandler(enabled = open) { open = false; closed = true }
                        if (open) SourcesPicker(
                            channel = own, playingKey = own.stableKey, canAdd = canAdd,
                            load = { listOf(PlaylistChannel(own, graph.db.playlists().get(own.playlistId)!!)) + graph.channels.elsewhere(own) },
                            heightOf = { null }, allowed = { it.id != locked.id }, onPlay = {}, onClose = { open = false; closed = true },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun focused(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().any { it.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Focused) { false } }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun search(words: String) { rule.onNodeWithTag("sources_search_input", useUnmergedTree = true).performTextReplacement(words); rule.waitForIdle() }
    private fun linked() = runBlocking { graph.channels.elsewhere(own).filter { it.linked }.map { it.channel.name } }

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
    fun aChannelIsLinkedAndTakenOutWithTheRemote() {
        show(FormFactor.TV)
        waitFor { exists("sources_dialog") && exists(ADD) }
        assertFalse("nothing to take out yet", exists(REMOVE))
        repeat(4) { if (!focused(ADD)) press(Key.DirectionDown) }
        waitFor { focused(ADD) }
        shot("tv-sources")
        press(Key.DirectionCenter)
        waitFor { focused("sources_search") }
        back()
        waitFor { exists(ADD) && !exists("sources_add") }
        assertFalse("Back goes to the list, not out", closed)
        repeat(4) { if (!focused(ADD)) press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        waitFor { focused("sources_search") }
        search("world")
        waitFor { exists("source_${other.id}") }
        assertFalse("the PIN keeps this one back", exists("source_${locked.id}"))
        press(Key.DirectionDown)
        waitFor { focused("source_${other.id}") }
        shot("tv-add")
        press(Key.DirectionCenter)
        waitFor { linked() == listOf("World News 1") && exists(REMOVE) }
        repeat(6) { if (!focused(REMOVE)) press(Key.DirectionDown) }
        waitFor { focused(REMOVE) }
        shot("tv-sources-linked")
        press(Key.DirectionCenter)
        waitFor { exists("sources_remove") }
        shot("tv-remove")
        press(Key.DirectionCenter)
        waitFor { linked().isEmpty() && exists(ADD) && !exists(REMOVE) }
        back()
        waitFor { closed }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun aChannelIsLinkedOnAPhone() {
        show(FormFactor.PHONE)
        waitFor { exists(ADD) }
        rule.onNodeWithTag(ADD).performClick()
        waitFor { exists("sources_search") }
        search("world")
        waitFor { exists("source_${other.id}") }
        shot("phone-add")
        rule.onNodeWithTag("source_${other.id}").performClick()
        waitFor { exists(REMOVE) }
        assertEquals(listOf("World News 1"), linked())
        shot("phone-sources-linked")
    }

    @Test
    fun withOnePlaylistThereIsNothingToAdd() {
        show(FormFactor.TV, canAdd = false)
        waitFor { exists("sources_dialog") }
        assertFalse(exists(ADD))
    }

    private companion object {
        const val ADD = "choice_+  Add a channel"
        const val REMOVE = "choice_−  Remove an added channel"
    }
}
