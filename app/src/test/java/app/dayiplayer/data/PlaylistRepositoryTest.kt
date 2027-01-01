package app.dayiplayer.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import kotlinx.coroutines.flow.first
import app.dayiplayer.core.xtream.XtreamCredentials
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.sync.SyncHarness
import app.dayiplayer.data.sync.text
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistRepositoryTest {

    private val h = SyncHarness()
    private val inFlight = AtomicInteger()
    private val maxInFlight = AtomicInteger()
    private val guidesInFlight = AtomicInteger()
    private val maxGuidesInFlight = AtomicInteger()

    @After
    fun tearDown() = h.close()

    /** Holds each download open long enough that two overlapping syncs would both be inside it. */
    private fun slow(count: AtomicInteger = inFlight, max: AtomicInteger = maxInFlight, response: () -> MockResponse): () -> MockResponse = {
        max.accumulateAndGet(count.incrementAndGet(), ::maxOf)
        try {
            Thread.sleep(300)
            response()
        } finally {
            count.decrementAndGet()
        }
    }

    @Test
    fun overlappingSyncsAndGuideRefreshesRunOneAtATime() = runBlocking {
        h.routes["/list.m3u"] = slow {
            text(
                """#EXTM3U url-tvg="${h.url("/epg.xml")}"
                |#EXTINF:-1 tvg-id="a",A
                |http://h/a.m3u8
                |#EXTINF:-1 tvg-id="b",B
                |http://h/b.m3u8
                |""".trimMargin(),
            )
        }
        h.routes["/epg.xml"] = slow(guidesInFlight, maxGuidesInFlight) {
            text(
                """<tv><channel id="a"><display-name>A</display-name></channel>
                  |<programme start="20261023093000 +0000" stop="20261023113000 +0000" channel="a"><title>Now</title></programme></tv>
                """.trimMargin(),
            )
        }
        val id = h.db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = h.url("/list.m3u")))
        val repo = PlaylistRepository(h.db, h.http, h.playlistSyncer(), h.epgSyncer(), clock = { h.now })

        coroutineScope {
            launch(Dispatchers.IO) { repo.syncAll() } // the overdue periodic job…
            launch(Dispatchers.IO) { repo.sync(id).collect {} } // …racing the start-up sync
            launch(Dispatchers.IO) { repo.refreshGuide(id) } // …and "Update guide now"
        }

        // A playlist and a guide may load side by side (GitHub #90); two of the same kind never do.
        assertEquals("playlist downloads must never overlap", 1, maxInFlight.get())
        assertEquals("guide downloads must never overlap", 1, maxGuidesInFlight.get())
        assertEquals(2, h.db.channels().count(id))
        val ref = h.db.channels().allInPlaylist(id).first { it.name == "A" }.epgRef!!
        assertEquals(listOf("Now"), h.db.epg().programmesFor(listOf(ref), 0, Long.MAX_VALUE).map { it.title })
    }

    @Test
    fun scheduledUpdateReloadsOnlyThePlaylistsThatAreDue() = runBlocking {
        val playlistHits = AtomicInteger()
        val guideHits = AtomicInteger()
        h.routes["/list.m3u"] = {
            playlistHits.incrementAndGet()
            text("#EXTM3U url-tvg=\"${h.url("/epg.xml")}\"\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n")
        }
        h.routes["/epg.xml"] = { guideHits.incrementAndGet(); text("<tv><channel id=\"a\"><display-name>A</display-name></channel></tv>") }
        val day = 24 * 3_600_000L
        val id = h.db.playlists().insert(
            PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = h.url("/list.m3u"), epgUrl = h.url("/epg.xml"), lastSyncAt = h.now - 2 * day),
        )
        val repo = repo()

        repo.scheduledUpdate(PlaylistUpdate.H168, atStart = false, guideOnStart = true)
        assertEquals("a 168-hour playlist updated 2 days ago stays", 0, playlistHits.get())
        assertEquals("the guide still updates on its own interval", 1, guideHits.get())
        assertEquals(h.now - 2 * day, h.db.playlists().get(id)!!.lastSyncAt)

        repo.scheduledUpdate(PlaylistUpdate.H24, atStart = false, guideOnStart = true)
        assertEquals(1, playlistHits.get())
        assertEquals(1, h.db.channels().count(id))

        assertFalse("updated just now: nothing to do at start", repo.needsStartSync(PlaylistUpdate.ON_START, guideOnStart = true))
    }

    /**
     * Fire TV reports 280–295: a playlist whose server is gone and a guide link that always fails (HTTP 512) made every start,
     * and every return from the home screen, download all the guides again, 170,000 programmes each time.
     */
    @Test
    fun aDeadPlaylistOrAFailingGuideDoesNotReloadTheGoodGuideAtEachStart() = runBlocking {
        val goodGuide = AtomicInteger()
        h.routes["/list.m3u"] = { text("#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n") }
        h.routes["/good.xml"] = { goodGuide.incrementAndGet(); text("<tv><channel id=\"a\"><display-name>A</display-name></channel></tv>") }
        h.routes["/bad.xml"] = { text("", code = 512) }
        h.routes["/gone.m3u"] = { text("", code = 500) }
        val repo = repo()
        val good = h.db.playlists().insert(PlaylistEntity(name = "Good", type = PlaylistType.M3U_URL, url = h.url("/list.m3u"), epgUrl = h.url("/good.xml")))
        repo.sync(good).collect {}
        repo.addEpgSource(h.url("/bad.xml"))
        repo.refreshGuide(good)
        h.db.playlists().insert(PlaylistEntity(name = "Gone", type = PlaylistType.M3U_URL, url = h.url("/gone.m3u")))
        val before = goodGuide.get()

        h.now += 2 * 3_600_000L // the app starts again two hours later
        repo.scheduledUpdate(PlaylistUpdate.H24, atStart = true, guideOnStart = false)
        assertEquals("no guide download at start with \"Update the guide when Dayi Player starts\" off", before, goodGuide.get())

        repo.scheduledUpdate(PlaylistUpdate.H24, atStart = true, guideOnStart = true)
        assertEquals("with it on, a guide over an hour old still updates", before + 1, goodGuide.get())
    }

    /** Report 734: Android stopped the update after 10 minutes, and it began with the first guide again, all day long. */
    @Test
    fun anUpdateThatWasStoppedGoesOnWithTheGuidesItDidNotGetTo() = runBlocking {
        val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        val guide = "<tv><channel id=\"a\"><display-name>A</display-name></channel></tv>"
        h.routes["/list.m3u"] = { text("#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n") }
        h.routes["/first.xml"] = { asked += "first"; text(guide) }
        h.routes["/second.xml"] = { asked += "second"; text(guide) }
        val repo = repo()
        val id = h.db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = h.url("/list.m3u"), epgUrl = h.url("/first.xml")))
        repo.sync(id).collect {}
        assertEquals(listOf("first"), asked)
        h.db.epg().insertSource(app.dayiplayer.data.db.EpgSourceEntity(url = h.url("/second.xml"), name = "Second", origin = app.dayiplayer.data.db.EpgOrigin.MANUAL))
        asked.clear()

        h.now += 10 * 60_000L
        repo.scheduledUpdate(PlaylistUpdate.H168, atStart = false, guideOnStart = true, again = true)
        assertEquals("only the one it didn't get to", listOf("second"), asked)
        asked.clear()

        h.now += 60_000L
        repo.scheduledUpdate(PlaylistUpdate.H168, atStart = false, guideOnStart = true)
        assertEquals("a new update loads them all", listOf("first", "second"), asked)
    }

    @Test
    fun guideThatIsAboutToRunOutIsFetchedAgain() = runBlocking {
        val guideHits = AtomicInteger()
        val hour = 3_600_000L
        h.routes["/list.m3u"] = { text("#EXTM3U url-tvg=\"${h.url("/epg.xml")}\"\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n") }
        // The provider's guide ends one hour from now (10:00Z + 1 h).
        h.routes["/epg.xml"] = {
            guideHits.incrementAndGet()
            text("<tv><channel id=\"a\"><display-name>A</display-name></channel><programme start=\"20261023100000 +0000\" stop=\"20261023110000 +0000\" channel=\"a\"><title>Last</title></programme></tv>")
        }
        val id = h.db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = h.url("/list.m3u")))
        val repo = repo()
        repo.sync(id).collect {}
        assertEquals(1, guideHits.get())

        assertFalse("just updated: wait at least an hour", repo.refreshGuideIfRunningOut(id))
        h.now += 2 * hour
        assertTrue(repo.refreshGuideIfRunningOut(id))
        assertEquals(2, guideHits.get())
    }

    /** A playlist sent from a phone is a file of the app's own: it goes with its playlist, older leftovers at start. */
    @Test
    fun theAppsCopyOfAPlaylistFileGoesWithItsPlaylist() = runBlocking {
        val root = java.nio.file.Files.createTempDirectory("files").toFile()
        val own = java.io.File(root, "playlists").apply { mkdirs() }
        fun copy(name: String) = java.io.File(own, name).apply { writeText(oneChannel) }
        val repo = PlaylistRepository(h.db, h.http, h.playlistSyncer(), h.epgSyncer(), ownFiles = own)
        val viewers = java.io.File(root, "mine.m3u").apply { writeText(oneChannel) }
        val shared = copy("phone-1.m3u")
        val replaced = copy("phone-2.m3u")
        val leftover = copy("phone-3.m3u")
        val first = repo.addM3uFile("A", shared.absolutePath, null)
        val second = repo.addM3uFile("B", shared.absolutePath, null)
        val third = repo.addM3uFile("C", replaced.absolutePath, null)
        val fourth = repo.addM3uFile("D", viewers.absolutePath, null)

        repo.delete(first)
        assertTrue("another playlist still reads it", shared.exists())
        repo.delete(second)
        assertFalse(shared.exists())
        repo.updateM3uFile(third, "C", viewers.absolutePath, null)
        assertFalse(replaced.exists())

        repo.removeLeftoverFiles()
        assertTrue("just written: its playlist may be on the way", leftover.exists())
        repo.removeLeftoverFiles(olderThanMs = 0)
        assertFalse(leftover.exists())
        repo.delete(third)
        repo.delete(fourth)
        assertTrue("the viewer's own file stays", viewers.exists())
        root.deleteRecursively()
        Unit
    }

    private fun repo(deleteWaitMs: Long = 10_000) =
        PlaylistRepository(h.db, h.http, h.playlistSyncer(), h.epgSyncer(), clock = { h.now }, deleteWaitMs = deleteWaitMs)

    /** A download that hangs until the test lets it go (at most 15 s). */
    private fun held(gate: java.util.concurrent.CountDownLatch, response: () -> MockResponse): () -> MockResponse = {
        gate.await(15, java.util.concurrent.TimeUnit.SECONDS)
        response()
    }

    private val oneChannel = "#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n"

    /** GitHub #90: a big guide still downloading held up Delete (and every other playlist) until it ended. */
    @Test
    fun deletingAPlaylistDoesNotWaitForAGuideDownload() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        h.routes["/list.m3u"] = { text("#EXTM3U url-tvg=\"${h.url("/epg.xml")}\"\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n") }
        h.routes["/epg.xml"] = held(gate) { text("<tv><channel id=\"a\"><display-name>A</display-name></channel></tv>") }
        val repo = repo()
        val id = repo.addM3uUrl("P", h.url("/list.m3u"), null, null)
        val sync = launch(Dispatchers.IO) { repo.sync(id).collect {} }
        while (h.db.channels().count(id) == 0) kotlinx.coroutines.delay(20) // the channels are in; the guide hangs
        try {
            kotlinx.coroutines.withTimeout(3_000) { repo.delete(id) }
            assertEquals(null, h.db.playlists().get(id))
        } finally {
            gate.countDown()
            sync.join()
        }
    }

    /** GitHub #90: a new playlist waited on "Connecting to your provider" while another one's guide downloaded. */
    @Test
    fun aNewPlaylistLoadsWhileAnotherOnesGuideDownloads() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        h.routes["/first.m3u"] = { text("#EXTM3U url-tvg=\"${h.url("/epg.xml")}\"\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n") }
        h.routes["/epg.xml"] = held(gate) { text("<tv><channel id=\"a\"><display-name>A</display-name></channel></tv>") }
        h.routes["/second.m3u"] = { text(oneChannel) }
        val repo = repo()
        val first = repo.addM3uUrl("First", h.url("/first.m3u"), null, null)
        val second = repo.addM3uUrl("Second", h.url("/second.m3u"), null, null)
        val sync = launch(Dispatchers.IO) { repo.sync(first).collect {} }
        while (h.db.channels().count(first) == 0) kotlinx.coroutines.delay(20)
        try {
            kotlinx.coroutines.withTimeout(3_000) { repo.syncChannels(second) }
            assertEquals(1, h.db.channels().count(second))
        } finally {
            gate.countDown()
            sync.join()
        }
    }

    /** GitHub #90: a playlist that never finishes loading (a stuck link, a JPG picked as the file) can still be deleted. */
    @Test
    fun aPlaylistThatNeverFinishesLoadingCanStillBeDeleted() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        h.routes["/stuck.m3u"] = held(gate) { text(oneChannel) }
        val repo = repo(deleteWaitMs = 300)
        val id = repo.addM3uUrl("Stuck", h.url("/stuck.m3u"), null, null)
        val sync = launch(Dispatchers.IO) { runCatching { repo.syncChannels(id) } }
        kotlinx.coroutines.delay(200) // the download is hanging now
        try {
            kotlinx.coroutines.withTimeout(3_000) { repo.delete(id) }
            assertEquals(null, h.db.playlists().get(id))
        } finally {
            gate.countDown()
            sync.join()
        }
        // The load that ended after the delete left nothing behind.
        assertEquals(0, h.db.channels().count(id))
    }

    @Test
    fun editingAPlaylistKeepsItsFavoritesAndUsesTheNewDetails() = runBlocking {
        h.routes["/old.m3u"] = { text("#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8?t=old\n") }
        h.routes["/new.m3u"] = { text("#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8?t=new\n") }
        val repo = repo()
        val id = repo.addM3uUrl("Old", h.url("/old.m3u"), null, null)
        repo.sync(id).collect {}
        h.db.favorites().toggle(id, h.db.channels().allInPlaylist(id).single().stableKey, 1)

        repo.updateM3uUrl(id, "New name", h.url("/new.m3u"), epgUrl = null, userAgent = "UA/2")
        h.now += 1_000
        repo.sync(id).collect {}

        val p = h.db.playlists().get(id)!!
        assertEquals("New name", p.name)
        assertEquals(h.url("/new.m3u"), p.url)
        assertEquals("UA/2", p.userAgent)
        assertTrue(h.db.channels().allInPlaylist(id).single().streamUrl.endsWith("t=new"))
        assertEquals("favorites survive the edit", 1, h.db.favorites().observeKeys(id).first().size)
    }

    /** A get.php link's films can only play with its login: a link edited to something else takes them away. */
    @Test
    fun editingAPanelLinkToAnotherLinkDropsItsFilmsAndSeries() = runBlocking {
        val repo = repo()
        val id = repo.addM3uUrl("Panel", "http://panel.example/get.php?username=u&password=p&type=m3u", null, null)
        h.db.vod().upsertMoviesBlocking(listOf(app.dayiplayer.data.db.MovieEntity(id, 1, "Film", null, null, null, "mp4", null, 0, 1)))
        h.db.vod().upsertSeriesBlocking(listOf(app.dayiplayer.data.db.SeriesEntity(id, 9, "Show", null, null, null, null, null, null, 0, 1)))

        repo.updateM3uUrl(id, "Panel", "http://panel2.example/get.php?username=u&password=q", epgUrl = null, userAgent = null)
        assertTrue("another panel link keeps them until its next update", h.db.vod().movie(id, 1) != null)

        repo.updateM3uUrl(id, "Panel", "http://other.example/list.m3u", epgUrl = null, userAgent = null)
        assertEquals(null, h.db.vod().movie(id, 1))
        assertEquals(null, h.db.vod().seriesItem(id, 9))
    }

    private val goodLogin = """{"user_info":{"auth":1,"status":"Active"},"server_info":{}}"""

    @Test
    fun panelLinkTheServerAcceptsIsSavedAsXtream() = runBlocking {
        h.routes["/player_api.php"] = { text(goodLogin) }
        var told: PlaylistRepository.M3uAdded? = null
        val id = repo().addM3uUrlOrXtream("Mine", h.url("/get.php?username=u&password=p&type=m3u_plus&output=hls"), null, "Box/1") { told = it }
        assertEquals(PlaylistRepository.M3uAdded.XTREAM, told)
        val p = h.db.playlists().get(id)!!
        assertEquals(PlaylistType.XTREAM, p.type)
        assertEquals("Mine", p.name)
        assertEquals("u", p.xtreamUser)
        assertEquals("p", p.xtreamPass)
        assertEquals("Box/1", p.userAgent)
        assertTrue(p.preferHls)
        assertEquals(h.url("/").trimEnd('/'), p.xtreamServer)
    }

    @Test
    fun panelLinkTheServerRefusesStaysM3u() = runBlocking {
        h.routes["/player_api.php"] = { text("""{"user_info":{"auth":0}}""") }
        val link = h.url("/get.php?username=u&password=p&type=m3u_plus")
        var told: PlaylistRepository.M3uAdded? = null
        val p = h.db.playlists().get(repo().addM3uUrlOrXtream("Mine", link, null, null) { told = it })!!
        assertEquals(PlaylistRepository.M3uAdded.PANEL_REFUSED, told)
        assertEquals(PlaylistType.M3U_URL, p.type)
        assertEquals(link, p.url)
    }

    @Test
    fun panelThatErrorsOrIsNotJsonStaysM3u() = runBlocking {
        val repo = repo()
        h.routes["/player_api.php"] = { text("oops", code = 500) }
        assertEquals(PlaylistType.M3U_URL, h.db.playlists().get(repo.addM3uUrlOrXtream("A", h.url("/get.php?username=u&password=p"), null, null))!!.type)
        h.routes["/player_api.php"] = { text("<html>not json</html>") }
        assertEquals(PlaylistType.M3U_URL, h.db.playlists().get(repo.addM3uUrlOrXtream("B", h.url("/get.php?username=u&password=p"), null, null))!!.type)
    }

    @Test
    fun linksThatAreNotAPlainPanelLinkAreNeverProbed() = runBlocking {
        var probes = 0
        h.routes["/player_api.php"] = { probes++; text(goodLogin) }
        val repo = repo()
        val link = h.url("/get.php?username=u&password=p")
        val told = mutableListOf<PlaylistRepository.M3uAdded>()
        repo.addM3uUrlOrXtream("D", link, "http://epg/x.xml", null, told::add)
        repo.addM3uUrlOrXtream("E", h.url("/list.m3u"), null, null, told::add)
        assertEquals(listOf(PlaylistRepository.M3uAdded.OWN_GUIDE, PlaylistRepository.M3uAdded.NOT_A_PANEL_LINK), told)
        assertEquals("a link with its own guide address keeps it", PlaylistType.M3U_URL, h.db.playlists().get(repo.addM3uUrlOrXtream("A", link, "http://epg/x.xml", null))!!.type)
        assertEquals("a path in front of get.php can't be an Xtream server", PlaylistType.M3U_URL, h.db.playlists().get(repo.addM3uUrlOrXtream("B", h.url("/prefix/get.php?username=u&password=p"), null, null))!!.type)
        assertEquals("an ordinary playlist", PlaylistType.M3U_URL, h.db.playlists().get(repo.addM3uUrlOrXtream("C", h.url("/list.m3u"), null, null))!!.type)
        assertEquals(0, probes)
    }

    private fun panelRoutes(auth: Int = 1) {
        h.routes["/player_api.php?username=u&password=p&action=get_live_categories"] = { text("""[{"category_id":"1","category_name":"News"}]""") }
        h.routes["/player_api.php?username=u&password=p&action=get_live_streams"] = {
            text("""[{"num":1,"name":"One","stream_id":11,"category_id":"1"},{"num":2,"name":"Two","stream_id":22,"category_id":"1"},{"num":3,"name":"Three","stream_id":33,"category_id":"1"}]""")
        }
        h.routes["/player_api.php?username=u&password=p"] = { text("""{"user_info":{"auth":$auth,"allowed_output_formats":["ts"]}}""") }
    }

    private suspend fun panelM3uPlaylist(): Long {
        val host = h.url("/").trimEnd('/')
        h.routes["/get.php"] = {
            text(
                """#EXTM3U
                |#EXTINF:-1 tvg-id="one" group-title="News",One
                |$host/live/u/p/11.ts
                |#EXTINF:-1 group-title="News",Two
                |$host/u/p/22
                |#EXTINF:-1 group-title="News",Elsewhere
                |http://cdn.example/stream/99.ts
                |""".trimMargin(),
            )
        }
        val id = repo().addM3uUrl("Panel", h.url("/get.php?username=u&password=p&type=m3u_plus&output=hls"), null, "Box/1")
        h.playlistSyncer().sync(id)
        return id
    }

    @Test
    fun convertingAPanelPlaylistKeepsWhatTheViewerChose() = runBlocking {
        panelRoutes()
        val id = panelM3uPlaylist()
        val before = h.db.channels().allInPlaylist(id).associateBy { it.name }
        val oneKey = before.getValue("One").stableKey
        val twoKey = before.getValue("Two").stableKey
        val otherKey = before.getValue("Elsewhere").stableKey
        h.db.favorites().insert(app.dayiplayer.data.db.FavoriteEntity(id, oneKey, 1L))
        h.db.history().put(app.dayiplayer.data.db.HistoryEntity(id, twoKey, 5L, 60))
        h.db.openHelper.writableDatabase.execSQL("UPDATE channel SET hidden = 1, customSort = 7 WHERE id = ${before.getValue("One").id}")
        val group = h.db.organise().insertCustomGroup(app.dayiplayer.data.db.CustomGroupEntity(playlistId = id, name = "Mine"))
        h.db.organise().addMembers(listOf(app.dayiplayer.data.db.CustomGroupMemberEntity(group, id, twoKey)))
        h.db.organise().putLinks(listOf(app.dayiplayer.data.db.ChannelLinkEntity(id, oneKey, "link"), app.dayiplayer.data.db.ChannelLinkEntity(99, "a", "link")))
        val moved = HashMap<String, String>()
        val repo = PlaylistRepository(h.db, h.http, h.playlistSyncer(), h.epgSyncer(), clock = { h.now }, onRekeyed = { _, keys -> moved.putAll(keys) })

        val result = repo.convertToXtream(id, "Home", h.url("/get.php?username=u&password=p&type=m3u_plus&output=hls"), null, "Box/2")

        assertEquals(PlaylistRepository.ConvertResult.DONE, result)
        val p = h.db.playlists().get(id)!!
        assertEquals(PlaylistType.XTREAM, p.type)
        assertEquals("Home", p.name)
        assertEquals("Box/2", p.userAgent)
        assertEquals(h.url("/").trimEnd('/'), p.xtreamServer)
        assertEquals(null, p.url)
        assertTrue(p.preferHls)
        assertEquals(mapOf(oneKey to "x:11", twoKey to "x:22"), moved)
        assertTrue(h.db.favorites().isFavorite(id, "x:11"))
        assertTrue(h.db.history().entry(id, "x:22") != null)
        assertEquals(listOf("x:22"), h.db.openHelper.readableDatabase.query("SELECT stableKey FROM custom_group_member").use { c -> generateSequence { if (c.moveToNext()) c.getString(0) else null }.toList() })
        assertEquals("linked by hand", "link", h.db.organise().linkKey(id, "x:11"))
        assertEquals("a link without a stream id keeps its key until the next load", otherKey, h.db.channels().allInPlaylist(id).first { it.name == "Elsewhere" }.stableKey)

        // The next load is an Xtream load that updates the same rows: the viewer's choices are still on them.
        h.now += 60_000 // a later load: channels the panel doesn't list any more are cleaned up by their load stamp
        h.playlistSyncer().sync(id)
        val after = h.db.channels().allInPlaylist(id).associateBy { it.stableKey }
        assertEquals(setOf("x:11", "x:22", "x:33"), after.keys)
        assertTrue("hidden survives", after.getValue("x:11").hidden)
        assertEquals("own order survives", 7, after.getValue("x:11").customSort)
        assertTrue(h.db.favorites().isFavorite(id, "x:11"))
    }

    @Test
    fun convertingWhenThePanelRefusesChangesNothing() = runBlocking {
        panelRoutes()
        val id = panelM3uPlaylist()
        panelRoutes(auth = 0)
        val link = h.url("/get.php?username=u&password=p&type=m3u_plus&output=hls")
        assertEquals(PlaylistRepository.ConvertResult.PANEL_REFUSED, repo().convertToXtream(id, "X", link, null, null))
        val p = h.db.playlists().get(id)!!
        assertEquals(PlaylistType.M3U_URL, p.type)
        assertEquals("Panel", p.name)
        assertTrue(h.db.channels().allInPlaylist(id).none { it.stableKey.startsWith("x:") })
    }

    @Test
    fun convertingALinkThatIsNotAPanelLoginIsRefusedWithoutAsking() = runBlocking {
        var probes = 0
        h.routes["/player_api.php"] = { probes++; text(goodLogin) }
        val repo = repo()
        val id = repo.addM3uUrl("List", h.url("/list.m3u"), null, null)
        assertEquals(PlaylistRepository.ConvertResult.NOT_A_PANEL_LINK, repo.convertToXtream(id, "List", h.url("/list.m3u"), null, null))
        assertEquals(PlaylistRepository.ConvertResult.NOT_A_PANEL_LINK, repo.convertToXtream(id, "List", h.url("/prefix/get.php?username=u&password=p"), null, null))
        assertEquals(0, probes)
        assertEquals(PlaylistType.M3U_URL, h.db.playlists().get(id)!!.type)
    }

    @Test
    fun settingsEntriesFollowTheirChannelsToTheNewKeys() {
        val keys = mapOf("t:one|one" to "x:11")
        assertEquals("5:x:11", rekeyedEntry("5:t:one|one", 5, keys))
        assertEquals("another playlist's entry stays", "6:t:one|one", rekeyedEntry("6:t:one|one", 5, keys))
        assertEquals("a channel that didn't move stays", "5:n:other|", rekeyedEntry("5:n:other|", 5, keys))
    }

    @Test
    fun editingAnXtreamLoginStoresTheNewServerAndPassword() = runBlocking {
        val repo = repo()
        val id = repo.addXtream("X", XtreamCredentials("old.host", "u", "p1"), preferHls = false)
        repo.updateXtream(id, "Home", XtreamCredentials("http://new.host:8080/", " u2 ", "p2"))
        val p = h.db.playlists().get(id)!!
        assertEquals("Home", p.name)
        assertEquals("http://new.host:8080", p.xtreamServer)
        assertEquals("u2", p.xtreamUser)
        assertEquals("p2", p.xtreamPass)
    }

    @Test
    fun xtreamUserAgentAndStreamFormatAreSavedAndEditable() = runBlocking {
        val repo = repo()
        val id = repo.addXtream("X", XtreamCredentials("h", "u", "p"), preferHls = false, userAgent = "Box/1")
        assertEquals("Box/1", h.db.playlists().get(id)!!.userAgent)
        repo.updateXtream(id, "X", XtreamCredentials("h", "u", "p"), preferHls = true, userAgent = " ")
        val p = h.db.playlists().get(id)!!
        assertTrue(p.preferHls)
        assertEquals("blank clears it", null, p.userAgent)
    }

    @Test
    fun guideSourcesCanBeRenamed() = runBlocking {
        val repo = repo()
        val src = repo.addEpgSource("http://epg.example/guide.xml")
        assertEquals("epg.example", h.db.epg().source(src)!!.name)
        repo.renameEpgSource(src, "  My guide ")
        assertEquals("My guide", h.db.epg().source(src)!!.name)
        repo.renameEpgSource(src, "   ")
        assertEquals("an empty name is ignored", "My guide", h.db.epg().source(src)!!.name)
    }

    @Test
    fun movingPlaylistsKeepsNewOnesLastAndTurningOneOffIsSaved() = runBlocking {
        val repo = repo()
        suspend fun add(name: String) = h.db.playlists().insert(PlaylistEntity(name = name, type = PlaylistType.M3U_URL, url = name))
        suspend fun order() = h.db.playlists().all().map { it.name }
        val a = add("A"); add("B"); val c = add("C")
        repo.move(c, up = true)
        assertEquals(listOf("A", "C", "B"), order())
        repo.move(a, up = true) // already first
        assertEquals(listOf("A", "C", "B"), order())
        add("D")
        assertEquals(listOf("A", "C", "B", "D"), order())

        repo.setEnabled(c, on = false)
        assertFalse(h.db.playlists().get(c)!!.enabled)
        repo.setEnabled(c, on = true)
        assertTrue(h.db.playlists().get(c)!!.enabled)
    }

    @Test
    fun clearingTheGuideLoadsItAgainAndUnmatchedChannelsAreListed() = runBlocking {
        val guideHits = AtomicInteger()
        h.routes["/list.m3u"] = { text("#EXTM3U url-tvg=\"${h.url("/epg.xml")}\"\n#EXTINF:-1 tvg-id=\"a\",A\nhttp://h/a.m3u8\n#EXTINF:-1,Nothing Matches\nhttp://h/b.m3u8\n") }
        h.routes["/epg.xml"] = {
            guideHits.incrementAndGet()
            text("<tv><channel id=\"a\"><display-name>A</display-name></channel><programme start=\"20261023100000 +0000\" stop=\"20261023110000 +0000\" channel=\"a\"><title>Show</title></programme></tv>")
        }
        val id = h.db.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = h.url("/list.m3u")))
        val repo = repo()
        repo.sync(id).collect {}
        assertEquals(listOf("Nothing Matches"), h.db.channels().withoutGuide(id).map { it.name })

        repo.clearGuide(id)
        assertEquals(2, guideHits.get())
        val ref = h.db.channels().allInPlaylist(id).first { it.name == "A" }.epgRef!!
        assertEquals(listOf("Show"), h.db.epg().programmesFor(listOf(ref), 0, Long.MAX_VALUE).map { it.title })
    }

    @Test
    fun addedGuideLinksCanBeMovedUpAndDown() = runBlocking {
        val repo = repo()
        val one = repo.addEpgSource("http://one/guide.xml")
        repo.addEpgSource("http://two/guide.xml")
        val three = repo.addEpgSource("http://three/guide.xml")
        suspend fun order() = repo.epgSources.first().map { it.id }
        repo.moveEpgSource(three, up = true)
        assertEquals(listOf(one, three, one + 1), order())
        repo.moveEpgSource(one, up = true) // already first
        assertEquals(listOf(one, three, one + 1), order())
    }

    /** GitHub #164: Delete hides the playlist at once, even while it waits for a load; a second tap starts no second delete. */
    /** The viewer's own groups: one that also holds another playlist's channels stays, one with only the deleted playlist's goes. */
    @Test
    fun aGroupOfSeveralPlaylistsOutlivesTheOneItWasMadeIn() = runBlocking {
        suspend fun playlist(name: String) = h.db.playlists().insert(app.dayiplayer.data.db.PlaylistEntity(name = name, type = PlaylistType.M3U_FILE, url = "content://$name"))
        val a = playlist("a")
        val b = playlist("b")
        val organise = h.db.organise()
        val mixed = organise.insertCustomGroup(app.dayiplayer.data.db.CustomGroupEntity(playlistId = a, name = "Mix"))
        val own = organise.insertCustomGroup(app.dayiplayer.data.db.CustomGroupEntity(playlistId = a, name = "Own"))
        organise.addMembers(listOf(a to mixed, b to mixed, a to own).map { (pid, group) -> app.dayiplayer.data.db.CustomGroupMemberEntity(group, pid, "k") })

        repo().delete(a)

        assertEquals(listOf(mixed to b), organise.customGroups().first().map { it.id to it.playlistId })
        assertEquals(listOf(b), organise.members(mixed).map { it.playlistId })
    }

    @Test
    fun aDeletedPlaylistLeavesTheListAtOnce() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        h.routes["/stuck.m3u"] = held(gate) { text(oneChannel) }
        val repo = repo(deleteWaitMs = 1_500)
        val id = repo.addM3uUrl("Big", h.url("/stuck.m3u"), null, null)
        val sync = launch(Dispatchers.IO) { runCatching { repo.syncChannels(id) } }
        kotlinx.coroutines.delay(200)
        val deleting = launch(Dispatchers.IO) { repo.delete(id) }
        kotlinx.coroutines.delay(200) // waiting for the load now
        try {
            assertTrue("hidden while its delete runs", repo.playlists.first().none { it.id == id })
            kotlinx.coroutines.withTimeout(1_000) { repo.delete(id) } // the second tap returns at once
            deleting.join()
            assertEquals(null, h.db.playlists().get(id))
        } finally {
            gate.countDown()
            sync.join()
        }
    }

    @Test
    fun aDeletedPlaylistTakesItsChannelLinksAlong() = runBlocking {
        val repo = repo()
        val (a, b, c) = listOf("a", "b", "c").map { repo.addM3uUrl(it, h.url("/$it.m3u"), null, null) }
        val organise = h.db.organise()
        fun link(playlist: Long, name: String, key: String) = app.dayiplayer.data.db.ChannelLinkEntity(playlist, name, key)
        organise.putLinks(listOf(link(a, "1", "pair"), link(b, "1", "pair"), link(a, "2", "three"), link(b, "2", "three"), link(c, "2", "three")))

        repo.delete(a)

        assertEquals("nothing left to link to", null, organise.linkKey(b, "1"))
        assertEquals(listOf("three", "three", null), listOf(organise.linkKey(b, "2"), organise.linkKey(c, "2"), organise.linkKey(a, "2")))
    }

    private suspend fun manyChannels(playlistId: Long, n: Int) = h.db.channels().insertAll((1..n).map {
        app.dayiplayer.data.db.ChannelEntity(
            playlistId = playlistId, stableKey = "k$it", number = it, name = "Channel $it", groupName = "G${it % 7}", logoUrl = null,
            streamUrl = "http://h/$it.ts", tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null,
            logoFallback = null, catchupDays = null, sortIndex = it, syncStamp = 1,
        )
    })

    /** GitHub #217: a big playlist (12 000 channels here, 780 000 for the viewer) goes in several short writes, all of it. */
    @Test
    fun aBigPlaylistIsDeletedWhole() = runBlocking {
        val repo = repo()
        val big = repo.addM3uUrl("Big", h.url("/big.m3u"), null, null)
        val other = repo.addM3uUrl("Other", h.url("/other.m3u"), null, null)
        manyChannels(big, 12_000)
        manyChannels(other, 3)
        repo.delete(big)
        assertEquals(null, h.db.playlists().get(big))
        assertEquals(0, h.db.channels().count(big))
        assertEquals("another playlist keeps its channels", 3, h.db.channels().count(other))
    }

    /** GitHub #217: Dayı Player closed while a deleted playlist's channels were going: the playlist stays gone, the next start clears the rest. */
    @Test
    fun whatAnInterruptedDeleteLeftIsClearedAtStart() = runBlocking {
        val repo = repo()
        val kept = repo.addM3uUrl("Kept", h.url("/kept.m3u"), null, null)
        manyChannels(kept, 2)
        val gone = repo.addM3uUrl("Gone", h.url("/gone.m3u"), null, null)
        manyChannels(gone, 6_000)
        h.db.playlists().delete(gone) // as a delete stopped right after its first write leaves it
        repo.deleteLeftovers()
        assertEquals(0, h.db.channels().count(gone))
        assertEquals(2, h.db.channels().count(kept))
    }
}
