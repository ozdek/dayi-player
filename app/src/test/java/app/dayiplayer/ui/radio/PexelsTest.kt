package app.dayiplayer.ui.radio

import app.dayiplayer.data.radio.PexelsClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class PexelsTest {
    private val photos = """{"page":1,"photos":[{"id":1,"photographer":"Ada","src":{"original":"https://i/o.jpg","large2x":"https://i/l2.jpg","large":"https://i/l.jpg"}},
        {"photographer":"Bob","src":{"large":"https://i/b.jpg"}},{"photographer":"Eve","src":{"large":"http://i/insecure.jpg"}}]}"""
    private val videos = """{"videos":[{"user":{"name":"Cy","url":"https://p/cy"},"video_files":[
        {"link":"https://v/sd.mp4","file_type":"video/mp4","width":640},{"link":"https://v/hd.mp4","file_type":"video/mp4","width":1280},
        {"link":"https://v/uhd.mp4","file_type":"video/mp4","width":3840},{"link":"https://v/x.webm","file_type":"video/webm","width":1280}]}]}"""

    @Test
    fun serverAnswersAreCachedAndAFailureFallsBackToNothing() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) =
                MockResponse().setBody(if (request.path!!.startsWith("/videos")) videos else photos)
        }
        server.start()
        val dir = Files.createTempDirectory("pexels").toFile()
        val client = PexelsClient(OkHttpClient(), dir, app.dayiplayer.data.radio.Translator(OkHttpClient(), dir, "http://127.0.0.1:1"), server.url("/").toString().trimEnd('/'))
        val first = client.scenes("secret-key", listOf("şömine"))
        assertTrue(first.isNotEmpty())
        val req = server.takeRequest()
        assertEquals("secret-key", req.getHeader("Authorization"))
        assertTrue(req.path!!.contains("query=fireplace"))
        assertTrue(first.all { it.credit!!.startsWith("Photos provided by Pexels") })
        val sent = server.requestCount
        assertEquals(first, client.scenes("secret-key", listOf("şömine")))
        assertEquals(2, sent)
        assertEquals("a second call within 12 h must come from the disk", sent, server.requestCount)
        server.shutdown()
        val offline = java.nio.file.Files.createTempDirectory("empty").toFile().let { d ->
            PexelsClient(OkHttpClient(), d, app.dayiplayer.data.radio.Translator(OkHttpClient(), d, "http://127.0.0.1:1"), "http://127.0.0.1:1")
        }
        assertTrue(offline.scenes("k", listOf("x")).isEmpty())
    }
}
