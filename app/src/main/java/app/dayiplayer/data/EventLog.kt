package app.dayiplayer.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dayi Player's own short diary for bug reports (owner, 4 Dec 2026): what played, which archive links were tried and what
 * the servers answered, syncs and errors. A phone's system log kept only minutes of window noise (GitHub #31), so a
 * report needs this. It stays on the device; logins and link paths are taken out as each line is written.
 */
class EventLog(private val dir: File, private val maxBytes: Long = 300_000L) {

    @Synchronized
    fun add(area: String, message: String) {
        runCatching {
            val file = File(dir, FILE)
            // Past the limit, the older half goes (whole lines only).
            if (file.length() > maxBytes / 2) trim(file)
            file.appendText("${STAMP.get()!!.format(Date())} $area: ${Logs.clean(message).replace('\n', ' ')}\n")
        }
    }

    // The newer half is written beside the diary and then takes its place: a restart in between keeps the whole old one.
    private fun trim(file: File) {
        val next = File(dir, "$FILE.new")
        java.io.FileOutputStream(next).use {
            it.write(file.readText().takeLast((maxBytes / 4).toInt()).substringAfter('\n').toByteArray())
            it.fd.sync()
        }
        next.renameTo(file)
    }

    /** Puts the lines written so far on the storage itself, so that they outlast a sudden restart of the box. */
    @Synchronized
    fun sync() {
        runCatching { java.io.FileOutputStream(File(dir, FILE), true).use { it.fd.sync() } }
    }

    @Synchronized
    fun text(): String = File(dir, FILE).takeIf { it.exists() }?.readText().orEmpty()

    companion object {
        private const val FILE = "events.log"
        private val STAMP = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue() = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
        }

        @Volatile private var current: EventLog? = null

        fun init(context: Context) { current = EventLog(context.filesDir) }

        /**
         * Lines are written by one background thread, in order: a line per focus step or key press on the main thread
         * meant a file write each time, slow on a TV box's storage.
         */
        private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "dayi-diary").apply { isDaemon = true } }

        /** Writes down what happened, in the app's diary and the system log. */
        fun note(area: String, message: String) = write(area, message, sync = false)

        /** [note], saved to storage at once (without making the caller wait): for a step a box may restart on. */
        fun noteSaved(area: String, message: String) = write(area, message, sync = true)

        private fun write(area: String, message: String, sync: Boolean) {
            android.util.Log.i("Dayı Player", "$area: $message")
            val log = current ?: return
            runCatching { writer.execute { log.add(area, message); if (sync) log.sync() } }
        }

        /** Saves the lines written so far to storage, without making the caller wait. */
        fun save() {
            val log = current ?: return
            runCatching { writer.execute { log.sync() } }
        }

        /** The diary, after the lines still waiting to be written (at most a moment). */
        fun text(): String {
            flush()
            return current?.text().orEmpty()
        }

        /** Waits (at most a moment) for the lines still waiting to be written: for a line a crash may follow at once. */
        fun flush() {
            runCatching { writer.submit {}.get(2, java.util.concurrent.TimeUnit.SECONDS) }
        }

        /** Where [problem] reports go (set at start: sent when the viewer turned automatic reports on). */
        @Volatile var onProblem: ((String) -> Unit)? = null

        /** Something that shouldn't happen, written down and, when the viewer allows it, reported (owner, 5 Dec 2026). */
        fun problem(area: String, message: String) {
            note(area, "PROBLEM $message")
            onProblem?.invoke("$area: $message")
        }
    }
}
