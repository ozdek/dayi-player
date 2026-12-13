package app.dayiplayer.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** A panel on a plain-http port (:8080) redirected to https on that same port, which speaks no TLS ("unable to parse tls packet header"). */
@RunWith(AndroidJUnit4::class)
class HttpsRedirectOnPlainPortTest {
    private val h = SyncHarness()

    @After
    fun tearDown() = h.close()

    @Test
    fun anHttpsRedirectToAPlainPortFallsBackToHttp() {
        val httpsUrl = h.url("/list.m3u").replaceFirst("http://", "https://")
        h.routes["/get.php"] = { text("", code = 302).setHeader("Location", httpsUrl) }
        h.routes["/list.m3u"] = { text("#EXTM3U\n") }
        val body = h.http.getOrThrow(h.url("/get.php?type=m3u_plus"), null, "Playlist").use { it.body.string() }
        assertEquals("#EXTM3U\n", body)
    }
}
