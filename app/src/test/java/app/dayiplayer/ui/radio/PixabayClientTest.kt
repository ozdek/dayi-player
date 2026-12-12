package app.dayiplayer.ui.radio

import app.dayiplayer.data.radio.PixabayClient
import app.dayiplayer.data.radio.Translator
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PixabayClientTest {
    private val photos = """{"hits":[{"user":"Ada","largeImageURL":"https://i/l.jpg"}]}"""
    private val videos = """{"hits":[{"user":"Cy","videos":{"small":{"url":"https://v/s.mp4","width":1280}}}]}"""
    private val translation = """{"responseData":{"translatedText":"shadow"},"responseStatus":200}"""

    @Test
    fun turkishWordIsSearchedInTurkishAndEnglishAndCached() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = MockResponse().setBody(
                when { request.path!!.startsWith("/get") -> translation; request.path!!.startsWith("/api/videos") -> videos; else -> photos })
        }
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        val dir = Files.createTempDirectory("pixabay").toFile()
        val client = PixabayClient(OkHttpClient(), dir, Translator(OkHttpClient(), dir, base), base)
        val first = client.scenes("secret-key", listOf("gölge"))
        assertTrue(first.isNotEmpty() && first.all { it.credit!!.startsWith("Pixabay") })
        val paths = generateSequence { server.takeRequest(10, java.util.concurrent.TimeUnit.MILLISECONDS) }.map { it.path!! }.toList()
        assertTrue(paths.any { it.startsWith("/get") && it.contains("q=g%C3%B6lge") })
        assertTrue(paths.any { it.startsWith("/api/?") && it.contains("lang=tr") && it.contains("key=secret-key") })
        assertTrue(paths.any { it.startsWith("/api/?") && it.contains("lang=en") && it.contains("q=shadow") })
        assertTrue(paths.any { it.startsWith("/api/videos/?") && it.contains("q=shadow") })
        val sent = server.requestCount
        assertEquals(first, client.scenes("secret-key", listOf("gölge")))
        assertEquals("the second call within 24 h must come from the disk", sent, server.requestCount)
        server.shutdown()
        val d2 = Files.createTempDirectory("empty").toFile()
        val dead = "http://127.0.0.1:1"
        assertTrue(PixabayClient(OkHttpClient(), d2, Translator(OkHttpClient(), d2, dead), dead).scenes("k", listOf("x")).isEmpty())
    }
}
