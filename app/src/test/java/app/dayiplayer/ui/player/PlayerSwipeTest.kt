package app.dayiplayer.ui.player

import android.app.Application
import android.content.pm.ActivityInfo
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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
import app.dayiplayer.ui.guide.GuideLaunch
import app.dayiplayer.ui.phone.Rotation
import app.dayiplayer.ui.theme.DayiPlayerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Live TV on phones and tablets: sideways swipes open the channel list and its groups, as Left does on a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w891dp-h411dp-land-xhdpi")
class PlayerSwipeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }

    private val nav = Navigator(Screen.Player)

    private fun show(device: FormFactor = FormFactor.PHONE) {
        runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.M3U_FILE))
            graph.db.channels().insertAll(
                List(12) { i ->
                    ChannelEntity(
                        playlistId = pid, stableKey = "c$i", number = i + 1, name = "Channel ${i + 1}", groupName = if (i < 6) "News" else "Films",
                        logoUrl = null, streamUrl = "file:///nothing/$i.ts", tvgId = null, tvgName = null, userAgent = null, referrer = null,
                        epgRef = null, logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1,
                    )
                },
            )
            graph.settings.update { it.copy(activePlaylistId = pid) }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides nav, LocalFormFactor provides device) {
                    PlayerScreen()
                }
            }
        }
        // Room answers on its own threads; the rest of the start-up waits on the main looper.
        rule.waitUntil(20_000) {
            shadowOf(Looper.getMainLooper()).idle()
            graph.player.current.value != null
        }
        rule.waitForIdle()
    }

    private fun shown(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** A finger going sideways over the screen; [from] and [to] are parts of its width. */
    private fun swipeAcross(from: Float, to: Float) {
        rule.onNodeWithTag("player_screen").performTouchInput {
            swipe(Offset(width * from, height * 0.5f), Offset(width * to, height * 0.5f), durationMillis = 300)
        }
        rule.waitForIdle()
    }

    private fun await(what: () -> Boolean) = rule.waitUntil(10_000) { what() }

    @Test
    fun swipesOpenTheListThenTheGroupsAndStepBack() {
        show()
        swipeAcross(0.1f, 0.5f)
        await { shown("channel_panel") }
        swipeAcross(0.1f, 0.4f) // on the list itself
        await { shown("categories_rail") }
        swipeAcross(0.9f, 0.4f)
        await { !shown("categories_rail") && shown("channel_panel") }
        swipeAcross(0.9f, 0.4f)
        await { !shown("channel_panel") }
    }

    private fun swipeToTheGroups() {
        swipeAcross(0.1f, 0.5f)
        await { shown("channel_panel") }
        swipeAcross(0.1f, 0.4f)
        await { shown("categories_rail") }
    }

    /** A phone held sideways: one more swipe turns it upright, to the Live screen with its menu. */
    @Test
    fun aSwipeOnTheGroupsTurnsAPhoneToItsMainScreen() {
        Rotation.markUpright(RuntimeEnvironment.getApplication())
        show()
        swipeToTheGroups()
        swipeAcross(0.1f, 0.5f)
        await { !shown("channel_panel") && !shown("categories_rail") }
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, rule.activity.requestedOrientation)
        assertEquals(Screen.Player, nav.current)
        Rotation.release()
    }

    /** A tablet held sideways works as a TV does: one more swipe opens the home screen. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aSwipeOnTheGroupsOpensATabletsHomeScreen() {
        show(FormFactor.TABLET)
        swipeToTheGroups()
        swipeAcross(0.1f, 0.5f)
        await { nav.current == Screen.Guide }
        assertEquals(true, GuideLaunch.menuFromVideo)
        GuideLaunch.menuFromVideo = false
    }
}
