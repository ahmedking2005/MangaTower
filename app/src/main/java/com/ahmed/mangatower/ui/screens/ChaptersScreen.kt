package com.ahmed.mangatower.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.data.QueueState
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.ChaptersTarget
import com.ahmed.mangatower.ui.ReaderTarget
import com.ahmed.mangatower.ui.components.DownloadsQueueCard
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.GlowBackground
import com.ahmed.mangatower.ui.components.formatChapterNumber
import com.ahmed.mangatower.ui.components.glassSurface

/**
 * Dedicated chapters screen (Ahmed's point 5): search, ascending/descending
 * sort, read/unread markers, per-chapter download buttons with live states,
 * and the active download queue pinned at the top. Chapters arrive in the
 * source's order (newest first); the reader navigation expects that order.
 */
@Composable
fun ChaptersScreen(
    container: AppContainer,
    settings: AppSettings,
    target: ChaptersTarget,
    onBack: () -> Unit,
    onOpenReader: (ReaderTarget) -> Unit,
) {
    val downloadsState by container.downloadsStore.state.collectAsState()
    val queue by container.downloadsRepository.queue.collectAsState()
    var query by remember { mutableStateOf("") }
    var ascending by remember { mutableStateOf(false) }

    // Rebuilt whenever downloads/queue change so markers stay live.
    val stored = remember(downloadsState, queue) {
        container.libraryStore.chapters(target.workId).associateBy { it.url }
    }
    val recordByUrl = downloadsState.records
        .filter { it.workId == target.workId }.associateBy { it.chapterUrl }
    val queueByUrl = queue.associateBy { it.chapter.url }

    val visible = remember(target.chapters, query, ascending) {
        val filtered = if (query.isBlank()) target.chapters else target.chapters.filter {
            it.name.contains(query, ignoreCase = true) ||
                (it.number?.let { n -> formatChapterNumber(n).contains(query) } == true)
        }
        if (ascending) filtered.sortedWith(compareBy { it.number ?: Float.MAX_VALUE }) else filtered
    }

    // v1.3.0 polish: the "current" chapter — where reading resumes. The
    // saved progress chapter when it is in this list, else the
    // lowest-numbered unread chapter. It gets the play marker + emphasis,
    // like the reference Ahmed sent.
    val progress = container.libraryStore.progress(target.workId)
    val currentUrl = remember(target.chapters, stored, progress) {
        progress?.lastChapterUrl?.takeIf { url -> target.chapters.any { it.url == url } }
            ?: target.chapters
                .filter { stored[it.url]?.read != true }
                .minByOrNull { it.number ?: Float.MAX_VALUE }
                ?.url
    }
    val accent = com.ahmed.mangatower.ui.theme.accentColor(
        settings.themeColor,
        settings.themeMode == com.ahmed.mangatower.settings.ThemeMode.DARK,
    )

    fun enqueueSingle(chapter: Chapter) {
        container.downloadsRepository.enqueue(
            settings = settings,
            workId = target.workId,
            workTitle = target.workTitle,
            thumbnailUrl = target.thumbnailUrl,
            sourceId = target.sourceId,
            chapters = listOf(chapter),
        )
    }

    // Standing design order: the glow-orb glass background on EVERY screen.
    GlowBackground(settings) {
    Box(
        modifier = Modifier.fillMaxSize()
            .statusBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack)
                Spacer(Modifier.width(10.dp))
                Text(
                    target.workTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButtonSort(
                    ascending = ascending,
                    onClick = { ascending = !ascending },
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text(stringResource(R.string.chapters_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
            DownloadsQueueCard(
                container = container,
                settings = settings,
                workId = target.workId,
                showControls = true,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(4.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visible, key = { it.url }) { chapter ->
                    val storedChapter = stored[chapter.url]
                    val isRead = storedChapter?.read == true
                    val fraction = storedChapter?.lastPageFraction ?: 0f
                    val record = recordByUrl[chapter.url]
                    val queueItem = queueByUrl[chapter.url]
                    val isCurrent = chapter.url == currentUrl
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .glassSurface(settings, 16)
                            .then(
                                if (isCurrent) {
                                    Modifier.border(
                                        1.dp, accent.copy(alpha = 0.45f),
                                        RoundedCornerShape(16.dp),
                                    )
                                } else Modifier,
                            )
                            .clickable(enabled = !chapter.locked) {
                                onOpenReader(
                                    ReaderTarget(
                                        workId = target.workId,
                                        workTitle = target.workTitle,
                                        sourceId = target.sourceId,
                                        chapter = chapter,
                                        chapters = target.chapters,
                                        // v1.4.0: hand the reader this
                                        // chapter's download record when one
                                        // exists (offline reading).
                                        download = record,
                                    ),
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isCurrent) {
                                        Icon(
                                            Icons.Filled.PlayArrow,
                                            stringResource(R.string.chapter_current),
                                            tint = accent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        chapter.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (isRead) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = when {
                                            isCurrent -> FontWeight.Bold
                                            isRead -> FontWeight.Normal
                                            else -> FontWeight.SemiBold
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (chapter.number != null) {
                                        Text(
                                            "#${formatChapterNumber(chapter.number)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    if (isRead) {
                                        Icon(
                                            Icons.Filled.Check, null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            stringResource(R.string.chapter_read),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    } else if (fraction > 0f) {
                                        Text(
                                            stringResource(R.string.progress_percent, (fraction * 100).toInt()),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    } else {
                                        Text(
                                            stringResource(R.string.chapter_unread),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (record != null) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            stringResource(R.string.work_downloaded),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            when {
                                chapter.locked -> Icon(
                                    Icons.Filled.Lock, null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                record != null -> Icon(
                                    Icons.Filled.Check, null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                queueItem != null -> when (queueItem.state) {
                                    QueueState.DOWNLOADING -> Box(
                                        modifier = Modifier.size(40.dp).clickable {
                                            container.downloadsRepository.togglePauseItem(queueItem.id)
                                        },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            progress = { if (queueItem.pagesTotal > 0) (queueItem.pagesDone.toFloat() / queueItem.pagesTotal).coerceIn(0f, 1f) else 0f },
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 3.dp,
                                        )
                                        Icon(Icons.Filled.Pause, null, modifier = Modifier.size(14.dp))
                                    }
                                    QueueState.QUEUED, QueueState.WAITING_NETWORK -> IconButton(
                                        onClick = { container.downloadsRepository.togglePauseItem(queueItem.id) },
                                    ) {
                                        Icon(Icons.Filled.Pause, stringResource(R.string.downloads_pause_all))
                                    }
                                    QueueState.PAUSED, QueueState.FAILED -> IconButton(
                                        onClick = { container.downloadsRepository.togglePauseItem(queueItem.id) },
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, stringResource(R.string.downloads_resume_all))
                                    }
                                    QueueState.COMPLETED -> Icon(
                                        Icons.Filled.Check, null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                else -> IconButton(onClick = { enqueueSingle(chapter) }) {
                                    Icon(Icons.Filled.Download, stringResource(R.string.chapter_download))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun TextButtonSort(ascending: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(
            Icons.Filled.SwapVert, null,
            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            stringResource(if (ascending) R.string.chapters_sort_asc else R.string.chapters_sort_desc),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
