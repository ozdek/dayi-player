package app.dayiplayer.ui.radio

import app.dayiplayer.ui.radio.bgvideo.AppleAerialSource
import app.dayiplayer.ui.radio.bgvideo.BackgroundVideo
import app.dayiplayer.ui.radio.bgvideo.BackgroundVideoPicker
import app.dayiplayer.ui.radio.bgvideo.BackgroundVideos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.random.Random

@RunWith(AndroidJUnit4::class) // Robolectric: org.json is a stub in plain JVM unit tests
class BackgroundVideoTest {
    private val day = BackgroundVideo("https://sylvan.apple.com/d.mov", false)
    private val night = BackgroundVideo("https://sylvan.apple.com/n.mov", true)
    private val other = BackgroundVideo("https://sylvan.apple.com/t.mov", null)

    @Test
    fun dayIsSevenToNineteen() {
        assertFalse(BackgroundVideos.isDayHour(6)); assertTrue(BackgroundVideos.isDayHour(7))
        assertTrue(BackgroundVideos.isDayHour(18)); assertFalse(BackgroundVideos.isDayHour(19))
    }

    @Test
    fun timeOfDayDecidesAndAnyVideoIsTheFallback() {
        repeat(20) {
            assertEquals(day, BackgroundVideoPicker(listOf(day, night, other), { 12 }).next())
            assertEquals(night, BackgroundVideoPicker(listOf(day, night, other), { 23 }).next())
        }
        assertEquals(day, BackgroundVideoPicker(listOf(day), { 23 }).next()) // no night video: any
        assertNull(BackgroundVideoPicker(emptyList(), { 12 }).next())
    }

    @Test
    fun neverTheSameTwiceInARowWhenThereIsAChoice() {
        val a = day.copy(url = "https://sylvan.apple.com/a.mov")
        val p = BackgroundVideoPicker(listOf(day, a, night), { 12 }, Random(1))
        var last: String? = null
        repeat(200) { val u = p.next()!!.url; assertFalse(u == last); last = u }
        val one = BackgroundVideoPicker(listOf(day), { 12 })
        assertEquals(one.next(), one.next()) // a single video repeats
    }

    @Test
    fun onlyHttpsSylvanAppleComIsAccepted() {
        val json = """{"_source":"x","videos":[
          {"time":"day","url":"https://sylvan.apple.com/a.mov"},
          {"time":"night","url":"http://sylvan.apple.com/b.mov"},
          {"time":"night","url":"https://evil.example/c.mov"},
          {"time":"night","url":"https://sylvan.apple.com.evil.example/d.mov"},
          {"time":"night","url":"https://sub.sylvan.apple.com/e.mov"},
          {"time":"twilight","url":"https://sylvan.apple.com/f.mov"}]}"""
        assertEquals(listOf(BackgroundVideo("https://sylvan.apple.com/a.mov", false), BackgroundVideo("https://sylvan.apple.com/f.mov", null)), AppleAerialSource.parse(json))
        assertTrue(AppleAerialSource.parse("not json").isEmpty())
    }
}
