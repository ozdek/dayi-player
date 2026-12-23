package app.dayiplayer.data.backup

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.AppSettings
import app.dayiplayer.data.SettingsStore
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A backup on the server for six hours: what leaves the device, and who can fetch it. */
@RunWith(AndroidJUnit4::class)
class CloudBackupTest {
    /** As sync-relay answers under /v1/backup/. */
    private class Relay : Dispatcher() {
        val kept = HashMap<String, Pair<String?, ByteString>>()
        val requests = ArrayList<RecordedRequest>()
        var broken: Int? = null
        override fun dispatch(request: RecordedRequest): MockResponse {
            requests += request
            broken?.let { return MockResponse().setResponseCode(it) }
            val path = request.path!!
            check(Regex("/v1/backup/[0-9a-f]{64}").matches(path) && Regex("Bearer [0-9a-f]{64}").matches(request.getHeader("Authorization")!!))
            val there = kept[path]
            return when {
                request.method == "PUT" && request.getHeader("If-None-Match") == "*" && there == null -> {
                    kept[path] = request.getHeader("Authorization") to request.body.readByteString()
                    MockResponse().setResponseCode(204)
                }
                there == null -> MockResponse().setResponseCode(404).setHeader("Content-Type", "application/json").setBody("{}")
                there.first != request.getHeader("Authorization") -> MockResponse().setResponseCode(403)
                request.method == "GET" -> MockResponse().setBody(Buffer().write(there.second))
                request.method == "DELETE" -> { kept.remove(path); MockResponse().setBody("{}") }
                else -> MockResponse().setResponseCode(412)
            }
        }
    }

    private val relay = Relay()
    private val server = MockWebServer().apply { dispatcher = relay; start() }
    private val cloud = CloudBackup(OkHttpClient(), server.url("/").toString().trimEnd('/'))

    @After
    fun tearDown() = server.shutdown()

    private fun problem(what: suspend () -> Unit) = runBlocking { runCatching { what() }.exceptionOrNull() }

    @Test
    fun aBackupGoesOutEncryptedAndComesBackWithItsCodeUntilItIsDeleted() = runBlocking {
        val backup = """{"playlist":"http://provider/get.php?password=secret-1"}"""
        val code = cloud.save(backup)
        assertEquals(CloudBackup.CODE_LENGTH, code.length)
        assertEquals("any number of devices", listOf(backup, backup), List(2) { cloud.load(code) })
        val sent = relay.requests.joinToString("\n") { it.path + it.headers } + relay.kept.values.single().second.utf8()
        for (word in listOf("secret-1", "provider", "playlist", code, SyncCode.shown(code))) assertFalse(word, sent.contains(word, ignoreCase = true))
        cloud.delete(code)
        assertTrue(problem { cloud.load(code) } is NoCloudBackup)
    }

    @Test
    fun aWrongCodeAndABusyServerAreToldApart() {
        assertTrue(problem { cloud.load("ABCDEFGHJKMN") } is NoCloudBackup)
        relay.broken = 507
        assertEquals(SyncProblem.BUSY, syncProblem(problem { cloud.save("{}") }!!))
        relay.broken = 404
        assertFalse("a page that isn't the server's", problem { cloud.load("ABCDEFGHJKMN") } is NoCloudBackup)
    }

    @Test
    fun theLinkBehindTheQrCodeGivesTheCode() {
        assertEquals("ABCDEFGHJKMN", CloudBackup.codeIn(CloudBackup.uri("ABCDEFGHJKMN")))
        assertEquals("ABCDEFGHJKM0", CloudBackup.codeIn(Uri.parse("dayiplayer://backup?code=abcd-efgh-jkmo")))
        for (other in listOf("dayiplayer://backup?code=ABCD", "dayiplayer://backup", "dayiplayer://sync?code=ABCDEFGHJKMN", "file:///backup.json", "content://x/1")) {
            assertNull(other, CloudBackup.codeIn(Uri.parse(other)))
        }
        assertTrue(CloudBackup.link("ABCDEFGHJKMN").endsWith("/restore#ABCDEFGHJKMN"))
    }

    @Test
    fun theCodeIsShownForSixHoursAndStaysOnThisDevice() {
        val made = 1_000_000_000_000
        val s = AppSettings(cloudBackupCode = "ABCDEFGHJKMN", cloudBackupUntil = made + CloudBackup.KEEP_MS)
        assertEquals("ABCDEFGHJKMN", CloudBackup.current(s, made))
        assertNull(CloudBackup.current(s, made + CloudBackup.KEEP_MS))
        assertNull("the clock was set back", CloudBackup.current(s, made - 1))
        assertTrue(SettingsStore.deviceOnly("sync_backup_code") && SettingsStore.deviceOnly("sync_backup_until"))
    }
}
