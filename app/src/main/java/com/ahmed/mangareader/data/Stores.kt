package com.ahmed.mangareader.data

import com.ahmed.mangareader.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

/** AppSettings persisted as JSON in the app's private files dir. */
class SettingsStore(private val file: File, private val scope: CoroutineScope) {
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        if (!file.exists()) return AppSettings()
        return runCatching { json.decodeFromString(AppSettings.serializer(), file.readText()) }
            .getOrDefault(AppSettings())
            .validate()
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value).validate()
        _settings.value = next
        scope.launch(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(AppSettings.serializer(), next))
        }
    }

    /** Synchronous read used by attachBaseContext (locale) before the UI exists. */
    companion object {
        fun peek(file: File): AppSettings =
            if (!file.exists()) AppSettings()
            else runCatching { json.decodeFromString(AppSettings.serializer(), file.readText()) }
                .getOrDefault(AppSettings())
    }
}

/**
 * Favourite markings. The backend LibraryStore keeps every stored work as a
 * library entry (favourites + read history share it), so the explicit
 * "is a favourite" flag and its timestamp live here at the app layer;
 * entries/categories/progress stay in the backend store.
 */
@Serializable
data class FavouritesFile(val favouritedAtByWork: Map<String, Long> = emptyMap())

class FavouritesStore(private val file: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<FavouritesFile> = _state.asStateFlow()

    private fun load(): FavouritesFile =
        if (!file.exists()) FavouritesFile()
        else runCatching { json.decodeFromString(FavouritesFile.serializer(), file.readText()) }
            .getOrDefault(FavouritesFile())

    fun isFavourite(workId: String): Boolean = _state.value.favouritedAtByWork.containsKey(workId)

    suspend fun replaceAll(favs: FavouritesFile) = withContext(Dispatchers.IO) {
        _state.value = favs
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(FavouritesFile.serializer(), favs))
    }

    suspend fun setFavourite(workId: String, favourite: Boolean) = withContext(Dispatchers.IO) {
        val current = _state.value.favouritedAtByWork.toMutableMap()
        if (favourite) current[workId] = System.currentTimeMillis() else current.remove(workId)
        val next = FavouritesFile(current)
        _state.value = next
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(FavouritesFile.serializer(), next))
    }
}

/** Downloaded chapter record (the CBZ itself lives in Downloads/MangaReader or a SAF folder). */
@Serializable
data class DownloadRecord(
    val workId: String,
    val workTitle: String,
    val thumbnailUrl: String? = null,
    val sourceId: String,
    val chapterUrl: String,
    val chapterName: String,
    /** Either a MediaStore content URI string or a SAF document URI string. */
    val fileUri: String,
    val fileName: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val downloadedAtMillis: Long,
)

@Serializable
data class DownloadsFile(val records: List<DownloadRecord> = emptyList())

class DownloadsStore(private val file: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<DownloadsFile> = _state.asStateFlow()

    private fun load(): DownloadsFile =
        if (!file.exists()) DownloadsFile()
        else runCatching { json.decodeFromString(DownloadsFile.serializer(), file.readText()) }
            .getOrDefault(DownloadsFile())

    suspend fun replaceAll(records: List<DownloadRecord>) = withContext(Dispatchers.IO) {
        val next = DownloadsFile(records)
        _state.value = next
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(DownloadsFile.serializer(), next))
    }

    suspend fun upsert(record: DownloadRecord) {
        val current = _state.value.records.filterNot {
            it.workId == record.workId && it.chapterUrl == record.chapterUrl
        }
        replaceAll(current + record)
    }

    suspend fun remove(record: DownloadRecord) {
        replaceAll(_state.value.records.filterNot {
            it.workId == record.workId && it.chapterUrl == record.chapterUrl
        })
    }

    fun recordFor(workId: String, chapterUrl: String): DownloadRecord? =
        _state.value.records.firstOrNull { it.workId == workId && it.chapterUrl == chapterUrl }

    fun totalBytes(): Long = _state.value.records.sumOf { it.sizeBytes }
}
