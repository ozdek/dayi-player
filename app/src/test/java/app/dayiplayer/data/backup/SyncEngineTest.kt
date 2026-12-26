package app.dayiplayer.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Sync between devices: which way each playlist, favourite, channel choice and setting goes, by what changed since the last sync. */
@RunWith(AndroidJUnit4::class)
class SyncEngineTest {

    private fun row(vararg v: Pair<String, Any?>) = JSONObject().apply { v.forEach { (k, x) -> put(k, x ?: JSONObject.NULL) } }

    /** A device's setup, edited as its viewer would. */
    private class Setup {
        val tables = sortedMapOf<String, MutableList<JSONObject>>()
        val channels = ArrayList<JSONObject>()
        val auto = ArrayList<JSONObject>()
        val settings = JSONObject()
        fun table(t: String) = tables.getOrPut(t) { ArrayList() }
        fun json(at: Long = 1) = JSONObject().put("app", "Dayi Player").put("format", 1).put("createdAt", at).put("version", "x")
            .put("tables", JSONObject().apply { tables.forEach { (t, r) -> put(t, JSONArray(r)) } })
            .put("channels", JSONArray(channels)).put("autoSources", JSONArray(auto)).put("settings", settings).toString()
    }

    private fun Setup.playlist(id: Long, url: String = "http://p/$id", name: String = "P$id") = apply {
        table("playlist") += row("id" to id, "name" to name, "type" to "M3U_URL", "url" to url, "xtreamServer" to null, "xtreamUser" to null, "enabled" to 1)
    }
    private fun Setup.favourite(key: String, playlist: Long = 1) = apply { table("favorite") += row("playlistId" to playlist, "stableKey" to key, "addedAt" to 1, "position" to 0) }
    private fun Setup.watched(key: String, at: Long, sec: Long = 10, playlist: Long = 1) =
        apply { table("history") += row("playlistId" to playlist, "stableKey" to key, "lastWatchedAt" to at, "totalWatchSec" to sec) }
    private fun Setup.channel(key: String, hidden: Int = 0, renamed: String? = null, playlist: Long = 1, guide: String? = null) = apply {
        channels += row("playlistId" to playlist, "stableKey" to key, "hidden" to hidden, "customSort" to null, "name" to (renamed ?: "Provider's $key"),
            "renamed" to (if (renamed != null) 1 else 0), "epgOverride" to guide, "ownNumber" to null)
    }
    private fun Setup.set(key: String, type: String, value: Any) = apply { settings.put(key, JSONObject().put("t", type).put("v", value)) }
    private fun setup(change: Setup.() -> Unit = {}) = Setup().playlist(1).apply(change)

    private class Device(var json: String, var empty: Boolean = false, val missing: Set<Pair<Long, String>> = emptySet(), val keeps: (String) -> String = { it }) : SyncSide {
        var applied = 0
        override suspend fun snapshot() = json
        override suspend fun apply(json: String) { applied++; this.json = keeps(json); empty = false }
        override suspend fun isEmpty() = empty
        override suspend fun absent(channels: Set<Pair<Long, String>>) = channels.intersect(missing)
    }

    private open class Store(var json: String? = null) : SyncStore {
        override val id = "test"
        var writes = 0
        override suspend fun read() = json
        override suspend fun write(json: String) { writes++; this.json = json }
    }

    private class Bases(val old: Pair<String?, String?> = null to null) : SyncBases {
        val map = HashMap<String, String>()
        override suspend fun get(storeId: String) = map[storeId]
        override suspend fun set(storeId: String, state: String) { map[storeId] = state }
        override suspend fun legacy(storeId: String) = old
    }

