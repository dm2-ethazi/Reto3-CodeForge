package com.codeforge.codeforge.data.logging

import android.os.Process
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.system.exitProcess

/** Writes bounded, app-private diagnostics without recording request data or exception messages. */
object AppFileLogger {
    private const val LOG_DIRECTORY = "logs"
    private const val LOG_NAME = "codeforge.log"
    private const val PREVIOUS_LOG_NAME = "codeforge-previous.log"
    private const val MAX_FILE_SIZE_BYTES = 512 * 1024L
    private const val MAX_RECORD_CHARS = 4_096
    private const val MAX_TAG_LENGTH = 80
    private const val MAX_CAUSE_DEPTH = 3
    private const val MAX_STACK_FRAMES = 32
    private const val NO_LINE_NUMBER = -1
    private const val CRASH_EXIT_CODE = 10

    private val fileLock = Any()
    private val ioExecutor =
        Executors.newSingleThreadExecutor { task ->
            Thread(task, "CodeForgeFileLogger").apply { isDaemon = true }
        }

    @Volatile private var logFile: File? = null
    @Volatile private var defaultUncaughtExceptionHandler: Thread.UncaughtExceptionHandler? = null

    /** Starts file logging and records a crash summary before delegating uncaught exceptions. */
    fun initialize(filesDirectory: File) {
        synchronized(fileLock) {
            if (logFile != null) return

            logFile = File(File(filesDirectory, LOG_DIRECTORY), LOG_NAME)
            defaultUncaughtExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                write(
                    level = "ERROR",
                    tag = "Crash",
                    message = crashSummary(thread, error),
                    synchronous = true,
                )
                val previous = defaultUncaughtExceptionHandler
                if (previous != null) {
                    previous.uncaughtException(thread, error)
                } else {
                    Process.killProcess(Process.myPid())
                    exitProcess(CRASH_EXIT_CODE)
                }
            }
        }
        info("Application", "Application started")
    }

    /** Queues a low-sensitivity informational event for persistent storage. */
    fun info(tag: String, event: String) {
        write("INFO", tag, event)
    }

    /** Queues a warning with the exception type, omitting its potentially sensitive message. */
    fun warn(tag: String, event: String, error: Throwable? = null) {
        val detail = error?.let { "$event (${it.javaClass.simpleName})" } ?: event
        write("WARN", tag, detail)
    }

    /** Formats a bounded record and either queues it or writes it before a process crash. */
    private fun write(level: String, tag: String, message: String, synchronous: Boolean = false) {
        val target = logFile ?: return
        val cleanTag = sanitize(tag, MAX_TAG_LENGTH)
        val cleanMessage = sanitize(message, MAX_RECORD_CHARS)
        val record = "${OffsetDateTime.now()}\t$level\t$cleanTag\t$cleanMessage\n"
            .toByteArray(Charsets.UTF_8)

        if (synchronous) {
            append(target, record, sync = true)
        } else {
            try {
                ioExecutor.execute { append(target, record, sync = false) }
            } catch (_: RejectedExecutionException) {
                // Logging must never interrupt an application operation.
            }
        }
    }

    /** Appends one record under a lock and rotates the current file before it exceeds its limit. */
    private fun append(target: File, record: ByteArray, sync: Boolean) {
        synchronized(fileLock) {
            try {
                val parent = target.parentFile ?: return
                if (!parent.exists() && !parent.mkdirs()) return
                if (target.length() + record.size > MAX_FILE_SIZE_BYTES) rotate(target)

                FileOutputStream(target, true).use { output ->
                    output.write(record)
                    if (sync) output.fd.sync()
                }
            } catch (_: IOException) {
                // A full or unavailable disk must not crash the app through its logger.
            } catch (_: SecurityException) {
                // A storage access restriction must not crash the app through its logger.
            }
        }
    }

    /** Keeps one prior log file and truncates the active file if the rename cannot be completed. */
    private fun rotate(target: File) {
        val previous = File(target.parentFile, PREVIOUS_LOG_NAME)
        if (previous.exists() && !previous.delete()) {
            FileOutputStream(target, false).use { }
            return
        }
        if (!target.renameTo(previous)) FileOutputStream(target, false).use { }
    }

    /** Builds a crash record from class names and stack frames without exception messages. */
    private fun crashSummary(thread: Thread, error: Throwable): String =
        buildString {
            append("Uncaught exception on ")
            append(sanitize(thread.name, MAX_TAG_LENGTH))
            var current: Throwable? = error
            var causeDepth = 0
            while (current != null && causeDepth < MAX_CAUSE_DEPTH) {
                append(" | ")
                append(current.javaClass.name)
                current.stackTrace.take(MAX_STACK_FRAMES).forEach { frame ->
                    append(" | at ")
                    append(frame.className)
                    append('.')
                    append(frame.methodName)
                    append('(')
                    append(frame.fileName ?: "Unknown Source")
                    if (frame.lineNumber > NO_LINE_NUMBER) {
                        append(':')
                        append(frame.lineNumber)
                    }
                    append(')')
                }
                current = current.cause
                causeDepth++
            }
        }

    /** Removes control characters and caps a field to prevent forged lines or oversized records. */
    private fun sanitize(value: String, maxLength: Int): String =
        value
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\t', ' ')
            .take(maxLength)
}
