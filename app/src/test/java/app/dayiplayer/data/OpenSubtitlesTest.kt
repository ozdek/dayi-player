package app.dayiplayer.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.core.meta.SubHit
import app.dayiplayer.data.sync.SyncHarness
import app.dayiplayer.data.sync.text
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.flow.first
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The sign-in at OpenSubtitles (a made-up server): when it is sent, and what a download says without it. */
@RunWith(AndroidJUnit4::class)
class OpenSubtitlesTest {
    private val h = SyncHarness()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SettingsStore.forFile(File(context.filesDir, "opensubtitles-${System.nanoTime()}.preferences_pb"))
    private val meta = MetaRepository(h.db, h.http, settings, "test")
    private val before = MetaEndpoints.openSubtitles
    private var logins = 0
    private val appKey = MetaEndpoints.openSubtitlesAppKey

    @Before
    fun setUp() {
        MetaEndpoints.openSubtitles = h.url("/os").trimEnd('/')
        MetaEndpoints.openSubtitlesAppKey = ""
        h.routes["/os/login"] = { logins++; text("""{"token":"t$logins","base_url":"elsewhere.example"}""") }
        h.routes["/os/download"] = { text("""{"link":"${h.url("/os/file.srt")}"}""") }
        h.routes["/os/file.srt"] = { text("1\n00:00:01,000 --> 00:00:02,000\nx\n") }
    }

    @After
    fun tearDown() {
        MetaEndpoints.openSubtitles = before
        MetaEndpoints.openSubtitlesAppKey = appKey
        h.close()
    }

    private fun prefs(user: String? = null, pass: String? = null) =
        runBlocking { settings.update { it.copy(openSubtitles = OpenSubtitlesPrefs("key", user, pass)) } }

    private fun download() = runBlocking { meta.downloadSubtitle(SubHit(5, "en", "x", 1, false), File(context.cacheDir, "subs")) }

    /** The sign-in token sent with the last download. */
    private fun bearer() = List(h.server.requestCount) { h.server.takeRequest() }.last { it.path == "/os/download" }.getHeader("Authorization")

    @Test
    fun withoutASignInNothingIsSignedIn() {
        prefs()
        download()
        assertEquals(0, logins)
        assertNull(bearer())
    }

    @Test
    fun aSignInIsMadeOnceAndItsTokenStaysWithOpenSubtitles() {
        prefs("viewer", "secret")
        download()
        download()
        assertEquals(1, logins)
        // "base_url" named a server that isn't OpenSubtitles', so the usual one was used.
        assertEquals("Bearer t1", bearer())
    }

    @Test
    fun aWrongPasswordIsNotSentTwice() {
        prefs("viewer", "wrong")
        h.routes["/os/login"] = { logins++; okhttp3.mockwebserver.MockResponse().setResponseCode(401) }
        repeat(2) { assertEquals("OpenSubtitles didn't accept the username or password", runCatching { download() }.exceptionOrNull()?.message) }
        assertEquals(1, logins)
    }

    @Test
    fun testingSaysWhatIsMissingOrWrong() = runBlocking {
        prefs()
        assertEquals("Enter your username and password first", meta.checkSignIn())
        prefs("viewer", "secret")
        assertNull(meta.checkSignIn())
    }

    @Test
    fun theAppsOwnKeyServesAViewerWithoutOneAndTheirsGoesFirst() {
        MetaEndpoints.openSubtitlesAppKey = "app-key"
        assertTrue(MetaRepository.Service.OPENSUBTITLES in runBlocking { meta.services.first() })
        fun sentKey() = List(h.server.requestCount) { h.server.takeRequest() }.last { it.path == "/os/download" }.getHeader("Api-Key")
        download()
        assertEquals("app-key", sentKey())
    }

    @Test
    fun theViewersOwnKeyGoesBeforeTheApps() {
        MetaEndpoints.openSubtitlesAppKey = "app-key"
        prefs()
        download()
        assertEquals("key", List(h.server.requestCount) { h.server.takeRequest() }.last { it.path == "/os/download" }.getHeader("Api-Key"))
    }
}
