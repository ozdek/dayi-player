package app.dayiplayer.data.backup

import android.content.ContentValues
import android.database.Cursor
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import app.dayiplayer.data.SettingsStore
import app.dayiplayer.data.db.DayiPlayerDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * One file with everything a viewer set up: playlists (with their logins), favourites, recent channels,
 * own groups, group choices, hidden / renamed / reordered channels and manual guide links, extra guide
 * sources, where films and episodes were stopped, watched marks, each title's audio and subtitle choice,
 * and all settings: what a move to the renamed app on Google Play carries (owner, 8 Dec 2026). Channels,
 * programmes and the film lists are not saved, they load again from the provider; recordings stay behind.
 */
class Backup(private val db: DayiPlayerDatabase, private val settings: SettingsStore, private val appVersion: String) {

    private val tables = TABLES

    suspend fun toJson(nowMs: Long = System.currentTimeMillis()): String = withContext(Dispatchers.IO) {
        val sql = db.openHelper.readableDatabase
        val out = JSONObject()
            .put("app", app.dayiplayer.APP_PLAIN_NAME)
            .put("format", FORMAT)
            .put("version", appVersion)
            .put("createdAt", nowMs)
        val t = JSONObject()
        for (table in tables) t.put(table, rows(sql.query("SELECT * FROM `$table`" + own(table))))
        // Only the guide links the viewer added: the playlists' own guides come back with the playlists.
        t.put("epg_source", rows(sql.query("SELECT * FROM epg_source WHERE origin = 'MANUAL'")))
        out.put("tables", t)
        // The playlists' own guide sources are recreated (with new ids) when they reload; hand-assigned guide
        // channels point at them by id, so keep which old id belonged to which playlist.
        out.put("autoSources", rows(sql.query("SELECT id, playlistId FROM epg_source WHERE origin = 'AUTO' AND playlistId IS NOT NULL")))
        out.put(
            "channels",
            rows(
                sql.query(
                    "SELECT playlistId, stableKey, hidden, customSort, name, renamed, epgOverride, ownNumber FROM channel " +
                        "WHERE hidden = 1 OR customSort IS NOT NULL OR renamed = 1 OR epgOverride IS NOT NULL OR ownNumber IS NOT NULL",
                ),
            ),
        )
        // Not in "tables": there, a synced device with an older version would drop what it doesn't know.
        out.put(SyncSetup.LINKS, rows(sql.query("SELECT * FROM channel_link")))
        // This device's own sync setup (and its passwords) stays here.
        out.put("settings", encodeSettings(settings.exportRaw().filterKeys { !app.dayiplayer.data.SettingsStore.deviceOnly(it) }))
        out.toString(1)
    }

    /** This device's setup for sync: the backup without what changes by itself (refresh times, errors). */
    suspend fun snapshot(): String {
        val o = JSONObject(toJson())
        val t = o.getJSONObject("tables")
        fun strip(table: String, vararg columns: String) {
            val rows = t.optJSONArray(table) ?: return
            for (i in 0 until rows.length()) columns.forEach { rows.getJSONObject(i).remove(it) }
        }
        strip("playlist", "lastSyncAt", "lastError", "detectedEpgUrl", "serverTimezone")
        strip("epg_source", "lastSyncAt", "lastError", "activeGeneration")
        // Which profile's rows are in the usual tables, whatever an older version left in the others.
        val me = settings.exportRaw()["active_profile"] as? Long
        t.optJSONArray("profile")?.let { a ->
            val rows = (0 until a.length()).map { a.getJSONObject(it) }
            if (rows.any { it.getLong("id") == me }) for (r in rows) {
                if (r.getLong("id") == me) r.put("data", JSONObject.NULL) else if (r.isNull("data")) r.put("data", "{}")
            }
        }
        o.optJSONObject("settings")?.let { st -> st.keys().asSequence().toList().filter(app.dayiplayer.data.SettingsStore::syncLocal).forEach(st::remove) }
        return o.toString()
    }

    /**
     * Takes another device's synced setup: only the rows and settings that differ change. A playlist that is new or got
     * another address loads its channels ([reloadPlaylist]), then its channel choices are applied; the others don't reload.
     */
    suspend fun applySync(json: String, reloadPlaylist: suspend (Long) -> Unit) {
        val taken = applySyncRows(json)
        for (id in taken.reload) runCatching { reloadPlaylist(id) }
        applySyncChoices(taken) { it in taken.reload }
    }

