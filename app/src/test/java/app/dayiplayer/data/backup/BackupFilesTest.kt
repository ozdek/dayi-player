package app.dayiplayer.data.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

/** Reddit (Cool_Preference4053, 7 Dec 2026): "Couldn't save the backup: Unknown URL content://media/external/downloads". */
@RunWith(AndroidJUnit4::class)
class BackupFilesTest {

    /** A TV whose media store has no Downloads collection: it refuses every request for it, as on that viewer's TV. */
    class NoDownloads : ContentProvider() {
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri? = throw IllegalArgumentException("Unknown URL $uri")
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? =
            throw IllegalArgumentException("Unknown URL $uri")
        override fun getType(uri: Uri): String? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    /**
     * GitHub #92 (Dune 4K): no Downloads collection, but the media store still takes files in Documents, which a file
     * manager can open (Dayi Player's own folder, Android/data, can't be opened on newer Android).
     */
    class DocumentsOnly : ContentProvider() {
        private val dir = java.nio.file.Files.createTempDirectory("media").toFile()
        private val rows = ArrayList<Pair<Long, ContentValues>>()
        override fun onCreate() = true
        override fun insert(uri: Uri, values: ContentValues?): Uri? {
            if (uri.pathSegments.lastOrNull() != "file") throw IllegalArgumentException("Unknown URL $uri")
            val id = rows.size + 1L
            rows += id to ContentValues(values)
            return android.content.ContentUris.withAppendedId(uri, id)
        }
        override fun openFile(uri: Uri, mode: String): android.os.ParcelFileDescriptor =
            android.os.ParcelFileDescriptor.open(java.io.File(dir, uri.lastPathSegment!!), android.os.ParcelFileDescriptor.parseMode(mode.replace("w", "rwt").let { if (it == "rwtt") "rwt" else it }).or(android.os.ParcelFileDescriptor.MODE_CREATE))
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? {
            if (uri.pathSegments.lastOrNull() != "file") throw IllegalArgumentException("Unknown URL $uri")
            val cursor = android.database.MatrixCursor(projection)
            rows.forEach { (id, v) ->
                cursor.addRow(projection!!.map { col -> if (col == MediaStore.MediaColumns._ID) id else if (col == MediaStore.MediaColumns.DATE_MODIFIED) 1L else v.get(col) }.toTypedArray())
            }
            return cursor
        }
        override fun getType(uri: Uri): String? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun aTvWithoutTheDownloadFolderSavesTheBackupInDocuments() {
        Robolectric.setupContentProvider(DocumentsOnly::class.java, MediaStore.AUTHORITY)
        runBlocking {
            val where = BackupFiles.save(context, """{"version":2}""")
            assertTrue("a folder a file manager can open: $where", where.startsWith("Documents/"))
            val found = BackupFiles.list(context)
            assertEquals("offered for Restore", 1, found.size)
            assertEquals("""{"version":2}""", BackupFiles.read(context, found.single().uri))
        }
    }

    @Test
    fun aTvThatRefusesTheDownloadFolderKeepsTheBackupInDayiPlayersOwnFolder() {
        Robolectric.setupContentProvider(NoDownloads::class.java, MediaStore.AUTHORITY)
        runBlocking {
            val where = BackupFiles.save(context, """{"version":1}""")
            assertTrue("says where it went: $where", where.startsWith("Android/data/${context.packageName}/"))
            val found = BackupFiles.list(context)
            assertEquals("offered for Restore", 1, found.size)
            assertEquals("""{"version":1}""", BackupFiles.read(context, found.single().uri))
        }
    }

    @Test
    fun beforeAnUpdateOnlyTheLastTwoAutomaticBackupsAreKept() {
        Robolectric.setupContentProvider(NoDownloads::class.java, MediaStore.AUTHORITY)
        runBlocking {
            val own = java.io.File(context.getExternalFilesDir(null), app.dayiplayer.APP_PLAIN_NAME).apply { deleteRecursively(); mkdirs() }
            val prefix = app.dayiplayer.APP_PLAIN_NAME.lowercase() + "-backup-"
            fun old(name: String, modified: Long) = java.io.File(own, prefix + name + ".json").apply { writeText("{}"); setLastModified(modified) }
            val mine = old("2026-01-01-1000", 1_000)
            val first = old("2026-01-02-1000-before-1.0", 2_000)
            val second = old("2026-01-03-1000-before-1.1", 3_000)
            BackupFiles.saveBeforeUpdate(context, "{}", "1.2")
            assertTrue("the viewer's own backup stays", mine.exists())
            assertTrue("the one before stays", second.exists())
            assertTrue("older ones go", !first.exists())
            // Pressing Install again for the same version replaces its backup and keeps the one before.
            BackupFiles.saveBeforeUpdate(context, "{}", "1.2")
            assertTrue(second.exists())
            val versions = BackupFiles.list(context).mapNotNull { BackupFiles.parts(it.name).second }
            assertEquals(listOf("1.2", "1.1"), versions)
        }
    }
}
