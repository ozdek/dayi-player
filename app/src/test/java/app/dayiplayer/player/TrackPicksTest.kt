package app.dayiplayer.player

import androidx.test.core.app.ApplicationProvider
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.sync.HttpClients
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TrackPicksTest {

    /** A channel's subtitle choice (here: off) is still there for the next engine, as after a restart. */
    @Test
    fun aChannelsPickComesBackAfterARestart() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val first = Media3Engine(context, HttpClients.create(), AppSettings())
        first.play("https://cdn.example/live.m3u8", emptyMap(), "test", "news.one")
        first.selectText(null)
        first.release()
        val second = Media3Engine(context, HttpClients.create(), AppSettings())
        @Suppress("UNCHECKED_CAST")
        val picks = Media3Engine::class.java.getDeclaredField("textPicks").apply { isAccessible = true }.get(second) as Map<String, Any?>
        assertTrue("the channel has a pick", picks.containsKey("news.one"))
        assertNull("and it is: off", picks["news.one"])
        second.release()
    }

    @Test
    fun aPickIsStoredAsOneLineAndReadBack() {
        val pick = Media3Engine.TextPick("yue", "Cantonese", "aac:2")
        assertEquals(pick, Media3Engine.TextPick.decode(pick.encode()))
        assertEquals(Media3Engine.TextPick(null, "CC1", ""), Media3Engine.TextPick.decode(Media3Engine.TextPick(null, "CC1").encode()))
        assertNull("an empty line is subtitles off", Media3Engine.TextPick.decode(""))
        assertNull(Media3Engine.TextPick.decode("not a pick"))
    }
}
