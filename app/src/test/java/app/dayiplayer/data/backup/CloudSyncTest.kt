package app.dayiplayer.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The sync server's side of the app: the code, what leaves the device, and versions. */
@RunWith(AndroidJUnit4::class)
class CloudSyncTest {
    /** As sync-relay/src/box.js answers. */
    private class Relay : Dispatcher() {
        var body: ByteString? = null
        var version = 0
        val requests = ArrayList<RecordedRequest>()
        override fun dispatch(request: RecordedRequest): MockResponse {
            requests += request
            val nothing = MockResponse().setResponseCode(404).setHeader("Content-Type", "application/json").setBody("{}")
            return when (request.method) {
                "GET" -> body?.let {
                    val tag = "\"$version\""
                    if (request.getHeader("If-None-Match") == tag) MockResponse().setResponseCode(304).setHeader("ETag", tag)
                    else MockResponse().setHeader("ETag", tag).setBody(Buffer().write(it))
                } ?: nothing
                "PUT" -> if (if (body == null) request.getHeader("If-None-Match") != "*" else request.getHeader("If-Match") != "\"$version\"") MockResponse().setResponseCode(412)
                    else { body = request.body.readByteString(); version++; MockResponse().setResponseCode(204).setHeader("ETag", "\"$version\"") }
                else -> { body = null; MockResponse().setBody("{}") }
            }
        }
    }

    private val relay = Relay()
    private val server = MockWebServer().apply { dispatcher = relay; start() }
    private val http = OkHttpClient()
    private val address = server.url("/").toString().trimEnd('/')
    private val code = "ABCDEFGHJKMNPQRS"
    private fun store(code: String = this.code) = CloudStore(http, address, code)

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun aSetupGoesOutEncryptedAndComesBackWithTheCode() = runBlocking {
        val setup = """{"playlist":"http://provider/get.php?password=secret-1"}"""
        assertNull("nothing there yet", store().read())
        store().write(setup)
        assertEquals(setup, store().read())
        val sent = relay.requests.joinToString("\n") { it.path + it.headers } + relay.body!!.utf8()
        for (word in listOf("secret-1", "provider", "playlist", code, SyncCode.shown(code))) assertFalse(word, sent.contains(word, ignoreCase = true))
        val first = relay.body
        relay.body = null
        store().write(setup)
        assertNotEquals("the same setup never looks the same", first, relay.body)
    }

    @Test
    fun anotherCodeIsAnotherPlaceAndCannotReadThisOne() = runBlocking {
        store().write("{}")
        store("ABCDEFGHJKMNPQRT").let { other ->
            assertNotEquals(store().id, other.id)
            assertTrue("whatever the server hands out", runCatching { other.read() }.exceptionOrNull() is java.io.IOException)
        }
        relay.body = ByteString.of(*relay.body!!.toByteArray().also { it[it.size - 1] = (it.last() + 1).toByte() })
        assertTrue("changed on the way", runCatching { store().read() }.exceptionOrNull() is java.io.IOException)
    }

    @Test
    fun anUnchangedSetupIsNotSentAgainAndAChangedOneIsNotOverwritten() = runBlocking {
        val tv = store()
        tv.read()
        tv.write("one")
        val phone = store()
        assertEquals("one", phone.read())
        assertEquals("one", phone.read())
        assertEquals("only asked whether it changed", 0, http.let { relay.requests.last().getHeader("If-None-Match")!!.length - "\"1\"".length })
        phone.write("two")
        assertTrue(runCatching { tv.write("three") }.exceptionOrNull() is SyncStoreChanged)
        assertEquals("two", tv.read())
        tv.write("three")
        assertEquals("three", phone.read())
    }

    /** Deleted on one device: another that synced before must not bring it back by sending its own. */
    @Test
    fun aDeletedSetupStaysDeleted() = runBlocking {
        store().write("{}")
        store().delete()
        assertNull(store().read())
        val synced = CloudStore(http, address, code, known = { true })
        assertEquals(SyncProblem.GONE, syncProblem(runCatching { synced.read() }.exceptionOrNull()!!))
    }

    @Test
    fun aServerThatIsNoSyncServerIsAFailureNotAnEmptyOne() = runBlocking {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(404).setHeader("Content-Type", "text/html").setBody("<html>") }
        assertTrue(runCatching { store().read() }.isFailure)
    }

    @Test
    fun aCodeCanBeTypedAnyWay() {
        repeat(20) { SyncCode.new().let { assertEquals(it, SyncCode.clean(SyncCode.shown(it).lowercase())) } }
        assertEquals("ABCD-EFGH-JKMN-PQRS", SyncCode.shown(code))
        assertEquals("0011", SyncCode.clean("o0il"))
        assertEquals(code, SyncCode.clean(" abcd efgh-jkmn pqrs extra"))
        assertNotEquals(SyncCode.new(), SyncCode.new())
    }

    @Test
    fun theQrCodesLinkFillsInTheCodeAndTheServer() {
        assertEquals("https://s.example/pair#$code", SyncCode.link("https://s.example", code))
        assertEquals("https://s.example" to code, SyncCode.parse("dayiplayer://sync?server=https%3A%2F%2Fs.example&code=$code"))
        assertEquals("ours isn't named", null to code, SyncCode.parse("dayiplayer://sync?server=" + java.net.URLEncoder.encode(CloudStore.SERVER, "UTF-8") + "&code=$code"))
        for (bad in listOf(null, "dayiplayer://sync?code=ABC", "dayiplayer://play?p=1&k=a", "https://sync?code=$code")) assertNull(SyncCode.parse(bad))
        assertEquals("https://my.server", SyncCode.server(" my.server/ "))
        assertEquals("http://192.168.1.5:8787", SyncCode.server("http://192.168.1.5:8787"))
        assertNull(SyncCode.server("  "))
        assertNull(SyncCode.server("not a server"))
    }
}
