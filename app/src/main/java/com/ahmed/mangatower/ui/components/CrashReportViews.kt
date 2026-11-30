package com.ahmed.mangatower.ui.components

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.settings.AppSettings

/**
 * v1.3.1 diagnostic build: presentation for the built-in crash report —
 * the startup dialog ("an error occurred last time") and the permanent
 * Settings → About block share the same scrollable, selectable, monospace
 * report body and the copy/share actions.
 */

@Composable
private fun CrashReportBody(report: String, modifier: Modifier = Modifier) {
    SelectionContainer {
        Text(
            text = report,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
        )
    }
}

@Composable
private fun shareReport(report: String): () -> Unit {
    val context = LocalContext.current
    return {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, report)
            }
            context.startActivity(Intent.createChooser(intent, null))
        }
    }
}

@Composable
fun CrashReportDialog(report: String, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val share = shareReport(report)
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.crash_dialog_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.crash_dialog_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                CrashReportBody(report, Modifier.fillMaxWidth())
                if (copied) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.crash_copied),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(report))
                    copied = true
                }) { Text(stringResource(R.string.crash_copy)) }
                TextButton(onClick = share) { Text(stringResource(R.string.crash_share)) }
                TextButton(onClick = onClose) { Text(stringResource(R.string.crash_close)) }
            }
        },
    )
}

/** Settings → About block: view the stored report, copy/share it, or delete it. */
@Composable
fun CrashReportBlock(settings: AppSettings, report: String, onDelete: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val share = shareReport(report)
    var copied by remember { mutableStateOf(false) }
    GlassCard(settings, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.crash_report_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            CrashReportBody(report, Modifier.fillMaxWidth())
            if (copied) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.crash_copied),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row {
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(report))
                    copied = true
                }) { Text(stringResource(R.string.crash_copy)) }
                Spacer(Modifier.padding(horizontal = 4.dp))
                OutlinedButton(onClick = share) { Text(stringResource(R.string.crash_share)) }
                Spacer(Modifier.padding(horizontal = 4.dp))
                OutlinedButton(onClick = onDelete) { Text(stringResource(R.string.crash_report_delete)) }
            }
        }
    }
}