    private fun rows(json: String?, table: String): List<JSONObject> = JSONObject(json!!).let { o -> if (table == "channels") o.getJSONArray("channels") else o.getJSONObject("tables").getJSONArray(table) }
        .let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private fun keys(json: String?, table: String, column: String = "stableKey") = rows(json, table).map { it.getString(column) }.sorted()
    private fun setting(json: String?, key: String): Any? = JSONObject(json!!).getJSONObject("settings").optJSONObject(key)?.get("v")
    private fun list(v: Any?) = (v as JSONArray).let { a -> (0 until a.length()).map { a.getString(it) }.sorted() }

    /** Two devices that synced once, with [start] on both. */
    private inner class Pair2(start: Setup.() -> Unit = {}) {
        val store = Store()
        val tv = Device(setup(start).json())
        val phone = Device(Setup().json(), empty = true)
        private val tvEngine = SyncEngine(tv, Bases())
        private val phoneEngine = SyncEngine(phone, Bases())
        suspend fun tvSyncs() = tvEngine.sync(store, onFailure = { throw it })
        suspend fun phoneSyncs() = phoneEngine.sync(store, onFailure = { throw it })
        init { runBlocking { assertEquals(SyncResult.SENT, tvSyncs()); assertEquals("a new device takes the setup", SyncResult.RECEIVED, phoneSyncs()) } }
        /** Until both have everything. */
        suspend fun settle() { tvSyncs(); phoneSyncs(); tvSyncs(); assertEquals(SyncResult.IN_SYNC, phoneSyncs()); assertEquals(SyncResult.IN_SYNC, tvSyncs()) }
        fun both(check: (String) -> Unit) { check(tv.json); check(phone.json); check(store.json!!) }
    }

    private fun Device.edit(change: JSONObject.() -> Unit) { json = JSONObject(json).apply(change).toString() }
    private fun JSONObject.add(table: String, r: JSONObject) {
        val o = if (table == "channels") this else getJSONObject("tables")
        (o.optJSONArray(table) ?: JSONArray().also { o.put(table, it) }).put(r)
    }
    private fun JSONObject.removeRows(table: String, which: (JSONObject) -> Boolean) {
        val a = if (table == "channels") getJSONArray(table) else getJSONObject("tables").getJSONArray(table)
        val kept = (0 until a.length()).map { a.getJSONObject(it) }.filterNot(which)
        if (table == "channels") put(table, JSONArray(kept)) else getJSONObject("tables").put(table, JSONArray(kept))
    }
    private fun one(change: Setup.() -> Unit, table: String) = Setup().apply(change).let { if (table == "channels") it.channels.single() else it.table(table).single() }

    @Test
    fun nothingChangedSendsNothing() = runBlocking {
        val p = Pair2 { favourite("a"); channel("x", hidden = 1); set("zoom_percent", "i", 110) }
        val writes = p.store.writes
        p.tv.json = JSONObject(p.tv.json).put("createdAt", 99).toString()
        assertEquals("the time it was made doesn't count", SyncResult.IN_SYNC, p.tvSyncs())
        assertEquals(writes, p.store.writes)
        assertEquals(0, p.tv.applied)
    }

    /** What the user asked for: both devices watched and hid something since the last sync, and nothing gets lost. */
    @Test
    fun whatBothDevicesWatchedAndHidIsKeptOnBoth() = runBlocking {
        val p = Pair2 { watched("a", at = 1, sec = 100); channel("x", hidden = 1) }
        p.tv.edit { add("history", one({ watched("tv", at = 5) }, "history")); add("channels", one({ channel("y", hidden = 1) }, "channels")) }
        p.phone.edit {
            add("history", one({ watched("phone", at = 6) }, "history")); add("channels", one({ channel("z", hidden = 1) }, "channels"))
            removeRows("channels") { it.getString("stableKey") == "x" } // shown again
        }
        assertEquals(SyncResult.SENT, p.tvSyncs())
        assertEquals(SyncResult.MERGED, p.phoneSyncs())
        assertEquals(SyncResult.RECEIVED, p.tvSyncs())
        p.both { assertEquals(listOf("a", "phone", "tv"), keys(it, "history")); assertEquals(listOf("y", "z"), keys(it, "channels")) }
        assertEquals(SyncResult.IN_SYNC, p.phoneSyncs())
    }

