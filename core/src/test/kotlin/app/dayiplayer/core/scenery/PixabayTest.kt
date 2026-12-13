package app.dayiplayer.core.scenery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PixabayTest {
    private val photos = """{"total":3,"totalHits":3,"hits":[
        {"id":1,"user":"Ada","largeImageURL":"https://i/l.jpg","webformatURL":"https://i/w.jpg"},
        {"user":"Bob","webformatURL":"https://i/b.jpg"},{"user":"Eve","largeImageURL":"http://i/insecure.jpg"}]}"""
    private val videos = """{"hits":[{"user":"Cy","videos":{
        "large":{"url":"","width":0},"medium":{"url":"https://v/m.mp4","width":1920},
        "small":{"url":"https://v/s.mp4","width":1280},"tiny":{"url":"https://v/t.mp4","width":640}}}]}"""

    @Test
    fun photosKeepTheUserAndOnlyHttps() {
        val p = Pixabay.parsePhotos(photos)
        assertEquals(listOf("https://i/l.jpg", "https://i/b.jpg"), p.map { it.url })
        assertEquals("Ada", p[0].user)
    }

    @Test
    fun videosPickTheSizeNearestHd() {
        val v = Pixabay.parseVideos(videos).single()
        assertEquals("https://v/s.mp4", v.url)
        assertEquals("Cy", v.user)
        assertTrue(v.video)
    }

    @Test
    fun garbageGivesNothing() {
        assertTrue(Pixabay.parsePhotos("[]").isEmpty())
        assertTrue(Pixabay.parseVideos("{\"hits\":[{}]}").isEmpty())
    }

    @Test
    fun turkishWordsAreSearchedInBothLanguages() {
        assertEquals(listOf(SceneSearch("Şömine", "tr"), SceneSearch("fireplace", "en")), SceneryWords.searches("Şömine", null))
        assertEquals(listOf(SceneSearch("rakı", "tr"), SceneSearch("raki dinner table", "en")), SceneryWords.searches("rakı", "ignored: dictionary wins"))
        // Unknown Turkish word: the online translation joins in; without it the word still goes out in Turkish.
        assertEquals(listOf(SceneSearch("gölge", "tr"), SceneSearch("shadow", "en")), SceneryWords.searches("gölge", "shadow"))
        assertEquals(listOf(SceneSearch("gölge", "tr")), SceneryWords.searches("gölge", null))
        // Already English: one English search.
        assertEquals(listOf(SceneSearch("autumn leaves", "en")), SceneryWords.searches("autumn leaves", "Autumn Leaves"))
        assertEquals(listOf(SceneSearch("Feuer", "de"), SceneSearch("Feuer", "en")), SceneryWords.searches("Feuer", null, "de"))
        assertEquals(listOf(SceneSearch("lareira", "pt"), SceneSearch("lareira", "en")), SceneryWords.searches("lareira", null, "pt-BR"))
        assertEquals(listOf(SceneSearch("feuer", "en")), SceneryWords.searches("feuer", null, "he"))
        assertTrue(SceneryWords.searches("  ", null).isEmpty())
    }

    @Test
    fun onlyUnknownWordsNeedTranslation() {
        assertTrue(!SceneryWords.needsTranslation("kamin"))
        assertTrue(SceneryWords.needsTranslation("gölge"))
    }

    @Test
    fun translationAnswersAreReadCarefully() {
        assertEquals("shadow", SceneryWords.parseTranslation("""{"responseData":{"translatedText":" shadow "},"responseStatus":200}"""))
        assertNull(SceneryWords.parseTranslation("""{"responseData":{"translatedText":"x"},"responseStatus":429}"""))
        assertNull(SceneryWords.parseTranslation("""{"responseData":{"translatedText":"MYMEMORY WARNING: YOU USED ALL"},"responseStatus":200}"""))
        assertNull(SceneryWords.parseTranslation("not json"))
    }
}
