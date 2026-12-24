package app.dayiplayer.data.sync

import app.dayiplayer.core.xtream.XtreamCredentials
import app.dayiplayer.core.xtream.XtreamPanel
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Asks a provider's web panel ([XtreamPanel]) how many streams are open, signing in with the playlist's own login.
 * The password is only sent once the server has shown it has that panel. What didn't work is left alone for a while, so
 * a server without one isn't asked every few seconds, and a refused login is never repeated until the panel locks it.
 */
class PanelConnections(
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val bases: (String) -> List<String> = XtreamPanel::bases,
) {
    /** One login's session: its own cookies, so two accounts on one server don't read each other's devices. */
    private class Session(val client: OkHttpClient) {
        var base: String? = null
        var notBefore = 0L
    }

    private val sessions = HashMap<Pair<XtreamCredentials, String?>, Session>()

    /** Null when this server has no such panel, or it couldn't be read. Blocking: call it off the main thread. */
    @Synchronized
    fun count(creds: XtreamCredentials, userAgent: String?): Int? {
        val session = sessions.getOrPut(creds to userAgent) {
            Session(
                http.newBuilder().cookieJar(SessionCookies())
                    // No redirects: a login must not be passed on to another address.
                    .followRedirects(false).followSslRedirects(false)
                    .callTimeout(TIMEOUT_S, TimeUnit.SECONDS).build(),
            )
        }
        if (clock() < session.notBefore) return null
        session.base?.let { base ->
            val answer = devices(session, base, userAgent)
            if (answer is XtreamPanel.Answer.Connections) return answer.count
            // The session ran out: sign in again. No answer at all: the network; ask again next time.
            return if (answer == null) null else signIn(session, base, creds, userAgent)
        }
        for (base in bases(creds.server)) {
            when (val answer = devices(session, base, userAgent)) {
                is XtreamPanel.Answer.Connections -> { session.base = base; return answer.count }
                XtreamPanel.Answer.LoginNeeded -> { session.base = base; return signIn(session, base, creds, userAgent) }
                null -> Unit
            }
        }
        session.notBefore = clock() + RETRY_MS
        return null
    }

    private fun signIn(session: Session, base: String, creds: XtreamCredentials, userAgent: String?): Int? {
        val page = base + XtreamPanel.LOGIN_PAGE
        val count = runCatching {
            val html = session.client.newCall(request(page, userAgent).build()).execute().use { it.peekBody(MAX_BYTES).string() }
            val fields = XtreamPanel.loginForm(html, creds.username, creds.password) ?: return@runCatching null
            val form = FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
            session.client.newCall(request(page, userAgent).header("Referer", page).post(form).build()).execute().close()
            (devices(session, base, userAgent) as? XtreamPanel.Answer.Connections)?.count
        }.getOrNull()
        if (count == null) session.notBefore = clock() + RETRY_MS
        return count
    }

    private fun devices(session: Session, base: String, userAgent: String?): XtreamPanel.Answer? = runCatching {
        session.client.newCall(request(base + XtreamPanel.DEVICES, userAgent).build()).execute().use {
            XtreamPanel.answer(it.peekBody(MAX_BYTES).string())
        }
    }.getOrNull()

    private fun request(url: String, userAgent: String?) =
        Request.Builder().url(url).apply { if (!userAgent.isNullOrBlank()) header("User-Agent", userAgent) }

    private companion object {
        const val TIMEOUT_S = 6L
        const val RETRY_MS = 30 * 60_000L
        const val MAX_BYTES = 256 * 1024L
    }
}
