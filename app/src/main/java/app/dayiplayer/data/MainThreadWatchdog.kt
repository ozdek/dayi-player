package app.dayiplayer.data

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Writes down where the app is stuck when it stops answering (owner, 14 Dec 2026: after switching playlist on an Android TV
 * the app only went unresponsive: no crash, so no report said why). A background thread asks the main thread to answer once
 * a second; when it has not for [stallMs], the stacks of the main thread and of the threads doing database or background
 * work go into the diary (and, with automatic reports on, to the developer). One entry per stall, one more if it lasts.
 *
 * The first entry holds the main thread twice, a second apart (report 106: a single look caught it just entering a harmless
 * function): the same place both times is where it hangs, two places mean it is busy or starved and not stuck in one call.
 */
class MainThreadWatchdog(
    private val stallMs: Long = 5_000L,
    private val note: (String) -> Unit = { EventLog.problem("Watchdog", it) },
) {
    private val main = Handler(Looper.getMainLooper())

    @Volatile private var lastAnswer = SystemClock.uptimeMillis()

    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        Thread({ run() }, "dayi-watchdog").apply { isDaemon = true; start() }
    }

    private fun run() {
        var reported = 0
        var reportedAt = 0L
        val ping = Runnable { lastAnswer = SystemClock.uptimeMillis() }
        var lastTurn = SystemClock.uptimeMillis()
        while (true) {
            main.post(ping)
            try { Thread.sleep(1_000L) } catch (_: InterruptedException) { return }
            val turn = SystemClock.uptimeMillis()
            // This thread slept far longer than a second: the whole process was frozen (a cached app, an emulator that was
            // paused), not stuck. Report 24 showed an 8-minute "stall" that ended as the process was killed. Start counting again.
            val overslept = turn - lastTurn > OVERSLEEP_MS
            lastTurn = turn
            if (overslept) { lastAnswer = turn; reported = 0; continue }
            val silent = turn - lastAnswer
            if (silent < stallMs) { reported = 0; continue }
            // First dump at [stallMs], then again after 20 s of the same stall, at most three times.
            val now = SystemClock.uptimeMillis()
            if (reported == 0 || (reported < 3 && now - reportedAt >= 20_000L)) {
                reported++
                reportedAt = now
                runCatching {
                    var stacks = dump()
                    if (reported == 1) {
                        // Both looks go in one entry: the automatic report reads the diary as soon as the entry is written.
                        Thread.sleep(SECOND_LOOK_MS)
                        stacks = withSecondLook(stacks, mainStack(), answered = lastAnswer > turn)
                    }
                    note("main thread has not answered for ${silent / 1000}s (dump $reported)\n" + stacks)
                }
            }
        }
    }

    companion object {
        private const val MAX_FRAMES = 30
        private const val OVERSLEEP_MS = 4_000L
        private const val MAX_CHARS = 8_000
        private const val SECOND_LOOK_MS = 1_000L

        /** The second look goes right under the first: a report's note keeps only the start of an entry. */
        internal fun withSecondLook(first: String, main: String, answered: Boolean): String {
            val head = first.substringBefore('\n') + "\n"
            val state = if (answered) "answering again" else "still not answering"
            return (head + "1 s later, $state: " + main + first.substringAfter('\n', "")).take(MAX_CHARS)
        }

        private fun line(t: Thread, frames: Array<StackTraceElement>): String = buildString {
            append("[${t.name} ${t.state}]")
            frames.take(MAX_FRAMES).forEach { append(" < ").append(it.className.substringAfterLast('.')).append('.').append(it.methodName).append(':').append(it.lineNumber) }
            append('\n')
        }

        private fun mainStack(): String = Looper.getMainLooper().thread.let { line(it, it.stackTrace) }

        fun dump(): String {
            val all = Thread.getAllStackTraces()
            val mainThread = Looper.getMainLooper().thread
            val sb = StringBuilder()
            fun add(t: Thread, frames: Array<StackTraceElement>) { sb.append(line(t, frames)) }
            // The main thread is always the first line, even an empty one: [withSecondLook] puts the second look under it.
            add(mainThread, all[mainThread] ?: emptyArray())
            // Threads that are working or waiting on the database come next; idle pool threads are left out.
            for ((t, frames) in all) {
                if (t === mainThread || t.name == "dayi-watchdog" || frames.isEmpty()) continue
                val busy = t.state == Thread.State.RUNNABLE || t.state == Thread.State.BLOCKED ||
                    frames.any { it.className.contains("SQLite") || it.className.contains("room", ignoreCase = true) || it.className.startsWith("app.dayiplayer") }
                if (busy && sb.length < MAX_CHARS) add(t, frames)
            }
            return sb.toString().take(MAX_CHARS)
        }
    }
}
