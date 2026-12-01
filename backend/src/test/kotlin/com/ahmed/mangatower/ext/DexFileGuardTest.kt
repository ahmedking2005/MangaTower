package com.ahmed.mangatower.ext

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

/**
 * Regression guard for the v2.0.0 device failure: extension packages
 * were extracted as WRITABLE files and Android 14+ refuses to load dex
 * from a writable file, so all 41 packages silently failed on the
 * device while every JVM smoke test passed. These tests pin the write
 * path (extraction + update installs share [DexFileGuard.installStaged])
 * and the load-time guard.
 *
 * Writability is asserted on the POSIX permission bits — uid-independent:
 * the build VM runs tests as root, where File.canWrite() lies (root
 * bypasses permission checks and keeps answering "writable" on a 444
 * file; the first version of this guard trusted canWrite() and failed
 * exactly here). DexFileGuard judges the bits for the same reason.
 */
class DexFileGuardTest {

    @TempDir
    lateinit var dir: File

    private fun writeBits(file: File): Set<PosixFilePermission> =
        Files.getPosixFilePermissions(file.toPath())
            .filter {
                it == PosixFilePermission.OWNER_WRITE ||
                    it == PosixFilePermission.GROUP_WRITE ||
                    it == PosixFilePermission.OTHERS_WRITE
            }
            .toSet()

    private fun dexFile(name: String, content: String = "dex"): File =
        File(dir, name).apply { writeText(content) }

    @Test
    fun `makeReadOnly strips every write bit and is idempotent`() {
        val f = dexFile("a.apk")
        assertTrue(writeBits(f).isNotEmpty())
        DexFileGuard.makeReadOnly(f)
        assertEquals(emptySet<PosixFilePermission>(), writeBits(f))
        // Second call (the load path re-applies it unconditionally) is a no-op.
        DexFileGuard.makeReadOnly(f)
        assertEquals(emptySet<PosixFilePermission>(), writeBits(f))
    }

    @Test
    fun `requireLoadable refuses a writable file`() {
        val f = dexFile("writable.apk")
        assertThrows(IllegalArgumentException::class.java) {
            DexFileGuard.requireLoadable(f)
        }
    }

    @Test
    fun `requireLoadable refuses a missing file`() {
        assertThrows(IllegalArgumentException::class.java) {
            DexFileGuard.requireLoadable(File(dir, "nope.apk"))
        }
    }

    @Test
    fun `requireLoadable accepts a file once it is read-only`() {
        val f = dexFile("ok.apk")
        DexFileGuard.makeReadOnly(f)
        // The guard judges the permission bits (uid-independent), so it
        // passes here exactly as it will for the app uid on the device.
        DexFileGuard.requireLoadable(f)
        assertEquals(emptySet<PosixFilePermission>(), writeBits(f))
        assertFalse(DexFileGuard.isWritable(f))
    }

    @Test
    fun `installStaged leaves the destination read-only with the staged content`() {
        val tmp = dexFile("pkg.apk.tmp", "new-bytes")
        val dest = File(dir, "pkg.apk")
        DexFileGuard.installStaged(tmp, dest)
        assertFalse(tmp.exists())
        assertEquals("new-bytes", dest.readText())
        assertEquals(emptySet<PosixFilePermission>(), writeBits(dest))
    }

    @Test
    fun `installStaged replaces an existing READ-ONLY destination (update lifecycle)`() {
        val dest = dexFile("pkg.apk", "old-bytes")
        DexFileGuard.makeReadOnly(dest)
        val tmp = dexFile("pkg.apk.tmp", "updated-bytes")
        DexFileGuard.installStaged(tmp, dest)
        assertEquals("updated-bytes", dest.readText())
        assertEquals(emptySet<PosixFilePermission>(), writeBits(dest))
    }

    @Test
    fun `load report counts loaded and failed packages honestly`() {
        val report = ExtensionLoadReport(
            atMillis = 1L,
            totalPackages = 3,
            totalSources = 4,
            outcomes = listOf(
                ExtensionPackageOutcome.success("pkg.a", 2),
                ExtensionPackageOutcome.success("pkg.b", 1),
                ExtensionPackageOutcome.failure("pkg.c", SecurityException("writable dex file")),
            ),
        )
        assertEquals(2, report.loadedPackages)
        assertEquals(3, report.loadedSources)
        assertEquals(1, report.failures.size)
        assertEquals("SecurityException", report.failures[0].errorClass)
        assertFalse(report.allLoaded)
    }

    @Test
    fun `a package producing zero sources counts as a failure, never as loaded`() {
        val outcome = ExtensionPackageOutcome.success("pkg.empty", 0)
        assertFalse(outcome.ok)
        assertEquals("NoUsableSources", outcome.errorClass)
    }

    /**
     * Structural guard: DexClassLoader may be constructed in exactly one
     * place (the extension manager), and that file must route through
     * the guard. Mirrors the ForbiddenNamesTest file-scan precedent.
     */
    @Test
    fun `DexClassLoader is constructed only behind the guard`() {
        val appExtDir = File("../app/src/main/java/com/ahmed/mangatower/ext")
        assertTrue(appExtDir.isDirectory, "app ext dir not found at ${appExtDir.absolutePath}")
        val ktFiles = appExtDir.listFiles { f -> f.extension == "kt" }!!.toList()
        val withLoader = ktFiles.filter { it.readText().contains("DexClassLoader(") }
        assertEquals(
            listOf("ExtensionManager.kt"),
            withLoader.map { it.name },
            "DexClassLoader( must be constructed in ExtensionManager.kt only",
        )
        val manager = withLoader.single().readText()
        assertTrue(
            manager.contains("DexFileGuard.requireLoadable"),
            "ExtensionManager must call DexFileGuard.requireLoadable before loading",
        )
        assertTrue(
            manager.contains("DexFileGuard.installStaged") || manager.contains("DexFileGuard.makeReadOnly"),
            "ExtensionManager's write path must go through DexFileGuard",
        )
        val updateService = ktFiles.first { it.name == "ExtensionUpdateService.kt" }.readText()
        assertTrue(
            updateService.contains("DexFileGuard.installStaged"),
            "ExtensionUpdateService installs must go through DexFileGuard.installStaged",
        )
    }
}
