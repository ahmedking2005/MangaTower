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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.data.DownloadRecord
import com.ahmed.mangatower.data.ImportSkip
import com.ahmed.mangatower.data.ImportSkipReason
import com.ahmed.mangatower.data.ImportSummary
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.feed.FeedEvent
import com.ahmed.mangatower.library.LibraryEntry
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.WorkTarget
import com.ahmed.mangatower.ui.components.GlassCard
import com.ahmed.mangatower.ui.components.TabTopBar
import com.ahmed.mangatower.ui.components.WorkCard
import com.ahmed.mangatower.ui.components.glassSurface
import kotlinx.coroutines.launch

private fun progressOf(container: AppContainer, workId: String): Float? =
    container.libraryStore.progress(workId)?.fractionRead?.takeIf { it > 0f }

/** Library ordering (v1.1 pro addition) shared by Favourites and History. */
private fun sortEntries(
    container: AppContainer,
    entries: List<LibraryEntry>,
    sort: com.ahmed.mangatower.settings.LibrarySort,
    favouritedAt: Map<String, Long> = emptyMap(),
): List<LibraryEntry> = when (sort) {
    com.ahmed.mangatower.settings.LibrarySort.NEWEST_ADDED ->
        entries.sortedByDescending { favouritedAt[it.workId] ?: it.addedAtMillis }
    com.ahmed.mangatower.settings.LibrarySort.RECENTLY_READ ->
        entries.sortedByDescending { it.lastReadAtMillis ?: 0L }
    com.ahmed.mangatower.settings.LibrarySort.TITLE ->
        entries.sortedBy { it.title.lowercase() }
    com.ahmed.mangatower.settings.LibrarySort.PROGRESS ->
        entries.sortedByDescending { progressOf(container, it.workId) ?: 0f }
}

@Composable
fun WorkGrid(
    works: List<WorkTarget>,
    container: AppContainer,
    settings: AppSettings,
    onOpenWork: (WorkTarget) -> Unit,
    emptyText: String,
) {
    if (works.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(settings.gridColumns),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(works, key = { it.workId + (it.sourceId ?: "") }) { target ->
            WorkCard(
                title = target.title,
                thumbnailUrl = target.thumbnailUrl,
                progressFraction = progressOf(container, target.workId),
                settings = settings,
                newChapters = container.libraryStore.work(target.workId)
                    ?.let { com.ahmed.mangatower.library.WorkUpdates.newChaptersBadge(it) } ?: 0,
                onClick = { onOpenWork(target) },
            )
        }
    }
}

// ---------------------------------------------------------------- Latest

@Composable
fun LatestScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
) {
    val items = remember { mutableStateListOf<WorkTarget>() }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(settings.sourceEnabled, settings.preferredSourceId) {
        items.clear()
        loading = true
        container.latestFeed().latest().collect { event ->
            when (event) {
                is FeedEvent.Snapshot -> {
                    loading = false
                    val fresh = event.works.map { work ->
                        WorkTarget(
                            workId = work.workId,
                            title = work.title,
                            thumbnailUrl = work.preferred.manga.thumbnailUrl,
                            sourceId = work.preferred.manga.sourceId,
                            workUrl = work.preferred.manga.url,
                        )
                    }
                    items.clear()
                    items.addAll(fresh)
                }
                is FeedEvent.SourceFailed, is FeedEvent.Complete -> Unit
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TabTopBar(stringResource(R.string.tab_latest), settings, onSearch, stringResource(R.string.search_hint))
        if (loading && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            WorkGrid(items, container, settings, onOpenWork, stringResource(R.string.empty_latest))
        }
    }
}

// ---------------------------------------------------------------- Favourites

@Composable
fun FavouritesScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
) {
    val favourites by container.favouritesStore.state.collectAsState()
    val scope = rememberCoroutineScope()
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var manageOpen by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }

    val categories = remember(refresh) { container.libraryStore.categories() }
    val allFavourites = remember(favourites, refresh, settings.librarySort) {
        sortEntries(
            container,
            container.libraryStore.allWorks()
                .filter { favourites.favouritedAtByWork.containsKey(it.workId) },
            settings.librarySort,
            favourites.favouritedAtByWork,
        )
    }
    val shown = if (selectedCategory == null) allFavourites
    else allFavourites.filter { it.categoryIds.contains(selectedCategory) }

    Column(Modifier.fillMaxSize()) {
        TabTopBar(
            stringResource(R.string.tab_favourites), settings, onSearch, stringResource(R.string.search_hint),
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SortMenu(container, settings)
                    IconButton(onClick = { manageOpen = true }) {
                        Icon(Icons.Filled.Edit, stringResource(R.string.lists_manage))
                    }
                }
            },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                CategoryChip(
                    label = stringResource(R.string.lists_all),
                    selected = selectedCategory == null,
                    settings = settings,
                    onClick = { selectedCategory = null },
                )
            }
            items(categories, key = { it.id }) { category ->
                CategoryChip(
                    label = category.name,
                    selected = selectedCategory == category.id,
                    settings = settings,
                    onClick = { selectedCategory = category.id },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        WorkGrid(
            works = shown.map { entry ->
                WorkTarget(
                    workId = entry.workId,
                    title = entry.title,
                    thumbnailUrl = entry.thumbnailUrl,
                    sourceId = entry.preferredBinding?.sourceId,
                    workUrl = entry.preferredBinding?.mangaUrl,
                )
            },
            container = container, settings = settings, onOpenWork = onOpenWork,
            emptyText = stringResource(R.string.empty_favourites),
        )
    }

    if (manageOpen) {
        ManageListsDialog(
            container = container,
            settings = settings,
            onDismiss = { manageOpen = false; refresh++ },
            onChanged = { refresh++ },
            scope = scope,
        )
    }
}

