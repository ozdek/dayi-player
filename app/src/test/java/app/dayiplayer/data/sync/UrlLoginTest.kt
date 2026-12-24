package app.dayiplayer.data.sync

import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Test

class UrlLoginTest {
    @Test
    fun aLoginInTheAddressGoesAsBasicLogin() {
        val sent = HttpClients.withUrlLogin(Request.Builder().url("http://ann:secret@example.test/list").build())
        assertEquals("http://example.test/list", sent.url.toString())
        assertEquals(okhttp3.Credentials.basic("ann", "secret"), sent.header("Authorization"))
    }

    @Test
    fun aRequestWithItsOwnLoginKeepsIt() {
        val request = Request.Builder().url("http://ann:secret@example.test/list").header("Authorization", "Bearer t").build()
        assertEquals("Bearer t", HttpClients.withUrlLogin(request).header("Authorization"))
    }
}
