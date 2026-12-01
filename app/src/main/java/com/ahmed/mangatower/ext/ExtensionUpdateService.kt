package com.ahmed.mangatower.ext

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.ahmed.mangatower.data.SettingsStore
import com.ahmed.mangatower.ext.BulkUpdatePlanner
import com.ahmed.mangatower.ext.DexFileGuard
import com.ahmed.mangatower.ext.ExtensionIndex
import com.ahmed.mangatower.ext.ExtensionRepo
import com.ahmed.mangatower.ext.InstalledExtension
import com.ahmed.mangatower.ext.UpdateBatch
import com.ahmed.mangatower.net.MangaHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** UI-visible state of the bulk extension update (one batch, one progress). */
sealed interface ExtensionUpdateState {
    data object Idle : ExtensionUpdateState
    data object Checking : ExtensionUpdateState
    data class Available(val count: Int) : ExtensionUpdateState
    data object UpToDate : ExtensionUpdateState
    data class Updating(val done: Int, val total: Int) : ExtensionUpdateState
    data class Finished(val updated: Int, val failed: Int) : ExtensionUpdateState
    data class Failed(val message: String) : ExtensionUpdateState
}

/**
 * Bulk update for bundled extension packages — ONE batch, never per-source
 * prompts:
 *
 * 1. [check] fetches the repo index, plans with [BulkUpdatePlanner] over the
 *    active set, and stores the count in settings (drives the badge).
 * 2. [updateAll] downloads every outdated APK, verifies its signer against
 *    [ExtensionRepo.isTrustedSigner] AND its archive versionCode against the
 *    plan, installs it as an override and reloads the extension set. A
 *    package that fails any step keeps its old version and counts as failed.
 */
class ExtensionUpdateService(
    private val manager: ExtensionManager,
    private val http: MangaHttpClient,
    private val settingsStore: SettingsStore,
    private val packageManager: PackageManager,
    private val onReloaded: suspend (List<com.ahmed.mangatower.ext.ExtensionSourceBridge>) -> Unit,
) {
    private val _state = MutableStateFlow<ExtensionUpdateState>(ExtensionUpdateState.Idle)
    val state: StateFlow<ExtensionUpdateState> = _state.asStateFlow()

    @Volatile
    private var pendingBatch: UpdateBatch? = null

    suspend fun check(): Int {
        _state.value = ExtensionUpdateState.Checking
        return try {
            val batch = plan()
            pendingBatch = batch
            settingsStore.update {
                it.copy(
                    extensionUpdatesAvailable = batch.count,
                    extensionLastCheckMillis = System.currentTimeMillis(),
                )
            }
            _state.value = if (batch.hasUpdates) {
                ExtensionUpdateState.Available(batch.count)
            } else {
                ExtensionUpdateState.UpToDate
            }
            batch.count
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.value = ExtensionUpdateState.Failed(e.message ?: e.javaClass.simpleName)
            settingsStore.update { it.copy(extensionLastCheckMillis = System.currentTimeMillis()) }
            -1
        }
    }

    suspend fun updateAll() {
        val batch = pendingBatch ?: run {
            check()
            pendingBatch
        } ?: return
        if (!batch.hasUpdates) {
            _state.value = ExtensionUpdateState.UpToDate
            return
        }
        var updated = 0
        var failed = 0
        val updatesDir = manager.updatesDir()
        for ((index, update) in batch.updates.withIndex()) {
            _state.value = ExtensionUpdateState.Updating(index, batch.updates.size)
            val ok = runCatching { installOne(update, updatesDir) }.getOrDefault(false)
            if (ok) updated++ else failed++
        }
        _state.value = ExtensionUpdateState.Updating(batch.updates.size, batch.updates.size)
        if (updated > 0) {
            val bridges = manager.refresh()
            onReloaded(bridges)
        }
        val remaining = batch.count - updated
        settingsStore.update { it.copy(extensionUpdatesAvailable = remaining.coerceAtLeast(0)) }
        pendingBatch = null
        _state.value = ExtensionUpdateState.Finished(updated, failed)
    }

    private suspend fun plan(): UpdateBatch {
        val indexText = http.getString(ExtensionRepo.INDEX_URL)
        val index = ExtensionIndex.parse(indexText)
        val installed = manager.activeVersionCodes.map { (pkg, code) -> InstalledExtension(pkg, code) }
        return BulkUpdatePlanner.plan(installed, index)
    }

    /** Download + verify + stage one update. False = keep the old version. */
    private suspend fun installOne(
        update: com.ahmed.mangatower.ext.ExtensionUpdate,
        updatesDir: File,
    ): Boolean = withContext(Dispatchers.IO) {
        val tmp = File(updatesDir, "${update.packageName}.apk.tmp")
        val dest = File(updatesDir, "${update.packageName}.apk")
        try {
            val bytes = http.getBytes(update.apkUrl)
            tmp.writeBytes(bytes)
            val info = archiveInfo(tmp) ?: return@withContext false
            @Suppress("DEPRECATION")
            val versionCode = if (Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode.toInt()
            } else {
                info.versionCode
            }
            if (versionCode != update.targetVersionCode) return@withContext false
            val certHex = signerSha256(info) ?: return@withContext false
            if (!ExtensionRepo.isTrustedSigner(certHex)) return@withContext false
            // Delete-first replace + READ-ONLY result: Android 14+
            // refuses to load dex from a writable file (v2.0.0 bug) —
            // a downloaded override must land exactly like a bundled
            // extraction does.
            DexFileGuard.installStaged(tmp, dest)
            manager.recordOverride(update.packageName, update.targetVersionCode)
            true
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            false
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun archiveInfo(file: File): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    private fun signerSha256(info: PackageInfo): String? = runCatching {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        } ?: return null
        val cert = signatures.firstOrNull()?.toByteArray() ?: return null
        MessageDigest.getInstance("SHA-256").digest(cert)
            .joinToString("") { "%02x".format(it) }
    }.getOrNull()
}