    @Test
    fun aChannelWatchedOnBothKeepsTheLaterTimeAndBothWatchTimes() = runBlocking {
        val p = Pair2 { watched("a", at = 1, sec = 100) }
        for ((d, at, sec) in listOf(Triple(p.tv, 9L, 130L), Triple(p.phone, 7L, 105L))) d.edit { removeRows("history") { true }; add("history", one({ watched("a", at, sec) }, "history")) }
        p.settle()
        p.both { j -> rows(j, "history").single().let { assertEquals(9L to 135L, it.getLong("lastWatchedAt") to it.getLong("totalWatchSec")) } }
    }

    @Test
    fun aFilmGoesOnWhereItWasWatchedLast() = runBlocking {
        fun at(ms: Long, updated: Long) = row("playlistId" to 1, "itemKey" to "movie:7", "title" to "Film", "positionMs" to ms, "durationMs" to 100, "updatedAt" to updated)
        val p = Pair2 { table("watch_progress") += at(10, 1) }
        p.tv.edit { removeRows("watch_progress") { true }; add("watch_progress", at(50, 5)) }
        p.phone.edit { removeRows("watch_progress") { true }; add("watch_progress", at(20, 9)) }
        p.settle()
        p.both { assertEquals(20, rows(it, "watch_progress").single().getInt("positionMs")) }
    }

    /** One device hides a channel, the other renames the same one. */
    @Test
    fun differentChoicesForTheSameChannelAreBothKept() = runBlocking {
        val p = Pair2()
        p.tv.edit { add("channels", one({ channel("x", hidden = 1) }, "channels")) }
        p.phone.edit { add("channels", one({ channel("x", renamed = "Mine") }, "channels")) }
        p.settle()
        p.both { j -> rows(j, "channels").single().let { assertEquals(Triple(1, 1, "Mine"), Triple(it.getInt("hidden"), it.getInt("renamed"), it.getString("name"))) } }
    }

    @Test
    fun aFavouriteRemovedOnOneDeviceDoesNotComeBack() = runBlocking {
        val p = Pair2 { favourite("a"); favourite("b") }
        p.phone.edit { removeRows("favorite") { it.getString("stableKey") == "a" } }
        p.tv.edit { add("favorite", one({ favourite("c") }, "favorite")) }
        p.settle()
        p.both { assertEquals(listOf("b", "c"), keys(it, "favorite")) }
    }

    /** Both devices numbered their new playlist 2: they are two playlists, each with its own favourites. */
    @Test
    fun aPlaylistAddedOnEachDeviceMeansTwoPlaylistsOnBoth() = runBlocking {
        val p = Pair2()
        for ((d, who) in listOf(p.tv to "tv", p.phone to "phone")) d.edit {
            add("playlist", one({ playlist(2, "http://$who") }, "playlist")); add("favorite", one({ favourite("$who's", 2) }, "favorite"))
            getJSONObject("settings").put("locked_channels", JSONObject().put("t", "ss").put("v", JSONArray(listOf("2:$who's"))))
        }
        p.settle()
        for (json in listOf(p.tv.json, p.phone.json, p.store.json!!)) {
            val urls = rows(json, "playlist").associate { it.getLong("id") to it.getString("url") }
            assertEquals(setOf("http://p/1", "http://tv", "http://phone"), urls.values.toSet())
            assertEquals(setOf("http://tv" to "tv's", "http://phone" to "phone's"), rows(json, "favorite").map { urls[it.getLong("playlistId")] to it.getString("stableKey") }.toSet())
            assertEquals(setOf("http://tv" to "tv's", "http://phone" to "phone's"), list(setting(json, "locked_channels")).map { urls[it.substringBefore(':').toLong()] to it.substringAfter(':') }.toSet())
        }
        assertEquals("a device's own playlists keep their number", "http://phone", rows(p.phone.json, "playlist").single { it.getLong("id") == 2L }.getString("url"))
        assertEquals("http://tv", rows(p.tv.json, "playlist").single { it.getLong("id") == 2L }.getString("url"))
        // Removed on one: gone everywhere, and only that one.
        p.phone.edit { removeRows("playlist") { it.getString("url") == "http://tv" }; removeRows("favorite") { it.getString("stableKey") == "tv's" } }
        p.settle()
        p.both { assertEquals(listOf("http://p/1", "http://phone"), keys(it, "playlist", "url")); assertEquals(listOf("phone's"), keys(it, "favorite")) }
    }

