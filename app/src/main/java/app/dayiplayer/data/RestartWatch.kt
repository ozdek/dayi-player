package app.dayiplayer.data

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Tells the next run that the device went down while Dayı Player was on screen (an XGIMI projector that restarted when
 * the channel changed left nothing in the log that said so). While a screen shows, a small note holds the device's boot
 * count and the time, renewed every few seconds and saved to storage together with the diary. Leaving the app or an
 * orderly shutdown removes it; a note from an earlier boot therefore means a sudden restart or a power cut.
 */
class RestartWatch(dir: File, private val bootCount: () -> Int, private val now: () -> Long = System::currentTimeMillis) {
    private val file = File(dir, "on-screen")
    private val thread = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "dayi-restart-watch").apply { isDaemon = true } }
    private var beat: ScheduledFuture<*>? = null

    /** When Dayı Player was last seen on screen before the device went down, or null when it didn't. Say it once. */
    fun lostAt(): Long? {
        val (boot, at) = runCatching { file.readText().split(' ').let { it[0].toInt() to it[1].toLong() } }.getOrNull() ?: return null
        file.delete()
        return at.takeIf { boot != bootCount() }
    }

    internal fun mark() {
        runCatching {
            java.io.FileOutputStream(file).use {
                it.write("${bootCount()} ${now()}".toByteArray())
                it.fd.sync()
            }
        }
    }

    internal fun clear() {
        file.delete()
    }

    /** A screen is showing. */
    @Synchronized
    fun shown() {
        beat?.cancel(false)
        beat = thread.scheduleWithFixedDelay({ mark(); EventLog.save() }, 0, BEAT_S, TimeUnit.SECONDS)
    }

    /** No screen is showing any more, or the device is shutting down in the usual way. */
    @Synchronized
    fun gone() {
        beat?.cancel(false)
        beat = null
        // On the same thread as the marks, so that one still running can't write the note again afterwards.
        runCatching { thread.submit { clear() }.get(1, TimeUnit.SECONDS) }
    }

    private companion object {
        const val BEAT_S = 15L
    }
}
