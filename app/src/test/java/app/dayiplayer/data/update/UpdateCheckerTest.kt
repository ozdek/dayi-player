package app.dayiplayer.data.update

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.FileNotFoundException
import java.io.IOException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import app.dayiplayer.data.UpdateState
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class UpdateCheckerTest {

    @Test
    fun versionsCompareNumerically() {
        assertTrue(UpdateChecker.isNewer("v0.2.0", "0.1.0"))
        assertTrue(UpdateChecker.isNewer("0.10.0", "0.9.3"))
        assertTrue(UpdateChecker.isNewer("1.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewer("v0.1.0", "0.1.0"))
        assertFalse(UpdateChecker.isNewer("0.1.0", "0.2.0"))
        assertFalse("pre-release tags are not offered", UpdateChecker.isNewer("0.3.0-beta1", "0.2.0"))
        assertFalse(UpdateChecker.isNewer("nonsense", "0.1.0"))
    }

    @Test
    fun readsTheApkFromTheLatestRelease() {
        val json = """
            {"tag_name":"v0.2.0","name":"Dayi Player 0.2.0","body":"What's new\n- Backup","draft":false,"prerelease":false,
             "assets":[{"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":10},
                       {"name":"Dayi Player-0.2.0.apk","browser_download_url":"https://x/Dayi Player-0.2.0.apk","size":9500000}]}
        """.trimIndent()
        val r = UpdateChecker.parseLatest(json)!!
        assertEquals("0.2.0", r.version)
        assertEquals("https://x/Dayi Player-0.2.0.apk", r.apkUrl)
        assertEquals(9_500_000L, r.apkSize)
        assertEquals("What's new\n- Backup", r.notes)
    }

    @Test
    fun theSelfUpdatingApkIsChosenNotTheFdroidOrTvphileOne() {
        // Alphabetical order puts the F-Droid APK first: installing it removed "Check for updates" from About.
        val json = """
            {"tag_name":"v0.8.13","assets":[{"name":"Dayi-Player-0.8.13-fdroid.apk","browser_download_url":"https://x/fdroid.apk","size":1},
                       {"name":"Dayi-Player-0.8.13.apk","browser_download_url":"https://x/plain.apk","size":2},
                       {"name":"Dayi-Player.apk","browser_download_url":"https://x/latest.apk","size":2},
                       {"name":"TVphile-1.2.2.apk","browser_download_url":"https://x/tv.apk","size":3}]}
        """.trimIndent()
        assertEquals("https://x/plain.apk", UpdateChecker.parseLatest(json)!!.apkUrl)
    }

    @Test
    fun theLiteAndFullBuildsEachUpdateToTheirOwnApk() {
        val json = """
            {"tag_name":"v0.9.40","assets":[{"name":"Dayi-Player-0.9.40-lite.apk","browser_download_url":"https://x/lite.apk","size":1},
                       {"name":"Dayi-Player-0.9.40.apk","browser_download_url":"https://x/full.apk","size":2},
                       {"name":"Dayi-Player-lite.apk","browser_download_url":"https://x/latest-lite.apk","size":1},
                       {"name":"Dayi-Player.apk","browser_download_url":"https://x/latest.apk","size":2}]}
        """.trimIndent()
        assertEquals("https://x/full.apk", UpdateChecker.parseLatest(json, lite = false)!!.apkUrl)
        assertEquals("https://x/lite.apk", UpdateChecker.parseLatest(json, lite = true)!!.apkUrl)
        val old = """{"tag_name":"v0.9.39","assets":[{"name":"Dayi-Player-0.9.39.apk","browser_download_url":"https://x/old.apk","size":2}]}"""
        // From 0.9.74 there is one APK: installed full and lite builds both update to it.
        val one = """
            {"tag_name":"v0.9.74","assets":[{"name":"Dayi-Player-0.9.74.apk","browser_download_url":"https://x/one.apk","size":1},
                       {"name":"Dayi-Player.apk","browser_download_url":"https://x/one-latest.apk","size":1}]}
        """.trimIndent()
        assertEquals("https://x/one.apk", UpdateChecker.parseLatest(one, lite = false, legacy = false)!!.apkUrl)
        assertEquals("https://x/one.apk", UpdateChecker.parseLatest(one, lite = true, legacy = false)!!.apkUrl)
        assertNull("no legacy APK any more", UpdateChecker.parseLatest(one, lite = true, legacy = true))
        assertEquals("a release without a lite APK still updates a lite build", "https://x/old.apk", UpdateChecker.parseLatest(old, lite = true)!!.apkUrl)
    }

    @Test
    fun theLegacyBuildUpdatesOnlyToTheLegacyApk() {
        val json = """
            {"tag_name":"v0.9.59","assets":[{"name":"Dayi-Player-0.9.59.apk","browser_download_url":"https://x/full.apk","size":2},
                       {"name":"Dayi-Player-0.9.59-lite.apk","browser_download_url":"https://x/lite.apk","size":1},
                       {"name":"Dayi-Legacy-0.9.59.apk","browser_download_url":"https://x/legacy.apk","size":1},
                       {"name":"Dayi-Legacy.apk","browser_download_url":"https://x/latest-legacy.apk","size":1}]}
        """.trimIndent()
        assertEquals("https://x/legacy.apk", UpdateChecker.parseLatest(json, lite = true, legacy = true)!!.apkUrl)
        assertEquals("https://x/full.apk", UpdateChecker.parseLatest(json, lite = false, legacy = false)!!.apkUrl)
        assertEquals("https://x/lite.apk", UpdateChecker.parseLatest(json, lite = true, legacy = false)!!.apkUrl)
        val noLegacy = """{"tag_name":"v0.9.58","assets":[{"name":"Dayi-Player-0.9.58.apk","browser_download_url":"https://x/old.apk","size":2}]}"""
        assertNull("a release without a legacy APK is not offered to a legacy build", UpdateChecker.parseLatest(noLegacy, lite = true, legacy = true))
    }

    @Test
    fun releasesWithoutAnApkOrDraftsAreIgnored() {
        assertNull(UpdateChecker.parseLatest("""{"tag_name":"v0.2.0","assets":[]}"""))
        assertNull(UpdateChecker.parseLatest("""{"tag_name":"v0.2.0","draft":true,"assets":[{"name":"a.apk","browser_download_url":"u","size":1}]}"""))
        assertNull(UpdateChecker.parseLatest("not json"))
    }

    @Test
    fun aCheckEveryThreeHoursAndLaterRestsForADay() {
        val hour = 3_600_000L
        val now = 1_000 * hour
        assertTrue(UpdateChecker.dueForCheck(enabled = true, lastCheckAt = 0, nowMs = now))
        assertFalse(UpdateChecker.dueForCheck(enabled = true, lastCheckAt = now - 2 * hour, nowMs = now))
        assertTrue(UpdateChecker.dueForCheck(enabled = true, lastCheckAt = now - 3 * hour, nowMs = now))
        assertTrue("the clock was ahead", UpdateChecker.dueForCheck(enabled = true, lastCheckAt = now + hour, nowMs = now))
        assertFalse(UpdateChecker.dueForCheck(enabled = false, lastCheckAt = 0, nowMs = now))
        fun offered(remote: String, laterAt: Long) = UpdateChecker.shouldOffer(remote, current = "0.1.0", asked = UpdateState(later = "0.2.0", laterAt = laterAt), nowMs = now)
        assertFalse(offered("0.2.0", now - 23 * hour))
        assertTrue(offered("0.2.0", now - 24 * hour))
        assertTrue("a newer one doesn't wait", offered("0.3.0", now - hour))
        assertTrue("skipped in an older version, without a time", offered("0.2.0", 0))
        assertFalse(offered("0.1.0", 0))
    }

    /** "Test builds" (a report's fix before the release): pre-releases tagged x.y.z-test.N, offered only when asked. */
    @Test
    fun testBuildsAreOfferedOnlyOnTheTestChannelAndAReleaseBeatsThem() {
        assertFalse("stable channel", UpdateChecker.isNewer("0.9.0-test.1", "0.8.9"))
        assertTrue(UpdateChecker.isNewer("0.9.0-test.1", "0.8.9", testBuilds = true))
        assertTrue(UpdateChecker.isNewer("0.9.0-test.2", "0.9.0-test.1", testBuilds = true))
        assertFalse(UpdateChecker.isNewer("0.9.0-test.1", "0.9.0-test.2", testBuilds = true))
        assertTrue("the release beats its test builds", UpdateChecker.isNewer("0.9.0", "0.9.0-test.2"))
        assertFalse("a test build isn't newer than its release", UpdateChecker.isNewer("0.9.0-test.3", "0.9.0", testBuilds = true))
        assertFalse(UpdateChecker.isNewer("0.9.0-beta", "0.8.9", testBuilds = true))
        val list = """[
            {"tag_name":"v0.9.0-test.1","draft":false,"prerelease":true,"body":"Test","assets":[{"name":"Dayi Player.apk","browser_download_url":"https://x/t.apk","size":5}]},
            {"tag_name":"v0.8.9","draft":false,"prerelease":false,"body":"Rel","assets":[{"name":"Dayi Player.apk","browser_download_url":"https://x/r.apk","size":6}]}
        ]"""
        assertEquals("0.9.0-test.1", UpdateChecker.parseNewest(list, testBuilds = true)!!.version)
        assertEquals("0.8.9", UpdateChecker.parseNewest(list, testBuilds = false)!!.version)
    }

    /** GitHub's order as seen on 2026-12-27: 0.9.83.9 and .8 came before .11 and .10, so "Test builds" never saw .11. */
    @Test
    fun theNewestVersionWinsWhereverGitHubListsIt() {
        val list = listOf("0.9.83.9", "0.9.83.8", "0.9.83.11", "0.9.83.10").joinToString(",", "[", "]") {
            """{"tag_name":"v$it","prerelease":${it == "0.9.83.11"},"assets":[{"name":"Dayi-Player.apk","browser_download_url":"https://x/$it.apk","size":5}]}"""
        }
        assertEquals("0.9.83.11", UpdateChecker.parseNewest(list, testBuilds = true)!!.version)
        assertEquals("0.9.83.10", UpdateChecker.parseNewest(list, testBuilds = false)!!.version)
    }

    @Test
    fun theReleasePageNamesTheVersion() {
        val r = UpdateChecker.fromPage("https://github.com/ozdek/dayi-player/releases/tag/v0.9.88")!!
        assertEquals("0.9.88", r.version)
        assertEquals("https://github.com/ozdek/dayi-player/releases/download/v0.9.88/Dayi-Player.apk", r.apkUrl)
        assertNull("no release yet", UpdateChecker.fromPage("https://github.com/ozdek/dayi-player/releases"))
        assertNull("a Wi-Fi sign-in page", UpdateChecker.fromPage("https://hotel.example/login?to=/releases/latest"))
    }

    @Test
    fun aBrokenDownloadGoesOnWhereItStopped() {
        val apk = ByteArray(300_000) { (it % 251).toByte() }
        val file = File.createTempFile("update", ".apk")
        val server = MockWebServer()
        try {
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                var calls = 0
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    if (calls++ == 0) return MockResponse().setBody(Buffer().write(apk)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                    val from = request.getHeader("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
                    val rest = apk.copyOfRange(from, apk.size)
                    return MockResponse().setResponseCode(if (from > 0) 206 else 200).setBody(Buffer().write(rest))
                }
            }
            server.start()
            val progress = mutableListOf<Int>()
            runBlocking { UpdateChecker.fetch(OkHttpClient(), Release("9.9.9", server.url("/a.apk").toString(), apk.size.toLong(), ""), file) { progress += it } }
            assertArrayEquals(apk, file.readBytes())
            assertEquals(100, progress.last())
            assertEquals("never back to 0", progress.sorted(), progress)
            assertEquals(2, server.requestCount)
        } finally {
            server.shutdown()
            file.delete()
        }
    }

    /** Reports 576, 577: back from allowing installs, or a download left halfway: what is there already isn't fetched again. */
    @Test
    fun whatIsThereIsNotDownloadedAgain() {
        val apk = ByteArray(50_000) { (it % 251).toByte() }
        val file = File.createTempFile("update", ".apk")
        val server = MockWebServer()
        try {
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    val from = request.getHeader("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
                    if (from >= apk.size) return MockResponse().setResponseCode(416)
                    return MockResponse().setResponseCode(if (from > 0) 206 else 200).setBody(Buffer().write(apk.copyOfRange(from, apk.size)))
                }
            }
            server.start()
            fun get(size: Long) = runBlocking { UpdateChecker.fetch(OkHttpClient(), Release("9.9.9", server.url("/a.apk").toString(), size, ""), file) { } }
            file.writeBytes(apk.copyOf(20_000))
            get(50_000)
            assertArrayEquals("the rest of it", apk, file.readBytes())
            assertEquals("bytes=20000-", server.takeRequest().getHeader("Range"))
            get(50_000)
            assertEquals("all there: not asked", 1, server.requestCount)
            file.writeBytes(ByteArray(60_000))
            get(0) // another file, its size not known: from the start
            assertArrayEquals(apk, file.readBytes())
        } finally {
            server.shutdown()
            file.delete()
        }
    }

    @Test
    fun releaseNotesShowAsPlainText() {
        val md = "Made by **ozdek** ([@ozdek](https://github.com/ozdek)).\n\n> **Player only.** No channels.\n\n## Install\n- `adb install`"
        assertEquals("Made by ozdek (@ozdek).\n\nPlayer only. No channels.\n\nInstall\n- adb install", app.dayiplayer.ui.components.plainNotes(md))
    }

    /** Android 7.0 and Let's Encrypt: the dialog said "Couldn't check for updates" for every failed download. */
    @Test
    fun aFailedDownloadSaysWhy() {
        val untrusted = SSLHandshakeException("Trust anchor for certification path not found.").apply { initCause(CertificateException("no anchor")) }
        assertEquals(DownloadProblem.CERTIFICATE, UpdateChecker.problem(untrusted))
        assertEquals(DownloadProblem.STORAGE, UpdateChecker.problem(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(DownloadProblem.STORAGE, UpdateChecker.problem(FileNotFoundException("a.apk: open failed: ENOSPC (No space left on device)")))
        assertEquals(DownloadProblem.OTHER, UpdateChecker.problem(FileNotFoundException("a.apk: open failed: EACCES")))
        assertEquals("a dropped TLS connection isn't the certificate", DownloadProblem.CONNECTION, UpdateChecker.problem(SSLException("Connection reset")))
        assertEquals(DownloadProblem.CONNECTION, UpdateChecker.problem(UnknownHostException("github.com")))
        assertEquals(DownloadProblem.OTHER, UpdateChecker.problem(IllegalStateException("HTTP 404")))
        val text = app.dayiplayer.ui.components.downloadFailed(untrusted)
        assertTrue(text, "SSLHandshakeException: Trust anchor for certification path not found." in text)
        assertFalse(text, "check for updates" in text)
    }

    /** The roots in res/raw are Let's Encrypt's own (fingerprints from letsencrypt.org/certificates). */
    @Test
    fun theBundledRootsAreLetsEncrypts() {
        val res = ApplicationProvider.getApplicationContext<android.content.Context>().resources
        fun sha256(id: Int) = res.openRawResource(id).use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            .let { MessageDigest.getInstance("SHA-256").digest(it.encoded) }.joinToString("") { "%02x".format(it) }
        assertEquals("96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6", sha256(app.dayiplayer.R.raw.isrg_root_x1))
        assertEquals("69729b8e15a86efc177a57afb7171dfc64add28c2fca8cf1507e34453ccb1470", sha256(app.dayiplayer.R.raw.isrg_root_x2))
    }
}
