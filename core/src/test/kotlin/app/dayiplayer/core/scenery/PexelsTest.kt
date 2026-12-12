package app.dayiplayer.core.scenery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PexelsTest {
    private val photos = """{"page":1,"photos":[{"id":1,"photographer":"Ada","src":{"original":"https://i/o.jpg","large2x":"https://i/l2.jpg","large":"https://i/l.jpg"}},
        {"photographer":"Bob","src":{"large":"https://i/b.jpg"}},{"photographer":"Eve","src":{"large":"http://i/insecure.jpg"}}]}"""
    private val videos = """{"videos":[{"user":{"name":"Cy","url":"https://p/cy"},"video_files":[
        {"link":"https://v/sd.mp4","file_type":"video/mp4","width":640},{"link":"https://v/hd.mp4","file_type":"video/mp4","width":1280},
        {"link":"https://v/uhd.mp4","file_type":"video/mp4","width":3840},{"link":"https://v/x.webm","file_type":"video/webm","width":1280}]}]}"""

    @Test
    fun photosKeepThePhotographerAndOnlyHttps() {
        val p = Pexels.parsePhotos(photos)
        assertEquals(listOf("https://i/l2.jpg", "https://i/b.jpg"), p.map { it.url })
        assertEquals("Ada", p[0].photographer)
        assertTrue(p.none { it.video })
    }

    @Test
    fun videosPickTheMp4NearestHd() {
        val v = Pexels.parseVideos(videos).single()
        assertEquals("https://v/hd.mp4", v.url)
        assertEquals("Cy", v.photographer)
        assertTrue(v.video)
    }

    @Test
    fun garbageGivesNothing() {
        assertTrue(Pexels.parsePhotos("[]").isEmpty())
        assertTrue(Pexels.parseVideos("{\"videos\":[{}]}").isEmpty())
    }

    @Test
    fun turkishWordsBecomeEnglishSearches() {
        assertEquals("fireplace", Pexels.query("Şömine"))
        assertEquals("raki dinner table", Pexels.query("RAKI"))
        assertEquals("dining table meal", Pexels.query(" sofra "))
        assertEquals("autumn leaves", Pexels.query("autumn leaves"))
        assertEquals(listOf("doğa"), Pexels.defaultKeywords)
        assertEquals("nature calm", Pexels.query("doğa"))
    }

    @Test
    fun keywordsAddOnceAndBlankIsRefused() {
        assertEquals(listOf("a", "b"), Pexels.addKeyword(listOf("a"), " b "))
        assertEquals(listOf("a"), Pexels.addKeyword(listOf("a"), "A"))
        assertNull(Pexels.addKeyword(listOf("a"), "  "))
    }
}
