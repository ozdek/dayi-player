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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.ui.components.LocalListTags
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.ui.library.LibraryAllScreen
import app.dayiplayer.ui.library.LibraryScreen
import app.dayiplayer.ui.components.listTags
import app.dayiplayer.ui.components.markedName
import app.dayiplayer.player.PlaybackState
import app.dayiplayer.ui.phone.PhoneHomeView
import app.dayiplayer.ui.player.ZapBanner
import app.dayiplayer.ui.settings.LogosPage
import app.dayiplayer.ui.guide.GuideRow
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

/** The short playlist tag beside channel names. With SETTINGS_SHOTS set to a folder it saves pictures. */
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

    @After
    fun tearDown() {
        forcedFormFactor = null
        I18n.use(RuntimeEnvironment.getApplication(), "en")
    }

    @Test
    fun namesAreShortAndNeverTheSame() {
        assertEquals(listOf("EL", "SP", "YED"), listTags(playlists).values.map { it.short })
        assertEquals(listOf("MYL", "MY2"), listTags(listOf(playlist(1, "Mylist"), playlist(2, "Mylar"))).values.map { it.short })
        assertTrue(listTags(listOf(playlist(1, "Ev"), playlist(2, "Spor", enabled = false))).isEmpty())
        assertEquals("News [EL]", markedName("News", listTags(playlists)[1]))
        assertEquals("News", markedName("News", null))
    }

    private fun show(form: FormFactor, content: @androidx.compose.runtime.Composable () -> Unit) {
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        rule.setContent {
            DayiPlayerTheme(AppSettings(language = "tr")) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides form, LocalNavigator provides Navigator(Screen.Guide), LocalListTags provides listTags(playlists)) {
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
                details = false,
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
                        isPlaying = false, showNumber = true, focused = null,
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
                    modifier = Modifier.padding(horizontal = 8.dp), onClick = {}, onLogoClick = {},
                )
            }
            Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                channels.take(3).forEach {
                    GuideRow(
                        channel = it, programmes = emptyList(), viewStartMs = start, windowMs = 7_200_000, nowMs = now, stripWidth = 321.dp,
                        isPlaying = false, showNumber = false, focused = null, channelWidth = 72.dp, compact = true,
                    )
                }
            }
        }
        picture("etiket-telefon")
    }

    @Test
    fun theInfoBarSaysWhoseTheChannelIs() {
        show(FormFactor.TV) {
            ZapBanner(channel = channels[1], info = null, playback = PlaybackState(), showNumber = true, requestInfo = {})
        }
        picture("etiket-tv-bilgi-cubugu")
    }

    /** Films and series: a group says which playlists it comes from, on the page, in the groups and on the grid's chips. */
    private fun library(device: FormFactor, shot: String, on: Boolean = true, home: Boolean = false) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        runBlocking(Dispatchers.IO) {
            val ids = listOf("Ev Listesi", "Spor Paketi").map {
                graph.db.playlists().insert(PlaylistEntity(name = it, type = PlaylistType.XTREAM, lastSyncAt = System.currentTimeMillis()))
            }
            graph.db.vod().upsertMoviesBlocking(
                listOf(Triple(ids[0], "Aurora", "Action"), Triple(ids[1], "Beacon", "Action"), Triple(ids[1], "Cedar", "Drama")).mapIndexed { i, (pid, name, group) ->
                    MovieEntity(pid, i + 1L, name, group, null, null, "mp4", addedAt = null, sortIndex = i, syncStamp = 1)
                },
            )
            graph.settings.update {
                it.copy(
                    activePlaylistId = ids[0], language = "tr", seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME, groupCounts = true,
                    menu = it.menu.copy(listNames = on), library = it.library.copy(allPlaylists = true),
                )
            }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent {
            DayiPlayerTheme(s) {
                CompositionLocalProvider(
                    LocalGraph provides graph, LocalFormFactor provides device, LocalNavigator provides Navigator(Screen.LibraryAll(series = false, category = "Action", all = false)),
                    LocalListTags provides if (on) listTags(listOf(playlist(1, "Ev Listesi"), playlist(2, "Spor Paketi"))) else emptyMap(),
                ) {
                    Column(Modifier.fillMaxSize().pageBackground({ null })) {
                        if (home) LibraryScreen() else LibraryAllScreen(series = false, category = "Action", all = false)
                    }
                }
            }
        }
        if (home) {
            // The page's own rows carry the marks beside the group's name.
            rule.waitTurning(15_000) { exists("list_tag") }
            rule.waitForIdle()
            picture("$shot-sayfa")
            return
        }
        rule.waitTurning(15_000) { exists("library_groups") }
        rule.waitForIdle()
        if (!on) return
        rule.waitTurning(5_000) { exists("list_tag") }
        picture("$shot-grup-dugmeleri")
        rule.onNodeWithTag("library_groups").performClick()
        rule.waitTurning(5_000) { exists("library_drawer_0") }
        rule.waitForIdle()
        picture("$shot-gruplar")
    }

    @Test
    fun theTvSaysWhoseEachFilmGroupIs() = library(FormFactor.TV, "etiket-tv")

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun thePhoneSaysWhoseEachFilmGroupIs() = library(FormFactor.PHONE, "etiket-telefon")

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun theFilmsPageMarksItsRowsToo() = library(FormFactor.PHONE, "etiket-telefon", home = true)

    @Test
    fun filmGroupsHaveNoMarksWithTheSettingOff() {
        library(FormFactor.TV, "etiket-tv", on = false)
        assertTrue(!exists("list_tag"))
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theSettingTurnsTheMarksOff() {
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        rule.setContent {
            DayiPlayerTheme(AppSettings(language = "tr")) {
                CompositionLocalProvider(LocalGraph provides graph, LocalFormFactor provides FormFactor.TV, LocalNavigator provides Navigator(Screen.Settings)) {
                    Column(Modifier.fillMaxSize().pageBackground({ null }).padding(Tokens.SafeMargin)) { LogosPage() }
                }
            }
        }
        assertTrue("on by default", runBlocking { graph.settings.settings.first() }.menu.listNames)
        rule.waitTurning(5_000) { exists("setting_list_names") }
        picture("etiket-tv-ayar")
        rule.onNodeWithTag("setting_list_names").performClick()
        rule.waitTurning(5_000) { !runBlocking { graph.settings.settings.first() }.menu.listNames }
    }

    /** The whole app with two playlists, on the Live screen of a phone or tablet. */
    private fun app(device: FormFactor, on: Boolean) {
        forcedFormFactor = device
        WorkManagerTestInitHelper.initializeTestWorkManager(RuntimeEnvironment.getApplication(), Configuration.Builder().build())
        I18n.use(RuntimeEnvironment.getApplication(), "tr")
        runBlocking(Dispatchers.IO) {
            val ids = listOf("Ev Listesi", "Spor Paketi").map {
                graph.db.playlists().insert(PlaylistEntity(name = it, type = PlaylistType.XTREAM, lastSyncAt = System.currentTimeMillis()))
            }
            graph.db.channels().insertAll(channels.map { it.copy(id = 0, playlistId = ids[0]) })
            graph.settings.update {
                it.copy(activePlaylistId = ids[0], language = "tr", seenVersion = app.dayiplayer.BuildConfig.VERSION_NAME, menu = it.menu.copy(listNames = on))
            }
        }
        val s = runBlocking { graph.settings.settings.first() }
        rule.setContent { DayiPlayerTheme(s) { CompositionLocalProvider(LocalGraph provides graph) { AppRoot() } } }
        rule.waitTurning(15_000) { exists(if (on) "list_tag" else "phone_channel_0") }
        rule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun aPhoneMarksTheChannelsOfOnePlaylistToo() {
        app(FormFactor.PHONE, on = true)
        rule.waitTurning(5_000) { exists("list_tag") }
        picture("etiket-telefon-liste")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun aTabletMarksThemToo() {
        app(FormFactor.TABLET, on = true)
        rule.waitTurning(5_000) { exists("list_tag") }
        picture("etiket-tablet-liste")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-xhdpi")
    fun noMarksWithTheSettingOff() {
        app(FormFactor.PHONE, on = false)
        assertTrue(!exists("list_tag"))
    }
}
