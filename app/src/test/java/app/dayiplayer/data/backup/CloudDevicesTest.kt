package app.dayiplayer.data.backup

import android.app.Application
import app.dayiplayer.AppGraph
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import okio.ByteString
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Answers as sync-relay does. */
class CloudRelay : Dispatcher() {
    val kept = HashMap<String, Pair<Int, ByteString>>()
    val sent = StringBuffer()
    var links = true
    var down: (RecordedRequest) -> Boolean = { false }

    @Synchronized
    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.path!!
        val body = request.body.readByteString()
        sent.append(path).append(request.headers).append(body.utf8())
        if (down(request)) return MockResponse().setResponseCode(500)
        val link = path.startsWith("/v1/link/")
        if (link && !links) return MockResponse().setResponseCode(404).setBody("Not found")
        val there = kept[path]
        val tag = there?.let { "\"${it.first}\"" }
        return when (request.method) {
            "GET" -> if (there == null) MockResponse().setResponseCode(404).setHeader("Content-Type", "application/json").setBody("{}")
                else if (request.getHeader("If-None-Match") == tag) MockResponse().setResponseCode(304).setHeader("ETag", tag!!)
                else MockResponse().setHeader("ETag", tag!!).setBody(Buffer().write(there.second)).also { if (link) kept -= path }
            "PUT" -> if (if (there == null) request.getHeader("If-None-Match") != "*" else request.getHeader("If-Match") != tag) MockResponse().setResponseCode(412)
                else { val v = (there?.first ?: 0) + 1; kept[path] = v to body; MockResponse().setResponseCode(204).setHeader("ETag", "\"$v\"") }
            else -> { kept -= path; MockResponse().setBody("{}") }
        }
    }
}

