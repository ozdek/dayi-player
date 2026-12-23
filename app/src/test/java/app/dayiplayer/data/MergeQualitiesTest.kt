package app.dayiplayer.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.core.match.ChannelCopies
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.DayiPlayerDatabase
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** "Show HD, FHD and 4K copies as one channel": one row per channel in every list, search and zapping, only while it is on. */
@RunWith(AndroidJUnit4::class)
class MergeQualitiesTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), DayiPlayerDatabase::class.java).allowMainThreadQueries().build()
    private val merge = MutableStateFlow(true)
    private val repeats = MutableStateFlow(false)
    private val repo = ChannelRepository(db, repeatsAsSources = repeats, mergeQualities = merge)
    private val sport = Category.Group("Spor")

    @After
    fun tearDown() = db.close()

    /** name to group; keys as an M3U list gives them ("#2" for the second row of one name). */
    private suspend fun seed(vararg rows: Pair<String, String?>, keys: List<String> = rows.map { it.first }): Long {
        val pid = db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = "u"))
        db.channels().insertAll(
            rows.mapIndexed { i, (n, g) ->
                ChannelEntity(
                    playlistId = pid, stableKey = keys[i], number = i + 1, name = n, groupName = g, logoUrl = null, streamUrl = "s$i",
                    tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null, logoFallback = null, catchupDays = null,
                    sortIndex = i + 1, syncStamp = 1, mergeKey = ChannelCopies.key(n, g), quality = ChannelCopies.quality(n),
                )
            },
        )
        return pid
    }

    /** The list's own query ([ChannelRepository.page]'s). */
    private suspend fun shown(pid: Long, category: Category = sport) =
        db.channels().listRaw(ChannelQuery.select(pid, category, ChannelSort.PLAYLIST, foldRepeats = repeats.value, mergeCopies = merge.value)).map { it.name }
    private suspend fun channel(pid: Long, name: String) = db.channels().allInPlaylist(pid).first { it.name == name }

    @Test
    fun theBestCopyShowsWhileItIsOn() = runBlocking {
        val pid = seed("A HD" to "Spor", "A 4K" to "Spor", "A" to "Spor", "B HD" to "Spor", "B HD" to "Spor", "A FHD" to "Diger", "4K" to "Spor", "UHD" to "Spor", keys = listOf("1", "2", "3", "4", "5", "6", "7", "8"))
        assertEquals("the first of two alike, bare qualities stay", listOf("A 4K", "B HD", "4K", "UHD"), shown(pid))
        assertEquals("another group's copy stays in its group", listOf("A 4K", "B HD", "A FHD", "4K", "UHD"), shown(pid, Category.All))
        merge.value = false
        assertEquals(7, shown(pid).size)
    }

    @Test
    fun hidingTheBestCopyBringsUpTheNext() = runBlocking {
        val pid = seed("A HD" to "Spor", "A 4K" to "Spor")
        repo.setHidden(pid, listOf("A 4K"), true)
        assertEquals(listOf("A HD"), shown(pid))
        assertTrue(repo.siblingSources(channel(pid, "A HD")).isEmpty())
    }

    @Test
    fun aCopyThatIsARepeatByItsKeyIsNotLost() = runBlocking {
        val pid = seed("A HD" to "Spor", "A 4K" to "Spor", "9" to "Spor", "9" to "Spor", keys = listOf("n:a", "n:a#2", "n:9", "n:9#2"))
        repeats.value = true
        assertEquals(listOf("A 4K", "9"), shown(pid))
    }

    @Test
    fun zappingAndPositionsGoByTheRowThatStandsForTheChannel() = runBlocking {
        val pid = seed("X" to "Spor", "A HD" to "Spor", "A 4K" to "Spor", "B" to "Spor")
        val hd = channel(pid, "A HD") // a favourite, say: it plays, the list has the 4K row
        assertEquals(1, repo.positionOf(pid, sport, hd))
        assertEquals(2, repo.placeOf(pid, sport, hd))
        assertTrue(repo.contains(pid, sport, hd))
        assertFalse(repo.contains(pid, Category.Group("Diger"), hd))
        assertEquals("B", repo.neighbor(pid, sport, hd, forward = true)?.name)
        assertEquals("X", repo.neighbor(pid, sport, hd, forward = false)?.name)
        assertEquals("the number typed is the place shown", "B", repo.channelAt(pid, sport, 3)?.name)
    }

    @Test
    fun theOtherCopiesAreItsSourcesBestFirst() = runBlocking {
        val pid = seed("A SD" to "Spor", "A HD" to "Spor", "A 4K" to "Spor", "A FHD" to "Spor", "A FHD" to "Diger", "B" to "Spor", keys = listOf("1", "2", "3", "4", "5", "6"))
        assertEquals(listOf("A FHD", "A HD", "A SD"), repo.siblingSources(channel(pid, "A 4K")).map { it.channel.name })
        assertTrue(repo.siblingSources(channel(pid, "B")).isEmpty())
    }

    @Test
    fun searchShowsTheBestCopy() = runBlocking {
        val pid = seed("Kanal HD" to "Spor", "Kanal 4K" to "Spor", "Kanal Sonra" to "Spor")
        assertEquals(listOf("Kanal 4K", "Kanal Sonra"), repo.searchChannels(pid, "kanal").map { it.name })
        assertEquals("asked for", listOf("Kanal HD"), repo.searchChannels(pid, "kanal hd").map { it.name })
        merge.value = false
        assertEquals(3, repo.searchChannels(pid, "kanal").size)
    }
}
