package app.dayiplayer.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Where a synced setup is kept: WebDAV, the viewer's own Google Drive, another device on the Wi-Fi. */
@RunWith(AndroidJUnit4::class)
class SyncStoresTest {
    private val server = MockWebServer().apply { start() }
    private val http = OkHttpClient()

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun webDavKeepsTheSetupInOneFileWithTheViewersLogin() = runBlocking {
        val store = WebDavStore(http, server.url("/dav/DayiPlayer").toString(), "amit", "pw")
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull("nothing there yet", store.read())
        server.enqueue(MockResponse().setResponseCode(201))
        store.write("""{"a":1}""")
        server.enqueue(MockResponse().setBody("""{"a":1}"""))
        assertEquals("""{"a":1}""", store.read())

        val get = server.takeRequest()
        assertEquals("/dav/DayiPlayer/dayiplayer-sync.json", get.path)
        assertTrue(get.getHeader("Authorization")!!.startsWith("Basic "))
        val put = server.takeRequest()
        assertEquals("PUT" to """{"a":1}""", put.method to put.body.readUtf8())
    }

    /** Two devices syncing at once: the second one's write is refused, and it merges with what the first one wrote. */
    @Test
    fun webDavDoesNotOverwriteWhatAnotherDeviceJustWrote() = runBlocking {
        val store = WebDavStore(http, server.url("/dav").toString(), "amit", "pw")
        server.enqueue(MockResponse().setHeader("ETag", "\"v1\"").setBody("{}"))
        store.read()
        server.enqueue(MockResponse().setResponseCode(412))
        assertTrue(runCatching { store.write("{}") }.exceptionOrNull() is SyncStoreChanged)
        server.takeRequest()
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-Match"))
    }

    @Test
    fun webDavRefusingTheLoginIsAFailureNotAnEmptyFolder() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        assertTrue(runCatching { WebDavStore(http, server.url("/dav").toString(), "amit", "wrong").read() }.isFailure)
    }

    @Test
    fun googleDriveSignsInWithACodeAndKeepsTheSetupInTheAppFolder() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val auth = DriveAuth(http, "client.apps.googleusercontent.com", "secret", oauthBase = base)
        server.enqueue(MockResponse().setBody("""{"device_code":"dc","user_code":"ABCD-EFGH","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}"""))
        val code = auth.start()
        assertEquals("ABCD-EFGH" to "https://www.google.com/device", code.userCode to code.url)
        server.enqueue(MockResponse().setResponseCode(428).setBody("""{"error":"authorization_pending"}"""))
        assertNull("still waiting for the viewer", auth.poll(code))
        server.enqueue(MockResponse().setBody("""{"access_token":"at","refresh_token":"rt","expires_in":3600}"""))
        assertEquals("rt", auth.poll(code))
        val deviceRequest = server.takeRequest().body.readUtf8()
        assertTrue(deviceRequest, deviceRequest.contains("drive.appdata"))
        server.takeRequest(); server.takeRequest()

        val drive = DriveStore(http, auth, "rt", driveBase = base)
        server.enqueue(MockResponse().setBody("""{"access_token":"at2","expires_in":3600}""")) // refresh
        server.enqueue(MockResponse().setBody("""{"files":[]}"""))
        assertNull(drive.read())
        server.enqueue(MockResponse().setBody("""{"files":[]}"""))
        server.enqueue(MockResponse().setBody("""{"id":"f1"}"""))
        drive.write("""{"b":2}""")
        server.enqueue(MockResponse().setBody("""{"files":[{"id":"f1"}]}"""))
        server.enqueue(MockResponse().setBody("""{"b":2}"""))
        assertEquals("""{"b":2}""", drive.read())

        assertTrue(server.takeRequest().body.readUtf8().contains("grant_type=refresh_token"))
        val list = server.takeRequest()
        assertTrue(list.path!!, list.path!!.contains("spaces=appDataFolder"))
        assertEquals("Bearer at2", list.getHeader("Authorization"))
        server.takeRequest()
        val upload = server.takeRequest()
        assertTrue(upload.path!!, upload.path!!.startsWith("/upload/drive/v3/files"))
        val body = upload.body.readUtf8()
        assertTrue(body, body.contains("appDataFolder") && body.contains("dayiplayer-sync.json") && body.contains("""{"b":2}"""))
    }

    /** Upstream #197: where Google refuses the hidden folder for TV sign-in, a folder the app made holds the setup. */
    @Test
    fun googleDriveUsesItsOwnFolderWhereTheHiddenOneIsRefused() = runBlocking {
        val base = server.url("/").toString().trimEnd('/')
        val auth = DriveAuth(http, "client.apps.googleusercontent.com", "secret", oauthBase = base)
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_scope","error_description":"Invalid device flow scope"}"""))
        server.enqueue(MockResponse().setBody("""{"device_code":"dc","user_code":"ABCD-EFGH","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}"""))
        assertEquals("ABCD-EFGH", auth.start().userCode)
        assertTrue(server.takeRequest().body.readUtf8().contains("drive.appdata"))
        assertTrue(server.takeRequest().body.readUtf8().contains("drive.file"))

        val drive = DriveStore(http, auth, "rt", driveBase = base)
        server.enqueue(MockResponse().setBody("""{"access_token":"at","expires_in":3600,"scope":"${DriveAuth.FILE_SCOPE}"}"""))
        server.enqueue(MockResponse().setBody("""{"files":[]}""")) // the file's folder: none yet
        server.enqueue(MockResponse().setBody("""{"files":[]}""")) // looked for again before making it
        server.enqueue(MockResponse().setBody("""{"id":"dir1"}"""))
        server.enqueue(MockResponse().setBody("""{"id":"f1"}"""))
        drive.write("""{"b":2}""")

        server.takeRequest() // the token
        val look = server.takeRequest()
        assertTrue(look.path!!, look.path!!.contains("spaces=drive"))
        server.takeRequest()
        assertTrue(server.takeRequest().body.readUtf8().contains("Dayi Player"))
        val upload = server.takeRequest().body.readUtf8()
        assertTrue(upload, upload.contains("dir1") && !upload.contains("appDataFolder"))
    }

    @Test
    fun aRefusedKeyShowsGooglesReason() = runBlocking {
        val auth = DriveAuth(http, "wrong", "secret", oauthBase = server.url("/").toString().trimEnd('/'))
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"invalid_client","error_description":"The OAuth client was not found."}"""))
        assertEquals("invalid_client: The OAuth client was not found.", runCatching { auth.start() }.exceptionOrNull()?.message)
    }

    @Test
    fun anotherDeviceOnTheWifiAnswersWithItsCode() = runBlocking {
        val store = LanStore(http, server.url("/").toString().trimEnd('/'), "4821", "tv")
        server.enqueue(MockResponse().setBody("""{"c":3}"""))
        assertEquals("""{"c":3}""", store.read())
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        store.write("""{"c":4}""")
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"ok":false}"""))
        assertTrue("a wrong code fails", runCatching { store.read() }.isFailure)

        val get = server.takeRequest()
        assertEquals("/api", get.path)
        assertEquals(mapOf("code" to "4821", "action" to "sync_get"), app.dayiplayer.data.PhoneLink.parseForm(get.body.readUtf8()))
        val put = app.dayiplayer.data.PhoneLink.parseForm(server.takeRequest().body.readUtf8())
        assertEquals("sync_put" to """{"c":4}""", put["action"] to put["data"])
        assertEquals("lan:tv", store.id)
    }
}
