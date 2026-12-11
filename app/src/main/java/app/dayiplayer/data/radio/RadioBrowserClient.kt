package app.dayiplayer.data.radio

import app.dayiplayer.core.radio.RadioBrowser
import app.dayiplayer.core.radio.RadioStation
import app.dayiplayer.data.db.ChannelEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Asks radio-browser.info for stations. Only the search words and country go out; nothing about the viewer. */
class RadioBrowserClient(private val http: OkHttpClient) {
    @Volatile private var preferred = 0

    /** One page of stations, the most listened first; tries the next server when one fails. */
    suspend fun search(country: String, text: String, tag: String, offset: Int): Result<List<RadioStation>> = withContext(Dispatchers.IO) {
        val path = RadioBrowser.searchPath(country, text, tag, offset)
        var last: Throwable? = null
        val servers = RadioBrowser.SERVERS
        for (i in servers.indices) {
            val idx = (preferred + i) % servers.size
            try {
                val req = Request.Builder().url(servers[idx] + path).header("Accept", "application/json").build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val body = resp.body?.string().orEmpty()
                    preferred = idx
                    return@withContext Result.success(RadioBrowser.parse(body))
                }
            } catch (e: Exception) {
                last = e
            }
        }
        Result.failure(last ?: IllegalStateException("no server"))
    }

    companion object {
        /** A directory station as a channel that plays through the normal player (playlist id -1: it isn't in any playlist). */
        fun asChannel(s: RadioStation) = ChannelEntity(
            id = 0, playlistId = -1L, stableKey = "rb:" + s.uuid, number = 0, name = s.name, groupName = "Radio Browser",
            logoUrl = s.logo, streamUrl = s.url, tvgId = null, tvgName = null, userAgent = null, referrer = null, epgRef = null,
            logoFallback = null, catchupDays = null, sortIndex = 0, syncStamp = 0L,
        )
    }
}