    @Test
    fun aPlaylistOneDeviceChangedAndTheOtherRemovedStaysWithWhatWasInIt() = runBlocking {
        val p = Pair2 { playlist(2); favourite("a", 2); table("custom_group") += row("id" to 4, "playlistId" to 2, "name" to "G", "position" to 0); table("custom_group_member") += row("groupId" to 4, "stableKey" to "a", "position" to 0) }
        p.tv.edit { rowsOf("playlist").single { it.getLong("id") == 2L }.put("url", "http://new") }
        p.phone.edit { removeRows("playlist") { it.getLong("id") == 2L }; for (t in listOf("favorite", "custom_group", "custom_group_member")) removeRows(t) { true } }
        p.settle()
        p.both {
            assertEquals(listOf("http://new", "http://p/1"), keys(it, "playlist", "url"))
            assertEquals(listOf("a"), keys(it, "favorite")); assertEquals(listOf("a"), keys(it, "custom_group_member"))
        }
    }

    private fun members(json: String?) = rows(json, "custom_group_member").map { it.getLong("playlistId") to it.getString("stableKey") }.sortedBy { it.toString() }

    @Test
    fun aGroupOfTwoPlaylistsFollowsThemWhenTheDevicesNumberThemDifferently() = runBlocking {
        val p = Pair2()
        p.phone.edit { add("playlist", one({ playlist(2, "http://phone") }, "playlist")) }
        p.tv.edit {
            add("playlist", one({ playlist(2, "http://tv") }, "playlist"))
            add("custom_group", row("id" to 4, "playlistId" to 1, "name" to "Mix", "position" to 0))
            add("custom_group_member", row("groupId" to 4, "playlistId" to 1, "stableKey" to "a", "position" to 0))
            add("custom_group_member", row("groupId" to 4, "playlistId" to 2, "stableKey" to "a", "position" to 1))
            getJSONObject("settings").put("locked_playlists", JSONObject().put("t", "ss").put("v", JSONArray(listOf("2"))))
        }
        p.settle()
        p.both { json ->
            val urls = rows(json, "playlist").associate { it.getLong("id") to it.getString("url") }
            assertEquals(setOf("http://p/1" to "a", "http://tv" to "a"), members(json).map { urls[it.first] to it.second }.toSet())
            assertEquals("the lock stays on its playlist", listOf("http://tv"), list(setting(json, "locked_playlists")).map { urls[it.toLong()] })
        }
    }

    /** A device on an older version sends a group's channels without their playlist: the group's own is only a guess. */
    @Test
    fun anOlderDeviceDoesNotMoveAGroupsChannelsToAnotherPlaylist() = runBlocking {
        val p = Pair2 {
            playlist(2)
            table("custom_group") += row("id" to 4, "playlistId" to 1, "name" to "Mix", "position" to 0)
            table("custom_group_member") += row("groupId" to 4, "playlistId" to 1, "stableKey" to "a", "position" to 0)
            table("custom_group_member") += row("groupId" to 4, "playlistId" to 2, "stableKey" to "b", "position" to 1)
        }
        p.store.json = JSONObject(p.store.json!!).apply { rowsOf("custom_group_member").forEach { it.remove("playlistId") }; add("favorite", one({ favourite("c") }, "favorite")) }.toString()
        p.settle()
        assertEquals(listOf(1L to "a", 2L to "b"), members(p.tv.json))
        assertEquals(listOf(1L to "a", 2L to "b"), members(p.store.json))
        assertEquals(listOf("c"), keys(p.tv.json, "favorite"))
    }

