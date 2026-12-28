package app.dayiplayer.data.backup

import app.dayiplayer.data.SettingsStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.TreeMap

/**
 * A setup (backup format, see [Backup]) taken apart into single rows, so that two devices' changes can be merged row by
 * row ([SyncMerge]). The rows of the profile that watches and of the others are kept alike, each with its owner: which
 * profile a device is on is its own business and must not mix two people's favourites.
 */
internal class SyncSetup {
    /** Table → row key → row, without its empty columns. */
    val rows = TreeMap<String, TreeMap<String, JSONObject>>()
    /** Settings as [Backup.encodeSettings] writes them; a set's entries are in [entries] instead. */
    val settings = TreeMap<String, JSONObject>()
    /** Settings that are sets (locked channels, reminders…): each entry on its own. */
    val entries = TreeMap<String, TreeMap<String, JSONObject>>()
    /** The playlists' own guide sources: source id → playlist id. */
    val autoSources = TreeMap<Long, Long>()
    /** Every column seen in a table: an empty one is written as null, as older versions expect. */
    val columns = TreeMap<String, MutableSet<String>>()
    /** Settings a device keeps to itself that an older version put there, and sections a newer one did: passed on untouched. */
    val foreignSettings = TreeMap<String, JSONObject>()
    val foreign = TreeMap<String, Any>()
    /** Own group members (their keys) an older version wrote, without the playlist: it is taken to be the group's. */
    val guessed = HashSet<String>()
    /** The profile whose rows were in the usual tables; [NOBODY] without profiles. */
    var active = NOBODY

    fun table(name: String): TreeMap<String, JSONObject> = rows.getOrPut(name) { TreeMap() }

    val hasProfiles get() = !rows["profile"].isNullOrEmpty()

    /** The profile that took over what the viewer had when profiles were turned on: the first grown-up one. */
    fun mainProfile(): Long? = rows["profile"]?.values?.sortedWith(compareBy({ it.optInt("position") }, { it.getLong("id") }))
        ?.let { l -> l.firstOrNull { it.optInt("kids") == 0 } ?: l.firstOrNull() }?.getLong("id")

    /** What no profile owned yet becomes [profile]'s. */
    fun giveMainTo(profile: Long) {
        for (t in OWN) {
            val from = rows[t] ?: continue
            for (r in from.values.filter { it.getLong(OWNER) == NOBODY }) {
                from.remove(key(t, r))
                r.put(OWNER, profile)
                key(t, r).let { if (it !in from) from[it] = r }
            }
        }
        if (active == NOBODY) active = profile
    }

    fun copy(): SyncSetup = SyncSetup().also { c ->
        for ((t, m) in rows) for ((k, r) in m) c.table(t)[k] = JSONObject(r.toString())
        c.settings.putAll(settings)
        for ((s, m) in entries) c.entries[s] = TreeMap(m)
        c.autoSources.putAll(autoSources)
        for ((t, s) in columns) c.columns[t] = s.toMutableSet()
        c.foreignSettings.putAll(foreignSettings)
        c.foreign.putAll(foreign)
        c.guessed.addAll(guessed)
        c.active = active
    }

    /** What only [store] knew how to keep (an older version's settings, a newer one's sections) stays in it. */
    fun passOn(store: SyncSetup) {
        foreignSettings.putAll(store.foreignSettings)
        foreign.putAll(store.foreign)
    }

    /** Rows whose playlist, group or profile is gone go too; Recent keeps its newest [KEEP_RECENT] of each playlist. */
    fun tidy() {
        fun ids(t: String) = rows[t]?.values?.mapTo(HashSet()) { it.getLong("id") }.orEmpty()
        val playlists = ids("playlist")
        // An own group outlives the playlist it was made in while it holds other playlists' channels.
        rows["custom_group"]?.let { groups ->
            for ((k, g) in groups.entries.filter { it.value.getLong("playlistId") !in playlists }) {
                val home = rows["custom_group_member"]?.values?.filter { it.getLong("groupId") == g.getLong("id") }
                    ?.map { it.getLong("playlistId") }?.filter { it in playlists }?.minOrNull() ?: continue
                groups[k] = JSONObject(g.toString()).put("playlistId", home)
            }
        }
        val groups = ids("custom_group")
        val profiles = ids("profile")
        for (t in rows.keys) rows.getValue(t).values.removeAll { r ->
            (r.has("playlistId") && r.getLong("playlistId").let { it != 0L && it !in playlists }) ||
                (r.has("groupId") && r.getLong("groupId") !in groups) ||
                (r.has(OWNER) && r.getLong(OWNER).let { it != NOBODY && it !in profiles })
        }
        rows["history"]?.let { h ->
            for (list in h.values.groupBy { it.getLong(OWNER) to it.getLong("playlistId") }.values) {
                list.sortedByDescending { it.optLong("lastWatchedAt") }.drop(KEEP_RECENT).forEach { h.remove(key("history", it)) }
            }
        }
        entries[PROGRAMMES]?.let { p ->
            p.keys.sortedByDescending { it.substringBefore('\u001E').toLongOrNull() ?: 0L }.drop(app.dayiplayer.data.MAX_PROGRAMME_HISTORY).forEach(p::remove)
        }
    }

