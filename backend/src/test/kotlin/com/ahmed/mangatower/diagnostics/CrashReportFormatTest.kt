package com.ahmed.mangatower.diagnostics

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** v1.3.1: the built-in crash report must carry everything needed to
 *  diagnose a crash from Ahmed's device — header facts plus the FULL
 *  exception chain, not just the outermost exception. */
class CrashReportFormatTest {

    private fun deepFailure(): Throwable {
        val root = IllegalStateException("FocusRequester is not initialized")
        val middle = RuntimeException("search overlay failed to open", root)
        return IllegalArgumentException("uncaught in composition", middle)
    }

    @Test
    fun `header carries time version and thread`() {
        val report = CrashReportFormat.format(
            timestamp = "2026-11-30 17:39:00.000 +0200",
            versionName = "1.3.1",
            versionCode = 7,
            threadName = "main",
            throwable = deepFailure(),
        )
        assertTrue(report.contains("Time: 2026-11-30 17:39:00.000 +0200"), report)
        assertTrue(report.contains("Version: 1.3.1 (7)"), report)
        assertTrue(report.contains("Thread: main"), report)
        assertTrue(
            report.contains("Exception: java.lang.IllegalArgumentException: uncaught in composition"),
            report,
        )
    }

    @Test
    fun `full cause chain is present`() {
        val report = CrashReportFormat.format("t", "1.3.1", 7, "main", deepFailure())
        assertTrue(report.contains("Caused by: java.lang.RuntimeException: search overlay failed to open"), report)
        assertTrue(report.contains("Caused by: java.lang.IllegalStateException: FocusRequester is not initialized"), report)
    }

    @Test
    fun `stack frames of the throwing code are present`() {
        val report = CrashReportFormat.format("t", "1.3.1", 7, "main", deepFailure())
        // The frames of this very test class prove real stack content is rendered.
        assertTrue(report.contains("CrashReportFormatTest"), report)
        assertTrue(report.contains("at "), report)
    }

    @Test
    fun `exception without message still formats`() {
        val report = CrashReportFormat.format("t", "1.3.1", 7, "bg", RuntimeException())
        assertTrue(report.contains("Exception: java.lang.RuntimeException:"), report)
        assertTrue(report.contains("Thread: bg"), report)
    }
}
