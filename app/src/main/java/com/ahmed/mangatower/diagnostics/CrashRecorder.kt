package com.ahmed.mangatower.diagnostics

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Built-in crash recorder (v1.3.1 diagnostic build).
 *
 * Installs a [Thread.UncaughtExceptionHandler] as early as possible
 * (Application.onCreate, before anything else). On any uncaught exception
 * it synchronously writes a plain-text report to a fixed file in filesDir
 * and then delegates to the previous default handler — the crash itself is
 * neither swallowed nor altered, so the system crash flow (and the XOS
 * crash notification Ahmed sees) behaves exactly as before.
 *
 * Everything on the crash path is wrapped in runCatching and uses only
 * pre-captured values (filesDir, version facts): the recorder must never
 * throw, never start coroutines, and never cause a second crash.
 *
 * A separate marker file records that the startup dialog already showed
 * the report once, so it does not nag on every launch; Settings → About
 * can still view the report until it is deleted there.
 */
object CrashRecorder {

    private const val REPORT_FILE = "last_crash.txt"
    private const val SHOWN_FILE = "last_crash.shown"

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val filesDir = appContext.filesDir
        // Capture version facts NOW: the crash path must not call back into
        // the package manager while the process is already dying.
        val (versionName, versionCode) = runCatching {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            (info.versionName ?: "?") to info.longVersionCode.toInt()
        }.getOrDefault("?" to 0)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
                val text = CrashReportFormat.format(
                    timestamp = timestamp,
                    versionName = versionName,
                    versionCode = versionCode,
                    threadName = thread.name,
                    throwable = throwable,
                )
                // Synchronous write + close before the process dies.
                File(filesDir, REPORT_FILE).writeText(text)
                // A fresh crash must be shown again even if an older one was.
                runCatching { File(filesDir, SHOWN_FILE).delete() }
            }
            // Hand over to the previous (system) handler no matter what:
            // crash behaviour is unchanged.
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            }
        }
    }

    /** The stored report, or null when no crash was recorded. */
    fun readReport(context: Context): String? = runCatching {
        val file = File(context.applicationContext.filesDir, REPORT_FILE)
        if (file.isFile) file.readText().takeIf { it.isNotBlank() } else null
    }.getOrNull()

    /** A report that exists and has not been shown in the startup dialog yet. */
    fun pendingReport(context: Context): String? {
        val shown = runCatching {
            File(context.applicationContext.filesDir, SHOWN_FILE).exists()
        }.getOrDefault(false)
        return if (shown) null else readReport(context)
    }

    /** Marks the current report as shown (startup dialog dismissed). */
    fun markShown(context: Context) {
        runCatching {
            File(context.applicationContext.filesDir, SHOWN_FILE).writeText("1")
        }
    }

    /** Deletes the stored report and its shown-marker (Settings → About). */
    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, REPORT_FILE).delete() }
        runCatching { File(context.applicationContext.filesDir, SHOWN_FILE).delete() }
    }
}
