package com.ahmed.mangatower.data

import com.ahmed.mangatower.settings.AppSettings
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

    suspend fun setFavourite(workId: String, favourite: Boolean) =
        setFavouriteAt(workId, favourite, System.currentTimeMillis())

    /** Like [setFavourite] but with an explicit timestamp — cloud sync
     *  uses it so a favourite pulled from the cloud keeps the moment it
     *  was actually favourited there (v1.4.0). */
    suspend fun setFavouriteAt(workId: String, favourite: Boolean, atMillis: Long) = withContext(Dispatchers.IO) {
        val current = _state.value.favouritedAtByWork.toMutableMap()
        if (favourite) current[workId] = atMillis else current.remove(workId)
        val next = FavouritesFile(current)
        _state.value = next
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(FavouritesFile.serializer(), next))
    }
}

/** Downloaded chapter record (the CBZ itself lives in Downloads/MangaTower or a SAF folder). */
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

// ------------------------------------------------- update-check log (research batch)

@Serializable
data class UpdateCheckLogFile(
    val lastCheckMillis: Long = 0,
    /** Newest-first human-readable lines, e.g. "12:40 — 3 أعمال، فصلان جديدان". */
    val lines: List<String> = emptyList(),
)

/**
 * Visible record of the periodic new-chapter checks (research batch #4):
 * OEM battery killers silently stop WorkManager on phones like Infinix/XOS,
 * so the notifications settings show when the last check actually ran plus
 * a short log — a dead checker is visible instead of silent.
 */
class UpdateCheckLogStore(private val file: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<UpdateCheckLogFile> = _state.asStateFlow()

    private fun load(): UpdateCheckLogFile =
        if (!file.exists()) UpdateCheckLogFile()
        else runCatching { json.decodeFromString(UpdateCheckLogFile.serializer(), file.readText()) }
            .getOrDefault(UpdateCheckLogFile())

    fun record(line: String) {
        val next = UpdateCheckLogFile(
            lastCheckMillis = System.currentTimeMillis(),
            lines = (listOf(line) + _state.value.lines).take(8),
        )
        _state.value = next
        file.parentFile?.mkdirs()
        runCatching { file.writeText(json.encodeToString(UpdateCheckLogFile.serializer(), next)) }
    }
}

// ------------------------------------------------------------ source health

@Serializable
data class HealthRecordDto(
    val health: String,
    val httpCode: Int? = null,
    val latencyMillis: Long = 0,
    val checkedAtMillis: Long = 0,
)

@Serializable
data class SourceHealthFile(val results: Map<String, HealthRecordDto> = emptyMap())

/** Cached source health-check results (v1.1 إدارة المصادر — "آخر فحص …"). */
class SourceHealthStore(private val file: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SourceHealthFile> = _state.asStateFlow()

    private fun load(): SourceHealthFile =
        if (!file.exists()) SourceHealthFile()
        else runCatching { json.decodeFromString(SourceHealthFile.serializer(), file.readText()) }
            .getOrDefault(SourceHealthFile())

    fun resultFor(sourceId: String): HealthRecordDto? = _state.value.results[sourceId]

    fun put(result: com.ahmed.mangatower.source.SourceHealthResult) {
        val next = SourceHealthFile(
            _state.value.results + (result.sourceId to HealthRecordDto(
                health = result.health.name,
                httpCode = result.httpCode,
                latencyMillis = result.latencyMillis,
                checkedAtMillis = result.checkedAtMillis,
            )),
        )
        _state.value = next
        file.parentFile?.mkdirs()
        runCatching { file.writeText(json.encodeToString(SourceHealthFile.serializer(), next)) }
    }
}
