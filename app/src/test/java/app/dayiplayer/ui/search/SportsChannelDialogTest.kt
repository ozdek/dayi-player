package app.dayiplayer.ui.search

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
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
import app.dayiplayer.ui.waitTurning
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Choose a channel: the found channels first, and every playlist's channels behind "All channels", with a remote. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SportsChannelDialogTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private var picked: ChannelEntity? = null
    private var dismissed = false

    private fun playlist(name: String, vararg channels: String): Long = runBlocking {
        val id = graph.db.playlists().insert(PlaylistEntity(name = name, type = PlaylistType.M3U_URL, url = name))
        graph.db.channels().insertAll(
            channels.mapIndexed { i, c ->
                ChannelEntity(
                    playlistId = id, stableKey = c, number = i + 1, name = c, groupName = "Group $name", logoUrl = null, streamUrl = "s$i",
                    tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null,
                    catchupDays = null, sortIndex = i + 1, syncStamp = 1,
                )
            },
        )
        id
    }

    private fun says(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: () -> Boolean) = rule.waitTurning(10_000) { what() }
    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }

    private fun show() {
        rule.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(InputMode.Keyboard) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.Sports), LocalFormFactor provides FormFactor.TV) {
                    SportsChannelDialog(graph, "Club 1 v Club 2", emptyList(), { false }, { picked = it }, { dismissed = true })
                }
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun anyChannelOfAnyPlaylistCanBeChosen() {
        playlist("One", "Beacon Sports")
        playlist("Two", "Zinc Sports", "Cobalt Sports")
        show()
        waitFor { says("All channels") }
        press(Key.DirectionCenter) // "All channels": the playlists
        waitFor { says("Two") }
        press(Key.DirectionDown)
        press(Key.DirectionCenter) // Two's groups
        waitFor { says("Group Two") }
        back() // and back to the playlists, on Two
        waitFor { says("One") }
        press(Key.DirectionCenter)
        waitFor { says("Group Two") }
        press(Key.DirectionDown)
        press(Key.DirectionCenter) // the group's channels
        waitFor { says("Cobalt Sports") }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        waitFor { picked != null }
        assertEquals("Cobalt Sports", picked?.name)
    }

    @Test
    fun backLeavesAStepAtATimeAlsoWithNoChannels() {
        show()
        waitFor { says("All channels") }
        press(Key.DirectionCenter)
        waitFor { exists("sports_browse") && says("No channels here yet") }
        back()
        waitFor { exists("sports_channels") }
        back()
        waitFor { dismissed }
    }
}
