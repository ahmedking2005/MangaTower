package com.ahmed.mangatower.ext

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

/**
 * Android 14+ refuses to load dex from a WRITABLE file: with
 * targetSdk 34+ the platform throws SecurityException ("writable dex
 * file … is not allowed") from DexClassLoader. Every extension package
 * file must therefore be READ-ONLY before the loader touches it — on
 * EVERY path that produces one:
 *
 *  - first-run extraction of the bundled assets,
 *  - bulk-update installs (downloaded overrides),
 *  - files an older build already extracted while writable (the load
 *    path re-applies [makeReadOnly] unconditionally, so a poisoned
 *    install heals itself on the next start).
 *
 * v2.0.0 shipped without this and every bundled package failed to load
 * on the device while the JVM smoke suite stayed green — the platform
 * rule simply does not exist off-device. The regression tests for this
 * object (DexFileGuardTest) plus the load-time [requireLoadable] guard
 * in the manager keep it from coming back silently.
 *
 * Writability is judged on the permission BITS, not File.canWrite():
 * canWrite() answers for the CALLING uid and root bypasses permission
 * checks entirely (the build VM's tests run as root and canWrite()
 * keeps answering "writable" on a 444 file), while the platform's dex
 * check is about the file's writability for the app's uid — exactly
 * what the bits say. On a non-POSIX filesystem the bits are unavailable
 * and canWrite() is the fallback.
 */
object DexFileGuard {

    private val WRITE_BITS = setOf(
        PosixFilePermission.OWNER_WRITE,
        PosixFilePermission.GROUP_WRITE,
        PosixFilePermission.OTHERS_WRITE,
    )

    /** True when any write permission bit is set (canWrite() fallback). */
    fun isWritable(file: File): Boolean {
        val bits = runCatching { Files.getPosixFilePermissions(file.toPath()) }.getOrNull()
        return if (bits != null) bits.any { it in WRITE_BITS } else file.canWrite()
    }

    /** Make [file] read-only. Idempotent; throws when it cannot. */
    fun makeReadOnly(file: File) {
        require(file.isFile) { "dex file missing: ${file.path}" }
        if (!isWritable(file)) return
        check(file.setReadOnly()) { "could not mark dex file read-only: ${file.path}" }
        check(!isWritable(file)) { "dex file still writable after setReadOnly: ${file.path}" }
    }

    /**
     * Move a staged [tmp] file onto [dest] and leave the result
     * read-only. An existing [dest] is DELETED first: renameTo over an
     * existing read-only file is not reliable, while deleting a
     * read-only file always works (directory permission governs).
     */
    fun installStaged(tmp: File, dest: File) {
        if (dest.exists()) {
            check(dest.delete()) { "could not delete previous dex file: ${dest.path}" }
        }
        check(tmp.renameTo(dest)) { "could not move staged dex into place: ${dest.path}" }
        makeReadOnly(dest)
    }

    /**
     * The load-time guard, called immediately before DexClassLoader is
     * constructed: a writable (or missing) file must never reach the
     * loader. Throwing here turns a silent platform refusal into a
     * per-package failure the diagnostics surface can show.
     */
    fun requireLoadable(file: File) {
        require(file.isFile) { "dex file missing: ${file.path}" }
        require(!isWritable(file)) {
            "writable dex file must never reach DexClassLoader " +
                "(Android 14+ refuses to load it): ${file.path}"
        }
    }
}
