package app.dayiplayer.data.update

import android.content.Context
import org.json.JSONObject

/**
 * "What's new" after an update: a few lines about this version from assets/whats_new.json ({"0.9.83": [{"title", "text"}]}),
 * in English there and translated on screen like every other text. A version without lines shows nothing.
 */
object WhatsNew {
    data class Item(val title: String, val text: String)

    const val ASSET = "whats_new.json"

    fun of(context: Context, version: String): List<Item> =
        runCatching { context.assets.open(ASSET).bufferedReader().use { it.readText() } }.map { items(it, version) }.getOrDefault(emptyList())

    /** [version]'s items; none when the file doesn't name it or can't be read. */
    fun items(json: String, version: String): List<Item> = runCatching {
        val list = JSONObject(json).optJSONArray(version) ?: return emptyList()
        (0 until list.length()).map { list.getJSONObject(it) }.map { Item(it.getString("title"), it.optString("text")) }
    }.getOrDefault(emptyList())
}
