package com.ahmed.mangatower.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
 * «مكتبة المصادر» card (v2.0): ONE bulk «تحديث المصادر» action over every
 * bundled extension package at once — a single batch with a single overall
 * progress, never per-source prompts. Shown at the top of Settings →
 * Sources and in the Sources tab.
 */
@Composable
fun ExtensionUpdateCard(container: AppContainer, settings: AppSettings) {
    val state by container.extensionUpdateService.state.collectAsState()
    val scope = rememberCoroutineScope()
    val busy = state is ExtensionUpdateState.Checking || state is ExtensionUpdateState.Updating
    GlassCard(settings, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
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
                Spacer(Modifier.height(6.dp))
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
        }
    }
}
