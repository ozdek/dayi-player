package app.dayiplayer.data.sync

import app.dayiplayer.core.xtream.XtreamCredentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PanelConnectionsTest {

    private val server = MockWebServer()
    private var now = 0L
    private val seen = ArrayList<String>()
    private var hasPanel = true
    private var password = "p"

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += "${request.method} ${request.path}"
                if (!hasPanel) return MockResponse().setResponseCode(404).setBody("Not found")
                val signedIn = request.getHeader("Cookie")?.contains("s=in") == true
                return when {
                    request.path!!.startsWith("/panel/cihazlar.php") ->
                        MockResponse().setBody(if (signedIn) """{"baglantilar":[{}]}""" else """{"hata":"oturum"}""")
                    request.method == "GET" -> MockResponse().setBody(
                        """<input type="hidden" name="csrf_token" value="t"><input name="username"><input name="password">""",
                    )
                    else -> {
                        val ok = request.body.readUtf8() == "csrf_token=t&username=u&password=$password"
                        MockResponse().setResponseCode(302).addHeader("Location", "/panel/")
                            .apply { if (ok) addHeader("Set-Cookie", "s=in; Path=/") }
                    }
                }
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun panel() = PanelConnections(OkHttpClient(), clock = { now }, bases = { listOf(it) })
    private fun creds(pass: String = "p") = XtreamCredentials(server.url("").toString().trimEnd('/'), "u", pass)

    @Test
    fun `signs in once and keeps the session`() {
        val panel = panel()
        assertEquals(1, panel.count(creds(), null))
        assertEquals(1, panel.count(creds(), null))
        assertEquals(1, seen.count { it.startsWith("POST") })
    }

    @Test
    fun `never sends the password to a server without the panel, and asks again only later`() {
        hasPanel = false
        val panel = panel()
        assertNull(panel.count(creds(), null))
        assertNull(panel.count(creds(), null))
        assertEquals(listOf("GET /panel/cihazlar.php?veri=1"), seen)
        now += 31 * 60_000L
        assertNull(panel.count(creds(), null))
        assertEquals(2, seen.size)
    }

    @Test
    fun `does not repeat a refused login`() {
        val panel = panel()
        assertNull(panel.count(creds("wrong"), null))
        assertNull(panel.count(creds("wrong"), null))
        assertEquals(1, seen.count { it.startsWith("POST") })
    }
}
