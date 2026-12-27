package app.dayiplayer.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.sync.HttpClients
import app.dayiplayer.ui.images.IMAGE_USER_AGENT
import app.dayiplayer.ui.images.imageHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImageClientTest {

    @Test
    fun imageClientFollowsRedirectsWithBrowserUserAgent() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/real/logo").toString()))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/png").setBody("png"))
        server.start()
        try {
            val client = imageHttpClient(HttpClients.create())
            val response = client.newCall(Request.Builder().url(server.url("/logo")).build()).execute()
            assertEquals(200, response.code)
            assertEquals("png", response.body.string())
            assertEquals(IMAGE_USER_AGENT, server.takeRequest().getHeader("User-Agent"))
            assertEquals(IMAGE_USER_AGENT, server.takeRequest().getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun aServerThatRefusesTheBrowserIsAskedAgainAsTheApp() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/png").setBody("png"))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("<html>"))
        server.enqueue(MockResponse().setHeader("Content-Type", "image/png").setBody("png"))
        server.enqueue(MockResponse().setResponseCode(404))
        server.start()
        try {
            val client = imageHttpClient(HttpClients.create())
            fun get() = client.newCall(Request.Builder().url(server.url("/logo")).build()).execute().use { it.code to it.body.string() }
            repeat(2) {
                assertEquals(200 to "png", get())
                assertEquals(IMAGE_USER_AGENT, server.takeRequest().getHeader("User-Agent"))
                assertNotEquals(IMAGE_USER_AGENT, server.takeRequest().getHeader("User-Agent"))
            }
            assertEquals(404, get().first)
            assertEquals("a missing picture isn't asked for twice", 5, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun logoDownloadsHaveTheirOwnQueueSoTheyNeverDelayTheStream() {
        val http = HttpClients.create()
        val images = imageHttpClient(http)
        // OkHttp allows 5 requests per host per dispatcher; slow logos on the stream's host must not use those slots.
        assertNotSame(http.dispatcher, images.dispatcher)
        assertSame("the connection pool is still shared", http.connectionPool, images.connectionPool)
    }
}