    /** The content alone, for telling two setups apart (which profile is on, and how it is written, don't count). */
    fun fingerprint(): String {
        val o = JSONObject()
        for ((t, m) in rows) if (m.isNotEmpty()) o.put(t, JSONArray(m.values))
        val s = JSONObject()
        for ((k, v) in settings) s.put(k, v)
        for ((k, v) in entries) if (v.isNotEmpty()) s.put(k, JSONArray(v.keys))
        return SyncEngine.canonical(o.put("settings", s))
    }

    /** The backup-format JSON, with [profile]'s rows in the usual tables. */
    fun toJson(profile: Long = active): String {
        val watching = if (rows["profile"]?.values?.any { it.getLong("id") == profile } == true) profile else mainProfile() ?: NOBODY
        val tables = JSONObject()
        fun full(t: String, r: JSONObject): JSONObject {
            val o = JSONObject()
            for (c in columns[t].orEmpty()) o.put(c, JSONObject.NULL)
            for (c in r.keys()) if (c != OWNER) o.put(c, r.get(c))
            return o
        }
        for (t in TABLES) if (t !in OWN && t != "profile") tables.put(t, JSONArray(rows[t]?.values?.map { full(t, it) }.orEmpty()))
        for (t in OWN) tables.put(t, JSONArray(rows[t]?.values?.filter { it.getLong(OWNER) == watching }?.map { full(t, it) }.orEmpty()))
        tables.put("profile", JSONArray(rows["profile"]?.values?.map { p ->
            val id = p.getLong("id")
            full("profile", p).put("teams", p.optString("teams")).put("allowed", p.optString("allowed")).put(
                "data",
                if (id == watching) JSONObject.NULL else JSONObject().also { d ->
                    for (t in OWN) d.put(t, JSONArray(rows[t]?.values?.filter { it.getLong(OWNER) == id }?.map { full(t, it) }.orEmpty()))
                }.toString(),
            )
        }.orEmpty()))
        val me = rows["profile"]?.values?.firstOrNull { it.getLong("id") == watching }
        val kids = JSONArray()
        if (me != null && me.optInt("kids") != 0) {
            kids.put(JSONObject().put("playlistId", 0).put("name", ""))
            for (g in me.optString("allowed").split(RS).filter { US in it }) {
                kids.put(JSONObject().put("playlistId", g.substringBefore(US).toLong()).put("name", g.substringAfter(US)))
            }
        }
        tables.put("kids_group", kids)

        val s = JSONObject()
        for ((k, v) in foreignSettings) s.put(k, v)
        for ((k, v) in settings) s.put(k, v)
        for ((k, v) in entries) s.put(
            k,
            if (k == PROGRAMMES) JSONObject().put("t", "s").put("v", v.keys.sortedByDescending { it.substringBefore('\u001E').toLongOrNull() ?: 0L }.joinToString(US))
            else JSONObject().put("t", "ss").put("v", JSONArray(v.keys)),
        )
        if (me != null) s.put(TEAMS, JSONObject().put("t", "ss").put("v", JSONArray(me.optString("teams").split(RS).filter { it.isNotEmpty() })))

        val out = JSONObject().put("app", app.dayiplayer.APP_PLAIN_NAME).put("format", Backup.FORMAT)
        for ((k, v) in foreign) out.put(k, v)
        return out.put("tables", tables)
            .put("channels", JSONArray(rows[CHANNELS]?.values?.map { full(CHANNELS, it) }.orEmpty()))
            .put(LINKS, JSONArray(rows[LINKS]?.values?.map { full(LINKS, it) }.orEmpty()))
            .put("autoSources", JSONArray(autoSources.map { (id, p) -> JSONObject().put("id", id).put("playlistId", p) }))
            .put("settings", s).toString()
    }

