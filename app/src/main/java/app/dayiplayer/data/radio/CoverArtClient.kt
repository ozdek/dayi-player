package app.dayiplayer.data.radio

import app.dayiplayer.core.radio.CoverArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/** Asks iTunes for the cover of the song a station names. Only the "Artist - Song" text goes out; nothing about the viewer or the station. */
class CoverArtClient(private val http: OkHttpClient) {
    /** Song → cover link ("" when none was found), so a song heard again needs no new request. */
    private val cache = ConcurrentHashMap<String, String>()

    /** The cover link, or null when the text isn't a song, nothing fits, or iTunes can't be reached. */
    suspend fun find(song: String): String? {
        if (!CoverArt.lookupable(song)) return null
        cache[song]?.let { return it.ifEmpty { null } }
        val art = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(CoverArt.searchUrl(song)).header("Accept", "application/json").build()
                http.newCall(req).execute().use { r ->
                    if (r.isSuccessful) CoverArt.pick(song, CoverArt.parse(r.body?.string().orEmpty())) else null
                }
            }
        }
        // Only a real answer is remembered; a failed request may work next time.
        art.getOrNull().let { found -> if (art.isSuccess) cache[song] = found.orEmpty() }
        return art.getOrNull()
    }
}
