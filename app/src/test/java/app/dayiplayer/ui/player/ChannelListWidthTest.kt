package app.dayiplayer.ui.player

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.Tokens
import java.io.File
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The channel list with the small video window on a phone held sideways: a share of the screen made for TVs left no room
 * for the names. With SETTINGS_SHOTS set to a folder it also saves pictures there.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w640dp-h360dp-land-xhdpi")
class ChannelListWidthTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val channels = (1..6).map { i ->
        ChannelEntity(
            id = i.toLong(), playlistId = 1, stableKey = "$i", number = i, name = "[XY] Example Cinema Hall $i", groupName = null, logoUrl = null,
            streamUrl = "http://x/$i", tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null,
            catchupDays = null, sortIndex = i, syncStamp = 1,
        )
    }

    @Test
    fun aPhonesListLeavesRoomForTheName() {
        rule.setContent {
            DayiPlayerTheme(AppSettings(twoLineNames = true, listPreview = true)) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides FormFactor.PHONE) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                        // Where the player puts the video.
                        Box(Modifier.align(Alignment.TopEnd).padding(Tokens.SafeMargin).width(PreviewLayout.videoWidth(640.dp)).aspectRatio(16f / 9f).background(Color.DarkGray))
                        ChannelPanel(
                            channels = flowOf(PagingData.from(channels)).collectAsLazyPagingItems(),
                            category = Category.Group("[XY] Example Cinema"), current = channels[0], categoriesFocused = false, railEntries = emptyList(),
                            favorites = emptySet(), nowNext = emptyMap(), showNumbers = false, showProgramme = true, showDescription = true,
                            initialIndex = 0, requestNowNext = {}, onTune = {}, onRail = {}, onOpenRail = {}, onCloseRail = {},
                            descriptionUnderVideo = true,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val panel = rule.onNodeWithTag("channel_panel").fetchSemanticsNode().boundsInRoot
        picture("channel-list-phone")
        // Inside its 28 dp of padding. Logo and margins take about 80 more; a name needs the rest.
        assertTrue("list ${panel.width / 2} dp", panel.width / 2 >= 265f)
        // And it stops before the video window.
        assertTrue(panel.width / 2 + 28 <= 640f - PreviewLayout.videoWidth(640.dp).value - Tokens.SafeMargin.value * 2)
    }

    private fun picture(name: String) {
        val dir = System.getenv("SETTINGS_SHOTS") ?: return
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
