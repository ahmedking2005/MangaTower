package com.ahmed.mangareader.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahmed.mangareader.R
import com.ahmed.mangareader.data.QueueState
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.settings.AppSettings

/**
 * Active-downloads card (v1.1): shown at the top of the Work page, the
 * Chapters screen and the Home (downloads) tab. [workId] filters to one
 * work; null shows every queued chapter. Renders nothing when the queue
 * is empty.
 */
@Composable
fun DownloadsQueueCard(
    container: AppContainer,
    settings: AppSettings,
    workId: String?,
    showControls: Boolean,
    modifier: Modifier = Modifier,
) {
    val queue by container.downloadsRepository.queue.collectAsState()
    val items = if (workId == null) queue else queue.filter { it.workId == workId }
    if (items.isEmpty()) return
    val anyActive = items.any {
        it.state == QueueState.QUEUED || it.state == QueueState.DOWNLOADING ||
            it.state == QueueState.WAITING_NETWORK
    }
    val anyPaused = items.any { it.state == QueueState.PAUSED || it.state == QueueState.FAILED }

    GlassCard(settings, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.downloads_active),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (showControls) {
                    if (anyActive) {
                        TextButton(onClick = { container.downloadsRepository.pauseAll() }) {
                            Text(stringResource(R.string.downloads_pause_all))
                        }
                    }
                    if (anyPaused) {
                        TextButton(onClick = { container.downloadsRepository.resumeAll() }) {
                            Text(stringResource(R.string.downloads_resume_all))
                        }
                    }
                }
            }
            items.take(4).forEach { item ->
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.chapter.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when (item.state) {
                            QueueState.DOWNLOADING ->
                                if (item.pagesTotal > 0) "${item.pagesDone}/${item.pagesTotal}"
                                else stringResource(R.string.loading)
                            QueueState.QUEUED -> stringResource(R.string.downloads_state_queued)
                            QueueState.PAUSED -> stringResource(R.string.downloads_state_paused)
                            QueueState.WAITING_NETWORK -> stringResource(R.string.downloads_waiting_wifi)
                            QueueState.FAILED -> stringResource(R.string.downloads_state_failed)
                            QueueState.COMPLETED -> stringResource(R.string.work_downloaded)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.state == QueueState.FAILED) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (item.state == QueueState.DOWNLOADING && item.pagesTotal > 0) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { item.pagesDone.toFloat() / item.pagesTotal },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (items.size > 4) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "+${items.size - 4}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
