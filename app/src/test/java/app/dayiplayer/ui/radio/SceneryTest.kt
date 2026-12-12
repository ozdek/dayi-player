package app.dayiplayer.ui.radio

import app.dayiplayer.ui.radio.scenery.Scenery
import app.dayiplayer.ui.radio.scenery.SceneryItem
import app.dayiplayer.ui.radio.scenery.SceneryPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneryTest {
    @Test
    fun onlyHttpsLinksAreAccepted() {
        assertEquals("https://a.example/x.jpg", Scenery.parseUrl("  https://a.example/x.jpg "))
        assertNull(Scenery.parseUrl("http://a.example/x.jpg"))
        assertNull(Scenery.parseUrl("file:///sdcard/x.jpg"))
        assertNull(Scenery.parseUrl("https://"))
        assertNull(Scenery.parseUrl("https://a.example/a b.jpg"))
        assertNull(Scenery.parseUrl(""))
    }

    @Test
    fun addingTheSameLinkTwiceKeepsOne() {
        val once = Scenery.add(emptyList(), "https://a.example/x.jpg")!!
        assertEquals(once, Scenery.add(once, "HTTPS://A.EXAMPLE/X.JPG"))
        assertNull(Scenery.add(once, "nonsense"))
    }

    @Test
    fun videosAreToldByTheirEnding() {
        assertTrue(Scenery.isVideo("https://a.example/fire.mp4?token=1"))
        assertTrue(Scenery.isVideo("https://a.example/Fire.WEBM"))
        assertFalse(Scenery.isVideo("https://a.example/fire.jpg?x=.mp4"))
    }

    @Test
    fun failedLinksAreSkippedAndTheBundledPicturesAlwaysRemain() {
        val bundled = listOf(SceneryItem("b1"), SceneryItem("b2"))
        val p = SceneryPlaylist(listOf("u1", "u2"), emptyList(), bundled)
        assertEquals("u1", p.next().url)
        p.markFailed("u1")
        assertTrue(p.lastFailed)
        p.markFailed("u2")
        val seen = (1..6).map { p.next().url }.toSet()
        assertEquals(setOf("b1", "b2"), seen)
        assertFalse(p.lastFailed)
    }

    @Test
    fun previousWalksBackAndWraps() {
        val p = SceneryPlaylist(emptyList(), emptyList(), listOf(SceneryItem("a"), SceneryItem("b"), SceneryItem("c")))
        assertEquals("a", p.next().url)
        assertEquals("b", p.next().url)
        assertEquals("a", p.previous().url)
        assertEquals("c", p.previous().url)
        assertEquals("a", p.next().url)
    }

    @Test
    fun scenesChangeFarSlowerThanThreeTimesASecond() {
        assertTrue(Scenery.MIN_CHANGE_MS >= 1000)
        assertTrue(Scenery.FADE_MS >= 2000)
    }

    @Test
    fun bundledPicturesShipWithTheApp() {
        val dir = java.io.File("src/main/assets/scenery")
        Scenery.bundled.forEach { assertTrue(it.url, java.io.File(dir, it.url.substringAfterLast('/')).isFile) }
    }
}
