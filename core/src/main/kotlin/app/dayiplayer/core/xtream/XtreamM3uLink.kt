package app.dayiplayer.core.xtream

import java.net.URLDecoder

/**
 * The Xtream login inside an Xtream panel's M3U link, `http(s)://host[:port][/prefix]/get.php?username=…&password=…`
 * (server = everything before `/get.php`); null for any other link.
 */
fun xtreamCredentialsFromM3uUrl(url: String): XtreamCredentials? {
    val link = url.trim()
    val scheme = link.substringBefore("://", "").lowercase()
    if (scheme != "http" && scheme != "https") return null
    val rest = link.substringAfter("://").substringBefore('#')
    val path = rest.substringBefore('?')
    if (!path.endsWith(GET_PHP, ignoreCase = true)) return null
    val query = rest.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
    val username = query["username"]?.let(::decode)?.takeIf { it.isNotEmpty() } ?: return null
    val password = query["password"]?.let(::decode)?.takeIf { it.isNotEmpty() } ?: return null
    return XtreamCredentials("$scheme://${path.dropLast(GET_PHP.length)}", username, password)
}

private const val GET_PHP = "/get.php"

/** As the panel (PHP) reads its query: "+" is a space. A stray "%" can't be decoded: the value is then taken as written. */
private fun decode(s: String): String = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

/**
 * The Xtream stream id inside a live channel link of a panel's M3U (`…/user/pass/123`, `…/user/pass/123.ts` or
 * `…/live/user/pass/123.m3u8`), or null when the link isn't of that shape or carries another login. The host is not
 * compared: panels often list their streams on another address than the one the playlist was fetched from.
 */
fun xtreamLiveStreamId(streamUrl: String, login: XtreamCredentials): Long? {
    val afterScheme = streamUrl.trim().substringAfter("://", "").substringBefore('#').substringBefore('?')
    if (!afterScheme.contains('/')) return null
    var segments = afterScheme.substringAfter('/').split('/')
    if (segments.firstOrNull().equals("live", ignoreCase = true)) segments = segments.drop(1)
    if (segments.size != 3) return null
    if (decode(segments[0]) != login.username || decode(segments[1]) != login.password) return null
    val id = segments[2].substringBefore('.')
    return if (id.isNotEmpty() && id.all { it in '0'..'9' }) id.toLongOrNull() else null
}
