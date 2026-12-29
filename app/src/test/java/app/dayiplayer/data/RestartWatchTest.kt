package app.dayiplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestartWatchTest {

    /** A note from an earlier boot means the device went down while the app was on screen. */
    @Test
    fun onlyARestartWhileOnScreenIsTold() {
        val dir = java.nio.file.Files.createTempDirectory("watch").toFile()
        try {
            var boot = 4
            val watch = RestartWatch(dir, { boot }, { 1_000L })
            assertNull("nothing noted", watch.lostAt())
            watch.mark()
            assertNull("the same boot: only the app ended", watch.lostAt())
            watch.mark()
            boot = 5
            assertEquals(1_000L, watch.lostAt())
            assertNull("told once", watch.lostAt())
            watch.mark()
            watch.gone()
            boot = 6
            assertNull("the app was left first", watch.lostAt())
        } finally {
            dir.deleteRecursively()
        }
    }
}
