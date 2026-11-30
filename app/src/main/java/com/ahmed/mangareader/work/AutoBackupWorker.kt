package com.ahmed.mangareader.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ahmed.mangareader.data.BackupRepository
import com.ahmed.mangareader.data.FavouritesStore
import com.ahmed.mangareader.data.SettingsStore
import com.ahmed.mangareader.library.FileLibraryStore
import com.ahmed.mangareader.settings.AutoBackupInterval
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.util.concurrent.TimeUnit

/** Writes an automatic backup (settings + library + favourites) on the
 *  interval chosen in Settings → Backup. */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val filesDir = applicationContext.filesDir
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val repo = BackupRepository(
            context = applicationContext,
            store = FileLibraryStore(File(filesDir, "library.json")),
            settingsStore = SettingsStore(File(filesDir, "settings.json"), scope),
            favouritesStore = FavouritesStore(File(filesDir, "favourites.json")),
            backupsDir = File(filesDir, "backups"),
        )
        return runCatching { repo.writeAutoBackup() }
            .fold(onSuccess = { Result.success() }, onFailure = { Result.retry() })
    }
}

object AutoBackupScheduler {
    private const val WORK_NAME = "auto-backup"

    fun apply(context: Context, interval: AutoBackupInterval) {
        val manager = WorkManager.getInstance(context)
        when (interval) {
            AutoBackupInterval.OFF -> manager.cancelUniqueWork(WORK_NAME)
            AutoBackupInterval.DAILY, AutoBackupInterval.WEEKLY, AutoBackupInterval.MONTHLY -> {
                val hours = when (interval) {
                    AutoBackupInterval.DAILY -> 24L
                    AutoBackupInterval.WEEKLY -> 24L * 7
                    else -> 24L * 30
                }
                val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(hours, TimeUnit.HOURS)
                    .build()
                manager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
        }
    }
}