    companion object {
        const val NOBODY = 0L
        const val OWNER = "owner"
        const val CHANNELS = "channels"
        /** Channels linked by hand (table channel_link), next to the tables: older versions pass it on untouched there. */
        const val LINKS = "channelLinks"
        const val PROGRAMMES = "programme_history"
        private const val TEAMS = "sports_teams"
        private const val KEEP_RECENT = 50
        private const val US = "\u001F"
        private const val RS = "\u001E"

        /** The tables that belong to whoever watches, as in [app.dayiplayer.data.Profiles]. */
        val OWN = listOf("favorite", "history", "watch_progress", "vod_mark")
        private val TABLES = listOf(
            "playlist", "epg_source", "group_pref", "custom_group", "custom_group_member", "profile", "title_pref",
        ) + OWN

        private val KEYS = mapOf(
            "playlist" to listOf("id"), "epg_source" to listOf("id"), "custom_group" to listOf("id"), "profile" to listOf("id"),
            "favorite" to listOf(OWNER, "playlistId", "stableKey"), "history" to listOf(OWNER, "playlistId", "stableKey"),
            "watch_progress" to listOf(OWNER, "playlistId", "itemKey"), "vod_mark" to listOf(OWNER, "playlistId", "itemKey", "kind"),
            "group_pref" to listOf("playlistId", "name"), "custom_group_member" to listOf("groupId", "playlistId", "stableKey"),
            "title_pref" to listOf("playlistId", "titleKey"), CHANNELS to listOf("playlistId", "stableKey"),
            LINKS to listOf("playlistId", "stableKey"),
        )

        fun key(table: String, row: JSONObject): String = KEYS.getValue(table).joinToString(US) { row.opt(it)?.toString().orEmpty() }

        /** A row that says nothing (a channel shown again, a group as the provider has it) is no row. */
        private fun empty(table: String, r: JSONObject) = when (table) {
            CHANNELS -> r.optInt("hidden") == 0 && r.optInt("renamed") == 0 && !r.has("customSort") && !r.has("epgOverride") && !r.has("ownNumber")
            "group_pref" -> r.optInt("hidden") == 0 && !r.has("position") && !r.has("displayName")
            else -> false
        }

        /** Reads a setup, its ids changed by [ids] on the way. */
        fun parse(json: String, ids: SyncIds = SyncIds.SAME): SyncSetup {
            val root = JSONObject(json)
            Backup.checkHeader(root)
            val out = SyncSetup()
            val t = root.optJSONObject("tables") ?: JSONObject()
            val profiles = t.optJSONArray("profile").objects()
            out.active = profiles.filter { it.isNull("data") }.let { l -> l.firstOrNull { it.optInt("kids") == 0 } ?: l.firstOrNull() }
                ?.let { ids.profile(it.getLong("id")) } ?: NOBODY

            fun add(table: String, row: JSONObject, owner: Long? = null) {
                val columns = out.columns.getOrPut(table) { sortedSetOf() }
                val r = JSONObject()
                for (c in row.keys()) {
                    if (c == Backup.GUESSED) continue
                    if (table != "profile" || c != "data") columns += c
                    if (!row.isNull(c)) r.put(c, row.get(c))
                }
                if (r.has("playlistId")) r.put("playlistId", ids.playlist(r.getLong("playlistId")))
                when (table) {
                    "playlist" -> r.put("id", ids.playlist(r.getLong("id")))
                    "epg_source" -> r.put("id", ids.source(r.getLong("id")))
                    "custom_group" -> r.put("id", ids.group(r.getLong("id")))
                    "custom_group_member" -> r.put("groupId", ids.group(r.getLong("groupId")))
                    "profile" -> {
                        r.remove("data")
                        r.put("id", ids.profile(r.getLong("id")))
                        r.put("allowed", r.optString("allowed").split(RS).filter { it.isNotEmpty() }.map { ids.leading(it, US) }.sorted().joinToString(RS))
                    }
                    CHANNELS -> {
                        if (r.has("epgOverride")) r.put("epgOverride", ids.guideRef(r.getString("epgOverride")))
                        if (r.optInt("renamed") == 0) r.remove("name") // the provider's name, not a choice
                    }
                }
                if (owner != null) r.put(OWNER, owner)
                if (!empty(table, r)) out.table(table)[key(table, r)] = r
                if (row.has(Backup.GUESSED)) out.guessed += key(table, r)
            }

            for (table in TABLES) if (table !in OWN) (if (table == "custom_group_member") Backup.groupMembers(t) else t.optJSONArray(table)).objects().forEach { add(table, it) }
            for (table in OWN) {
                t.optJSONArray(table).objects().forEach { add(table, it, out.active) }
                for (p in profiles) if (!p.isNull("data")) {
                    val owner = ids.profile(p.getLong("id"))
                    if (owner != out.active) JSONObject(p.getString("data").ifEmpty { "{}" }).optJSONArray(table).objects().forEach { add(table, it, owner) }
                }
            }
            root.optJSONArray("channels").objects().forEach { add(CHANNELS, it) }
            root.optJSONArray(LINKS).objects().forEach { add(LINKS, it) }
            root.optJSONArray("autoSources").objects().forEach { out.autoSources[ids.source(it.getLong("id"))] = ids.playlist(it.getLong("playlistId")) }
            for (k in root.keys()) if (k !in KNOWN) out.foreign[k] = root.get(k)

            val s = root.optJSONObject("settings") ?: JSONObject()
            for (k in s.keys()) {
                val v = s.getJSONObject(k)
                val set = v.optJSONArray("v")?.takeIf { v.optString("t") == "ss" }?.let { a -> (0 until a.length()).map { a.getString(it) } }
                    ?: if (k == PROGRAMMES) v.optString("v").split(US).filter { it.isNotBlank() } else null
                val profile = out.rows["profile"]?.values?.firstOrNull { it.getLong("id") == out.active }
                when {
                    SettingsStore.syncLocal(k) -> out.foreignSettings[k] = v
                    // The followed teams are the watching profile's.
                    k == TEAMS && set != null && profile != null -> profile.put("teams", set.sorted().joinToString(RS))
                    set != null -> out.entries[k] = set.associateTo(TreeMap()) { ids.entry(k, it) to ENTRY }
                    else -> out.settings[k] = ids.setting(k, v)
                }
            }
            out.rows["profile"]?.values?.forEach { p -> p.put("teams", p.optString("teams").split(RS).filter { it.isNotEmpty() }.sorted().joinToString(RS)) }
            return out
        }

        private val ENTRY = JSONObject()
        private val KNOWN = setOf("app", "format", "version", "createdAt", "tables", "autoSources", "channels", LINKS, "settings")

        private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
    }
}

