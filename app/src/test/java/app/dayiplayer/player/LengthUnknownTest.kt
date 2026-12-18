package app.dayiplayer.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertEquals
import org.junit.Test

@UnstableApi
class LengthUnknownTest {
    private class Fake : DataSource {
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long = 1234
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
        override fun getUri(): Uri? = null
        override fun getResponseHeaders(): Map<String, List<String>> = mapOf("icy-metaint" to listOf("16000"))
        override fun close() = Unit
    }

    @Test fun `response headers (the ICY metaint) reach the player through the wrapper`() {
        val wrapped = LengthUnknown(Fake())
        assertEquals(mapOf("icy-metaint" to listOf("16000")), wrapped.responseHeaders)
    }
}
