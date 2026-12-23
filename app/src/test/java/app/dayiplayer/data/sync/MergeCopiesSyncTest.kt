package app.dayiplayer.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.Category
import app.dayiplayer.data.ChannelQuery
import app.dayiplayer.data.ChannelSort
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A playlist's HD, FHD and 4K copies are found as it loads, or for channels already stored once the setting is turned on. */
@RunWith(AndroidJUnit4::class)
class MergeCopiesSyncTest {
    private val h = SyncHarness()

    @After
    fun tearDown() = h.close()

    private suspend fun playlist(): Long {
        val names = listOf("TR: Kanal D HD", "TR: Kanal D ᴿᴬᵂ", "TR: Kanal D 4K", "TR: Show TV HD")
        h.routes["/list"] = { text("#EXTM3U\n" + names.mapIndexed { i, n -> "#EXTINF:-1 group-title=\"Ulusal\",$n\nhttp://h/$i.ts\n" }.joinToString("")) }
        return h.db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = h.url("/list")))
    }

    private suspend fun shown(pid: Long) =
        h.db.channels().listRaw(ChannelQuery.select(pid, Category.Group("Ulusal"), ChannelSort.PLAYLIST, foldRepeats = true, mergeCopies = true)).map { it.name }

    @Test
    fun aLoadWithTheSettingOnFindsThem() = runBlocking {
        val pid = playlist()
        h.playlistSyncer(mergeCopies = true).sync(pid)
        assertEquals(listOf("TR: Kanal D 4K", "TR: Show TV HD"), shown(pid))
    }

    @Test
    fun turningTheSettingOnFindsThemWithoutLoadingAgain() = runBlocking {
        val pid = playlist()
        h.repo().sync(pid).collect {}
        assertEquals(4, h.db.channels().withoutMergeKey(pid).size)
        h.repo().findCopies()
        assertTrue(h.db.channels().withoutMergeKey(pid).isEmpty())
        assertEquals(listOf("TR: Kanal D 4K", "TR: Show TV HD"), shown(pid))
    }
}
