package com.ahmed.mangareader.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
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
import com.ahmed.mangareader.R
import com.ahmed.mangareader.data.DownloadRecord
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.feed.FeedEvent
import com.ahmed.mangareader.library.LibraryEntry
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.ui.WorkTarget
import com.ahmed.mangareader.ui.components.GlassCard
import com.ahmed.mangareader.ui.components.TabTopBar
import com.ahmed.mangareader.ui.components.WorkCard
import com.ahmed.mangareader.ui.components.glassSurface
import kotlinx.coroutines.launch

private fun progressOf(container: AppContainer, workId: String): Float? =
    container.libraryStore.progress(workId)?.fractionRead?.takeIf { it > 0f }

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
        columns = GridCells.Fixed(3),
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
    val allFavourites = remember(favourites, refresh) {
        container.libraryStore.allWorks()
            .filter { favourites.favouritedAtByWork.containsKey(it.workId) }
            .sortedByDescending { favourites.favouritedAtByWork[it.workId] ?: 0L }
    }
    val shown = if (selectedCategory == null) allFavourites
    else allFavourites.filter { it.categoryIds.contains(selectedCategory) }

    Column(Modifier.fillMaxSize()) {
        TabTopBar(
            stringResource(R.string.tab_favourites), settings, onSearch, stringResource(R.string.search_hint),
            trailing = {
                IconButton(onClick = { manageOpen = true }) {
                    Icon(Icons.Filled.Edit, stringResource(R.string.lists_manage))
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
            onDismiss = { manageOpen = false; refresh++ },
            onChanged = { refresh++ },
            scope = scope,
        )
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
                        Text(category.name, modifier = Modifier.weight(1f))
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

// ---------------------------------------------------------------- Home (downloads)

@Composable
fun HomeScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
    onReadDownload: (DownloadRecord, Chapter) -> Unit,
) {
    val downloads by container.downloadsStore.state.collectAsState()
    val scope = rememberCoroutineScope()
    var expandedWork by remember { mutableStateOf<String?>(null) }

    val works = remember(downloads) {
        downloads.records.groupBy { it.workId }
            .map { (workId, records) -> workId to records.sortedByDescending { it.downloadedAtMillis } }
            .sortedByDescending { it.second.first().downloadedAtMillis }
    }
    val totalBytes = downloads.records.sumOf { it.sizeBytes }
    val deviceBytes = remember { container.downloadsRepository.deviceTotalBytes() }

    Column(Modifier.fillMaxSize()) {
        TabTopBar(stringResource(R.string.tab_home), settings, onSearch, stringResource(R.string.search_hint))
        GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.storage_usage_text, formatBytes(totalBytes), formatBytes(deviceBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { if (deviceBytes > 0) (totalBytes.toFloat() / deviceBytes).coerceIn(0f, 1f) else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (works.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.empty_home), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(works, key = { it.first }) { (workId, records) ->
                    val first = records.first()
                    WorkCard(
                        title = first.workTitle,
                        thumbnailUrl = first.thumbnailUrl,
                        progressFraction = progressOf(container, workId),
                        settings = settings,
                        subtitle = "${records.size} • ${formatBytes(records.sumOf { it.sizeBytes })}",
                        onClick = { expandedWork = if (expandedWork == workId) null else workId },
                    )
                }
            }
        }
    }

    expandedWork?.let { workId ->
        val records = works.firstOrNull { it.first == workId }?.second ?: emptyList()
        AlertDialog(
            onDismissRequest = { expandedWork = null },
            title = { Text(records.firstOrNull()?.workTitle ?: "") },
            text = {
                Column {
                    records.forEach { record ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            Text(record.chapterName, modifier = Modifier.weight(1f), maxLines = 2)
                            IconButton(onClick = {
                                expandedWork = null
                                onReadDownload(
                                    record,
                                    Chapter(url = record.chapterUrl, name = record.chapterName),
                                )
                            }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.read)) }
                            IconButton(onClick = {
                                scope.launch { container.downloadsRepository.deleteDownload(record) }
                            }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expandedWork = null }) { Text(stringResource(R.string.done)) }
            },
        )
    }
}

// ---------------------------------------------------------------- History

@Composable
fun HistoryScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
) {
    val history = remember { container.libraryStore.history() }
    val targets = remember(history) {
        history.mapNotNull { progress ->
            val entry = container.libraryStore.work(progress.workId) ?: return@mapNotNull null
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
        TabTopBar(stringResource(R.string.tab_history), settings, onSearch, stringResource(R.string.search_hint))
        WorkGrid(targets, container, settings, onOpenWork, stringResource(R.string.empty_history))
    }
}

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024L * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
    else -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
}