/** Sort picker shared by Favourites and History (v1.1 pro addition). */
@Composable
private fun SortMenu(container: AppContainer, settings: AppSettings) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Filled.SwapVert, stringResource(R.string.sort_by),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            com.ahmed.mangatower.settings.LibrarySort.entries.forEach { sort ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                when (sort) {
                                    com.ahmed.mangatower.settings.LibrarySort.NEWEST_ADDED -> R.string.sort_newest_added
                                    com.ahmed.mangatower.settings.LibrarySort.RECENTLY_READ -> R.string.sort_recently_read
                                    com.ahmed.mangatower.settings.LibrarySort.TITLE -> R.string.sort_title
                                    com.ahmed.mangatower.settings.LibrarySort.PROGRESS -> R.string.sort_progress
                                },
                            ),
                            fontWeight = if (settings.librarySort == sort) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        container.settingsStore.update { it.copy(librarySort = sort) }
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, settings: AppSettings, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .glassSurface(settings, 20)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ManageListsDialog(
    container: AppContainer,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    var categories by remember { mutableStateOf(container.libraryStore.categories()) }
    var newName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lists_manage)) },
        text = {
            Column {
                categories.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(category.name)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    stringResource(R.string.list_auto_download),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                com.ahmed.mangatower.ui.components.IosSwitch(
                                    checked = category.autoDownloadNew,
                                    onCheckedChange = { on ->
                                        container.libraryStore.setCategoryAutoDownload(category.id, on)
                                        container.flushLibrary()
                                        categories = container.libraryStore.categories()
                                        onChanged()
                                    },
                                    settings = settings,
                                )
                            }
                        }
                        IconButton(onClick = { renameTarget = category.id to category.name }) {
                            Icon(Icons.Filled.Edit, stringResource(R.string.rename))
                        }
                        IconButton(onClick = {
                            container.libraryStore.deleteCategory(category.id)
                            container.flushLibrary()
                            categories = container.libraryStore.categories()
                            onChanged()
                        }) {
                            Icon(Icons.Filled.Delete, stringResource(R.string.delete))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(stringResource(R.string.lists_new)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = newName.isNotBlank(),
                        onClick = {
                            scope.launch {
                                container.libraryStore.createCategory(newName.trim())
                                container.flushLibrary()
                                categories = container.libraryStore.categories()
                                newName = ""
                                onChanged()
                            }
                        },
                    ) { Icon(Icons.Filled.Add, stringResource(R.string.create)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )

    renameTarget?.let { (id, oldName) ->
        var text by remember(id) { mutableStateOf(oldName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(text, { text = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) {
                        container.libraryStore.renameCategory(id, text.trim())
                        container.flushLibrary()
                        categories = container.libraryStore.categories()
                        onChanged()
                    }
                    renameTarget = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

// ---------------------------------------------------------------- Downloads (was Home)

@Composable
fun HomeScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenDownloadedWork: (String) -> Unit,
) {
    val downloads by container.downloadsStore.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()

    val works = remember(downloads) {
        downloads.records.groupBy { it.workId }
            .map { (workId, records) -> workId to records.sortedByDescending { it.downloadedAtMillis } }
            .sortedByDescending { it.second.first().downloadedAtMillis }
    }
    val totalBytes = downloads.records.sumOf { it.sizeBytes }
    val deviceBytes = remember { container.downloadsRepository.deviceTotalBytes() }
    val availableBytes = remember { container.downloadsRepository.deviceAvailableBytes() }

    // ---- local import (v1.4.0): comic archives or a folder of chapters.
    var importDialogOpen by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importSummary by remember { mutableStateOf<ImportSummary?>(null) }

    val archivePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            importing = true
            scope.launch {
                importSummary = runCatching {
                    container.importRepository.importArchives(settings, uris)
                }.getOrElse {
                    ImportSummary(skips = uris.map { ImportSkip("", ImportSkipReason.READ_FAILED) })
                }
                importing = false
            }
        }
    }
    val folderPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            importing = true
            scope.launch {
                importSummary = runCatching {
                    container.importRepository.importFolder(settings, uri)
                }.getOrElse {
                    ImportSummary(skips = listOf(ImportSkip("", ImportSkipReason.READ_FAILED)))
                }
                importing = false
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TabTopBar(
            stringResource(R.string.tab_home), settings, onSearch, stringResource(R.string.search_hint),
            trailing = {
                IconButton(onClick = { importDialogOpen = true }) {
                    Icon(
                        Icons.Filled.FileUpload, stringResource(R.string.import_title),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        )
        com.ahmed.mangatower.ui.components.DownloadsQueueCard(
            container = container,
            settings = settings,
            workId = null,
            showControls = true,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        // Storage bar (v1.4.0): states the FREE space explicitly; the ✕
        // hides it permanently (persisted) until re-enabled in Settings.
        if (!settings.storageBarHidden) {
            GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.storage_available_text, formatBytes(availableBytes)),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = {
                            container.settingsStore.update { it.copy(storageBarHidden = true) }
                        }) {
                            Icon(
                                Icons.Filled.Close, stringResource(R.string.storage_bar_hide),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.storage_usage_text, formatBytes(totalBytes), formatBytes(deviceBytes)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { if (deviceBytes > 0) (totalBytes.toFloat() / deviceBytes).coerceIn(0f, 1f) else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (works.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.empty_home), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            // v1.3.0: one RICH glass card per downloaded work (cover, counts,
            // size, overall progress, next/last chapter) — tapping opens the
            // full offline details screen; the old play/delete dialog is gone.
            androidx.compose.foundation.lazy.LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(works, key = { it.first }) { (workId, records) ->
                    DownloadedWorkCard(
                        container = container,
                        settings = settings,
                        workId = workId,
                        records = records,
                        onClick = { onOpenDownloadedWork(workId) },
                    )
                }
            }
        }
    }

    if (importDialogOpen) {
        ImportChoiceDialog(
            onDismiss = { importDialogOpen = false },
            onPickArchives = {
                importDialogOpen = false
                archivePicker.launch(arrayOf("*/*"))
            },
            onPickFolder = {
                importDialogOpen = false
                folderPicker.launch(null)
            },
        )
    }
    if (importing) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.import_title)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(14.dp))
                    Text(stringResource(R.string.import_running))
                }
            },
            confirmButton = {},
        )
    }
    importSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { importSummary = null },
            title = { Text(stringResource(R.string.import_result_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.import_result_counts,
                            summary.importedWorks, summary.importedChapters,
                        ),
                    )
                    if (summary.skips.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.import_skipped_header, summary.skips.size),
                            fontWeight = FontWeight.SemiBold,
                        )
                        summary.skips.take(8).forEach { skip ->
                            Text(
                                (skip.name.ifBlank { "—" }) + " — " + stringResource(
                                    when (skip.reason) {
                                        ImportSkipReason.NOT_ARCHIVE -> R.string.import_skip_not_archive
                                        ImportSkipReason.EMPTY_ARCHIVE -> R.string.import_skip_empty
                                        ImportSkipReason.READ_FAILED -> R.string.import_skip_failed
                                        ImportSkipReason.DUPLICATE -> R.string.import_skip_duplicate
                                        ImportSkipReason.FOLDER_EMPTY -> R.string.import_skip_folder_empty
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { importSummary = null }) { Text(stringResource(R.string.done)) }
            },
        )
    }
}

/** The two-mode import chooser, mirroring Ahmed's reference dialog:
 *  comic archives (files) or a folder whose subfolders/archives are the
 *  chapters of one work. */
@Composable
private fun ImportChoiceDialog(
    onDismiss: () -> Unit,
    onPickArchives: () -> Unit,
    onPickFolder: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.import_title)) },
        text = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onPickArchives)
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                ) {
                    Icon(Icons.Filled.Description, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(stringResource(R.string.import_archive), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.import_archive_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onPickFolder)
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                ) {
                    Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(stringResource(R.string.import_folder), fontWeight = FontWeight.SemiBold)
                        Text(
                            stringResource(R.string.import_folder_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Rich downloaded-work card for the Home tab (v1.3.0). All numbers come
 *  from the same backend summary the details screen uses. */
@Composable
private fun DownloadedWorkCard(
    container: AppContainer,
    settings: AppSettings,
    workId: String,
    records: List<DownloadRecord>,
    onClick: () -> Unit,
) {
    val entry = container.libraryStore.work(workId)
    val progress = container.libraryStore.progress(workId)
    val chapters = effectiveStoredChapters(container, workId, records)
    val summary = com.ahmed.mangatower.library.DownloadedWorkSummaryCalculator.compute(
        chapters = chapters,
        downloads = records.map {
            com.ahmed.mangatower.library.DownloadedChapterStat(it.chapterUrl, it.sizeBytes, it.pageCount)
        },
        progress = progress,
        knownTotalChapters = entry?.latestChapterCount ?: entry?.preferredBinding?.chapterCount,
    )
    val first = records.first()
    val title = entry?.title ?: first.workTitle
    val cover = entry?.thumbnailUrl ?: first.thumbnailUrl

    GlassCard(settings, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 62.dp, height = 88.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f)),
            ) {
                if (cover != null) {
                    coil3.compose.AsyncImage(
                        model = cover, contentDescription = title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    stringResource(
                        R.string.home_work_meta,
                        summary.downloadedCount, formatBytes(summary.totalSizeBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (summary.progressFraction > 0f) {
                    Spacer(Modifier.height(7.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = { summary.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${(summary.progressFraction * 100).toInt()}%",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                val next = summary.nextUnreadChapter
                val last = summary.lastReadChapter
                val chapterLine = when {
                    next != null -> stringResource(
                        R.string.home_next_chapter, chapterLabel(next),
                    )
                    last != null -> stringResource(
                        R.string.home_last_read, chapterLabel(last),
                    )
                    else -> null
                }
                if (chapterLine != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        chapterLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Chapter 126" (localized) for a numbered chapter, else its name. */
@Composable
private fun chapterLabel(chapter: com.ahmed.mangatower.library.StoredChapter): String =
    chapter.number?.let {
        stringResource(
            R.string.continue_card_chapter,
            com.ahmed.mangatower.ui.components.formatChapterNumber(it),
        )
    } ?: chapter.name

// ---------------------------------------------------------------- History

@Composable
fun HistoryScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
) {
    val history = remember { container.libraryStore.history() }
    val targets = remember(history, settings.librarySort) {
        val entries = history.mapNotNull { container.libraryStore.work(it.workId) }
        sortEntries(container, entries, settings.librarySort).map { entry ->
            WorkTarget(
                workId = entry.workId,
                title = entry.title,
                thumbnailUrl = entry.thumbnailUrl,
                sourceId = entry.preferredBinding?.sourceId,
                workUrl = entry.preferredBinding?.mangaUrl,
            )
        }
    }
    Column(Modifier.fillMaxSize()) {
        TabTopBar(
            stringResource(R.string.tab_history), settings, onSearch, stringResource(R.string.search_hint),
            trailing = { SortMenu(container, settings) },
        )
        WorkGrid(targets, container, settings, onOpenWork, stringResource(R.string.empty_history))
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
