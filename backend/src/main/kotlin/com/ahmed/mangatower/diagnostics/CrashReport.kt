package com.ahmed.mangatower.diagnostics

import java.io.PrintWriter
import java.io.StringWriter

/**
 * Pure formatting for the built-in crash report (v1.3.1 diagnostic build).
 *
 * The report is a plain-text document Ahmed can copy/share out of the app so
 * a crash on his device can be diagnosed from the real stack trace instead
 * of guesses. This object is deliberately free of Android/framework calls:
 * the Android-side recorder (app module) captures the values and delegates
 * the rendering here, which keeps the format unit-testable.
 */
object CrashReportFormat {

    /**
     * Renders the full report: header (time, app version, crashing thread,
     * top exception) followed by the complete stack trace including the
     * whole "Caused by:" chain, exactly as [Throwable.printStackTrace]
     * produces it.
     */
    fun format(
        timestamp: String,
        versionName: String,
        versionCode: Int,
        threadName: String,
        throwable: Throwable,
    ): String {
        val trace = StringWriter().also { sw ->
            throwable.printStackTrace(PrintWriter(sw))
        }.toString().trimEnd()
        return buildString {
            appendLine("Manga Tower crash report")
            appendLine("Time: $timestamp")
            appendLine("Version: $versionName ($versionCode)")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable.javaClass.name}: ${throwable.message ?: ""}")
            appendLine("----")
            appendLine(trace)
        }
    }
}