    /** Its update gave every channel of a group the group's own playlist; the others know better. */
    @Test
    fun aDeviceUpdatedLaterTakesAGroupsPlaylistsFromTheOthers() = runBlocking {
        fun group(second: Long) = setup {
            playlist(2)
            table("custom_group") += row("id" to 4, "playlistId" to 1, "name" to "Mix", "position" to 0)
            table("custom_group_member") += row("groupId" to 4, "playlistId" to 1, "stableKey" to "a", "position" to 0)
            table("custom_group_member") += row("groupId" to 4, "playlistId" to second, "stableKey" to "b", "position" to 1)
        }.json()
        val store = Store(group(2)); val phone = Device(group(1)); val bases = Bases()
        val before = JSONObject(phone.json).apply { rowsOf("custom_group_member").forEach { it.remove("playlistId") } }.toString()
        bases.map["test"] = JSONObject().put("ids", JSONObject()).put("local", before).put("remote", store.json).toString()
        val engine = SyncEngine(phone, bases)
        assertEquals(SyncResult.RECEIVED, engine.sync(store, onFailure = { throw it }))
        assertEquals(listOf(1L to "a", 2L to "b"), members(phone.json))
        assertEquals(SyncResult.IN_SYNC, engine.sync(store, onFailure = { throw it }))
        assertEquals(listOf(1L to "a", 2L to "b"), members(store.json))
    }

    /** A playlist removed on one device: a group that also holds another playlist's channels stays with those. */
    @Test
    fun aMixedGroupOutlivesThePlaylistItWasMadeIn() = runBlocking {
        val p = Pair2 {
            playlist(2)
            table("custom_group") += row("id" to 4, "playlistId" to 2, "name" to "Mix", "position" to 0)
            table("custom_group_member") += row("groupId" to 4, "playlistId" to 1, "stableKey" to "a", "position" to 0)
            table("custom_group_member") += row("groupId" to 4, "playlistId" to 2, "stableKey" to "b", "position" to 1)
        }
        p.tv.edit {
            removeRows("playlist") { it.getLong("id") == 2L }; removeRows("custom_group_member") { it.getLong("playlistId") == 2L }
            rowsOf("custom_group").single().put("playlistId", 1)
        }
        p.settle()
        p.both { assertEquals(listOf("Mix"), keys(it, "custom_group", "name")); assertEquals(listOf(1L to "a"), members(it)) }
    }
    private fun JSONObject.rowsOf(t: String) = getJSONObject("tables").getJSONArray(t).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    /** The provider doesn't list the hidden channel here right now: that is not "shown again". */
    @Test
    fun aHiddenChannelMissingFromThePlaylistStaysHiddenOnTheOtherDevices() = runBlocking {
        val store = Store(setup { channel("x", hidden = 1) }.json())
        val tv = Device(Setup().json(), empty = true, missing = setOf(1L to "x"), keeps = { JSONObject(it).put("channels", JSONArray()).toString() })
        val engine = SyncEngine(tv, Bases())
        engine.sync(store)
        assertEquals(SyncResult.IN_SYNC, engine.sync(store))
        assertEquals(0, store.writes)
        assertEquals(listOf("x"), keys(store.json, "channels"))
        // Hidden here before, then its playlist loads without it.
        val p = Pair2 { channel("x", hidden = 1) }
        val gone = Device(p.tv.json, missing = setOf(1L to "x"))
        val bases = Bases()
        SyncEngine(gone, bases).sync(p.store)
        gone.edit { put("channels", JSONArray()) }
        SyncEngine(gone, bases).sync(p.store)
        assertEquals(listOf("x"), keys(p.store.json, "channels"))
    }

