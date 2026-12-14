package app.dayiplayer.ui.radio.bgvideo

import org.json.JSONObject

/**
 * Apple's aerial videos (list from github.com/cookedzera/aura-tv, itself from Aerial for Windows, MIT; see the note at the
 * top of assets/aerials.json). The videos belong to Apple and stream from sylvan.apple.com: personal testing only, not for a
 * release build. None of Apple's files are committed (they are in .gitignore): to try it locally put aerials.json in assets/
 * (from aura-tv launcher/src/main/assets, keep its source/MIT note), the three apple_root_ca*.cer in res/raw/, and a
 * <domain-config> for sylvan.apple.com (no subdomains) trusting system + those three certs in network_security_config.xml.
 * Without them this source is empty and the radio simply keeps its plain background. Everything about this source lives here, so another one can replace it through [BackgroundVideos.source].
 */
internal class AppleAerialSource(private val json: String) : BackgroundVideoSource {
    override fun load(): List<BackgroundVideo> = parse(json)

    companion object {
        private const val HOST = "sylvan.apple.com"

        fun fromAssets(context: android.content.Context) = AppleAerialSource(
            runCatching { context.assets.open("aerials.json").bufferedReader().use { it.readText() } }.getOrDefault(""),
        )

        /** Only https links on exactly sylvan.apple.com are accepted. */
        fun isAllowed(url: String): Boolean {
            if (!url.startsWith("https://")) return false
            val host = url.substring(8).substringBefore('/').substringBefore('?').substringBefore('#')
            return host.equals(HOST, ignoreCase = true)
        }

        /** The H.264 "url" of each entry. "day" and "night" are kept; "twilight" fits neither and is only used as a fallback. */
        fun parse(json: String): List<BackgroundVideo> = runCatching {
            val arr = JSONObject(json).getJSONArray("videos")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (!isAllowed(url)) return@mapNotNull null
                BackgroundVideo(url, when (o.optString("time")) { "day" -> false; "night" -> true; else -> null })
            }
        }.getOrDefault(emptyList())
    }
}
