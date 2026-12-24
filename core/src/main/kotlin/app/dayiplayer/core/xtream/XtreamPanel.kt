package app.dayiplayer.core.xtream

import com.squareup.moshi.JsonReader
import okio.Buffer

/**
 * The customer web panel some providers run beside their Xtream server (`/panel/`). Its device page knows what is
 * playing on every device, which `player_api.php`'s `active_cons` often doesn't.
 */
object XtreamPanel {

    const val LOGIN_PAGE = "/panel/login.php"
    const val DEVICES = "/panel/cihazlar.php?veri=1"

    /** What the device page answered. */
    sealed interface Answer {
        data class Connections(val count: Int) : Answer

        /** `{"hata":"oturum"}`: the panel is there and wants a login first. */
        data object LoginNeeded : Answer
    }

    /** Null for anything else: a server without this panel (its error page, another program's answer). */
    fun answer(body: String): Answer? = runCatching {
        val r = JsonReader.of(Buffer().writeUtf8(body))
        r.isLenient = true
        if (r.peek() != JsonReader.Token.BEGIN_OBJECT) return null
        var count: Int? = null
        var error: String? = null
        r.beginObject()
        while (r.hasNext()) {
            val name = r.nextName()
            if (name == "baglantilar" && r.peek() == JsonReader.Token.BEGIN_ARRAY) {
                var n = 0
                r.beginArray()
                while (r.hasNext()) { r.skipValue(); n++ }
                r.endArray()
                count = n
            } else if (name == "hata" && r.peek() == JsonReader.Token.STRING) {
                error = r.nextString()
            } else r.skipValue()
        }
        r.endObject()
        count?.let { Answer.Connections(it) } ?: Answer.LoginNeeded.takeIf { error == "oturum" }
    }.getOrNull()

    /**
     * The login form's fields, ready to send; null when the page has no such form, or asks for a captcha, which only a
     * person can answer. The form's hidden token goes back as it came, its two trap fields for robots stay empty.
     */
    fun loginForm(html: String, username: String, password: String): List<Pair<String, String>>? {
        val inputs = INPUT.findAll(html).map { tag -> ATTRIBUTE.findAll(tag.value).associate { it.groupValues[1].lowercase() to it.groupValues[2] } }.toList()
        val names = inputs.mapNotNull { it["name"] }
        if ("username" !in names || "password" !in names || names.any { it.contains("captcha", ignoreCase = true) }) return null
        val hidden = inputs.filter { it["type"].equals("hidden", ignoreCase = true) }.mapNotNull { i -> i["name"]?.let { it to i["value"].orEmpty() } }
        val traps = TRAPS.filter { it in names }.map { it to "" }
        return hidden + traps + ("username" to username) + ("password" to password)
    }

    /**
     * Where the panel of [server] (`scheme://host[:port]`) may be: the website is often on the host's usual port while the
     * streams are on another one, and https is tried before sending a password over http.
     */
    fun bases(server: String): List<String> {
        val scheme = server.substringBefore("://")
        val authority = server.substringAfter("://")
        val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
        val secure = "https://$host"
        return (if (scheme.equals("https", ignoreCase = true)) listOf(server, secure) else listOf(secure, server)).distinct()
    }

    private val INPUT = Regex("""<input\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTRIBUTE = Regex("""([\w-]+)\s*=\s*"([^"]*)"""")
    private val TRAPS = listOf("email_confirm", "website")
}