    /** The TV is on one person's profile and the phone on the other's: each one's favourites stay their own. */
    @Test
    fun devicesOnDifferentProfilesDoNotMixTheirFavourites() = runBlocking {
        fun profile(id: Long, name: String, data: JSONObject?) = row("id" to id, "name" to name, "kids" to 0, "allowed" to "", "data" to data?.toString(), "teams" to "", "position" to id)
        val p = Pair2 { favourite("ali's"); table("profile") += profile(1, "Ali", null); table("profile") += profile(2, "Ayşe", JSONObject()) }
        // The phone switches to Ayşe, who adds a favourite.
        p.phone.edit {
            removeRows("profile") { true }; removeRows("favorite") { true }
            add("profile", profile(1, "Ali", JSONObject().put("favorite", JSONArray(listOf(one({ favourite("ali's") }, "favorite"))))))
            add("profile", profile(2, "Ayşe", null)); add("favorite", one({ favourite("ayşe's") }, "favorite"))
        }
        p.tv.edit { add("favorite", one({ favourite("ali's 2") }, "favorite")) }
        p.settle()
        assertEquals(listOf("ali's", "ali's 2"), keys(p.tv.json, "favorite"))
        assertEquals(listOf("ayşe's"), keys(p.phone.json, "favorite"))
        fun other(json: String, name: String) = rows(json, "profile").single { it.getString("name") == name }.getString("data").let { d -> JSONObject(d).getJSONArray("favorite").let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("stableKey") }.sorted() } }
        assertEquals(listOf("ayşe's"), other(p.tv.json, "Ayşe"))
        assertEquals(listOf("ali's", "ali's 2"), other(p.phone.json, "Ali"))
    }

    /** Profiles turned on on the TV: what the phone added meanwhile is the first profile's. */
    @Test
    fun profilesTurnedOnOnOneDeviceTakeOverWhatTheOtherHad() = runBlocking {
        val p = Pair2 { favourite("a") }
        p.tv.edit { getJSONObject("tables").put("profile", JSONArray(listOf(row("id" to 1, "name" to "Ali", "kids" to 0, "allowed" to "", "data" to null, "teams" to "", "position" to 0)))) }
        p.phone.edit { add("favorite", one({ favourite("b") }, "favorite")) }
        p.settle()
        p.both { assertEquals(listOf("a", "b"), keys(it, "favorite")) }
    }

    @Test
    fun settingsMergeOneByOneAndSetsEntryByEntry() = runBlocking {
        val p = Pair2 { set("zoom_percent", "i", 100); set("language", "s", "tr"); set("locked_channels", "ss", JSONArray(listOf("1:a", "1:b"))) }
        p.tv.edit { getJSONObject("settings").put("zoom_percent", JSONObject().put("t", "i").put("v", 120)).put("locked_channels", JSONObject().put("t", "ss").put("v", JSONArray(listOf("1:a", "1:b", "1:tv")))) }
        p.phone.edit { getJSONObject("settings").apply { remove("language") }.put("locked_channels", JSONObject().put("t", "ss").put("v", JSONArray(listOf("1:b", "1:phone")))) }
        p.settle()
        p.both { assertEquals(120, setting(it, "zoom_percent")); assertEquals(null, setting(it, "language")); assertEquals(listOf("1:b", "1:phone", "1:tv"), list(setting(it, "locked_channels"))) }
    }

    /** A decoder choice an older version put in the store isn't taken here, nor dropped for the devices still on that version. */
    @Test
    fun aDevicesHardwareSettingsStayItsOwn() = runBlocking {
        val store = Store(setup { set("player_engine", "s", "VLC"); set("zoom_percent", "i", 100) }.json())
        val tv = Device(Setup().json(), empty = true)
        val engine = SyncEngine(tv, Bases())
        engine.sync(store)
        assertFalse(tv.json.contains("player_engine"))
        tv.edit { add("favorite", one({ favourite("a") }, "favorite")) }
        assertEquals(SyncResult.SENT, engine.sync(store))
        assertEquals("VLC", setting(store.json, "player_engine"))
    }

    @Test
    fun aGuideLinkPointsAtTheSameGuideThoughEachDeviceNumbersItsOwn() = runBlocking {
        fun auto(id: Long) = row("id" to id, "playlistId" to 1)
        val store = Store(setup { auto += auto(3); channel("x", guide = "3:x.tr") }.json())
        val tv = Device(setup { auto += auto(8) }.json(), keeps = { it })
        val engine = SyncEngine(tv, Bases())
        assertEquals(SyncResult.CHOOSE, engine.sync(store))
        engine.sync(store, SyncDirection.MERGE)
        assertEquals("8:x.tr", rows(tv.json, "channels").single().getString("epgOverride"))
        assertEquals(SyncResult.IN_SYNC, engine.sync(store))
        assertEquals("3:x.tr", rows(store.json, "channels").single().getString("epgOverride"))
    }

    /** Another device wrote between this one's read and its write: neither's change is lost. */
    @Test
    fun aStoreThatChangedMeanwhileIsReadAndMergedAgain() = runBlocking {
        val p = Pair2 { favourite("a") }
        val racing = object : Store(p.store.json) {
            var raced = false
            override suspend fun write(json: String) {
                if (!raced) { raced = true; this.json = JSONObject(this.json!!).apply { add("favorite", one({ favourite("other's") }, "favorite")) }.toString(); throw SyncStoreChanged() }
                super.write(json)
            }
        }
        p.tv.edit { add("favorite", one({ favourite("mine") }, "favorite")) }
        val bases = Bases(); val engine = SyncEngine(p.tv, bases)
        engine.sync(racing, SyncDirection.MERGE, onFailure = { throw it })
        assertEquals(listOf("a", "mine", "other's"), keys(racing.json, "favorite"))
        assertEquals(listOf("a", "mine", "other's"), keys(p.tv.json, "favorite"))
    }

    /** Updating from a version that kept a fingerprint of each part: no question, no loss. */
    @Test
    fun theFirstSyncAfterAnUpdateGoesOnFromTheOldFingerprints() = runBlocking {
        fun parts(json: String) = JSONObject(SyncEngine.parts(json) as Map<*, *>).toString()
        val then = setup { favourite("a"); watched("h", 1); set("zoom_percent", "i", 100) }.json()
        val bases = Bases(parts(then) to parts(then))
        val tv = Device(setup { watched("h", 1); watched("tv", 2); set("zoom_percent", "i", 100) }.json()) // favourite removed, one watched
        val store = Store(setup { favourite("a"); watched("h", 1); watched("phone", 3); set("zoom_percent", "i", 130) }.json())
        assertEquals(SyncResult.MERGED, SyncEngine(tv, bases).sync(store, onFailure = { throw it }))
        for (j in listOf(tv.json, store.json!!)) {
            assertEquals("removed here since", emptyList<String>(), keys(j, "favorite"))
            assertEquals("changed on both", listOf("h", "phone", "tv"), keys(j, "history"))
            assertEquals(130, setting(j, "zoom_percent"))
        }
        assertEquals(SyncResult.IN_SYNC, SyncEngine(tv, bases).sync(store))
    }

    @Test
    fun aFailedSyncSaysWhy() = runBlocking {
        val refusing = object : SyncStore {
            override val id = "refusing"
            override suspend fun read(): String? { throw java.io.IOException("HTTP 403") }
            override suspend fun write(json: String) {}
        }
        var why: Throwable? = null
        assertEquals(SyncResult.FAILED, SyncEngine(Device(setup().json()), Bases()).sync(refusing, onFailure = { why = it }))
        assertEquals(SyncProblem.WRONG_CODE, syncProblem(why!!))
        assertEquals(SyncProblem.UNREACHABLE, syncProblem(java.net.ConnectException("failed to connect to /192.168.1.5 (port 8723)")))
        assertEquals(SyncProblem.UNREACHABLE, syncProblem(java.net.SocketTimeoutException("timeout")))
        for (code in listOf(429, 503, 507)) assertEquals(SyncProblem.BUSY, syncProblem(java.io.IOException("HTTP $code")))
        assertEquals(SyncProblem.OTHER, syncProblem(java.io.IOException("HTTP 413")))
        assertEquals(SyncProblem.OTHER, syncProblem(org.json.JSONException("bad")))
    }

    @Test
    fun aSyncTalksToTheOtherDeviceOffTheMainThread() = runBlocking {
        var onMain: Boolean? = null
        val store = object : SyncStore {
            override val id = "s"
            override suspend fun read(): String? { onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper(); return null }
            override suspend fun write(json: String) {}
        }
        SyncEngine(Device(setup().json()), Bases()).sync(store)
        assertEquals(false, onMain)
    }

    @Test
    fun theOtherDevicesAddressIsOneARequestCanUse() {
        val v4 = java.net.InetAddress.getByName("192.168.1.5")
        val v6 = java.net.InetAddress.getByName("fd00::5")
        assertEquals("http://192.168.1.5:8723", DeviceSyncManager.peerUrl(listOf(v6, v4), 8723))
        assertEquals("http://[fd00:0:0:0:0:0:0:5]:8723", DeviceSyncManager.peerUrl(listOf(v6), 8723))
        assertEquals(null, DeviceSyncManager.peerUrl(emptyList(), 8723))
    }

    @Test
    fun twoSetUpDevicesSyncingForTheFirstTimeAskWhichSetupToKeep() = runBlocking {
        fun tv() = Device(setup { favourite("tv") }.json())
        fun phone() = Store(setup { favourite("phone") }.json())
        val store = phone()
        assertEquals(SyncResult.CHOOSE, SyncEngine(tv(), Bases()).sync(store))
        assertEquals("nothing was overwritten", listOf("phone"), keys(store.json, "favorite"))
        for ((direction, kept) in listOf(SyncDirection.TAKE to listOf("phone"), SyncDirection.SEND to listOf("tv"), SyncDirection.MERGE to listOf("phone", "tv"))) {
            val d = tv(); val s = phone(); val engine = SyncEngine(d, Bases())
            assertTrue(engine.sync(s, direction, onFailure = { throw it }) != SyncResult.FAILED)
            assertEquals("$direction", kept, keys(d.json, "favorite")); assertEquals("$direction", kept, keys(s.json, "favorite"))
            assertEquals(SyncResult.IN_SYNC, engine.sync(s))
        }
    }

    /** Channels linked by hand: they follow their playlists' numbers, and one taken out is taken out everywhere. */
    @Test
    fun channelLinksFollowTheirPlaylistsAndGoWhenTakenOut() = runBlocking {
        fun links(json: String): List<JSONObject> = JSONObject(json).optJSONArray("channelLinks").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) } }
        val p = Pair2()
        p.phone.edit { add("playlist", one({ playlist(2, "http://phone") }, "playlist")) }
        p.tv.edit {
            add("playlist", one({ playlist(2, "http://tv") }, "playlist"))
            put("channelLinks", JSONArray(listOf(row("playlistId" to 1, "stableKey" to "a", "linkKey" to "k"), row("playlistId" to 2, "stableKey" to "b", "linkKey" to "k"))))
        }
        p.settle()
        p.both { json ->
            val urls = rows(json, "playlist").associate { it.getLong("id") to it.getString("url") }
            assertEquals(setOf("http://p/1 a k", "http://tv b k"), links(json).map { "${urls[it.getLong("playlistId")]} ${it.getString("stableKey")} ${it.getString("linkKey")}" }.toSet())
        }
        p.phone.edit { put("channelLinks", JSONArray()) }
        p.phoneSyncs()
        p.settle()
        p.both { json -> assertEquals(0, links(json).size) }
    }
}
