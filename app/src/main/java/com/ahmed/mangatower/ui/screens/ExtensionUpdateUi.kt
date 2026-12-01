package com.ahmed.mangatower.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.ext.ExtensionUpdateState
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.components.GlassCard
import kotlinx.coroutines.launch

/**
 * «مكتبة المصادر» card (v2.0, diagnostics v2.1): ONE bulk «تحديث المصادر»
 * action over every bundled extension package at once — a single batch
 * with a single overall progress, never per-source prompts. Shown at the
 * top of Settings → Sources and in the Sources tab.
 *
 * v2.1: the card's FIRST status line is always the real load state from
 * the manager's persisted load report («تم تحميل X من Y مصدرًا») — the
 * update state («المصادر محدثة»…) is only ever a second line, so a load
 * shortfall can never hide behind an up-to-date claim again (the v2.0.0
 * device failure: zero packages loaded, card said "up to date").
 * Tapping the card opens [ExtensionLoadDetailsSheet] with every failed
 * package and its reason in plain text.
 */
@Composable
fun ExtensionUpdateCard(container: AppContainer, settings: AppSettings) {
    val state by container.extensionUpdateService.state.collectAsState()
    val report by container.extensionManager.loadReport.collectAsState()
    val scope = rememberCoroutineScope()
    var detailsOpen by remember { mutableStateOf(false) }
    val busy = state is ExtensionUpdateState.Checking || state is ExtensionUpdateState.Updating
    GlassCard(
        settings,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clickable(enabled = report != null) { detailsOpen = true },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.ext_library_title),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        stringResource(R.string.ext_additional_sources),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            val available = container.extensionUpdateService.check()
                            if (available > 0) container.extensionUpdateService.updateAll()
                        }
                    },
                ) { Text(stringResource(R.string.ext_update_action)) }
            }
            // Line 1 — the load truth, always first, always from the report.
            Spacer(Modifier.height(6.dp))
            val currentReport = report
            if (currentReport == null) {
                Text(
                    stringResource(R.string.ext_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    stringResource(
                        R.string.ext_loaded_count,
                        currentReport.loadedSources, currentReport.totalSources,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (currentReport.failures.isNotEmpty()) {
                    Text(
                        stringResource(R.string.ext_load_failed_count, currentReport.failures.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            // Line 2 — the bulk-update state (never a substitute for line 1).
            val status: String? = when (val s = state) {
                ExtensionUpdateState.Idle ->
                    if (settings.extensionUpdatesAvailable > 0) {
                        stringResource(R.string.ext_updates_available, settings.extensionUpdatesAvailable)
                    } else {
                        null
                    }
                ExtensionUpdateState.Checking -> stringResource(R.string.ext_checking)
                is ExtensionUpdateState.Available -> stringResource(R.string.ext_updates_available, s.count)
                ExtensionUpdateState.UpToDate -> stringResource(R.string.ext_up_to_date)
                is ExtensionUpdateState.Updating -> stringResource(R.string.ext_updating, s.done, s.total)
                is ExtensionUpdateState.Finished -> buildString {
                    if (s.updated > 0) append(stringResource(R.string.ext_update_done, s.updated))
                    if (s.failed > 0) {
                        if (isNotEmpty()) append(" · ")
                        append(stringResource(R.string.ext_update_failed_some, s.failed))
                    }
                    if (s.updated == 0 && s.failed == 0) append(stringResource(R.string.ext_up_to_date))
                }
                is ExtensionUpdateState.Failed -> stringResource(R.string.ext_update_check_failed)
            }
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state is ExtensionUpdateState.Updating) {
                val s = state as ExtensionUpdateState.Updating
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (currentReport != null) {
                TextButton(onClick = { detailsOpen = true }) {
                    Text(stringResource(R.string.ext_load_details_action))
                }
            }
        }
    }
    if (detailsOpen) {
        ExtensionLoadDetailsSheet(container) { detailsOpen = false }
    }
}

/**
 * Load diagnostics sheet (v2.1): the loaded count, then every failed
 * package with its failure class and message in plain text — readable
 * and screenshot-able, instead of a hidden log file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionLoadDetailsSheet(container: AppContainer, onDismiss: () -> Unit) {
    val report by container.extensionManager.loadReport.collectAsState()
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text(
                stringResource(R.string.ext_load_details_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            val currentReport = report
            if (currentReport == null) {
                Text(
                    stringResource(R.string.ext_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    stringResource(
                        R.string.ext_loaded_count,
                        currentReport.loadedSources, currentReport.totalSources,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                if (currentReport.failures.isEmpty()) {
                    Text(
                        stringResource(R.string.ext_load_all_ok),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        stringResource(R.string.ext_load_failed_heading),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(currentReport.failures, key = { it.packageName }) { failure ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(
                                    failure.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    buildString {
                                        append(failure.errorClass ?: "Error")
                                        failure.errorMessage?.takeIf { it.isNotBlank() }?.let {
                                            append(": ")
                                            append(it)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
