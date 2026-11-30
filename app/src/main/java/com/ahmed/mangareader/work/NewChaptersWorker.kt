package com.ahmed.mangareader.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ahmed.mangareader.MangaReaderApp
import com.ahmed.mangareader.R
import com.ahmed.mangareader.library.LibraryEntry
import com.ahmed.mangareader.library.WorkUpdates
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.settings.ChapterUpdateInterval
import com.ahmed.mangareader.ui.MainActivity
import java.util.concurrent.TimeUnit

/**
 * Periodic new-chapter check (v1.1): for every favourited work, fetch the
 * preferred copy's chapter count; when it grows past the recorded latest,
 * update the library entry (feeding the "new chapters" card badge) and post
 * a notification whose tap opens the work page.
 */
class NewChaptersWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MangaReaderApp).container
        val settings = container.settingsStore.settings.value
        if (!settings.chapterUpdatesEnabled) return Result.success()

        val favouriteIds = container.favouritesStore.state.value.favouritedAtByWork.keys
        var changed = false
        var checkedCount = 0
        var totalNew = 0
        val categoriesById = container.libraryStore.categories().associateBy { it.id }
        for (workId in favouriteIds) {
            val entry = container.libraryStore.work(workId) ?: continue
            val binding = entry.preferredBinding ?: continue
            val source = container.sourceById(binding.sourceId) ?: continue
            val chapterList = runCatching { source.chapterList(binding.mangaUrl) }.getOrNull()
                ?: continue
            checkedCount++
            val fresh = chapterList.size
            val previousLatest = entry.latestChapterCount
            val next = WorkUpdates.onCheckResult(entry, fresh)
            if (next != entry) {
                container.libraryStore.upsertWork(next)
                changed = true
            }
            val grewBy = fresh - (previousLatest ?: fresh)
            if (previousLatest != null && grewBy > 0) {
                totalNew += grewBy
                notifyNewChapters(entry, fresh, grewBy)
                // Research batch #6: auto-download the new chapters when the
                // work (or one of its lists) opted in. The queue's Wi-Fi-only
                // gate still applies inside DownloadsRepository.
                val autoDownload = entry.autoDownloadNew || entry.categoryIds.any {
                    categoriesById[it]?.autoDownloadNew == true
                }
                if (autoDownload) {
                    val newChapters = chapterList.take(grewBy).filter { !it.locked }
                    if (newChapters.isNotEmpty()) {
                        container.downloadsRepository.enqueue(
                            settings = settings,
                            workId = entry.workId,
                            workTitle = entry.title,
                            thumbnailUrl = entry.thumbnailUrl,
                            sourceId = binding.sourceId,
                            chapters = newChapters,
                        )
                    }
                }
            }
        }
        if (changed) container.flushLibrary()
        // Research batch #4: a visible check log — if OEM battery management
        // kills this worker, the gap is obvious in the notifications settings.
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
            .format(java.util.Date())
        container.updateCheckLog.record("$time — $checkedCount works checked, $totalNew new chapters")
        return Result.success()
    }

    private fun notifyNewChapters(entry: LibraryEntry, totalChapters: Int, newCount: Int) {
        runCatching {
            val manager = applicationContext.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = applicationContext.getString(R.string.notif_channel_desc) }
            manager.createNotificationChannel(channel)

            val binding = entry.preferredBinding
            val intent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_WORK_ID, entry.workId)
                putExtra(MainActivity.EXTRA_WORK_TITLE, entry.title)
                putExtra(MainActivity.EXTRA_WORK_THUMB, entry.thumbnailUrl)
                putExtra(MainActivity.EXTRA_WORK_SOURCE, binding?.sourceId)
                putExtra(MainActivity.EXTRA_WORK_URL, binding?.mangaUrl)
            }
            val pending = PendingIntent.getActivity(
                applicationContext,
                entry.workId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(entry.title)
                .setContentText(
                    applicationContext.getString(R.string.notif_new_chapters_text, totalChapters, newCount),
                )
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(entry.workId.hashCode(), notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "new-chapters"
        const val WORK_NAME = "new-chapters-check"
    }
}

object NewChaptersScheduler {
    fun apply(context: Context, settings: AppSettings) {
        val manager = WorkManager.getInstance(context)
        if (!settings.chapterUpdatesEnabled) {
            manager.cancelUniqueWork(NewChaptersWorker.WORK_NAME)
            return
        }
        val hours = when (settings.chapterUpdateInterval) {
            ChapterUpdateInterval.EVERY_6_HOURS -> 6L
            ChapterUpdateInterval.EVERY_12_HOURS -> 12L
            ChapterUpdateInterval.DAILY -> 24L
        }
        val request = PeriodicWorkRequestBuilder<NewChaptersWorker>(hours, TimeUnit.HOURS)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
            )
            .build()
        manager.enqueueUniquePeriodicWork(
            NewChaptersWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
