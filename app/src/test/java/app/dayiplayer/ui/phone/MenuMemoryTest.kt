package app.dayiplayer.ui.phone

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.dayiplayer.AppGraph
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.MovieEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.SeriesEntity
import app.dayiplayer.ui.LocalGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MenuMemoryTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }

    @Test
    fun aMenuDrawnAnewHasAllItsEntriesInItsFirstFrame() {
        val pid = runBlocking(Dispatchers.IO) {
            val pid = graph.db.playlists().insert(PlaylistEntity(name = "Example", type = PlaylistType.XTREAM))
            graph.db.channels().insertAll(listOf(ChannelEntity(playlistId = pid, stableKey = "one", number = 1, name = "Channel One", groupName = null, logoUrl = null, streamUrl = "http://example.invalid/1", tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = "1:one", logoFallback = null, catchupDays = null, sortIndex = 0, syncStamp = 0)))
            graph.db.vod().upsertMoviesBlocking(listOf(MovieEntity(pid, 1L, "Film", "Drama", null, null, "mp4", null, 0, 1)))
            graph.db.vod().upsertSeriesBlocking(listOf(SeriesEntity(pid, 1L, "Show", "Drama", null, null, null, "Drama", null, 0, 1)))
            graph.settings.update { it.copy(activePlaylistId = pid) }
            pid
        }
        val settings = runBlocking { graph.settings.settings.first() }
        runBlocking { graph.menuMemory.warm(pid) }
        var firstFrame: List<PhoneTab>? = null
        rule.setContent {
            CompositionLocalProvider(LocalGraph provides graph) {
                val tabs = menuTabs(settings, top = true, current = null)
                if (firstFrame == null) firstFrame = tabs
            }
        }
        rule.waitForIdle()
        assertTrue("$firstFrame", firstFrame!!.containsAll(listOf(PhoneTab.LIBRARY, PhoneTab.SERIES, PhoneTab.RADAR, PhoneTab.SPORTS)))
    }
}
