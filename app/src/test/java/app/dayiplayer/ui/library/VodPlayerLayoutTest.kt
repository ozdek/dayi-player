package app.dayiplayer.ui.library

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dayiplayer.AppGraph
import app.dayiplayer.data.InfoBarPlace
import app.dayiplayer.data.InfoBarPrefs
import app.dayiplayer.data.VodElement
import app.dayiplayer.data.VodLayouts
import app.dayiplayer.data.VodPlay
import app.dayiplayer.data.InfoBarAlign
import app.dayiplayer.data.LayoutSpot
import app.dayiplayer.data.put
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.data.sync.SyncHarness
import app.dayiplayer.data.sync.text
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.LocalFormFactor
import app.dayiplayer.ui.LocalGraph
import app.dayiplayer.ui.LocalNavigator
import app.dayiplayer.ui.Navigator
import app.dayiplayer.ui.Screen
import app.dayiplayer.ui.theme.DayiPlayerTheme
import app.dayiplayer.ui.waitTurning
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the film and series player shows around the progress bar. With SETTINGS_SHOTS set it also saves pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class VodPlayerLayoutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val h = SyncHarness()

    @After
    fun tearDown() = h.close()

    /** An episode of a series with one more after it. */
    private fun show(device: FormFactor, layout: InfoBarPrefs = InfoBarPrefs()) {
        h.routes["/player_api.php?username=u&password=p&action=get_series_info&series_id=9"] = {
            text("""{"info":{},"episodes":{"1":[{"id":"901","episode_num":1,"title":"The Beginning","container_extension":"mp4","info":{}},{"id":"902","episode_num":2,"title":"The Road","container_extension":"mp4","info":{}}]}}""")
        }
        val pid = runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example list", type = PlaylistType.XTREAM, xtreamServer = h.url("/").trimEnd('/'), xtreamUser = "u", xtreamPass = "p"))
            graph.db.vod().upsertSeriesBlocking(listOf(SeriesEntity(pid, 9, "Example Show", "Drama series", null, null, "7.9", "Drama", "2024", 1, 1)))
            graph.settings.update { it.copy(activePlaylistId = pid, infoBar = layout) }
            pid
        }
        val item = VodPlay(pid, "episode:901", "Example Show · S1 E1 · The Beginning", null, "http://127.0.0.1:9/901.mp4", seriesId = 9, seriesName = "Example Show", season = 1, episode = 1)
        rule.setContent {
            val mode = LocalInputModeManager.current
            remember { mode.requestInputMode(if (device == FormFactor.TV) InputMode.Keyboard else InputMode.Touch) }
            val s by graph.settings.settings.collectAsStateWithLifecycle(graph.settings.latest)
            DayiPlayerTheme(s) {
                CompositionLocalProvider(LocalGraph provides graph, LocalNavigator provides Navigator(Screen.VodPlayer(item)), LocalFormFactor provides device) {
                    VodPlayerScreen(item)
                }
            }
        }
        runBlocking { graph.settings.settings.first() }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun top(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top
    private fun waitFor(vararg tags: String) = rule.waitTurning(8_000) { tags.all(::exists) }

    private fun picture(name: String) {
        val folder = System.getenv("SETTINGS_SHOTS") ?: return
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(folder, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun checkDefault(name: String) {
        waitFor("vodfield_playlist", "vodfield_group", "vodfield_title", "vodfield_episode", "vodfield_episode_name", "vodfield_next_episode")
        picture(name)
        // The list and group at the top of the screen; the title, then the next episode right above the progress bar.
        assert(top("vodfield_playlist") < top("vodfield_title"))
        assert(top("vodfield_title") < top("vodfield_next_episode"))
        // The progress bar itself comes once the length is known, which this stream never tells.
        assert(top("vodfield_next_episode") < top("vod_hint"))
    }

    @Test
    fun theDefaultLayoutOnTv() {
        show(FormFactor.TV)
        checkDefault("vod-player-tv")
    }

    @Test
    @Config(qualifiers = "w860dp-h400dp-land-xhdpi")
    fun theDefaultLayoutOnAPhone() {
        show(FormFactor.PHONE)
        checkDefault("vod-player-phone")
        assert(exists("vod_close"))
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun theDefaultLayoutOnATablet() {
        show(FormFactor.PHONE)
        checkDefault("vod-player-tablet")
    }

    /** Films don't turn the screen sideways: upright they stay upright, with every button on the screen and none on another. */
    private fun checkUpright(device: FormFactor, name: String) {
        show(device)
        waitFor("vodfield_title", "vod_rotate", "vod_more")
        picture(name)
        org.junit.Assert.assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, rule.activity.requestedOrientation)
        val width = rule.activity.window.decorView.width
        val buttons = listOf("vod_audio", "vod_subtitles", "vod_back10", "vod_pause", "vod_forward10", "vod_episodes", "vod_intro_set", "vod_more")
            .map { it to rule.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot }
        for ((tag, at) in buttons) assert(at.left >= 0 && at.right <= width) { "$tag off the screen: $at" }
        for ((i, a) in buttons.withIndex()) for ((tag, at) in buttons.drop(i + 1)) assert(!a.second.overlaps(at)) { "${a.first} lies on $tag" }
        rule.onNodeWithTag("vod_rotate").performClick()
        rule.waitForIdle()
        org.junit.Assert.assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, rule.activity.requestedOrientation)
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-port-xhdpi")
    fun anUprightPhoneStaysUpright() = checkUpright(FormFactor.PHONE, "vod-player-phone-upright")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun anUprightTabletStaysUpright() = checkUpright(FormFactor.TABLET, "vod-player-tablet-upright")

    @Test
    fun whatIsTurnedOffIsNotShown() {
        show(FormFactor.TV, InfoBarPrefs(vodItems = VodLayouts.DEFAULT).let { p ->
            p.copy(vodItems = p.vodLayout().map { if (it.element == VodElement.NEXT_EPISODE || it.element == VodElement.PLAYLIST) it.copy(place = InfoBarPlace.OFF) else it })
        })
        waitFor("vodfield_title", "vodfield_group")
        assert(!exists("vodfield_next_episode"))
        assert(!exists("vodfield_playlist"))
    }

    private fun aroundTheScreen() = InfoBarPrefs(
        vodItems = InfoBarPrefs().vodLayout()
            .put(VodElement.TITLE, LayoutSpot(InfoBarPlace.SCREEN, InfoBarAlign.MIDDLE))
            .put(VodElement.EPISODE, LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.LEFT))
            .put(VodElement.NEXT_EPISODE, LayoutSpot(InfoBarPlace.SIDES, InfoBarAlign.RIGHT)),
    )

    private fun checkTheZones(name: String) {
        waitFor("vod_top_line", "zone_left", "zone_right", "vodfield_title")
        picture(name)
        assert(top("vodfield_title") < top("vodfield_episode"))
        assert(top("vodfield_episode") < top("vod_hint"))
    }

    @Test
    fun theZonesAroundTheScreenOnTv() {
        show(FormFactor.TV, aroundTheScreen())
        checkTheZones("vod-zones-tv")
    }

    @Test
    @Config(qualifiers = "w860dp-h400dp-land-xhdpi")
    fun theZonesAroundTheScreenOnAPhone() {
        show(FormFactor.PHONE, aroundTheScreen())
        checkTheZones("vod-zones-phone")
    }

    @Test
    fun theReadyLayoutWithAPoster() {
        show(FormFactor.TV, InfoBarPrefs(vodItems = VodLayouts.POSTER))
        waitFor("vodfield_title", "vodfield_next_episode")
        picture("vod-player-tv-poster")
    }
}