/**
 * This device's ids and the store's for the same playlist, guide link, group or profile. Each database numbers its own:
 * two devices that each add a playlist both call it 2, and neither may take the other's for its own.
 */
internal class SyncIds(private val maps: Map<Kind, Map<Long, Long>>) {
    enum class Kind { PLAYLIST, SOURCE, GROUP, PROFILE }

    private fun of(kind: Kind, id: Long) = maps[kind]?.get(id) ?: id
    fun playlist(id: Long) = of(Kind.PLAYLIST, id)
    fun source(id: Long) = of(Kind.SOURCE, id)
    fun group(id: Long) = of(Kind.GROUP, id)
    fun profile(id: Long) = of(Kind.PROFILE, id)

    private fun changed(id: String, kind: Kind) = id.toLongOrNull()?.let { of(kind, it).toString() } ?: id
    private fun first(s: String, separator: String, kind: Kind) =
        s.indexOf(separator).let { if (it < 0) s else changed(s.substring(0, it), kind) + s.substring(it) }
    private fun field(s: String, separator: String, index: Int) =
        s.split(separator).let { p -> if (index !in p.indices) s else p.mapIndexed { i, v -> if (i == index) changed(v, Kind.PLAYLIST) else v }.joinToString(separator) }

    /** "playlistId<separator>rest". */
    fun leading(s: String, separator: String) = first(s, separator, Kind.PLAYLIST)
    /** "sourceId:xmltvId", or "none". */
    fun guideRef(ref: String) = first(ref, ":", Kind.SOURCE)

