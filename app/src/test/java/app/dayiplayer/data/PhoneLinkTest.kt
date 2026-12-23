package app.dayiplayer.data

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class PhoneLinkTest {
    private val received = LinkedBlockingQueue<Map<String, String>>()
    private val link = PhoneLink(PhoneLink.Form.PLAYLIST) { received.add(it) }
    private val http = OkHttpClient()

    @After
    fun tearDown() = link.stop()

    private fun base() = "http://127.0.0.1:${link.port}"

    private fun send(vararg fields: Pair<String, String>, guard: Boolean = true): Int {
        val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val request = Request.Builder().url(base() + "/send").post(body).apply { if (guard) header(PhoneLink.GUARD_HEADER, "1") }.build()
        return http.newCall(request).execute().use { it.code }
    }

    private fun wrongCode() = if (link.code.value == "AAAAAA") "BBBBBB" else "AAAAAA"

    @Test
    fun thePhonePageAsksForTheCodeAndThePlaylist() {
        assertTrue(link.start(LOOPBACK))
        assertTrue(link.port in 8765..8775)
        val page = http.newCall(Request.Builder().url(base() + "/?code=1234").build()).execute().use { it.body!!.string() }
        assertTrue(page.contains("name=\"code\""))
        assertTrue(page.contains("Xtream") && page.contains("M3U"))
    }

    /** Reddit (ImmediateArm7686): a Stalker portal sent from the phone never reached the TV; the page had no place for it. */
    @Test
    fun thePhonePageTakesAStalkerPortal() {
        assertTrue(link.start(LOOPBACK))
        val page = http.newCall(Request.Builder().url(base() + "/?code=1234").build()).execute().use { it.body!!.string() }
        assertTrue("a Stalker choice", page.contains("value=\"stalker\""))
        assertTrue("its portal and MAC fields", page.contains("name=\"portal\"") && page.contains("name=\"mac\""))
        assertTrue("shown when chosen", page.contains("id=\"stalker\" class=\"hide\""))
    }

    /** Background: the page has a photo and a colour, and a photo of a few MB arrives whole. */
    @Test
    fun aPhotoArrivesWhole() {
        val got = LinkedBlockingQueue<Map<String, String>>()
        val photos = PhoneLink(PhoneLink.Form.BACKGROUND) { got.add(it) }
        try {
            assertTrue(photos.start(LOOPBACK))
            val base = "http://127.0.0.1:${photos.port}"
            val page = http.newCall(Request.Builder().url(base).build()).execute().use { it.body!!.string() }
            assertTrue(page.contains("accept=\"image/*\"") && page.contains("type=\"color\""))
            val photo = "data:image/jpeg;base64," + "aB+/".repeat(700_000) + "=="
            val body = FormBody.Builder().add("code", photos.code.value).add("type", "photo").add("photo", photo).build()
            assertEquals(200, http.newCall(Request.Builder().url("$base/send").post(body).header(PhoneLink.GUARD_HEADER, "1").build()).execute().use { it.code })
            assertEquals(photo, got.poll(5, TimeUnit.SECONDS)!!["photo"])
        } finally {
            photos.stop()
        }
    }

    @Test
    fun onlyTheRightCodeIsAccepted() {
        assertTrue(link.start(LOOPBACK))
        assertEquals(403, send("code" to wrongCode(), "type" to "xtream"))
        assertTrue(received.isEmpty())
        assertEquals(200, send("code" to link.code.value, "type" to "xtream", "server" to "http://p.example:8080", "username" to "u", "password" to "p w&x"))
        val fields = received.poll(5, TimeUnit.SECONDS)!!
        assertEquals("xtream", fields["type"])
        assertEquals("p w&x", fields["password"])
        assertTrue("code" !in fields)
    }

    /** Guessing: after 5 wrong codes the TV shows a new one. */
    @Test
    fun wrongCodesChangeTheCode() {
        assertTrue(link.start(LOOPBACK))
        val first = link.code.value
        repeat(5) { send("code" to wrongCode()) }
        assertNotEquals(first, link.code.value)
    }

    @Test
    fun formsAreDecoded() {
        assertEquals(mapOf("a" to "x y", "b" to "é&=", "c" to ""), PhoneLink.parseForm("a=x+y&b=%C3%A9%26%3D&c="))
    }

    /** Organise from your phone (0.7.4): the page's questions go to the TV only with the right code. */
    @Test
    fun theOrganiserAnswersOnlyWithTheRightCode() {
        val asked = LinkedBlockingQueue<Map<String, String>>()
        val organiser = PhoneLink(PhoneLink.Form.ORGANISE, onAsk = { f -> asked.add(f); """{"groups":[]}""" }) {}
        assertTrue(organiser.start(LOOPBACK))
        try {
            fun ask(code: String) = http.newCall(
                Request.Builder().url("http://127.0.0.1:${organiser.port}/api").header(PhoneLink.GUARD_HEADER, "1").post(FormBody.Builder().add("code", code).add("action", "groups").build()).build(),
            ).execute().use { it.code to it.body.string() }
            val wrong = if (organiser.code.value == "AAAAAA") "BBBBBB" else "AAAAAA"
            assertEquals(403, ask(wrong).first)
            assertTrue("nothing asked of the TV", asked.isEmpty())
            assertEquals(200 to """{"groups":[]}""", ask(organiser.code.value))
            assertEquals(mapOf("action" to "groups"), asked.poll(2, TimeUnit.SECONDS))
            val page = http.newCall(Request.Builder().url("http://127.0.0.1:${organiser.port}/").build()).execute().use { it.body.string() }
            assertTrue("its own page", "/api" in page && "Download backup" in page)
        } finally {
            organiser.stop()
        }
    }

    /** "Ask Dayi Player" from a phone: a question reaches the assistant only with the right code and from our own page. */
    @Test
    fun theAssistantPageAsksOnlyWithTheCodeAndTheHeader() {
        val asked = LinkedBlockingQueue<Map<String, String>>()
        val phone = PhoneLink(PhoneLink.Form.ASK, onAsk = { f -> asked.add(f); """{"answer":"Playing"}""" }) {}
        assertTrue(phone.start(LOOPBACK))
        try {
            fun ask(code: String, guard: Boolean = true) = http.newCall(
                Request.Builder().url("http://127.0.0.1:${phone.port}/api").apply { if (guard) header(PhoneLink.GUARD_HEADER, "1") }
                    .post(FormBody.Builder().add("code", code).add("action", "ask").add("q", "play the news").build()).build(),
            ).execute().use { it.code to it.body.string() }
            val wrong = if (phone.code.value == "AAAAAA") "BBBBBB" else "AAAAAA"
            assertEquals(403, ask(wrong).first)
            assertEquals(403, ask(phone.code.value, guard = false).first)
            assertTrue("nothing asked of the assistant", asked.isEmpty())
            assertEquals(200 to """{"answer":"Playing"}""", ask(phone.code.value))
            assertEquals(mapOf("action" to "ask", "q" to "play the news"), asked.poll(2, TimeUnit.SECONDS))
            val page = http.newCall(Request.Builder().url("http://127.0.0.1:${phone.port}/").build()).execute().use { it.body.string() }
            assertTrue("its own page, with the header", "id=\"q\"" in page && PhoneLink.GUARD_HEADER in page)
        } finally {
            phone.stop()
        }
    }

    /** aura-tv style: a 6-character code, letters in either case. */
    @Test
    fun theCodeIsSixEasyCharactersInEitherCase() {
        assertTrue(link.start(LOOPBACK))
        val code = link.code.value
        assertTrue(Regex("[A-HJKMNP-Z2-9]{6}").matches(code))
        assertEquals(200, send("code" to code.lowercase(), "type" to "xtream"))
    }

    /** A page on another website can post to the TV but can't add the custom header. */
    @Test
    fun changesNeedTheHeaderOnlyOurPagesSend() {
        assertTrue(link.start(LOOPBACK))
        assertEquals(403, send("code" to link.code.value, "type" to "xtream", guard = false))
        assertTrue(received.isEmpty())
    }

    /** The pages we serve send that header themselves. */
    @Test
    fun thePageSendsTheHeader() {
        assertTrue(link.start(LOOPBACK))
        val page = http.newCall(Request.Builder().url(base() + "/").build()).execute().use { it.body!!.string() }
        assertTrue(page.contains(PhoneLink.GUARD_HEADER))
    }

    /** Too many wrong codes over time shut the page for a while, even for the right one. */
    @Test
    fun manyWrongCodesLockThePageForAWhile() {
        assertTrue(link.start(LOOPBACK))
        repeat(PhoneLink.MAX_TOTAL_WRONG) { send("code" to wrongCode()) }
        assertEquals(429, send("code" to link.code.value, "type" to "xtream"))
        assertTrue(received.isEmpty())
    }

    /** The box on the phone's page for typing one field. */
    @Test
    fun theTextPageHasOneNamedBox() {
        val text = PhoneLink(PhoneLink.Form.TEXT, text = PhoneLink.TextField("Search word", secret = true)) { received.add(it) }
        assertTrue(text.start(LOOPBACK))
        try {
            val page = http.newCall(Request.Builder().url("http://127.0.0.1:${text.port}/").build()).execute().use { it.body!!.string() }
            assertTrue(page.contains("Search word") && page.contains("name=\"value\"") && page.contains("type=\"password\""))
        } finally {
            text.stop()
        }
    }

    /** Syncing devices (older versions too) keep the 4-digit code and plain posts. */
    @Test
    fun syncKeepsItsOldRules() {
        val sync = PhoneLink(PhoneLink.Form.SYNC, onAsk = { """{"ok":true}""" }) {}
        assertTrue(sync.start(LOOPBACK))
        try {
            assertTrue(Regex("\\d{4}").matches(sync.code.value))
            val body = FormBody.Builder().add("code", sync.code.value).add("action", "sync_get").build()
            http.newCall(Request.Builder().url("http://127.0.0.1:${sync.port}/api").post(body).build()).execute().use { assertEquals(200, it.code) }
        } finally {
            sync.stop()
        }
    }

    private companion object {
        const val LOOPBACK = "127.0.0.1"
    }
}
