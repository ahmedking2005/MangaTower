package com.ahmed.mangatower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ahmed.mangatower.R
import com.ahmed.mangatower.data.DownloadRecord
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.library.DownloadedChapterStat
import com.ahmed.mangatower.library.DownloadedWorkSummaryCalculator
import com.ahmed.mangatower.library.LibraryEntry
import com.ahmed.mangatower.library.ReadingTimeEstimator
import com.ahmed.mangatower.library.StoredChapter
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.ChaptersTarget
import com.ahmed.mangatower.ui.CoverTarget
import com.ahmed.mangatower.ui.ReaderTarget
import com.ahmed.mangatower.ui.components.GlassCard
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.GlowBackground
import com.ahmed.mangatower.ui.components.SectionTitle
import com.ahmed.mangatower.ui.components.formatChapterNumber
import com.ahmed.mangatower.ui.components.glassSurface
import kotlinx.coroutines.launch

/**
 * The work's stored chapters plus a synthesized entry for every downloaded
 * chapter the store does not know yet (e.g. downloads restored without a
 * chapter sync), so downloaded content is never invisible to summaries.
 * Shared by the Home cards and the details screen below.
 */
internal fun effectiveStoredChapters(
    container: AppContainer,
    workId: String,
    records: List<DownloadRecord>,
): List<StoredChapter> {
    val stored = container.libraryStore.chapters(workId)
    val known = stored.map { it.url }.toSet()
    val extra = records
        .filter { it.chapterUrl !in known }
        .map { StoredChapter(url = it.chapterUrl, name = it.chapterName) }
    return stored + extra
}

/** Reading-order (ascending) view of a work's download records. */
internal fun recordsInReadingOrder(
    records: List<DownloadRecord>,
    chapters: List<StoredChapter>,
): List<DownloadRecord> {
    val numberByUrl = chapters.associate { it.url to it.number }
    return records.sortedWith(
        compareBy(
            { numberByUrl[it.chapterUrl] ?: Float.MAX_VALUE },
            { it.downloadedAtMillis },
        ),
    )
}

@Composable
private fun statusLabel(status: MangaStatus): String = stringResource(
    when (status) {
        MangaStatus.ONGOING -> R.string.work_status_ongoing
        MangaStatus.COMPLETED -> R.string.work_status_completed
        MangaStatus.HIATUS -> R.string.work_status_hiatus
        MangaStatus.CANCELLED -> R.string.work_status_cancelled
        MangaStatus.UNKNOWN -> R.string.work_status_unknown
    },
)

/**
 * Downloaded-work details (v1.3.0): the rich, fully-offline counterpart of
 * the online work page, in our glass language — modelled on the information
 * density of the reference Ahmed sent (info card with source / translation /
 * status / chapters+reading-time / on-device size / progress, description
 * with "more", genre chips, a morphing continue button showing the next
 * chapter number), fed ONLY by local data: the library entry (whose
 * description/status/language are now captured on the online page),
 * stored chapters, reading progress and the download records. Rows whose
 * data was never captured simply do not render — no empty rows, no dead
 * buttons. Play/delete for each downloaded chapter live here (they used to
 * hide in the Home tab's bare dialog).
 */
