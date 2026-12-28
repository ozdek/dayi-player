package app.dayiplayer.data.db

import androidx.test.core.app.ApplicationProvider
import app.dayiplayer.data.EventLog
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CorruptionNotingTest {

    /** Report 124: a wiped database showed only as a crash on a closed handle. */
    @Test
    fun aCorruptDatabaseIsWrittenDown() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        EventLog.init(context)
        val file = context.getDatabasePath("dayiplayer.db")
        file.parentFile!!.mkdirs()
        file.writeBytes(ByteArray(8_192) { 7 })
        val db = DayiPlayerDatabase.create(context)
        try {
            runCatching { db.openHelper.writableDatabase }
            val text = EventLog.text()
            assertTrue(text, "Database: PROBLEM SQLite found it corrupt" in text)
        } finally {
            db.close()
        }
    }
}
