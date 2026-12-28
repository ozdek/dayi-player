package app.dayiplayer.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import app.dayiplayer.AppGraph
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.Category
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.components.listTags
import app.dayiplayer.ui.guide.GuideRow
import app.dayiplayer.ui.guide.rowTags
import app.dayiplayer.ui.player.ChannelPanel
import app.dayiplayer.ui.player.ChannelRow
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.theme.Tokens
import app.dayiplayer.ui.theme.pageBackground
import java.io.File
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The short playlist tag on channels in lists that mix playlists. With SETTINGS_SHOTS set to a folder it saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ListTagTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }

    private fun playlist(id: Long, name: String, enabled: Boolean = true) =
        PlaylistEntity(id = id, name = name, type = PlaylistType.M3U_FILE, enabled = enabled)

    private val playlists = listOf(playlist(1, "Ev Listesi"), playlist(2, "Spor Paketi"), playlist(3, "Yedek"))
    private val names = listOf("Aurora News", "Beacon Sports HD", "Cedar Kids", "Delta Cinema", "Echo Music")

    private fun channel(i: Int) = ChannelEntity(
        id = i + 1L, playlistId = 1L + i % 3, stableKey = "k$i", number = i + 1, name = names[i], groupName = "Example", logoUrl = null,
        streamUrl = "http://example.invalid/$i", tvgId = null, tvgName = null, userAgent = null, referrer = null,
        epgRef = null, logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1,
    )

    private val channels = names.indices.map(::channel)

    @Test
    fun namesAreShortAndNeverTheSame() {
        assertEquals(listOf("EL", "SP", "YED"), listTags(playlists).values.map { it.short })
        assertEquals(listOf("MYL", "MY2"), listTags(listOf(playlist(1, "Mylist"), playlist(2, "Mylar"))).values.map { it.short })
        assertTrue(listTags(listOf(playlist(1, "Ev"), playlist(2, "Spor", enabled = false))).isEmpty())
        assertTrue(rowTags(Category.Recent, playlists).isEmpty())
        assertTrue(rowTags(Category.Group("News"), playlists).isEmpty())
        assertEquals(3, rowTags(Category.AllRecent, playlists).size)
    }

    private fun show(form: FormFactor, content: @androidx.compose.runtime.Composable () -> Unit) {
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        rule.setContent {
            DayiPlayerTheme(AppSettings(language = "tr")) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides form, LocalNavigator provides Navigator(Screen.Guide)) {
                    Column(Modifier.fillMaxSize().pageBackground({ null })) { content() }
                }
            }
        }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("list_tag", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    }

    private fun picture(name: String) {
        val dir = System.getenv("SETTINGS_SHOTS") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun thePlayersRecentListSaysWhoseEachChannelIs() {
        show(FormFactor.TV) {
            val items = remember { flowOf(PagingData.from(channels)) }.collectAsLazyPagingItems()
            ChannelPanel(
                channels = items, category = Category.AllRecent, current = null, categoriesFocused = false, railEntries = emptyList(),
                favorites = emptySet(), nowNext = emptyMap(), showNumbers = true, showProgramme = true, showDescription = false,
                initialIndex = 0, requestNowNext = {}, onTune = {}, onRail = {}, onOpenRail = {}, onCloseRail = {},
                details = false, tags = listTags(playlists),
            )
        }
        picture("etiket-tv-oynatici")
    }

    @Test
    fun theTvGuideSaysWhoseEachChannelIs() {
        val now = System.currentTimeMillis()
        val start = now - now % 1_800_000
        show(FormFactor.TV) {
            Column(Modifier.padding(Tokens.SafeMargin)) {
                channels.forEach {
                    GuideRow(
                        channel = it, programmes = emptyList(), viewStartMs = start, windowMs = 7_200_000, nowMs = now, stripWidth = 640.dp,
                        isPlaying = false, showNumber = true, focused = null, listTag = listTags(playlists)[it.playlistId],
                    )
                }
            }
        }
        picture("etiket-tv-rehber")
    }

    @Test
    @Config(qualifiers = "w393dp-h600dp-port-xxhdpi")
    fun thePhoneListAndGuideSayWhoseEachChannelIs() {
        val now = System.currentTimeMillis()
        val start = now - now % 1_800_000
        show(FormFactor.PHONE) {
            channels.take(4).forEach {
                ChannelRow(
                    channel = it, isPlaying = false, isFavorite = false, info = null, now = now, showNumber = true,
                    modifier = Modifier.padding(horizontal = 8.dp), onClick = {}, onLogoClick = {}, listTag = listTags(playlists)[it.playlistId],
                )
            }
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                channels.take(3).forEach {
                    GuideRow(
                        channel = it, programmes = emptyList(), viewStartMs = start, windowMs = 7_200_000, nowMs = now, stripWidth = 321.dp,
                        isPlaying = false, showNumber = false, focused = null, channelWidth = 72.dp, compact = true,
                        listTag = listTags(playlists)[it.playlistId],
                    )
                }
            }
        }
        picture("etiket-telefon")
    }
}