@Composable
fun DownloadedWorkScreen(
    container: AppContainer,
    settings: AppSettings,
    workId: String,
    onBack: () -> Unit,
    onOpenReader: (ReaderTarget) -> Unit,
    onOpenChapters: (ChaptersTarget) -> Unit,
    onOpenCover: (CoverTarget) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val downloadsState by container.downloadsStore.state.collectAsState()
    val favourites by container.favouritesStore.state.collectAsState()

    val entry = container.libraryStore.work(workId)
    val progress = container.libraryStore.progress(workId)
    val allRecords = downloadsState.records.filter { it.workId == workId }
    val chapters = effectiveStoredChapters(container, workId, allRecords)
    val records = recordsInReadingOrder(allRecords, chapters)
    val summary = DownloadedWorkSummaryCalculator.compute(
        chapters = chapters,
        downloads = records.map { DownloadedChapterStat(it.chapterUrl, it.sizeBytes, it.pageCount) },
        progress = progress,
        knownTotalChapters = entry?.latestChapterCount ?: entry?.preferredBinding?.chapterCount,
    )

    val title = entry?.title ?: records.firstOrNull()?.workTitle ?: ""
    val cover = entry?.thumbnailUrl ?: records.firstOrNull()?.thumbnailUrl
    val isArabic = LocalConfiguration.current.locales[0].language == "ar"
    val isFavourite = favourites.favouritedAtByWork.containsKey(workId)
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var descExpanded by remember { mutableStateOf(false) }

    // Deleting the last download leaves nothing to show here.
    LaunchedEffect(records.isEmpty()) {
        if (records.isEmpty()) onBack()
    }

    fun openDownloaded(record: DownloadRecord, startPage: Int = 0) {
        val number = chapters.firstOrNull { it.url == record.chapterUrl }?.number
        onOpenReader(
            ReaderTarget(
                workId = workId,
                workTitle = title,
                sourceId = record.sourceId,
                chapter = Chapter(record.chapterUrl, record.chapterName, number),
                startPage = startPage,
                download = record,
            ),
        )
    }

    fun openContinue() {
        val ch = summary.continueChapter
        val record = ch?.let { c -> records.firstOrNull { it.chapterUrl == c.url } }
        when {
            record != null -> openDownloaded(
                record,
                startPage = if (progress?.lastChapterUrl == ch?.url) summary.continueStartPage else 0,
            )
            ch != null -> {
                val sid = entry?.preferredBinding?.sourceId ?: records.firstOrNull()?.sourceId
                if (sid != null) {
                    onOpenReader(
                        ReaderTarget(
                            workId = workId,
                            workTitle = title,
                            sourceId = sid,
                            chapter = Chapter(ch.url, ch.name, ch.number),
                            chapters = chapters
                                .sortedByDescending { it.number ?: Float.MIN_VALUE }
                                .map { Chapter(it.url, it.name, it.number) },
                            startPage = summary.continueStartPage,
                        ),
                    )
                }
            }
            records.isNotEmpty() -> openDownloaded(records.first())
        }
    }

    fun openChapters() {
        val sid = entry?.preferredBinding?.sourceId ?: records.firstOrNull()?.sourceId ?: return
        val list = chapters
            .sortedByDescending { it.number ?: Float.MIN_VALUE }
            .map { Chapter(it.url, it.name, it.number) }
        if (list.isNotEmpty()) {
            onOpenChapters(ChaptersTarget(workId, title, cover, sid, list))
        }
    }

    GlowBackground(settings) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
        ) {
            // ---- top bar ----
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    scope.launch {
                        container.libraryStore.work(workId)
                            ?: container.libraryStore.upsertWork(
                                LibraryEntry(
                                    workId = workId, title = title, thumbnailUrl = cover,
                                    addedAtMillis = System.currentTimeMillis(),
                                ),
                            )
                        container.favouritesStore.setFavourite(workId, !isFavourite)
                    }
                }) {
                    Icon(
                        if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        stringResource(R.string.favourite_add),
                        tint = if (isFavourite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (records.isNotEmpty()) {
                    IconButton(onClick = { confirmDeleteAll = true }) {
                        Icon(
                            Icons.Filled.Delete, stringResource(R.string.details_delete_all),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                // ---- header: cover + title + chips ----
                item {
                    Row(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = 110.dp, height = 155.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .clickable(enabled = cover != null) {
                                    val sid = entry?.preferredBinding?.sourceId
                                        ?: records.firstOrNull()?.sourceId
                                    onOpenCover(
                                        CoverTarget(
                                            title = title,
                                            imageUrl = cover,
                                            referer = sid?.let { container.sourceById(it)?.baseUrl },
                                        ),
                                    )
                                },
                        ) {
                            if (cover != null) {
                                AsyncImage(
                                    model = cover, contentDescription = title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val status = entry?.status
                            if (status != null && status != MangaStatus.UNKNOWN) {
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .glassSurface(settings, 16)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        statusLabel(status),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (summary.progressFraction > 0f) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    stringResource(
                                        R.string.progress_percent,
                                        (summary.progressFraction * 100).toInt(),
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                // ---- info card (only rows with data) ----
                item {
                    val sourceNames = records.map { it.sourceId }.distinct()
                        .joinToString(if (isArabic) "، " else ", ") { id ->
                            container.registry.config.sources.firstOrNull { it.id == id }?.name ?: id
                        }
                    val rows = mutableListOf<Pair<String, String>>()
                    if (sourceNames.isNotBlank()) {
                        rows += stringResource(R.string.work_source) to sourceNames
                    }
                    entry?.language?.let { lang ->
                        rows += stringResource(R.string.info_language) to when (lang) {
                            "ar" -> stringResource(R.string.language_arabic)
                            "en" -> stringResource(R.string.language_english)
                            else -> lang.uppercase()
                        }
                    }
                    val status = entry?.status
                    if (status != null && status != MangaStatus.UNKNOWN) {
                        rows += stringResource(R.string.work_status) to statusLabel(status)
                    }
                    if (summary.totalChapters > 0) {
                        val chaptersValue = buildString {
                            append(
                                stringResource(
                                    R.string.info_chapters_of,
                                    summary.readChapters, summary.totalChapters,
                                ),
                            )
                            if (summary.estimatedMinutes > 0) {
                                append(" • ")
                                append(stringResource(R.string.work_reading_time))
                                append(": ")
                                append(
                                    if (isArabic) {
                                        ReadingTimeEstimator.formatArabic(summary.estimatedMinutes)
                                    } else {
                                        ReadingTimeEstimator.formatEnglish(summary.estimatedMinutes)
                                    },
                                )
                            }
                        }
                        rows += stringResource(R.string.work_chapters) to chaptersValue
                    }
                    rows += stringResource(R.string.info_on_device) to
                        formatBytes(summary.totalSizeBytes)

                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            rows.forEachIndexed { index, (label, value) ->
                                if (index > 0) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(Color.White.copy(alpha = 0.06f)),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        value,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            // Progress row: label + bar + percentage.
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.06f)),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                            ) {
                                Text(
                                    stringResource(R.string.info_progress),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(14.dp))
                                LinearProgressIndicator(
                                    progress = { summary.progressFraction.coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "${(summary.progressFraction * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                // ---- description with "more" (only when captured) ----
                entry?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    item {
                        SectionTitle(stringResource(R.string.details_description))
                        Text(
                            desc,
                            modifier = Modifier.padding(horizontal = 20.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (descExpanded) Int.MAX_VALUE else 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { descExpanded = !descExpanded }) {
                                Text(
                                    stringResource(
                                        if (descExpanded) R.string.description_less
                                        else R.string.description_more,
                                    ),
                                )
                            }
                        }
                    }
                }

                // ---- genres (only when captured) ----
                val genres = entry?.genres?.filter { it.isNotBlank() }.orEmpty()
                if (genres.isNotEmpty()) {
                    item {
                        SectionTitle(stringResource(R.string.work_genres))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(genres, key = { it }) { genre ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .glassSurface(settings, 16)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        genre,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                // ---- downloaded chapters: play / delete live here now ----
                if (records.isNotEmpty()) {
                    item {
                        SectionTitle(stringResource(R.string.details_downloaded_chapters))
                    }
                    items(records, key = { it.chapterUrl }) { record ->
                        val storedChapter = chapters.firstOrNull { it.url == record.chapterUrl }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .glassSurface(settings, 16)
                                .clickable { openDownloaded(record) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        record.chapterName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (storedChapter?.read == true) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = if (storedChapter?.read == true) {
                                            FontWeight.Normal
                                        } else {
                                            FontWeight.Medium
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        formatBytes(record.sizeBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { openDownloaded(record) }) {
                                    Icon(
                                        Icons.Filled.PlayArrow, stringResource(R.string.read),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                IconButton(onClick = {
                                    scope.launch {
                                        container.downloadsRepository.deleteDownload(record)
                                    }
                                }) {
                                    Icon(
                                        Icons.Filled.Delete, stringResource(R.string.delete),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ---- bottom glass action bar: continue (morphing) + chapters ----
            if (summary.continueChapter != null || records.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassSurface(settings, 28)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = { openContinue() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Filled.PlayArrow, null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (summary.hasProgress && summary.continueChapter != null) {
                                    stringResource(
                                        R.string.work_continue_numbered,
                                        formatChapterNumber(summary.continueChapter?.number),
                                    )
                                } else {
                                    stringResource(R.string.work_start)
                                },
                            )
                        }
                        if (chapters.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            GlassIconButton(
                                Icons.Filled.List, stringResource(R.string.work_chapters),
                                settings, onClick = { openChapters() },
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(stringResource(R.string.details_delete_all)) },
            text = {
                Text(stringResource(R.string.details_delete_all_confirm, records.size))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAll = false
                    scope.launch {
                        records.forEach { container.downloadsRepository.deleteDownload(it) }
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
