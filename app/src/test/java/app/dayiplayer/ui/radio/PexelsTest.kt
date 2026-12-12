package app.dayiplayer.ui.radio

import app.dayiplayer.data.radio.Pexels
import app.dayiplayer.data.radio.PexelsClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun photosKeepCreditAndOnlyHttps() {
        val p = Pexels.parsePhotos(photos)
        assertEquals(listOf("https://i/l2.jpg", "https://i/b.jpg"), p.map { it.url })
        assertTrue(p[0].credit!!.contains("Photos provided by Pexels") && p[0].credit!!.contains("Ada"))
        assertFalse(p[0].isVideo)
    }

    @Test
    fun videosPickTheMp4NearestHd() {
        val v = Pexels.parseVideos(videos).single()
        assertEquals("https://v/hd.mp4", v.url)
        assertTrue(v.isVideo)
        assertTrue(v.credit!!.contains("Cy"))
    }

    @Test
    fun garbageGivesNothing() {
        assertTrue(Pexels.parsePhotos("[]").isEmpty())
        assertTrue(Pexels.parseVideos("{\"videos\":[{}]}").isEmpty())
    }

    @Test
    fun serverAnswersAreCachedAndAFailureFallsBackToNothing() = runBlocking {
        val server = MockWebServer()
        repeat(2) { server.enqueue(MockResponse().setBody(videos)) }
        repeat(2) { server.enqueue(MockResponse().setBody(photos)) }
        server.start()
        val dir = Files.createTempDirectory("pexels").toFile()
        val client = PexelsClient(OkHttpClient(), dir, server.url("/").toString().trimEnd('/'))
        val first = client.scenes("secret-key")
        assertTrue(first.isNotEmpty())
        val req = server.takeRequest()
        assertEquals("secret-key", req.getHeader("Authorization"))
        val sent = server.requestCount
        assertEquals(first, client.scenes("secret-key"))
        assertEquals("a second call within 12 h must come from the disk", sent, server.requestCount)
        server.shutdown()
        val offline = PexelsClient(OkHttpClient(), java.nio.file.Files.createTempDirectory("empty").toFile(), "http://127.0.0.1:1")
        assertTrue(offline.scenes("k").isEmpty())
    }
}
