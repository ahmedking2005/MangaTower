package com.ahmed.mangareader.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ahmed.mangareader.R
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.library.ChapterSync
import com.ahmed.mangareader.library.LibraryEntry
import com.ahmed.mangareader.library.ReadingTimeEstimator
import com.ahmed.mangareader.library.SourceBinding
import com.ahmed.mangareader.library.WorkProgress
import com.ahmed.mangareader.library.WorkUpdates
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.MangaStatus
import com.ahmed.mangareader.search.TitleNormalizer
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.source.ChallengeRequiredException
import com.ahmed.mangareader.ui.CaptchaTarget
import com.ahmed.mangareader.ui.ChaptersTarget
import com.ahmed.mangareader.ui.ReaderTarget
import com.ahmed.mangareader.ui.WorkTarget
import com.ahmed.mangareader.ui.components.DownloadsQueueCard
import com.ahmed.mangareader.ui.components.GlassCard
import com.ahmed.mangareader.ui.components.GlassIconButton
import com.ahmed.mangareader.ui.components.GlowBackground
import com.ahmed.mangareader.ui.components.formatChapterNumber
import com.ahmed.mangareader.ui.components.glassSurface
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private data class CopyState(
    val sourceId: String,
    val sourceName: String,
    val manga: Manga,
    val chapterCount: Int? = null,
    val needsCaptcha: Boolean = false,
    val challengeHit: Boolean = false,
)

/**
 * Work page. Opening it runs the deep all-source check (Ahmed's spec): every
 * enabled source is searched for this work, copies merge here, and the copy
 * with the most chapters is preferred unless the user pinned a source
 * (globally, per work, or right here). Sources are otherwise invisible —
 * this selector is the one place they surface, as spec'd.
 *
 * v1.1 layout (Ahmed's points 2–5 + B): downloads progress on top; status +
 * estimated reading time ABOVE the description; genres BELOW it; one
 * primary button that is "بدء القراءة" before any reading and morphs into
 * "أكمل • الفصل N" afterwards; a download-all card (all / unread only);
 * chapters live on their own screen behind the chapters entry row.
 */
