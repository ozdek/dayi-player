package app.dayiplayer.data.update

import android.app.Application
import app.dayiplayer.AppGraph
import app.dayiplayer.data.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdatesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val settings = AppGraph(context).settings
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val server = MockWebServer()
    private val apk = ByteArray(200_000) { it.toByte() }
    private val now = 2_000_000_000_000L
    private val hour = 3_600_000L

    private var out: Release? = null
    private var asked = 0
    private var metered = false

    @Before
    fun start() {
        server.start()
        out = release("0.2.0")
        runBlocking { settings.update { it.copy(checkUpdates = true, testBuilds = false, update = UpdateState()) } }
    }

    @After
    fun stop() {
        scope.cancel()
        server.shutdown()
    }

    private fun release(version: String, test: Boolean = false) = Release(version, server.url("/$version.apk").toString(), apk.size.toLong(), "Notes", test)
    private fun serve() = server.enqueue(MockResponse().setBody(Buffer().write(apk)))

    /** One start of the app: [current] is the version installed. */
    private fun updates(current: String = "0.1.0") = Updates(context, OkHttpClient(), settings, scope, current, { metered }) { asked++; out }

    @Test
    fun aNewVersionIsFetchedBeforeTheViewerIsAsked() = runBlocking {
        serve()
        val u = updates()
        assertEquals("0.2.0", u.look(now)?.version)
        assertEquals(apk.size.toLong(), u.ready(out!!)?.length())
        // Install takes the one that is here.
        assertEquals(u.ready(out!!), u.apk(out!!))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun onMobileDataItAsksFirst() = runBlocking {
        metered = true
        val u = updates()
        assertEquals("0.2.0", u.look(now)?.version)
        assertNull(u.ready(out!!))
        assertEquals(0, server.requestCount)
        serve()
        assertTrue(u.apk(out!!).isFile)
    }

    @Test
    fun laterRestsForADayAndTheMarkStays() = runBlocking {
        metered = true
        val first = updates()
        first.later(first.look(now)!!, now)
        assertNull(first.look(now + 4 * hour))
        // Started again: known before any check.
        val again = updates()
        assertNull(again.look(now + 5 * hour))
        assertEquals("0.2.0", again.found.value?.version)
        assertEquals("two checks: at the start and four hours later", 2, asked)
        assertEquals("0.2.0", again.look(now + 24 * hour)?.version)
        // A newer one doesn't wait.
        again.later(out!!, now + 24 * hour)
        out = release("0.3.0")
        assertEquals("0.3.0", again.look(now + 28 * hour)?.version)
    }

    @Test
    fun offlineItLooksAgainSoonAndKeepsWhatItKnew() = runBlocking {
        metered = true
        assertNotNull(updates().look(now))
        out = null
        assertEquals("0.2.0", updates().look(now + 4 * hour)?.version)
        assertEquals("the failed check doesn't count", now, settings.settings.first().update.lastCheck)
    }

    @Test
    fun afterTheUpdateNothingIsLeft() = runBlocking {
        serve()
        assertNotNull(updates().look(now))
        assertTrue(UpdateChecker.folder(context).exists())
        val updated = updates(current = "0.2.0")
        assertNull(updated.look(now + hour))
        assertNull(updated.found.value)
        assertFalse(UpdateChecker.folder(context).exists())
    }

    @Test
    fun turnedOffItDoesNotLook() = runBlocking {
        settings.update { it.copy(checkUpdates = false) }
        assertNull(updates().look(now))
        assertEquals(0, asked)
    }

    @Test
    fun aTestBuildIsNotOfferedOnceTestBuildsAreOff() = runBlocking {
        metered = true
        settings.update { it.copy(testBuilds = true) }
        out = release("0.2.0", test = true)
        assertNotNull(updates().look(now))
        settings.update { it.copy(testBuilds = false) }
        assertNull(updates().look(now + hour))
    }

    @Test
    fun aBrokenDownloadIsNotTakenForAWholeOne() = runBlocking {
        // A broken download is gone on with, five times without a byte more: every one of those answers is short.
        repeat(5) { server.enqueue(MockResponse().setBody("cut short")) }
        val u = updates()
        assertEquals("asked all the same", "0.2.0", u.look(now)?.version)
        assertNull(u.ready(out!!))
        serve()
        assertEquals(apk.size.toLong(), u.apk(out!!).length())
    }

    @Test
    fun installWhileItDownloadsJoinsTheDownload() = runBlocking {
        serve()
        val u = updates()
        listOf(async(Dispatchers.IO) { u.apk(out!!) }, async(Dispatchers.IO) { u.apk(out!!) }).awaitAll()
        assertEquals(1, server.requestCount)
    }
}
