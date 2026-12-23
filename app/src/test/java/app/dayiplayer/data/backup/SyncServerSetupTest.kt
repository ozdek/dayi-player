package app.dayiplayer.data.backup

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Setting up a sync server in the viewer's own Cloudflare account. */
@RunWith(AndroidJUnit4::class)
class SyncServerSetupTest {
    /** As Cloudflare's API answers, going by what wrangler expects of it. */
    private class Cloudflare : Dispatcher() {
        var accounts = 1
        var tag: String? = null
        var subdomain: String? = null
        var on = false
        var metadata = JSONObject()
        val calls = ArrayList<String>()
        private fun ok(result: Any) = MockResponse().setBody(JSONObject().put("success", true).put("result", result).toString())
        private fun no(status: Int, code: Int, message: String) =
            MockResponse().setResponseCode(status).setBody("""{"success":false,"errors":[{"code":$code,"message":"$message"}]}""")
        override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path!!
            if (path == "/status") return MockResponse().setResponseCode(if (on) 200 else 404)
            if (request.getHeader("Authorization") != "Bearer good") return no(400, 6003, "Invalid request headers")
            calls += "${request.method} $path"
            return when ("${request.method} ${path.removePrefix("/accounts/a0/workers")}") {
                "GET /accounts?per_page=50" -> ok(org.json.JSONArray(List(accounts) { JSONObject().put("id", "a$it") }))
                "GET /services/my-dayiplayer-sync" -> tag?.let { ok(JSONObject("""{"default_environment":{"script":{"migration_tag":"$it"}}}""")) } ?: no(404, 10090, "This service does not exist")
                "PUT /scripts/my-dayiplayer-sync" -> {
                    val body = request.body.readUtf8()
                    metadata = JSONObject(body.substringAfter("name=\"metadata\"").substringAfter("\r\n\r\n").substringBefore("\r\n--"))
                    for (name in listOf("index.js", "box.js", "meter.js")) assertTrue(name, "name=\"$name\"; filename=\"$name\"\r\nContent-Type: application/javascript+module" in body)
                    tag = "v2"
                    ok(JSONObject())
                }
                "GET /subdomain" -> subdomain?.let { ok(JSONObject().put("subdomain", it)) } ?: no(404, 10007, "no workers.dev subdomain")
                "PUT /subdomain" -> { subdomain = JSONObject(request.body.readUtf8()).getString("subdomain"); ok(JSONObject().put("subdomain", subdomain)) }
                "POST /scripts/my-dayiplayer-sync/subdomain" -> { on = JSONObject(request.body.readUtf8()).getBoolean("enabled"); ok(JSONObject()) }
                else -> no(404, 7003, "No route for $path")
            }
        }
    }

    private val cloudflare = Cloudflare()
    private val server = MockWebServer().apply { dispatcher = cloudflare; start() }
    private val url = server.url("/").toString().trimEnd('/')
    private val modules = SyncServerSetup.modules(ApplicationProvider.getApplicationContext())
    private val setup = SyncServerSetup(OkHttpClient(), modules, api = url, address = { url }, waitMs = 1)

    @After fun stop() = server.shutdown()

    @Test fun aNewAccountGetsTheServerAndAnAddress() = runBlocking {
        assertEquals(SyncServerSetup.Ready(url, true), setup.install(" good\n"))
        assertTrue(cloudflare.subdomain!!, Regex("sync-[a-z0-9]{10}").matches(cloudflare.subdomain!!))
        val migrations = cloudflare.metadata.getJSONObject("migrations")
        assertEquals("v2", migrations.getString("new_tag"))
        assertFalse(migrations.has("old_tag"))
        assertEquals("""[{"new_sqlite_classes":["Box"]},{"new_sqlite_classes":["Meter"]}]""", migrations.getJSONArray("steps").toString())
    }

    @Test fun oneMadeEarlierIsBroughtUpToDate() = runBlocking {
        cloudflare.subdomain = "mine"
        cloudflare.tag = "v1"
        setup.install("good")
        val migrations = cloudflare.metadata.getJSONObject("migrations")
        assertEquals(listOf("v1", "v2"), listOf(migrations.getString("old_tag"), migrations.getString("new_tag")))
        assertEquals("""[{"new_sqlite_classes":["Meter"]}]""", migrations.getJSONArray("steps").toString())
        setup.install("good")
        assertFalse("nothing to add", cloudflare.metadata.has("migrations"))
        assertEquals("mine", cloudflare.subdomain)
        assertFalse(cloudflare.calls.any { it == "PUT /accounts/a0/workers/subdomain" })
    }

    @Test fun aWrongKeyOrOneForSeveralAccountsChangesNothing() = runBlocking {
        for (key in listOf("bad", "", "gö od")) assertTrue(key, runCatching { setup.install(key) }.exceptionOrNull() is CloudflareKeyRefused)
        cloudflare.accounts = 2
        assertTrue(runCatching { setup.install("good") }.exceptionOrNull() is CloudflareKeyRefused)
        assertTrue(cloudflare.calls.none { it.startsWith("PUT") || it.startsWith("POST") })
    }

    /** The app carries the server's files, and sets it up as sync-relay/wrangler.toml does. */
    @Test fun theSameServerAsWrangler() {
        assertEquals(setOf("index.js", "box.js", "meter.js"), modules.keys)
        for ((name, code) in modules) {
            assertEquals(File("../sync-relay/src/$name").readText(), code)
            Regex("from \"\\./(.+?)\"").findAll(code).forEach { assertTrue(it.groupValues[1], it.groupValues[1] in modules) }
            assertFalse("only in main.js", "cloudflare:" in code)
        }
        runBlocking { setup.install("good") }
        val toml = File("../sync-relay/wrangler.toml").readText()
        fun all(key: String) = Regex("(?m)^\\s*$key = (.+)$").findAll(toml).map { it.groupValues[1].trim('"') }.toList()
        assertEquals(all("compatibility_date").single(), cloudflare.metadata.getString("compatibility_date"))
        assertEquals(all("tag") zip all("new_sqlite_classes").map { it.filter(Char::isLetter) }, SyncServerSetup.MIGRATIONS)
        val bindings = cloudflare.metadata.getJSONArray("bindings").let { a -> List(a.length()) { a.getJSONObject(it) } }
        assertEquals(all("class_name"), bindings.mapNotNull { it.optString("class_name").ifEmpty { null } })
        assertEquals(all("limit"), bindings.mapNotNull { it.optJSONObject("simple")?.getInt("limit")?.toString() })
        assertEquals(all("name").drop(1).sorted(), bindings.map { it.getString("name") }.sorted())
    }
}