@Composable
fun WorkScreen(
    container: AppContainer,
    settings: AppSettings,
    target: WorkTarget,
    onBack: () -> Unit,
    onOpenReader: (ReaderTarget) -> Unit,
    onOpenCaptcha: (CaptchaTarget) -> Unit,
    onOpenChapters: (ChaptersTarget) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val favourites by container.favouritesStore.state.collectAsState()
    val downloads by container.downloadsStore.state.collectAsState()

    val copies = remember { mutableStateMapOf<String, CopyState>() }
    var deepCheckDone by remember { mutableStateOf(false) }
    /** null = Auto (most chapters / user pin), otherwise an explicit source id chosen here. */
    var manualSource by remember { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<Manga?>(null) }
    var chapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
    var chaptersLoading by remember { mutableStateOf(false) }
    var chaptersError by remember { mutableStateOf<String?>(null) }
    var listsDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var downloadMessage by remember { mutableStateOf<String?>(null) }

    val isFavourite = favourites.favouritedAtByWork.containsKey(target.workId)
    val pinnedSource = settings.effectiveSourceFor(target.workId)
    val preferredCopy = copies.values.maxWithOrNull(
        compareBy<CopyState> { it.chapterCount ?: -1 }.thenBy { it.sourceId },
    )
    val selectedSourceId = manualSource ?: pinnedSource?.takeIf { copies.containsKey(it) }
        ?: preferredCopy?.sourceId ?: target.sourceId
    val selectedCopy = selectedSourceId?.let { copies[it] }

    fun sourceName(id: String): String =
        container.registry.config.sources.firstOrNull { it.id == id }?.name ?: id

    // ---- deep all-source check (runs once per work page) ----
    LaunchedEffect(target.workId) {
        // Seed with the copy we arrived from.
        if (target.sourceId != null && target.workUrl != null) {
            val src = container.sourceById(target.sourceId)
            copies[target.sourceId] = CopyState(
                sourceId = target.sourceId,
                sourceName = sourceName(target.sourceId),
                manga = Manga(
                    sourceId = target.sourceId, url = target.workUrl,
                    title = target.title, thumbnailUrl = target.thumbnailUrl,
                ),
                needsCaptcha = src?.needsCaptcha ?: false,
            )
        }
        val key = TitleNormalizer.matchKey(target.title)
        coroutineScope {
            container.enabledSources().map { source ->
                async {
                    runCatching {
                        val hits = source.search(target.title)
                        val match = hits.firstOrNull {
                            val k = TitleNormalizer.matchKey(it.title)
                            k == key || k.startsWith(key) || key.startsWith(k)
                        } ?: hits.firstOrNull()
                        if (match != null) {
                            val count = runCatching { source.chapterList(match.url).size }.getOrNull()
                            copies[source.id] = CopyState(
                                sourceId = source.id,
                                sourceName = sourceName(source.id),
                                manga = match,
                                chapterCount = count,
                                needsCaptcha = source.needsCaptcha,
                            )
                        }
                    }
                }
            }.awaitAll()
        }
        deepCheckDone = true
        // Persist bindings so History/Favourites can reopen this work.
        val existing = container.libraryStore.work(target.workId)
        container.libraryStore.upsertWork(
            LibraryEntry(
                workId = target.workId,
                title = target.title,
                thumbnailUrl = target.thumbnailUrl ?: copies.values.firstOrNull()?.manga?.thumbnailUrl,
                bindings = copies.values.map {
                    SourceBinding(it.sourceId, it.manga.url, it.chapterCount, it.sourceId == selectedSourceId)
                },
                categoryIds = existing?.categoryIds ?: emptySet(),
                addedAtMillis = existing?.addedAtMillis ?: System.currentTimeMillis(),
                lastReadAtMillis = existing?.lastReadAtMillis,
                readerSettings = existing?.readerSettings,
                bookmarks = existing?.bookmarks ?: emptyList(),
                genres = existing?.genres ?: emptyList(),
                latestChapterCount = existing?.latestChapterCount,
                chapterCountBaseline = existing?.chapterCountBaseline,
            ),
        )
        container.flushLibrary()
    }

    // ---- load details + chapters for the selected copy ----
    LaunchedEffect(selectedSourceId, selectedCopy?.manga?.url, deepCheckDone) {
        val copy = selectedCopy ?: return@LaunchedEffect
        val source = container.sourceById(copy.sourceId) ?: return@LaunchedEffect
        chaptersLoading = true
        chaptersError = null
        try {
            val loadedDetails = runCatching { source.mangaDetails(copy.manga.url) }.getOrDefault(copy.manga)
            details = loadedDetails
            val fresh = source.chapterList(copy.manga.url)
            chapters = fresh
            val stored = container.libraryStore.chapters(target.workId)
            val synced = ChapterSync.sync(stored, fresh)
            container.libraryStore.setChapters(target.workId, synced.chapters)
            // Opening the work clears its "new chapters" badge (v1.1) and
            // captures the genres for statistics.
            container.libraryStore.work(target.workId)?.let { entry ->
                var updated = WorkUpdates.onWorkOpened(entry, fresh.size)
                if (loadedDetails.genres.isNotEmpty()) {
                    updated = updated.copy(genres = loadedDetails.genres)
                }
                if (updated != entry) container.libraryStore.upsertWork(updated)
            }
            container.flushLibrary()
            copies[copy.sourceId] = copy.copy(chapterCount = fresh.size)
        } catch (e: ChallengeRequiredException) {
            chaptersError = "challenge"
            copies[copy.sourceId] = copy.copy(challengeHit = true, needsCaptcha = true)
        } catch (e: Exception) {
            chaptersError = e.message ?: "error"
        } finally {
            chaptersLoading = false
        }
    }

    val shownManga = details ?: selectedCopy?.manga
    val progress = container.libraryStore.progress(target.workId)
    val storedChapters = container.libraryStore.chapters(target.workId)
    val readByUrl = storedChapters.associateBy { it.url }

    // Primary-button model (point B): start vs continue.
    val firstChapter = chapters.minByOrNull { it.number ?: Float.MAX_VALUE }
        ?: chapters.lastOrNull()
    val continueChapter = progress?.lastChapterUrl?.let { url ->
        chapters.firstOrNull { it.url == url }
    }
    val hasProgress = progress != null && progress.lastChapterUrl != null && continueChapter != null

    fun openReader(chapter: Chapter, startPage: Int) {
        val copy = selectedCopy ?: return
        onOpenReader(
            ReaderTarget(
                workId = target.workId, workTitle = target.title,
                sourceId = copy.sourceId, chapter = chapter,
                chapters = chapters, startPage = startPage,
            ),
        )
    }

    fun enqueueChapters(list: List<Chapter>) {
        val copy = selectedCopy ?: return
        val unlocked = list.filter { !it.locked }
        val lockedSkipped = list.size - unlocked.size
        val added = container.downloadsRepository.enqueue(
            settings = settings,
            workId = target.workId,
            workTitle = target.title,
            thumbnailUrl = target.thumbnailUrl,
            sourceId = copy.sourceId,
            chapters = unlocked,
        )
        downloadMessage = buildString {
            if (added > 0) append(context.getString(R.string.work_download_queued, added))
            if (lockedSkipped > 0) {
                if (isNotEmpty()) append(" • ")
                append(context.getString(R.string.work_download_skipped_locked, lockedSkipped))
            }
            if (added == 0 && lockedSkipped == 0) {
                append(context.getString(R.string.work_download_none_new))
            }
        }
    }

    fun markAll(read: Boolean) {
        scope.launch {
            val current = container.libraryStore.chapters(target.workId)
            if (current.isEmpty()) return@launch
            val updated = current.map {
                it.copy(read = read, lastPageFraction = if (read) 1f else 0f)
            }
            container.libraryStore.setChapters(target.workId, updated)
            val old = container.libraryStore.progress(target.workId)
            container.libraryStore.recordProgress(
                WorkProgress(
                    workId = target.workId,
                    lastChapterUrl = old?.lastChapterUrl,
                    lastChapterNumber = old?.lastChapterNumber,
                    lastPageIndex = if (read) old?.lastPageIndex ?: 0 else 0,
                    fractionRead = ChapterSync.progressOf(updated),
                    lastReadAtMillis = old?.lastReadAtMillis ?: System.currentTimeMillis(),
                ),
            )
            container.flushLibrary()
        }
    }

    // Standing design order: the glow-orb glass background on EVERY screen.
    GlowBackground(settings) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = {
                        scope.launch {
                            container.libraryStore.work(target.workId)
                                ?: container.libraryStore.upsertWork(
                                    LibraryEntry(
                                        workId = target.workId, title = target.title,
                                        thumbnailUrl = target.thumbnailUrl,
                                        addedAtMillis = System.currentTimeMillis(),
                                    ),
                                )
                            container.favouritesStore.setFavourite(target.workId, !isFavourite)
                        }
                    }) {
                        Icon(
                            if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            stringResource(R.string.favourite_add),
                            tint = if (isFavourite) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = { listsDialog = true }) {
                        Icon(Icons.Filled.List, stringResource(R.string.lists_add_to), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.work_mark_all_read)) },
                                onClick = { menuOpen = false; markAll(true) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.work_mark_all_unread)) },
                                onClick = { menuOpen = false; markAll(false) },
                            )
                            // Research batch #6: per-work auto-download toggle
                            // (iOS-style checkmark row — no checkboxes, per the
                            // permanent theme's ممنوعات).
                            val entryNow = container.libraryStore.work(target.workId)
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.work_auto_download),
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (entryNow?.autoDownloadNew == true) {
                                            Icon(
                                                Icons.Filled.Check, null,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    val entry = container.libraryStore.work(target.workId)
                                    if (entry != null) {
                                        container.libraryStore.upsertWork(
                                            entry.copy(autoDownloadNew = !entry.autoDownloadNew),
                                        )
                                        container.flushLibrary()
                                    }
                                    menuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.work_share)) },
                                onClick = {
                                    menuOpen = false
                                    val copy = selectedCopy
                                    val shareText = buildString {
                                        append(target.title)
                                        if (copy != null) append("\n").append(copy.manga.url)
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, null))
                                },
                            )
                        }
                    }
                }
            }
            // ---- active downloads for this work, at the very top (point 5) ----
            item {
                DownloadsQueueCard(
                    container = container,
                    settings = settings,
                    workId = target.workId,
                    showControls = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item {
                Row(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Box(
                        modifier = Modifier.size(width = 110.dp, height = 155.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.08f)),
                    ) {
                        if (shownManga?.thumbnailUrl != null) {
                            AsyncImage(
                                model = shownManga.thumbnailUrl, contentDescription = target.title,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            target.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        shownManga?.author?.let {
                            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (progress != null && progress.fractionRead > 0f) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.progress_percent, (progress.fractionRead * 100).toInt()),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (!deepCheckDone) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.work_checking_sources),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            // ---- status + estimated reading time ABOVE the description (point 4) ----
            val status = shownManga?.status
            if (status != null && status != MangaStatus.UNKNOWN || chapters.isNotEmpty()) {
                item {
                    val isArabic = LocalConfiguration.current.locales[0].language == "ar"
                    val knownPages = downloads.records
                        .filter { it.workId == target.workId }
                        .map { it.pageCount }
                    val minutes = ReadingTimeEstimator.estimateMinutes(chapters.size, knownPages)
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (status != null && status != MangaStatus.UNKNOWN) {
                                Row {
                                    Text(
                                        stringResource(R.string.work_status) + ": ",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        stringResource(
                                            when (status) {
                                                MangaStatus.ONGOING -> R.string.work_status_ongoing
                                                MangaStatus.COMPLETED -> R.string.work_status_completed
                                                MangaStatus.HIATUS -> R.string.work_status_hiatus
                                                MangaStatus.CANCELLED -> R.string.work_status_cancelled
                                                MangaStatus.UNKNOWN -> R.string.work_status_unknown
                                            },
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            if (chapters.isNotEmpty() && minutes > 0) {
                                Spacer(Modifier.height(4.dp))
                                Row {
                                    Text(
                                        stringResource(R.string.work_reading_time) + ": ",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        if (isArabic) ReadingTimeEstimator.formatArabic(minutes)
                                        else ReadingTimeEstimator.formatEnglish(minutes),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            shownManga?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                item {
                    Text(
                        desc,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // ---- genres BELOW the description (point 4) ----
            val genres = shownManga?.genres?.filter { it.isNotBlank() }.orEmpty()
            if (genres.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.work_genres),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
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
                    Spacer(Modifier.height(8.dp))
                }
            }
            // ---- source selector (Auto + one chip per copy found) ----
            item {
                Text(
                    stringResource(R.string.work_source),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        SourceChip(
                            label = stringResource(R.string.work_source_auto),
                            selected = manualSource == null,
                            badge = false,
                            settings = settings,
                            onClick = { manualSource = null },
                        )
                    }
                    items(copies.values.sortedByDescending { it.chapterCount ?: -1 }, key = { it.sourceId }) { copy ->
                        SourceChip(
                            label = buildString {
                                append(copy.sourceName)
                                copy.chapterCount?.let { append(" • $it") }
                            },
                            selected = manualSource == copy.sourceId,
                            badge = copy.needsCaptcha || copy.challengeHit,
                            settings = settings,
                            onClick = {
                                if (copy.needsCaptcha || copy.challengeHit) {
                                    val source = container.sourceById(copy.sourceId)
                                    if (source != null) {
                                        onOpenCaptcha(CaptchaTarget(copy.sourceId, source.baseUrl))
                                    }
                                }
                                manualSource = copy.sourceId
                            },
                        )
                    }
                }
                if (manualSource != null) {
                    TextButton(
                        onClick = {
                            val id = manualSource!!
                            container.settingsStore.update { s ->
                                s.copy(perWorkSourceOverride = s.perWorkSourceOverride + (target.workId to id))
                            }
                            manualSource = null
                        },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) { Text(stringResource(R.string.work_pin_source)) }
                }
            }
            // ---- THE primary button (points 2 + B): start → morphs to continue ----
            if (selectedCopy != null && (firstChapter != null || hasProgress)) {
                item {
                    Button(
                        onClick = {
                            if (hasProgress) openReader(continueChapter!!, progress?.lastPageIndex ?: 0)
                            else if (firstChapter != null) openReader(firstChapter, 0)
                        },
                        enabled = if (hasProgress) true else firstChapter?.locked == false,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (hasProgress) {
                                stringResource(
                                    R.string.work_continue_numbered,
                                    formatChapterNumber(progress?.lastChapterNumber ?: continueChapter?.number),
                                )
                            } else {
                                stringResource(R.string.work_start)
                            },
                        )
                    }
                }
            }
            // ---- download-all card (point 3) ----
            if (selectedCopy != null && chapters.isNotEmpty()) {
                item {
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Button(
                                onClick = { enqueueChapters(chapters) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Download, null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.work_download_all_count, chapters.size))
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    enqueueChapters(
                                        chapters.filter { readByUrl[it.url]?.read != true },
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Download, null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.work_download_unread))
                            }
                            downloadMessage?.let { message ->
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            // ---- chapters entry → dedicated Chapters screen (point 5) ----
            item {
                GlassCard(
                    settings,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = selectedCopy != null && chapters.isNotEmpty()) {
                                val copy = selectedCopy ?: return@clickable
                                onOpenChapters(
                                    ChaptersTarget(
                                        workId = target.workId,
                                        workTitle = target.title,
                                        thumbnailUrl = target.thumbnailUrl,
                                        sourceId = copy.sourceId,
                                        chapters = chapters,
                                    ),
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                    ) {
                        Text(
                            stringResource(R.string.work_chapters),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (chaptersLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                chapters.size.toString(),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (chaptersError == "challenge" && selectedCopy != null) {
                item {
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.reader_challenge_msg),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                val source = container.sourceById(selectedCopy.sourceId)
                                if (source != null) onOpenCaptcha(CaptchaTarget(selectedCopy.sourceId, source.baseUrl))
                            }) { Text(stringResource(R.string.work_verify_source)) }
                        }
                    }
                }
            } else if (chaptersError != null) {
                item {
                    Text(
                        chaptersError!!,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            } else if (!chaptersLoading && chapters.isEmpty() && deepCheckDone) {
                item {
                    Text(
                        stringResource(R.string.work_no_chapters),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
    }

    if (listsDialog) {
        AddToListDialog(container, target.workId) { listsDialog = false }
    }
}

@Composable
private fun SourceChip(
    label: String,
    selected: Boolean,
    badge: Boolean,
    settings: AppSettings,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .glassSurface(settings, 20)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (badge) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Filled.Shield, stringResource(R.string.work_source_needs_captcha),
                    tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun AddToListDialog(container: AppContainer, workId: String, onDismiss: () -> Unit) {
    val entry = container.libraryStore.work(workId)
    var selected by remember { mutableStateOf(entry?.categoryIds ?: emptySet()) }
    val categories = remember { container.libraryStore.categories() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lists_add_to)) },
        text = {
            Column {
                if (categories.isEmpty()) {
                    Text(stringResource(R.string.empty_favourites))
                }
                categories.forEach { category ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            selected = if (selected.contains(category.id)) selected - category.id
                            else selected + category.id
                        },
                    ) {
                        Checkbox(checked = selected.contains(category.id), onCheckedChange = { checked ->
                            selected = if (checked) selected + category.id else selected - category.id
                        })
                        Text(category.name, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                container.libraryStore.setWorkCategories(workId, selected)
                container.flushLibrary()
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