    /** What [applySyncRows] left to do: playlists to load, and whether a guide link is new. */
    internal class Taken(val setup: SyncSetup, val reload: List<Long>, val guides: Boolean)

    /** Everything but the channel choices of playlists that have to load first. */
    internal suspend fun applySyncRows(json: String): Taken = withContext(Dispatchers.IO) {
        // Whose favourites are in the usual tables is each device's own: the other one may be on another profile.
        val me = settings.exportRaw()["active_profile"] as? Long ?: SyncSetup.NOBODY
        val mine = SyncSetup.parse(snapshot())
        val setup = SyncSetup.parse(json)
        val target = JSONObject(setup.toJson(me))
        val rows = target.getJSONObject("tables")
        val before = JSONObject(mine.toJson(me))
        val now = before.getJSONObject("tables")
        val playlists = mine.table("playlist")
        val reload = setup.table("playlist").values.filter { row ->
            val before = playlists[row.getLong("id").toString()]
            before == null || LOADS.any { before.opt(it)?.toString() != row.opt(it)?.toString() }
        }.map { it.getLong("id") }
        val sources = mine.table("epg_source")
        val newSources = setup.table("epg_source").filter { (id, row) -> sources[id]?.optString("url") != row.optString("url") }.keys.map(String::toLong)
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            for (id in playlists.keys - setup.table("playlist").keys) removePlaylist(sql, id.toLong())
            for (id in sources.keys - setup.table("epg_source").keys) {
                for (t in listOf("programme", "epg_channel")) sql.execSQL("DELETE FROM `$t` WHERE sourceId = ?", arrayOf<Any>(id.toLong()))
            }
            for (table in tables + "epg_source") changeRows(sql, table, now.optJSONArray(table), rows.optJSONArray(table)) { cv, new ->
                // Counts as not loaded until it has: the next start loads it if this is cut short.
                if (table == "playlist" && cv.getAsLong("id") in reload || table == "epg_source" && cv.getAsLong("id") in newSources) cv.putNull("lastSyncAt")
                if (table == "epg_source" && new) cv.put("activeGeneration", 0)
            }
            changeRows(sql, "channel_link", before.optJSONArray(SyncSetup.LINKS), target.optJSONArray(SyncSetup.LINKS)) { _, _ -> }
        }
        val own = app.dayiplayer.data.SettingsStore::syncLocal
        settings.changeRaw(decodeSettings(target.getJSONObject("settings")).filterKeys { !own(it) }, own)
        // The first profiles arrived, or the one this device was on is gone.
        val watching = rows.optJSONArray("profile").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) } }
            .firstOrNull { it.isNull("data") }?.getLong("id")
        if (watching != null && watching != me) settings.update { it.copy(activeProfileId = watching) }
        Taken(setup, reload, newSources.isNotEmpty()).also { applySyncChoices(it) { id -> id !in reload } }
    }

    /** Hidden, sorted, renamed and numbered channels as the setup has them, for the playlists [of] (those whose channels are here). */
    internal suspend fun applySyncChoices(taken: Taken, of: (playlistId: Long) -> Boolean = { true }): Unit = withContext(Dispatchers.IO) {
        val want = taken.setup.table(SyncSetup.CHANNELS)
        val have = SyncSetup.parse(snapshot()).table(SyncSetup.CHANNELS)
        val changed = (want.keys + have.keys).filter { k ->
            of((want[k] ?: have.getValue(k)).getLong("playlistId")) && !SyncMerge.same(want[k], have[k])
        }
        if (changed.isEmpty()) return@withContext
        val write = changed.mapNotNull { want[it] }
        val refs = guideRefs(write, taken.setup.autoSources)
        db.withTransaction {
            val sql = db.openHelper.writableDatabase
            fun id(c: JSONObject) = arrayOf<Any>(c.getLong("playlistId"), c.getString("stableKey"))
            for (k in changed) have[k]?.let { c ->
                // The provider's name again, unless the setup has a name for it (written below).
                sql.execSQL("UPDATE channel SET name = COALESCE(originalName, name) WHERE renamed = 1 AND playlistId = ? AND stableKey = ?", id(c))
                if (k !in want) sql.execSQL(
                    "UPDATE channel SET hidden = 0, customSort = NULL, renamed = 0, epgOverride = NULL, ownNumber = NULL WHERE playlistId = ? AND stableKey = ?", id(c),
                )
            }
            writeChoices(sql, write, refs)
        }
    }

    /** Which of [channels] (playlist id, stable key) no playlist here lists now. */
    suspend fun absent(channels: Set<Pair<Long, String>>): Set<Pair<Long, String>> = withContext(Dispatchers.IO) {
        val sql = db.openHelper.readableDatabase
        channels.filterTo(HashSet()) { (playlist, key) ->
            sql.query("SELECT 1 FROM channel WHERE playlistId = ? AND stableKey = ?", arrayOf<Any>(playlist, key)).use { !it.moveToFirst() }
        }
    }

    /** From [now] to [target]: rows gone are deleted, new ones added, others changed in place (columns that aren't synced stay). */
    private fun changeRows(sql: SupportSQLiteDatabase, table: String, now: JSONArray?, target: JSONArray?, adjust: (ContentValues, new: Boolean) -> Unit) {
        val columns = ArrayList<String>()
        val key = ArrayList<String>()
        sql.query("PRAGMA table_info(`$table`)").use { c ->
            while (c.moveToNext()) {
                val name = c.getString(c.getColumnIndexOrThrow("name"))
                columns += name
                if (c.getInt(c.getColumnIndexOrThrow("pk")) > 0) key += name
            }
        }
        fun byKey(a: JSONArray?): Map<List<Any>, JSONObject> = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }
            .associateBy { r -> key.map { c -> r.get(c).let { v -> if (v is Int) v.toLong() else v } } }
        val old = byKey(now)
        val new = byKey(target)
        val where = key.joinToString(" AND ") { "`$it` = ?" }
        for (k in old.keys - new.keys) sql.execSQL("DELETE FROM `$table` WHERE $where", k.toTypedArray())
        for ((k, row) in new) {
            if (SyncMerge.same(old[k], row)) continue
            val cv = values(row, columns)
            adjust(cv, k !in old)
            if (k in old) sql.update(table, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, cv, where, k.toTypedArray())
            else sql.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, cv)
        }
    }

    /** What a playlist removed on another device had loaded here (as [app.dayiplayer.data.PlaylistRepository.delete]); its own rows go with the rest. */
    private fun removePlaylist(sql: SupportSQLiteDatabase, id: Long) {
        for (t in listOf("programme", "epg_channel")) {
            sql.execSQL("DELETE FROM `$t` WHERE sourceId IN (SELECT id FROM epg_source WHERE origin = 'AUTO' AND playlistId = ?)", arrayOf<Any>(id))
        }
        sql.execSQL("DELETE FROM epg_source WHERE origin = 'AUTO' AND playlistId = ?", arrayOf<Any>(id))
        for (t in listOf("channel", "movie", "series")) sql.execSQL("DELETE FROM `$t` WHERE playlistId = ?", arrayOf<Any>(id))
        sql.execSQL("DELETE FROM meta_cache WHERE kind = ? AND query LIKE ?", arrayOf<Any>(app.dayiplayer.data.LibraryRepository.NEXT_UP, "$id:%"))
    }

    /** The backup's settings, but this device keeps its own sync setup. */
    private suspend fun importSettings(root: JSONObject, own: (String) -> Boolean = app.dayiplayer.data.SettingsStore::deviceOnly) {
        val keep = settings.exportRaw().filterKeys(own)
        settings.importRaw(decodeSettings(root.optJSONObject("settings") ?: JSONObject()).filterKeys { !own(it) } + keep)
    }

    /**
     * Replaces everything with [json]. [reloadPlaylist] fetches a playlist's channels and guide again
     * (the real sync); the channel choices are applied once the channels are back.
     */
    suspend fun restore(json: String, own: (String) -> Boolean = app.dayiplayer.data.SettingsStore::deviceOnly, reloadPlaylist: suspend (Long) -> Unit) {
        val root = JSONObject(json)
        checkHeader(root)
        val t = root.getJSONObject("tables")
        withContext(Dispatchers.IO) {
            val sql = db.openHelper.writableDatabase
            // One transaction for clearing and filling: if any row can't be written, nothing is lost.
            sql.beginTransaction()
            try {
                for (table in CLEAR_ORDER) sql.execSQL("DELETE FROM `$table`")
                // A restored playlist counts as not loaded until its reload finishes: a restore cut short (GitHub #45)
                // then loads it at the next start, instead of it looking loaded with no channels.
                for (table in tables) insertAll(sql, table, if (table == "custom_group_member") groupMembers(t) else t.optJSONArray(table)) { if (table == "playlist") it.putNull("lastSyncAt") }
                insertAll(sql, "epg_source", t.optJSONArray("epg_source")) { it.put("activeGeneration", 0); it.putNull("lastSyncAt") }
                insertAll(sql, "channel_link", root.optJSONArray(SyncSetup.LINKS))
                sql.setTransactionSuccessful()
            } finally {
                sql.endTransaction()
            }
        }
        // A setup saved from a damaged database (DamageGuard) has no settings: those were never lost.
        if (root.has("settings")) importSettings(root, own)

        val playlistIds = (0 until (t.optJSONArray("playlist")?.length() ?: 0)).map { t.getJSONArray("playlist").getJSONObject(it).getLong("id") }
        for (id in playlistIds) runCatching { reloadPlaylist(id) }
        applyChannelChoices(root)
    }

    /** Hidden, sorted, renamed channels, their guide links and own numbers: once the channels are there. */
    private suspend fun applyChannelChoices(root: JSONObject) {
        val channels = root.optJSONArray("channels").let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) } }
        val oldAutoSource = HashMap<Long, Long>() // old guide source id -> its playlist
        root.optJSONArray("autoSources")?.let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { oldAutoSource[it.getLong("id")] = it.getLong("playlistId") } }
        withContext(Dispatchers.IO) {
            val refs = guideRefs(channels, oldAutoSource)
            writeChoices(db.openHelper.writableDatabase, channels, refs)
        }
    }

    /** Each hand-made guide link of [channels], pointing at this device's guide sources. */
    private suspend fun guideRefs(channels: List<JSONObject>, oldAutoSource: Map<Long, Long>): Map<String, String> =
        channels.mapNotNull { c -> c.optString("epgOverride").takeIf { !c.isNull("epgOverride") && it.isNotEmpty() } }.distinct()
            .associateWith { remapGuideRef(it, oldAutoSource) }

    private fun writeChoices(sql: SupportSQLiteDatabase, channels: List<JSONObject>, refs: Map<String, String>) {
        for (c in channels) {
            val override = if (c.isNull("epgOverride")) null else refs[c.getString("epgOverride")]
            val ownNumber = if (c.isNull("ownNumber")) null else c.getInt("ownNumber")
            sql.execSQL(
                "UPDATE channel SET hidden = ?, customSort = ?, renamed = ?, " +
                    "name = CASE WHEN ? = 1 THEN ? ELSE name END, epgOverride = ?, " +
                    "epgRef = CASE WHEN ? = 'none' THEN NULL ELSE COALESCE(?, epgRef) END, " +
                    "ownNumber = ?, number = COALESCE(?, number) WHERE playlistId = ? AND stableKey = ?",
                arrayOf<Any?>(
                    c.optInt("hidden"), if (c.isNull("customSort")) null else c.getInt("customSort"), c.optInt("renamed"),
                    c.optInt("renamed"), c.optString("name"), override, override, override, ownNumber, ownNumber,
                    c.getLong("playlistId"), c.getString("stableKey"),
                ),
            )
        }
    }

    /** "oldSourceId:xmltvId" pointing at a playlist's own guide → the same channel in that guide's new source. */
    private suspend fun remapGuideRef(ref: String, oldAutoSource: Map<Long, Long>): String {
        val sourceId = ref.substringBefore(':').toLongOrNull() ?: return ref
        val playlistId = oldAutoSource[sourceId] ?: return ref
        val newId = db.epg().autoSource(playlistId)?.id ?: return ref
        return "$newId:${ref.substringAfter(':')}"
    }


    companion object {
        /** A table's rows as JSON (also how [app.dayiplayer.data.Profiles] keeps a profile's own rows). */
        internal fun rows(cursor: Cursor): JSONArray = cursor.use { c ->
            val arr = JSONArray()
            while (c.moveToNext()) {
                val o = JSONObject()
                for (i in 0 until c.columnCount) {
                    val name = c.getColumnName(i)
                    when (c.getType(i)) {
                        Cursor.FIELD_TYPE_NULL -> o.put(name, JSONObject.NULL)
                        Cursor.FIELD_TYPE_INTEGER -> o.put(name, c.getLong(i))
                        Cursor.FIELD_TYPE_FLOAT -> o.put(name, c.getDouble(i))
                        Cursor.FIELD_TYPE_STRING -> o.put(name, c.getString(i))
                        else -> Unit // no blobs in these tables
                    }
                }
                arr.put(o)
            }
            arr
        }

        internal fun insertAll(sql: SupportSQLiteDatabase, table: String, arr: JSONArray?, adjust: (ContentValues) -> Unit = {}) {
            if (arr == null) return
            // Columns this version has: a backup from a newer Dayi Player may carry extra ones.
            val columns = sql.query("PRAGMA table_info(`$table`)").use { c -> buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) } }
            for (i in 0 until arr.length()) {
                val cv = values(arr.getJSONObject(i), columns)
                adjust(cv)
                sql.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, cv)
            }
        }

        /** The own groups' members in a setup's [tables], each with its playlist: older versions' groups held their own playlist's channels only. */
        internal fun groupMembers(tables: JSONObject): JSONArray {
            fun rows(t: String) = tables.optJSONArray(t).let { a -> (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) } }
            val homes = rows("custom_group").associate { it.getLong("id") to it.getLong("playlistId") }
            return JSONArray(rows("custom_group_member").mapNotNull { m ->
                if (!m.isNull("playlistId")) m
                else homes[m.getLong("groupId")]?.let { JSONObject(m.toString()).put("playlistId", it).put(GUESSED, true) }
            })
        }

        /** Marks a member whose playlist [groupMembers] filled in; never written anywhere. */
        internal const val GUESSED = "playlistGuessed"

        private fun values(o: JSONObject, columns: Collection<String>): ContentValues {
            val cv = ContentValues()
            for (k in o.keys()) {
                if (k !in columns) continue
                when (val v = o.get(k)) {
                    JSONObject.NULL -> cv.putNull(k)
                    is Int -> cv.put(k, v.toLong())
                    is Long -> cv.put(k, v)
                    is Double -> cv.put(k, v)
                    is Boolean -> cv.put(k, if (v) 1L else 0L)
                    else -> cv.put(k, v.toString())
                }
            }
            return cv
        }

        /** A playlist's details that decide what it loads: one of them changed means loading it again. */
        private val LOADS = listOf(
            "type", "url", "xtreamServer", "xtreamUser", "xtreamPass", "userAgent", "epgUrl", "loadLive", "loadMovies", "loadSeries",
            "namePrefixes", "nameSuffixes",
        )

        const val FORMAT = 1

        /** Tables copied row by row (also what [app.dayiplayer.data.db.DamageGuard] saves from a damaged database). */
        internal val TABLES = listOf(
            "playlist", "favorite", "history", "group_pref", "custom_group", "custom_group_member", "profile", "kids_group",
            "watch_progress", "vod_mark", "title_pref",
        )

        internal fun checkHeader(root: JSONObject) {
            // Renaming the app: keep accepting the other names, or their backups (and the Move button) won't restore.
            require(root.optString("app") in app.dayiplayer.APP_NAMES) { "Not a ${app.dayiplayer.APP_NAME} backup" }
            require(root.optInt("format") in 1..FORMAT) { "This backup was made by a newer ${app.dayiplayer.APP_NAME}" }
        }

        /** The marks for adults (vod_mark kind 5) are found again from the films and series themselves, on each device. */
        private fun own(table: String) = if (table == "vod_mark") " WHERE kind != ${app.dayiplayer.data.LibraryRepository.ADULT}" else ""

        /** Every table, children before parents, cleared before a restore. */
        private val CLEAR_ORDER = listOf(
            "title_pref", "vod_mark", "watch_progress", "channel_link",
            "kids_group", "profile", "custom_group_member", "custom_group", "group_pref", "history", "favorite",
            "programme", "epg_channel", "epg_source", "channel", "playlist",
        )

        /** Settings with their types, so numbers come back as the same kind (Int vs Long). */
        fun encodeSettings(values: Map<String, Any>): JSONObject {
            val o = JSONObject()
            for ((k, v) in values) {
                val (type, value) = when (v) {
                    is Boolean -> "b" to v
                    is Int -> "i" to v
                    is Long -> "l" to v
                    is Float -> "f" to v.toDouble()
                    is Double -> "d" to v
                    is String -> "s" to v
                    is Set<*> -> "ss" to JSONArray(v.map { it.toString() })
                    else -> continue
                }
                o.put(k, JSONObject().put("t", type).put("v", value))
            }
            return o
        }

        fun decodeSettings(o: JSONObject): Map<String, Any> = buildMap {
            for (k in o.keys()) {
                val e = o.getJSONObject(k)
                val value: Any = when (e.getString("t")) {
                    "b" -> e.getBoolean("v")
                    "i" -> e.getInt("v")
                    "l" -> e.getLong("v")
                    "f" -> e.getDouble("v").toFloat()
                    "d" -> e.getDouble("v")
                    "s" -> e.getString("v")
                    "ss" -> e.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    else -> continue
                }
                put(k, value)
            }
        }
    }
}
