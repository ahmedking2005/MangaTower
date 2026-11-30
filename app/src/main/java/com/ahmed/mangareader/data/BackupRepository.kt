package com.ahmed.mangareader.data

import com.ahmed.mangareader.library.BackupCodec
import com.ahmed.mangareader.library.BackupFile
import com.ahmed.mangareader.library.BackupProgress
import com.ahmed.mangareader.library.FileLibraryStore
import com.ahmed.mangareader.library.InMemoryLibraryStore
import com.ahmed.mangareader.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Manual + automatic backups on top of the backend's versioned [BackupFile].
 *
 * The structured fields (settings summary, categories, library, per-work
 * chapters) are filled as the format intends; additionally the full library
 * snapshot JSON is embedded under a settings-map key so a restore is
 * lossless (progress objects included), while other readers of the format
 * can still use the structured fields.
 */
class BackupRepository(
    private val context: android.content.Context,
    private val store: FileLibraryStore,
    private val settingsStore: SettingsStore,
    private val favouritesStore: FavouritesStore,
    private val backupsDir: File,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    fun buildBackup(): BackupFile {
        val snapshot = store.snapshot()
        val settings = settingsStore.settings.value
        return BackupFile(
            createdAtMillis = System.currentTimeMillis(),
            settings = mapOf(
                "appSettings" to json.encodeToString(AppSettings.serializer(), settings),
                "librarySnapshot" to json.encodeToString(
                    InMemoryLibraryStore.Snapshot.serializer(), snapshot,
                ),
                "favourites" to json.encodeToString(
                    FavouritesFile.serializer(), favouritesStore.state.value,
                ),
            ),
            categories = snapshot.categories,
            library = snapshot.works,
            progress = snapshot.chapters.map { (workId, chapters) -> BackupProgress(workId, chapters) },
        )
    }

    fun exportJson(): String = BackupCodec.export(buildBackup())

    suspend fun writeAutoBackup(): File = withContext(Dispatchers.IO) {
        backupsDir.mkdirs()
        val file = File(backupsDir, "auto-backup.json")
        val text = exportJson()
        file.writeText(text)
        // Research batch #3: also write into the user-chosen folder (e.g. a
        // cloud-synced SAF tree) when one is set — the app-private copy
        // alone dies with the app.
        settingsStore.settings.value.autoBackupFolderUri?.let { uriText ->
            runCatching {
                val tree = androidx.documentfile.provider.DocumentFile
                    .fromTreeUri(context, android.net.Uri.parse(uriText))
                if (tree != null && tree.canWrite()) {
                    tree.findFile("auto-backup.json")?.delete()
                    val doc = tree.createFile("application/json", "auto-backup.json")
                    if (doc != null) {
                        context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                            out.write(text.toByteArray())
                        }
                    }
                }
            }
        }
        settingsStore.update { it.copy(lastBackupMillis = System.currentTimeMillis()) }
        file
    }

    /** Restore a backup previously exported by [exportJson]. */
    suspend fun importJson(text: String) = withContext(Dispatchers.IO) {
        val backup = BackupCodec.import(text)
        backup.settings["librarySnapshot"]?.let { snapText ->
            val snapshot = json.decodeFromString(InMemoryLibraryStore.Snapshot.serializer(), snapText)
            store.restore(snapshot)
            store.flush()
        } ?: run {
            // Structured-only restore (backup written by another reader of the format).
            val chapters = backup.progress.associate { it.workId to it.chapters }
            store.restore(
                InMemoryLibraryStore.Snapshot(
                    works = backup.library,
                    chapters = chapters,
                    progress = emptyList(),
                    categories = backup.categories,
                ),
            )
            store.flush()
        }
        backup.settings["appSettings"]?.let { settingsText ->
            val restored = json.decodeFromString(AppSettings.serializer(), settingsText)
            settingsStore.update { restored }
        }
        backup.settings["favourites"]?.let { favText ->
            runCatching {
                val favs = json.decodeFromString(FavouritesFile.serializer(), favText)
                favouritesStore.replaceAll(favs)
            }
        }
    }
}