    /** An entry of a setting that names a playlist, a guide source or a profile. */
    fun entry(setting: String, e: String): String = when (setting) {
        "locked_channels" -> leading(e, ":")
        "locked_groups" -> leading(e, if (e.takeWhile(Char::isDigit).let { e.startsWith("$it#") }) "#" else "|")
        "locked_playlists", "library_playlists", "live_playlists", "live_closed" -> changed(e, Kind.PLAYLIST)
        "locked_profiles" -> changed(e, Kind.PROFILE)
        "channel_display_modes" -> e.indexOf('=').let { if (it < 0) e else e.substring(0, it + 1) + leading(e.substring(it + 1), ":") }
        "reminders" -> field(e, "\u001F", 1)
        "series_recordings" -> field(e, "\u001F", 0)
        "guide_offsets" -> guideRef(e)
        "sports_picks" -> field(e, "\u001F", 2)
        SyncSetup.PROGRAMMES -> field(e, "\u001E", 2)
        else -> e
    }

    fun setting(name: String, v: JSONObject): JSONObject =
        if (name == "active_playlist" || name == "sports_playlist") JSONObject().put("t", "l").put("v", playlist(v.getLong("v"))) else v

    fun reversed() = SyncIds(maps.mapValues { (_, m) -> m.entries.associate { (a, b) -> b to a } })

    fun toJson(): JSONObject = JSONObject().also { o ->
        for ((k, m) in maps) o.put(k.name, JSONObject().also { j -> for ((a, b) in m) j.put(a.toString(), b) })
    }

    companion object {
        val SAME = SyncIds(emptyMap())

        private fun read(o: JSONObject): Map<Kind, Map<Long, Long>> = Kind.entries.associateWith { k ->
            o.optJSONObject(k.name)?.let { m -> m.keys().asSequence().associate { it.toLong() to m.getLong(it) } }.orEmpty()
        }

        /**
         * Which of [local]'s ids is which of [remote]'s: as at the last sync ([known]), else the same thing by its content
         * (a playlist's address and login, a group's name). What only one side has gets an id free on the other.
         * [sameIds]: the last sync was by a version that kept the ids alike.
         */
        fun match(local: SyncSetup, remote: SyncSetup, known: JSONObject?, sameIds: Boolean): SyncIds {
            val before = known?.let(::read).orEmpty()
            val done = LinkedHashMap<Kind, Map<Long, Long>>()
            for (kind in Kind.entries) {
                val here = local.named(kind) { done[Kind.PLAYLIST]?.get(it) ?: it }
                val there = remote.named(kind) { it }
                val map = LinkedHashMap(before[kind].orEmpty())
                // A playlist's own guide source gets a new id when the playlist loads again.
                if (kind == Kind.SOURCE) map.keys.retainAll(here.keys)
                if (sameIds) for (id in here.keys) if (id in there && id !in map) map[id] = id
                fun taken() = map.values.toHashSet()
                for ((id, name) in here) if (id !in map) {
                    val used = taken()
                    val same = there.entries.filter { it.value == name && it.key !in used }
                    (same.firstOrNull { it.key == id } ?: same.firstOrNull())?.let { map[id] = it.key }
                }
                fun free(used: Set<Long>, others: Set<Long>, id: Long) = if (id !in used) id else maxOf(used.max(), others.maxOrNull() ?: 0L) + 1
                for (id in here.keys) if (id !in map) map[id] = free(taken() + there.keys, here.keys + map.keys, id)
                for (id in there.keys) if (id !in map.values) map[free(here.keys + map.keys, taken() + there.keys, id)] = id
                done[kind] = map
            }
            return SyncIds(done)
        }

        private fun SyncSetup.named(kind: Kind, playlist: (Long) -> Long): Map<Long, String> {
            fun rowsOf(t: String) = rows[t]?.values.orEmpty()
            return when (kind) {
                Kind.PLAYLIST -> rowsOf("playlist").associate { p ->
                    p.getLong("id") to listOf("type", "url", "xtreamServer", "xtreamUser").joinToString("\n") { p.optString(it).let { v -> if (it == "xtreamServer") v.lowercase() else v } }
                }
                Kind.SOURCE -> rowsOf("epg_source").associate { it.getLong("id") to it.optString("url") } +
                    autoSources.mapValues { "playlist ${playlist(it.value)}" }
                Kind.GROUP -> rowsOf("custom_group").associate { it.getLong("id") to "${playlist(it.getLong("playlistId"))}\n${it.optString("name")}" }
                Kind.PROFILE -> rowsOf("profile").associate { it.getLong("id") to "${it.optInt("kids")}\n${it.optString("name")}" }
            }
        }
    }
}
