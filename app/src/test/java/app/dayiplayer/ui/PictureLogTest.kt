package app.dayiplayer.ui

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dayiplayer.data.PictureLog
import app.dayiplayer.data.sync.HttpClients
import app.dayiplayer.ui.images.buildImageLoader
import coil3.request.ImageRequest
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PictureLogTest {

    @Test
    fun aRefusedLogoIsInTheReportWithoutItsPath() {
        PictureLog.clear()
        assertEquals("none asked for\n", PictureLog.text())
        val server = MockWebServer()
        repeat(2) { server.enqueue(MockResponse().setResponseCode(403)) }
        server.start()
        try {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val address = server.url("/secret/logo.png").toString()
            runBlocking { buildImageLoader(context, HttpClients.create()).execute(ImageRequest.Builder(context).data(address).build()) }
            assertEquals("http://${server.hostName}:${server.port}: 0 loaded, 1 failed (answered 403)\n", PictureLog.text())
        } finally {
            server.shutdown()
            PictureLog.clear()
        }
    }
}