/** One-time codes, the list of devices and a changed code: this app against a server that answers as sync-relay does. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CloudDevicesTest {
    private val relay = CloudRelay()
    private val server = MockWebServer().apply { dispatcher = relay; start() }
    private val http = OkHttpClient()
    private val address = server.url("/").toString().trimEnd('/')
    private val graph by lazy { AppGraph(RuntimeEnvironment.getApplication()) }
    private val sync get() = graph.deviceSync
    private suspend fun settings() = graph.settings.settings.first()
    private fun phone(code: String, id: String = "phone", seen: Long = System.currentTimeMillis()) = CloudStore(http, address, code, me = { CloudDevice(id, "Phone", seen) })

    @Before
    fun setUp() = runBlocking { graph.settings.update { it.copy(syncMode = "cloud", syncAuto = false) } }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun aOneTimeCodeStandsForThePermanentOneOnce() = runBlocking {
        val links = CloudLinks(http, address)
        val code = links.offer("ABCDEFGHJKMNPQRS")
        assertEquals(SyncCode.LINK_LENGTH, code.length)
        assertEquals(code, SyncCode.clean(SyncCode.shown(code).lowercase()))
        assertEquals(address to code, SyncCode.parse("dayiplayer://sync?server=" + java.net.URLEncoder.encode(address, "UTF-8") + "&code=$code"))
        for (secret in listOf(code, "ABCDEFGHJKMNPQRS")) assertFalse(relay.sent.contains(secret))
        assertEquals("ABCDEFGHJKMNPQRS", links.take(code))
        assertNull("used", links.take(code))
        val cancelled = links.offer("ABCDEFGHJKMNPQRS")
        links.cancel(cancelled)
        assertNull(links.take(cancelled))
        relay.links = false
        assertTrue(runCatching { links.offer("ABCDEFGHJKMNPQRS") }.exceptionOrNull() is NoCloudLinks)
        assertTrue("an old server isn't a wrong code", runCatching { links.take(code) }.isFailure)
    }

    @Test
    fun aDeviceJoinsWithAOneTimeCodeAlsoWhenTheFirstTryFailsHalfway() = runBlocking {
        phone("ABCDEFGHJKMNPQRS").write(SETUP)
        val code = CloudLinks(http, address).offer("ABCDEFGHJKMNPQRS")
        relay.down = { it.path!!.startsWith("/v1/box/") }
        assertEquals(SyncResult.FAILED, sync.joinCloud(address, code))
        assertNull(settings().syncCloudCode)
        relay.down = { false }
        assertNotNull(sync.joinCloud(address, code))
        assertEquals("ABCDEFGHJKMNPQRS", settings().syncCloudCode)
        assertNull("nobody made it", sync.joinCloud(address, "0000000000"))
    }

    @Test
    fun aNewOneTimeCodeEndsTheOneBefore() = runBlocking {
        sync.startCloud(address)
        sync.offerLink()
        val first = sync.link.value!!.code
        sync.offerLink()
        assertNull(CloudLinks(http, address).take(first))
        assertEquals(settings().syncCloudCode, CloudLinks(http, address).take(sync.link.value!!.code))
    }

    @Test
    fun devicesAreListedAndARemovedOneStops() = runBlocking {
        sync.startCloud(address)
        val code = settings().syncCloudCode!!
        assertEquals(listOf(sync.deviceId), sync.devices.value.map { it.id })
        val phone = phone(code)
        phone.read()
        phone.checkIn()
        val sent = relay.kept.values.single().first
        phone.checkIn()
        assertEquals("once a day is enough", sent, relay.kept.values.single().first)
        assertEquals(SyncResult.IN_SYNC, sync.syncNow())
        assertEquals(setOf(sync.deviceId, "phone"), sync.devices.value.map { it.id }.toSet())
        for (word in listOf("cloudDevices", "Phone")) assertFalse("the server can't read the list", relay.sent.contains(word))

        assertTrue(sync.removeDevice("phone"))
        assertEquals(listOf(sync.deviceId), sync.devices.value.map { it.id })
        assertTrue(runCatching { phone(code).read() }.exceptionOrNull() is SyncRemoved)

        // And this one, removed on the phone.
        val was = sync.deviceId
        phone(code, id = "tablet").remove(was, forGood = true)
        assertEquals(SyncResult.FAILED, sync.syncNow())
        assertNull(settings().syncCloudCode)
        assertEquals(SyncProblem.REMOVED.name, settings().syncLastResult)
        assertNotEquals("a new code lets it back in", was, sync.deviceId)
        assertNotNull(sync.joinCloud(address, code))
        assertEquals(code, settings().syncCloudCode)
    }

    @Test
    fun aDeviceNotSeenForHalfAYearLeavesTheList() = runBlocking {
        val old = phone("ABCDEFGHJKMNPQRS", id = "old", seen = System.currentTimeMillis() - 200 * 86_400_000L)
        old.write(SETUP)
        assertEquals(listOf("old"), old.devices.map { it.id })
        phone("ABCDEFGHJKMNPQRS").let { it.read(); it.checkIn(); assertEquals(listOf("phone"), it.devices.map { d -> d.id }) }
    }

    @Test
    fun aChangedCodeMovesTheSetupAndEndsTheOldOne() = runBlocking {
        sync.startCloud(address)
        val old = settings().syncCloudCode!!
        assertTrue(sync.changeCode())
        val new = settings().syncCloudCode!!
        assertNotEquals(old, new)
        assertEquals("the old one is gone", 1, relay.kept.size)
        assertNull(phone(old).read())
        assertNotNull(phone(new).read())
        assertEquals(SyncResult.IN_SYNC, sync.syncNow())

        // Changed on the phone: this device hears of it, and goes on under the newer code without asking which setup to keep.
        val text = phone(new).read()!!
        val newest = "ABCDEFGHJKMNPQRS"
        phone(newest).write(CloudDevices.moved(text, phone(new).id))
        phone(new).delete()
        assertEquals(SyncResult.FAILED, sync.syncNow())
        assertNull(settings().syncCloudCode)
        assertEquals(SyncProblem.GONE.name, settings().syncLastResult)
        graph.settings.update { it.copy(startFullscreen = !it.startFullscreen) }
        val result = sync.joinCloud(address, newest)
        assertTrue("$result", result == SyncResult.SENT || result == SyncResult.IN_SYNC || result == SyncResult.MERGED)
    }

    /** The old setup can't be deleted yet: it is at the next sync, not forgotten, and the new code works meanwhile. */
    @Test
    fun anOldCodeThatCouldNotBeDeletedIsDeletedLater() = runBlocking {
        sync.startCloud(address)
        relay.down = { it.method == "DELETE" }
        assertTrue(sync.changeCode())
        assertEquals(2, relay.kept.size)
        assertEquals(SyncResult.IN_SYNC, sync.syncNow())
        relay.down = { false }
        assertEquals(SyncResult.IN_SYNC, sync.syncNow())
        assertEquals(1, relay.kept.size)
        assertNotNull(phone(settings().syncCloudCode!!).read())
    }

    @Test
    fun aCodeThatCannotBeChangedStays() = runBlocking {
        sync.startCloud(address)
        val old = settings().syncCloudCode
        relay.down = { it.method == "PUT" }
        assertFalse(sync.changeCode())
        assertEquals(old, settings().syncCloudCode)
        relay.down = { false }
        assertEquals(SyncResult.IN_SYNC, sync.syncNow())
    }

    @Test
    fun disconnectingTakesThisDeviceOffTheList() = runBlocking {
        sync.startCloud(address)
        val code = settings().syncCloudCode!!
        phone(code).let { it.read(); it.checkIn() }
        assertTrue(sync.leaveCloud(delete = false))
        assertEquals(listOf("phone"), phone(code).let { it.read(); it.devices.map { d -> d.id } })
        assertNotNull("it can come back", sync.joinCloud(address, code))
    }

    @Test
    fun aGivenNameIsShownOnAllDevicesAndStays() = runBlocking {
        sync.startCloud(address)
        val code = settings().syncCloudCode!!
        val phone = phone(code)
        phone.read()
        phone.checkIn()
        val self = sync.devices.value.first { it.id == sync.deviceId }
        assertEquals(app.dayiplayer.BuildConfig.VERSION_NAME, self.version)
        assertTrue(sync.renameDevice("phone", "  Kitchen  "))
        assertEquals("Kitchen", sync.devices.value.first { it.id == "phone" }.shown)
        // The phone comes by again later, updated: it doesn't put its own name back.
        CloudStore(http, address, code, me = { CloudDevice("phone", "Phone", System.currentTimeMillis(), "9.9.9") }).let { it.read(); it.checkIn() }
        // And it names this device.
        phone(code).rename(sync.deviceId, "Living room")
        assertEquals(SyncResult.IN_SYNC, sync.syncNow())
        assertEquals(listOf("Kitchen", "Living room"), sync.devices.value.map { it.shown })
        assertEquals("9.9.9", sync.devices.value.first().version)
        // Something to send, too.
        graph.settings.update { it.copy(startFullscreen = !it.startFullscreen) }
        assertEquals(SyncResult.SENT, sync.syncNow())
        assertEquals(listOf("Kitchen", "Living room"), phone(code).let { it.read(); it.devices.map { d -> d.shown } })
        assertTrue(sync.renameDevice("phone", " "))
        assertEquals("empty: its own name again", "Phone", sync.devices.value.first { it.id == "phone" }.shown)
        for (word in listOf("Kitchen", "9.9.9")) assertFalse("the server can't read it", relay.sent.contains(word))
        relay.down = { true }
        assertFalse(sync.renameDevice("phone", "Hall"))
        assertEquals("Phone", sync.devices.value.first { it.id == "phone" }.shown)
    }

    /** 0.9.83 writes the list with what it knows of it only: id, name and time. */
    @Test
    fun namesAndVersionsSurviveADeviceOnTheFirstVersionWithAList() {
        val setup = JSONObject(CloudDevices(listOf(CloudDevice("a", "TV", 1, "1.0", "Bedroom"), CloudDevice("b", "Phone", 1)), emptyList()).into(SETUP))
        val devices = setup.getJSONArray("cloudDevices")
        assertEquals(setOf("id", "name", "seen"), devices.getJSONObject(0).keys().asSequence().toSet())
        devices.getJSONObject(1).put("name", "New phone")
        val read = CloudDevices.of(setup.toString()).listed
        assertEquals(listOf(CloudDevice("a", "TV", 1, "1.0", "Bedroom"), CloudDevice("b", "New phone", 1)), read)
    }

    /** Versions that don't know the list pass it on, and it isn't taken for a change of the setup. */
    @Test
    fun theListSurvivesASync() {
        val listed = CloudDevices(listOf(CloudDevice("a", "TV", 1)), listOf("b")).into(SETUP)
        assertTrue(JSONObject(listed).has("cloudDevices"))
        assertEquals(listOf("b"), CloudDevices.of(listed).removed)
        assertEquals(listOf("one"), CloudDevices.from(CloudDevices.moved(listed, "one")))
    }

    private companion object {
        val SETUP = """{"app":"${app.dayiplayer.APP_NAME}","format":1}"""
    }
}
