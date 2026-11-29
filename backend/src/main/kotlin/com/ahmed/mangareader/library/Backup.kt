package com.ahmed.mangareader.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Versioned backup format.
 *
 * The [schemaVersion] field is mandatory and checked on import (idea adopted
 * from Mihon's versioned backups, approved; our own format and code): future
 * app versions can migrate old backups instead of rejecting them.
 * Contents: settings, favourites (library entries incl. source bindings),
 * user categories, and per-work reading progress.
 */
@Serializable
data class BackupProgress(
    val workId: String,
    val chapters: List<StoredChapter> = emptyList(),
)

@Serializable
data class BackupFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val createdAtMillis: Long,
    val appPackage: String = "com.ahmed.mangareader",
    val settings: Map<String, String> = emptyMap(),
    val categories: List<FavouriteCategory> = emptyList(),
    val library: List<LibraryEntry> = emptyList(),
    val progress: List<BackupProgress> = emptyList(),
) {
    companion object { const val CURRENT_SCHEMA_VERSION = 1 }
}

object BackupCodec {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    fun export(backup: BackupFile): String = json.encodeToString(BackupFile.serializer(), backup)

    fun import(text: String): BackupFile {
        val backup = json.decodeFromString(BackupFile.serializer(), text)
        require(backup.schemaVersion in 1..BackupFile.CURRENT_SCHEMA_VERSION) {
            "Unsupported backup schema version ${backup.schemaVersion}"
        }
        return backup
    }
}
