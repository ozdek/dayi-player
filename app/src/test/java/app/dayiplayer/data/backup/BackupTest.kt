package app.dayiplayer.data.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.ChannelSort
import app.dayiplayer.data.SettingsStore
import app.dayiplayer.data.db.ChannelEntity
import app.dayiplayer.data.db.CustomGroupEntity
import app.dayiplayer.data.db.CustomGroupMemberEntity
import app.dayiplayer.data.db.EpgOrigin
import app.dayiplayer.data.db.EpgSourceEntity
import app.dayiplayer.data.db.PlaylistEntity
import app.dayiplayer.data.db.PlaylistType
import app.dayiplayer.data.db.DayiPlayerDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BackupTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private fun newDb() = Room.inMemoryDatabaseBuilder(context, DayiPlayerDatabase::class.java).allowMainThreadQueries().build()
    private fun newSettings() = SettingsStore.forFile(File(context.filesDir, "backup-test-${System.nanoTime()}.preferences_pb"))
    private val source = newDb()
    private val target = newDb()

    @After
    fun tearDown() {
        source.close()
        target.close()
    }

    /** What the provider's playlist holds: the same two channels on every load. */
    private fun channels(pid: Long) = listOf("A", "B").mapIndexed { i, k ->
        ChannelEntity(
            playlistId = pid, stableKey = k, number = i + 1, name = "Channel $k", groupName = "News", logoUrl = null,
            streamUrl = "http://h/$k.ts", tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null,
            logoFallback = null, catchupDays = null, sortIndex = i, syncStamp = 1, originalName = "Channel $k",
        )
    }

    /** The AI key costs its owner money: it stays on the device, and restoring a backup leaves the one that is there. */
    @Test
    fun theAiKeyIsNotInABackup() = runBlocking {
        val settings = newSettings()
        settings.update { it.copy(aiService = app.dayiplayer.data.ai.AiService.CLAUDE, aiKey = "sk-secret-1") }
        val json = Backup(source, settings, "0.1.0").toJson(nowMs = 42)
        assertTrue("sk-secret-1" !in json)
        assertTrue("nor in sync", SettingsStore.syncLocal("ai_key"))
        val other = newSettings()
        other.update { it.copy(aiKey = "sk-own-2") }
        Backup(target, other, "0.1.0").restore(json) {}
        val now = other.settings.first()
        assertEquals("sk-own-2", now.aiKey)
        assertEquals(app.dayiplayer.data.ai.AiService.CLAUDE, now.aiService)
    }

    @Test
    fun everythingTheViewerSetUpComesBackOnAnEmptyTv() = runBlocking {
        // A TV with a playlist (and its login), favourites, an own group, a hidden and a renamed channel,
        // a manual guide link and some settings.
        val pid = source.playlists().insert(
            PlaylistEntity(name = "My IPTV", type = PlaylistType.XTREAM, url = null, xtreamServer = "http://s", xtreamUser = "u", xtreamPass = "p"),
        )
        source.channels().insertAll(channels(pid))
        val b = source.channels().byKey(pid, "B")!!
        source.channels().setHidden(pid, listOf("A"), true)
        source.channels().setName(b.id, "My B", renamed = true)
        source.channels().setEpgOverride(b.id, "9:b.in", null)
        source.favorites().toggle(pid, "B", nowMs = 5)
        val gid = source.organise().insertCustomGroup(CustomGroupEntity(playlistId = pid, name = "Kids", position = 0))
        source.organise().addMembers(listOf(CustomGroupMemberEntity(gid, pid, "A", 0)))
        source.epg().insertSource(EpgSourceEntity(url = "http://g/guide.xml", name = "Extra guide", origin = EpgOrigin.MANUAL, priority = 0))
        val settings = newSettings()
        settings.update { it.copy(activePlaylistId = pid, channelSort = ChannelSort.NAME, zoomPercent = 120, hiddenOptionCards = setOf("option_stats")) }

        val json = Backup(source, settings, "0.1.0").toJson(nowMs = 42)
        assertEquals("Dayi Player", JSONObject(json).getString("app"))

        val restored = newSettings()
        var reloaded = emptyList<Long>()
        Backup(target, restored, "0.1.0").restore(json) { id ->
            reloaded = reloaded + id
            target.channels().insertAll(channels(id)) // what the real sync does: channels come back from the provider
        }

        assertEquals(listOf(pid), reloaded)
        val p = target.playlists().get(pid)!!
        assertEquals("My IPTV" to "p", p.name to p.xtreamPass)
        assertTrue("hidden channel stays hidden", target.channels().byKey(pid, "A")!!.hidden)
        val rb = target.channels().byKey(pid, "B")!!
        assertEquals("My B", rb.name)
        assertEquals("9:b.in", rb.epgOverride)
        assertEquals(setOf("B"), target.favorites().observeKeys(pid).first().toSet())
        assertEquals("Kids", target.organise().customGroups().first().single().name)
        assertEquals(listOf("A"), target.organise().members(gid).map { it.stableKey })
        assertEquals(listOf("Extra guide"), target.epg().observeSources().first().map { it.name })
        val s = restored.settings.first()
        assertEquals(pid, s.activePlaylistId)
        assertEquals(ChannelSort.NAME, s.channelSort)
        assertEquals(120, s.zoomPercent)
        assertEquals(setOf("option_stats"), s.hiddenOptionCards)
    }

    /** Moving to the renamed app on Google Play (owner, 8 Dec 2026): films' progress, watched marks and each title's choices come too. */
    /** Sync between devices: a device's own sync setup (and its password) never leaves it, in backups or synced setups. */
    @Test
    fun backupsAndSyncedSetupsLeaveOutThisDevicesSyncSettings() = runBlocking {
        val pid = source.playlists().insert(PlaylistEntity(name = "P", type = PlaylistType.M3U_URL, url = "http://x/list.m3u", lastSyncAt = 77))
        val settings = newSettings()
        settings.update { it.copy(activePlaylistId = pid, syncMode = "webdav", syncWebdavPass = "secret", zoomPercent = 110) }
        val backup = Backup(source, settings, "1").toJson()
        val snapshot = Backup(source, settings, "1").snapshot()
        for (json in listOf(backup, snapshot)) {
            assertTrue(json, !json.contains("sync_webdav_pass") && !json.contains("secret") && !json.contains("sync_mode"))
            assertTrue("the viewer's own settings go", json.contains("zoom"))
        }
        assertTrue("a refresh time isn't a change", !JSONObject(snapshot).getJSONObject("tables").getJSONArray("playlist").getJSONObject(0).has("lastSyncAt"))
    }

    /** Sync with the same playlists on both devices: the viewer's choices change, nothing reloads, this device's sync setup stays. */
    @Test
    fun aSyncedSetupWithTheSamePlaylistsChangesOnlyTheViewersChoices() = runBlocking {
        for (db in listOf(source, target)) {
            db.playlists().insert(PlaylistEntity(id = 1, name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
            db.channels().insertAll(channels(1))
        }
        target.channels().setHidden(1, listOf("B"), true) // hidden here, shown on the other device
        source.channels().setHidden(1, listOf("A"), true)
        source.favorites().toggle(1, "B", nowMs = 5)
        val theirs = newSettings().also { it.update { s -> s.copy(activePlaylistId = 1, zoomPercent = 130) } }
        val mine = newSettings().also { it.update { s -> s.copy(activePlaylistId = 1, syncMode = "webdav", syncWebdavUrl = "https://dav/x") } }

        var reloaded = 0
        Backup(target, mine, "1").applySync(Backup(source, theirs, "1").snapshot()) { reloaded++ }

        assertEquals("the same playlists don't reload", 0, reloaded)
        assertEquals(setOf("B"), target.favorites().observeKeys(1).first().toSet())
        assertTrue(target.channels().byKey(1, "A")!!.hidden)
        assertTrue("shown again, as on the other device", !target.channels().byKey(1, "B")!!.hidden)
        val s = mine.settings.first()
        assertEquals(130, s.zoomPercent)
        assertEquals("webdav" to "https://dav/x", s.syncMode to s.syncWebdavUrl)
    }

    /** Where each device is (its last channel and group, its profile, its own folders) isn't synced: it would count as a change all the time. */
    @Test
    fun aSyncedSetupLeavesOutWhereThisDeviceIs() = runBlocking {
        for (db in listOf(source, target)) db.playlists().insert(PlaylistEntity(id = 1, name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        val theirs = newSettings().also { it.update { s -> s.copy(activePlaylistId = 1, lastGroup = "Sports", lastChannelKey = "A", activeProfileId = 2, zoomPercent = 130) } }
        val mine = newSettings().also { it.update { s -> s.copy(activePlaylistId = 1, lastGroup = "News", lastChannelKey = "B", activeProfileId = 1) } }
        val snapshot = Backup(source, theirs, "1").snapshot()
        assertTrue(snapshot, !snapshot.contains("last_group") && !snapshot.contains("last_channel_key") && !snapshot.contains("active_profile"))
        assertTrue("a backup still keeps them", Backup(source, theirs, "1").toJson().contains("last_group"))
        Backup(target, mine, "1").applySync(snapshot) {}
        val s = mine.settings.first()
        assertEquals(130, s.zoomPercent)
        assertEquals(Triple("News", "B", 1L), Triple(s.lastGroup, s.lastChannelKey, s.activeProfileId))
    }

    /** The whole way round with the real setup: this device sends, the other device adds a favourite, it arrives here. */
    @Test
    fun aFavouriteAddedOnTheOtherDeviceArrivesThroughSync() = runBlocking {
        source.playlists().insert(PlaylistEntity(id = 1, name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        source.channels().insertAll(channels(1))
        val settings = newSettings().also { it.update { s -> s.copy(activePlaylistId = 1) } }
        val side = object : SyncSide {
            val b = Backup(source, settings, "1")
            override suspend fun snapshot() = b.snapshot()
            override suspend fun apply(json: String) = b.applySync(json) {}
            override suspend fun isEmpty() = false
        }
        val store = object : SyncStore {
            override val id = "mem"
            var json: String? = null
            override suspend fun read() = json
            override suspend fun write(json: String) { this.json = json }
        }
        val bases = object : SyncBases {
            val m = HashMap<String, String>()
            override suspend fun get(storeId: String) = m[storeId]
            override suspend fun set(storeId: String, state: String) { m[storeId] = state }
        }
        val engine = SyncEngine(side, bases)
        assertEquals(SyncResult.SENT, engine.sync(store))
        assertEquals(SyncResult.IN_SYNC, engine.sync(store))
        val other = JSONObject(store.json!!)
        other.getJSONObject("tables").getJSONArray("favorite").put(JSONObject().put("playlistId", 1).put("stableKey", "B").put("addedAt", 5).put("position", 0))
        store.json = other.toString()
        assertEquals(SyncResult.RECEIVED, engine.sync(store))
        assertEquals(setOf("B"), source.favorites().observeKeys(1).first().toSet())
        assertEquals(SyncResult.IN_SYNC, engine.sync(store))
    }

    /** Other playlists on the other device: they come over and load, as in a restore. */
    @Test
    fun aSyncedSetupWithOtherPlaylistsLoadsThem() = runBlocking {
        val pid = source.playlists().insert(PlaylistEntity(name = "Theirs", type = PlaylistType.M3U_URL, url = "http://x/theirs.m3u"))
        target.playlists().insert(PlaylistEntity(name = "Mine", type = PlaylistType.M3U_URL, url = "http://x/mine.m3u"))
        val reloaded = ArrayList<Long>()
        Backup(target, newSettings(), "1").applySync(Backup(source, newSettings(), "1").snapshot()) { reloaded += it }
        assertEquals(listOf(pid), reloaded)
        assertEquals(listOf("Theirs"), target.playlists().all().map { it.name })
    }

    /** A device's real database and settings, syncing with [store]. */
    private inner class Synced(val db: DayiPlayerDatabase, val settings: SettingsStore, store: SyncStore) {
        val loaded = ArrayList<Long>()
        private val backup = Backup(db, settings, "1")
        private val engine = SyncEngine(
            object : SyncSide {
                override suspend fun snapshot() = backup.snapshot()
                override suspend fun apply(json: String) = backup.applySync(json) { id -> loaded += id; if (db.channels().count(id) == 0) db.channels().insertAll(channels(id)) }
                override suspend fun isEmpty() = db.playlists().all().isEmpty()
                override suspend fun absent(channels: Set<Pair<Long, String>>) = backup.absent(channels)
            },
            object : SyncBases {
                var state: String? = null
                override suspend fun get(storeId: String) = state
                override suspend fun set(storeId: String, state: String) { this.state = state }
            },
        )
        val sync: suspend () -> SyncResult = { engine.sync(store, onFailure = { throw it }) }
    }

    private class MemoryStore : SyncStore {
        override val id = "mem"
        var json: String? = null
        override suspend fun read() = json
        override suspend fun write(json: String) { this.json = json }
    }

    /** Two real databases: both change things between syncs, with a profile each, and both end up with everything. */
    @Test
    fun twoDevicesThatBothChangedEndUpAlike() = runBlocking {
        val store = MemoryStore()
        val tv = Synced(source, newSettings(), store)
        val phone = Synced(target, newSettings(), store)
        val pid = source.playlists().insert(PlaylistEntity(name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        source.channels().insertAll(channels(pid))
        source.favorites().toggle(pid, "A", nowMs = 5)
        tv.settings.update { it.copy(activePlaylistId = pid, zoomPercent = 110) }
        assertEquals(SyncResult.SENT, tv.sync())
        assertEquals(SyncResult.RECEIVED, phone.sync())
        assertEquals("a new device loads the playlist", listOf(pid), phone.loaded)

        source.history().record(pid, "A", nowMs = 10, watchedSec = 60)
        source.channels().setHidden(pid, listOf("A"), true)
        target.history().record(pid, "B", nowMs = 20, watchedSec = 60)
        target.channels().setName(target.channels().byKey(pid, "A")!!.id, "Mine", renamed = true)
        target.favorites().toggle(pid, "A", nowMs = 6) // off
        // Both add a playlist, and both databases give it the same number.
        val tvs = source.playlists().insert(PlaylistEntity(name = "TV's", type = PlaylistType.M3U_URL, url = "http://x/tv.m3u"))
        val phones = target.playlists().insert(PlaylistEntity(name = "Phone's", type = PlaylistType.M3U_URL, url = "http://x/phone.m3u"))
        assertEquals(tvs, phones)
        source.channels().insertAll(channels(tvs)); target.channels().insertAll(channels(phones))
        source.favorites().toggle(tvs, "B", nowMs = 7); target.channels().setHidden(phones, listOf("B"), true)

        assertEquals(SyncResult.SENT, tv.sync())
        assertEquals(SyncResult.MERGED, phone.sync())
        assertEquals(SyncResult.RECEIVED, tv.sync())
        assertEquals(SyncResult.IN_SYNC, phone.sync())
        assertEquals(SyncResult.IN_SYNC, tv.sync())

        for (d in listOf(tv, phone)) {
            val id = d.db.playlists().all().associate { it.url!!.substringAfterLast('/') to it.id }
            assertEquals(setOf("list.m3u", "tv.m3u", "phone.m3u"), id.keys)
            assertEquals(setOf("A", "B"), d.db.history().run { listOf("A", "B").filter { k -> entry(pid, k) != null } }.toSet())
            val a = d.db.channels().byKey(pid, "A")!!
            assertTrue("hidden on the TV, renamed on the phone", a.hidden && a.renamed && a.name == "Mine")
            assertEquals("the favourite taken off stays off", emptySet<String>(), d.db.favorites().observeKeys(pid).first().toSet())
            assertEquals(setOf("B"), d.db.favorites().observeKeys(id.getValue("tv.m3u")).first().toSet())
            assertTrue(d.db.channels().byKey(id.getValue("phone.m3u"), "B")!!.hidden)
            assertTrue(!d.db.channels().byKey(id.getValue("tv.m3u"), "B")!!.hidden)
        }
        assertEquals("only the other's new playlist loads", 1, tv.loaded.size)
        assertEquals(2, phone.loaded.size)

        // A channel shown again and a playlist removed reach the other device too.
        source.channels().setHidden(pid, listOf("A"), false)
        source.playlists().delete(tvs); source.favorites().clear(tvs); source.channels().deleteAll(tvs)
        tv.sync()
        assertEquals(SyncResult.RECEIVED, phone.sync())
        val a = target.channels().byKey(pid, "A")!!
        assertTrue(!a.hidden && a.name == "Mine")
        assertEquals(setOf("list.m3u", "phone.m3u"), target.playlists().all().map { it.url!!.substringAfterLast('/') }.toSet())
    }

    /** The TV on Ali's profile, the phone on Ayşe's: each keeps their own favourites in front, and has the other's behind. */
    @Test
    fun aSyncKeepsEachDeviceOnItsOwnProfile() = runBlocking {
        val store = MemoryStore()
        val tv = Synced(source, newSettings(), store)
        val phone = Synced(target, newSettings(), store)
        val pid = source.playlists().insert(PlaylistEntity(name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        source.channels().insertAll(channels(pid))
        source.favorites().toggle(pid, "A", nowMs = 5)
        val people = app.dayiplayer.data.Profiles(source, tv.settings)
        val ali = people.enable("Ali")
        val ayse = people.add("Ayşe", kids = false, allowed = emptySet())
        tv.sync(); phone.sync()
        assertEquals("a new device starts on the first profile", ali, phone.settings.settings.first().activeProfileId)
        assertEquals(setOf("A"), target.favorites().observeKeys(pid).first().toSet())

        val onPhone = app.dayiplayer.data.Profiles(target, phone.settings)
        onPhone.switchTo(ayse)
        target.favorites().toggle(pid, "B", nowMs = 6)
        phone.sync(); tv.sync()
        assertEquals("the TV is still Ali's", ali to setOf("A"), tv.settings.settings.first().activeProfileId to source.favorites().observeKeys(pid).first().toSet())
        assertEquals("the phone Ayşe's", ayse to setOf("B"), phone.settings.settings.first().activeProfileId to target.favorites().observeKeys(pid).first().toSet())
        people.switchTo(ayse)
        assertEquals(setOf("B"), source.favorites().observeKeys(pid).first().toSet())
        assertEquals(SyncResult.IN_SYNC, tv.sync())
    }

    /** One app under three names (Dayi Player on GitHub, TVphile on Google Play, Couchwave TV before): each one's backup restores in the other. */
    @Test
    fun aBackupFromTheAppsOtherNamesRestores() = runBlocking {
        val pid = source.playlists().insert(PlaylistEntity(name = "From Play", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        for (name in listOf("TVphile", "Couchwave", "Dayi Player")) {
            val json = JSONObject(Backup(source, newSettings(), "1.0.0").toJson()).put("app", name).toString()
            val into = newDb()
            Backup(into, newSettings(), "0.8.6").restore(json) {}
            assertEquals(name, "From Play", into.playlists().get(pid)!!.name)
            into.close()
        }
        assertTrue("another app's backup is refused", runCatching {
            Backup(newDb(), newSettings(), "0.8.6").restore(JSONObject(Backup(source, newSettings(), "1.0.0").toJson()).put("app", "Other").toString()) {}
        }.isFailure)
    }

    @Test
    fun filmProgressWatchedMarksAndTitleChoicesComeBack() = runBlocking {
        val pid = source.playlists().insert(PlaylistEntity(name = "VOD", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        source.openHelper.writableDatabase.run {
            execSQL("INSERT INTO watch_progress (playlistId, itemKey, title, poster, positionMs, durationMs, updatedAt, finished) VALUES ($pid, 'movie:7', 'Film', NULL, 600000, 5400000, 1, 0)")
            execSQL("INSERT INTO vod_mark (playlistId, itemKey, kind, addedAt) VALUES ($pid, 'movie:7', 1, 2)")
            execSQL("INSERT INTO title_pref (playlistId, titleKey, audioLang, textLang, subtitleOffsetMs) VALUES ($pid, 'movie:7', 'tr', 'en', -1500)")
        }
        source.openHelper.writableDatabase.execSQL("INSERT INTO vod_mark (playlistId, itemKey, kind, addedAt) VALUES ($pid, 'movie:8', 5, 2)")
        val settings = newSettings().also {
            it.update { s -> s.withSubtitleOffsets(400, mapOf("$pid:ch1" to -800, "$pid:k=v" to 2500)) }
        }
        val json = Backup(source, settings, "0.8.4").toJson(nowMs = 42)
        val restoredSettings = newSettings()
        Backup(target, restoredSettings, "0.8.4").restore(json) {}
        assertEquals("what is for adults is found again on each device", false, "movie:8" in json)

        fun count(sql: String) = target.openHelper.readableDatabase.query(sql).use { it.moveToFirst(); it.getInt(0) }
        assertEquals("where the film was stopped", 1, count("SELECT COUNT(*) FROM watch_progress WHERE itemKey = 'movie:7' AND positionMs = 600000"))
        assertEquals("its mark", 1, count("SELECT COUNT(*) FROM vod_mark WHERE itemKey = 'movie:7'"))
        assertEquals("its audio, subtitle and sync choice", 1, count("SELECT COUNT(*) FROM title_pref WHERE titleKey = 'movie:7' AND audioLang = 'tr' AND textLang = 'en' AND subtitleOffsetMs = -1500"))
        val rs = restoredSettings.settings.first()
        assertEquals(400, rs.subtitleOffsetMs)
        assertEquals(mapOf("$pid:ch1" to -800, "$pid:k=v" to 2500), rs.channelSubtitleOffsets)
    }

    /** GitHub #45: a restore cut short (the app closed, the provider slow) leaves its playlists to load at the next start. */
    @Test
    fun aRestoredPlaylistLoadsAgainWhenItsReloadDidNotFinish() = runBlocking {
        val pid = source.playlists().insert(PlaylistEntity(name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/l.m3u", lastSyncAt = 1_000))
        val json = Backup(source, newSettings(), "0.1.0").toJson(nowMs = 42)
        Backup(target, newSettings(), "0.1.0").restore(json) { throw java.io.IOException("provider unreachable") }
        assertEquals("not loaded yet, so the next start loads it", null, target.playlists().get(pid)!!.lastSyncAt)
    }

    @Test
    fun aBackupThatCantBeWrittenLeavesEverythingAsItWas() = runBlocking {
        val pid = target.playlists().insert(PlaylistEntity(name = "Mine", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        target.favorites().toggle(pid, "A", nowMs = 1)
        // A playlist row without its name (NOT NULL): the insert fails half-way through the restore.
        val broken = """{"app":"Dayi Player","format":1,"tables":{"playlist":[{"id":7,"type":"M3U_URL"}]},"settings":{}}"""
        assertTrue(runCatching { Backup(target, newSettings(), "0.2.3").restore(broken) {} }.isFailure)
        assertEquals(listOf("Mine"), target.playlists().all().map { it.name })
        assertEquals(setOf("A"), target.favorites().observeKeys(pid).first().toSet())
    }

    @Test
    fun aBackupFromANewerVersionWithExtraColumnsStillRestores() = runBlocking {
        val pid = source.playlists().insert(PlaylistEntity(name = "My IPTV", type = PlaylistType.M3U_URL, url = "http://x/list.m3u"))
        val json = JSONObject(Backup(source, newSettings(), "0.2.3").toJson())
        json.getJSONObject("tables").getJSONArray("playlist").getJSONObject(0).put("someFutureColumn", 5)
        Backup(target, newSettings(), "0.2.3").restore(json.toString()) {}
        assertEquals("My IPTV", target.playlists().get(pid)!!.name)
    }

    @Test
    fun ownGroupsAcrossPlaylistsComeBackAndOlderBackupsStillRestore() = runBlocking {
        val a = source.playlists().insert(PlaylistEntity(name = "A", type = PlaylistType.M3U_URL, url = "http://x/a.m3u"))
        val b = source.playlists().insert(PlaylistEntity(name = "B", type = PlaylistType.M3U_URL, url = "http://x/b.m3u"))
        val gid = source.organise().insertCustomGroup(CustomGroupEntity(playlistId = a, name = "Sport"))
        source.organise().addMembers(listOf(CustomGroupMemberEntity(gid, a, "A", 0), CustomGroupMemberEntity(gid, b, "A", 1), CustomGroupMemberEntity(gid, b, "B", 2)))
        val json = Backup(source, newSettings(), "1").toJson()
        Backup(target, newSettings(), "1").restore(json) {}
        assertEquals(listOf(a to "A", b to "A", b to "B"), target.organise().members(gid).map { it.playlistId to it.stableKey })

        // A backup made before: members without a playlist, and one of a group that is gone.
        val old = JSONObject(json)
        val members = org.json.JSONArray()
            .put(JSONObject().put("groupId", gid).put("stableKey", "B").put("position", 0))
            .put(JSONObject().put("groupId", 999).put("stableKey", "X").put("position", 0))
        old.getJSONObject("tables").put("custom_group_member", members)
        val fresh = newDb()
        try {
            Backup(fresh, newSettings(), "1").restore(old.toString()) {}
            assertEquals(listOf(a to "B"), fresh.organise().members(gid).map { it.playlistId to it.stableKey })
        } finally {
            fresh.close()
        }
    }

    @Test
    fun aSyncedSetupCarriesOwnGroupsAcrossPlaylists() = runBlocking {
        for (db in listOf(source, target)) {
            db.playlists().insert(PlaylistEntity(id = 1, name = "A", type = PlaylistType.M3U_URL, url = "http://x/a.m3u"))
            db.playlists().insert(PlaylistEntity(id = 2, name = "B", type = PlaylistType.M3U_URL, url = "http://x/b.m3u"))
        }
        val gid = source.organise().insertCustomGroup(CustomGroupEntity(playlistId = 1, name = "Sport"))
        source.organise().addMembers(listOf(CustomGroupMemberEntity(gid, 1, "A", 0), CustomGroupMemberEntity(gid, 2, "A", 1)))
        Backup(target, newSettings(), "1").applySync(Backup(source, newSettings(), "1").snapshot()) {}
        assertEquals(listOf("Sport"), target.organise().customGroups().first().map { it.name })
        assertEquals(listOf(1L to "A", 2L to "A"), target.organise().members(gid).map { it.playlistId to it.stableKey })
    }

    @Test
    fun channelsLinkedByHandComeAlongInABackupAndASync() = runBlocking {
        for (db in listOf(source, target)) {
            db.playlists().insert(PlaylistEntity(id = 1, name = "A", type = PlaylistType.M3U_URL, url = "http://x/a.m3u"))
            db.playlists().insert(PlaylistEntity(id = 2, name = "B", type = PlaylistType.M3U_URL, url = "http://x/b.m3u"))
        }
        fun links(db: DayiPlayerDatabase) = runBlocking { listOf(db.organise().linkKey(1, "A"), db.organise().linkKey(2, "B")) }
        source.organise().putLinks(listOf(app.dayiplayer.data.db.ChannelLinkEntity(1, "A", "k"), app.dayiplayer.data.db.ChannelLinkEntity(2, "B", "k")))
        Backup(target, newSettings(), "1").applySync(Backup(source, newSettings(), "1").snapshot()) {}
        assertEquals("synced", listOf("k", "k"), links(target))
        source.organise().removeLink(2, "B"); source.organise().clearLoneLinks()
        Backup(target, newSettings(), "1").applySync(Backup(source, newSettings(), "1").snapshot()) {}
        assertEquals("taken out there, taken out here", listOf(null, null), links(target))

        source.organise().putLinks(listOf(app.dayiplayer.data.db.ChannelLinkEntity(1, "A", "k"), app.dayiplayer.data.db.ChannelLinkEntity(2, "B", "k")))
        val json = Backup(source, newSettings(), "1").toJson()
        Backup(target, newSettings(), "1").restore(json) {}
        assertEquals("restored", listOf("k", "k"), links(target))
        Backup(target, newSettings(), "1").restore(JSONObject(json).apply { remove("channelLinks") }.toString()) {}
        assertEquals("an older backup has none", listOf(null, null), links(target))
    }

    @Test
    fun otherFilesAreRefused() = runBlocking {
        val r = runCatching { Backup(target, newSettings(), "0.1.0").restore("""{"app":"Other"}""") {} }
        assertTrue(r.isFailure)
    }
}
