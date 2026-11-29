package com.ahmed.mangareader.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahmed.mangareader.R
import com.ahmed.mangareader.data.APP_DOWNLOADS_FOLDER
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.settings.AutoBackupInterval
import com.ahmed.mangareader.settings.LanguageSetting
import com.ahmed.mangareader.settings.OrientationPolicy
import com.ahmed.mangareader.settings.ReadingMode
import com.ahmed.mangareader.settings.StartPage
import com.ahmed.mangareader.settings.StorageLayout
import com.ahmed.mangareader.settings.ThemeColor
import com.ahmed.mangareader.settings.ThemeMode
import com.ahmed.mangareader.settings.VolumeKeyPaging
import com.ahmed.mangareader.ui.components.GlassCard
import com.ahmed.mangareader.ui.components.GlassIconButton
import com.ahmed.mangareader.ui.components.IosSwitch
import com.ahmed.mangareader.ui.components.SegmentedControl
import com.ahmed.mangareader.ui.theme.accentColor
import kotlinx.coroutines.launch
import java.util.Locale

enum class SettingsSection {
    READING, VOLUME, ORIENTATION, APPEARANCE, LANGUAGE, START_PAGE, STORAGE, BACKUP, SOURCES,
}

// ------------------------------------------------------------------ hub

@Composable
fun SettingsHubScreen(settings: AppSettings, onOpenSection: (SettingsSection) -> Unit) {
    val rows: List<Triple<SettingsSection, ImageVector, String>> = listOf(
        Triple(SettingsSection.READING, Icons.Filled.MenuBook, stringResource(R.string.reading_mode)),
        Triple(SettingsSection.VOLUME, Icons.Filled.VolumeUp, stringResource(R.string.volume_keys)),
        Triple(SettingsSection.ORIENTATION, Icons.Filled.ScreenRotation, stringResource(R.string.orientation)),
        Triple(SettingsSection.APPEARANCE, Icons.Filled.Palette, stringResource(R.string.settings_appearance)),
        Triple(SettingsSection.LANGUAGE, Icons.Filled.Language, stringResource(R.string.settings_language)),
        Triple(SettingsSection.START_PAGE, Icons.Filled.Home, stringResource(R.string.settings_start_page)),
        Triple(SettingsSection.STORAGE, Icons.Filled.Storage, stringResource(R.string.settings_storage)),
        Triple(SettingsSection.BACKUP, Icons.Filled.Backup, stringResource(R.string.settings_backup)),
        Triple(SettingsSection.SOURCES, Icons.Filled.Source, stringResource(R.string.settings_sources)),
    )
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            items(rows, key = { it.first }) { (section, icon, label) ->
                GlassCard(settings, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenSection(section) }
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                    ) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(14.dp))
                        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ section shell

@Composable
private fun SectionShell(
    title: String,
    settings: AppSettings,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack)
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit, subtitle: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SettingsSectionScreen(
    container: AppContainer,
    settings: AppSettings,
    section: SettingsSection,
    onBack: () -> Unit,
) {
    val update: ((AppSettings) -> AppSettings) -> Unit = { container.settingsStore.update(it) }
    when (section) {
        SettingsSection.READING -> SectionShell(stringResource(R.string.reading_mode), settings, onBack) {
            ReadingMode.entries.forEach { mode ->
                RadioRow(
                    label = stringResource(
                        when (mode) {
                            ReadingMode.RTL -> R.string.reading_mode_rtl
                            ReadingMode.LTR -> R.string.reading_mode_ltr
                            ReadingMode.VERTICAL_PAGED -> R.string.reading_mode_vertical
                            ReadingMode.WEBTOON -> R.string.reading_mode_webtoon
                        },
                    ),
                    selected = settings.readingMode == mode,
                    onClick = { update { it.copy(readingMode = mode) } },
                )
            }
        }
        SettingsSection.VOLUME -> SectionShell(stringResource(R.string.volume_keys), settings, onBack) {
            VolumeKeyPaging.entries.forEach { mode ->
                RadioRow(
                    label = stringResource(
                        when (mode) {
                            VolumeKeyPaging.OFF -> R.string.volume_keys_off
                            VolumeKeyPaging.UP_DOWN -> R.string.volume_keys_up_down
                            VolumeKeyPaging.LEFT_RIGHT -> R.string.volume_keys_left_right
                        },
                    ),
                    selected = settings.volumeKeyPaging == mode,
                    onClick = { update { it.copy(volumeKeyPaging = mode) } },
                )
            }
        }
        SettingsSection.ORIENTATION -> SectionShell(stringResource(R.string.orientation), settings, onBack) {
            OrientationPolicy.entries.forEach { policy ->
                RadioRow(
                    label = stringResource(
                        when (policy) {
                            OrientationPolicy.FREE_ROTATION -> R.string.orientation_free
                            OrientationPolicy.FIXED_PORTRAIT -> R.string.orientation_portrait
                            OrientationPolicy.FIXED_LANDSCAPE -> R.string.orientation_landscape
                        },
                    ),
                    selected = settings.orientationPolicy == policy,
                    onClick = { update { it.copy(orientationPolicy = policy) } },
                )
            }
        }
        SettingsSection.APPEARANCE -> SectionShell(stringResource(R.string.settings_appearance), settings, onBack) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                val darkLabel = stringResource(R.string.appearance_dark)
                val lightLabel = stringResource(R.string.appearance_light)
                SegmentedControl(
                    options = listOf(ThemeMode.DARK, ThemeMode.LIGHT),
                    selected = settings.themeMode,
                    label = { if (it == ThemeMode.DARK) darkLabel else lightLabel },
                    onSelect = { mode -> update { it.copy(themeMode = mode) } },
                    settings = settings,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(20.dp))
                Text(stringResource(R.string.appearance_color), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    ThemeColor.entries.forEach { color ->
                        val dark = settings.themeMode == ThemeMode.DARK
                        val enabled = !(color == ThemeColor.WHITE && !dark)
                        val swatch = accentColor(color, dark)
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (settings.themeColor == color) 3.dp else 1.dp,
                                    color = if (settings.themeColor == color) MaterialTheme.colorScheme.onSurface
                                    else Color.Gray.copy(alpha = 0.4f),
                                    shape = CircleShape,
                                )
                                .clickable(enabled = enabled) { update { it.copy(themeColor = color) } },
                        )
                    }
                }
                if (settings.themeMode == ThemeMode.LIGHT) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(R.string.color_white_dark_only),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        SettingsSection.LANGUAGE -> SectionShell(stringResource(R.string.settings_language), settings, onBack) {
            val context = LocalContext.current
            fun applyLanguage(language: LanguageSetting) {
                update { it.copy(language = language) }
                // attachBaseContext reads the persisted setting; recreate to apply now.
                (context as? Activity)?.recreate()
            }
            RadioRow(
                label = stringResource(R.string.language_auto),
                selected = settings.language is LanguageSetting.Auto,
                onClick = { applyLanguage(LanguageSetting.Auto) },
            )
            LanguageSetting.SUPPORTED.forEach { code ->
                val locale = Locale.forLanguageTag(code)
                RadioRow(
                    label = locale.getDisplayName(locale),
                    selected = (settings.language as? LanguageSetting.Manual)?.code == code,
                    onClick = { applyLanguage(LanguageSetting.Manual(code)) },
                )
            }
        }
        SettingsSection.START_PAGE -> SectionShell(stringResource(R.string.settings_start_page), settings, onBack) {
            StartPage.entries.forEach { page ->
                RadioRow(
                    label = stringResource(
                        when (page) {
                            StartPage.LATEST -> R.string.tab_latest
                            StartPage.FAVOURITES -> R.string.tab_favourites
                            StartPage.HOME -> R.string.tab_home
                            StartPage.HISTORY -> R.string.tab_history
                        },
                    ),
                    selected = settings.startPage == page,
                    onClick = { update { it.copy(startPage = page) } },
                )
            }
        }
        SettingsSection.STORAGE -> StorageSection(container, settings, onBack)
        SettingsSection.BACKUP -> BackupSection(container, settings, onBack)
        SettingsSection.SOURCES -> SectionShell(stringResource(R.string.settings_sources), settings, onBack) {
            SourcesSection(container, settings)
        }
    }
}

// ------------------------------------------------------------------ storage

@Composable
private fun StorageSection(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloads by container.downloadsStore.state.collectAsState()
    var moving by remember { mutableStateOf(false) }
    var moveDone by remember { mutableStateOf<Int?>(null) }

    val totalBytes = downloads.records.sumOf { it.sizeBytes }
    val deviceBytes = remember { container.downloadsRepository.deviceTotalBytes() }

    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            container.settingsStore.update { it.copy(customDownloadsPath = uri.toString()) }
        }
    }

    SectionShell(stringResource(R.string.settings_storage), settings, onBack) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.storage_usage), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.storage_usage_text, formatBytes(totalBytes), formatBytes(deviceBytes)))
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (deviceBytes > 0) (totalBytes.toFloat() / deviceBytes).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.storage_folder), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                settings.customDownloadsPath ?: "Downloads/$APP_DOWNLOADS_FOLDER",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row {
                Button(onClick = { treePicker.launch(null) }) {
                    Text(stringResource(R.string.storage_folder_choose))
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    enabled = !moving && downloads.records.isNotEmpty(),
                    onClick = {
                        moving = true
                        scope.launch {
                            moveDone = runCatching {
                                container.downloadsRepository.moveAllTo(container.settingsStore.settings.value)
                            }.getOrDefault(0)
                            moving = false
                        }
                    },
                ) { Text(stringResource(R.string.storage_move)) }
            }
            if (moving) {
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator()
            }
            moveDone?.let {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.storage_moved, it))
            }
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.storage_layout), fontWeight = FontWeight.SemiBold)
            RadioRow(
                label = stringResource(R.string.storage_layout_per_work),
                selected = settings.storageLayout == StorageLayout.PER_WORK_FOLDER,
                onClick = { container.settingsStore.update { it.copy(storageLayout = StorageLayout.PER_WORK_FOLDER) } },
            )
            RadioRow(
                label = stringResource(R.string.storage_layout_single),
                selected = settings.storageLayout == StorageLayout.SINGLE_COLLECTION,
                onClick = { container.settingsStore.update { it.copy(storageLayout = StorageLayout.SINGLE_COLLECTION) } },
            )
        }
    }
}

// ------------------------------------------------------------------ backup

@Composable
private fun BackupSection(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(container.backupRepository.exportJson().toByteArray())
                    }
                }.onSuccess { status = "ok" }.onFailure { status = it.message }
                busy = false
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                busy = true
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                        ?: error("cannot read file")
                    container.backupRepository.importJson(text)
                }.onSuccess { status = "ok" }.onFailure { status = it.message }
                busy = false
            }
        }
    }

    SectionShell(stringResource(R.string.settings_backup), settings, onBack) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row {
                Button(enabled = !busy, onClick = { exporter.launch("mangareader-backup.json") }) {
                    Text(stringResource(R.string.backup_export))
                }
                Spacer(Modifier.width(10.dp))
                Button(enabled = !busy, onClick = { importer.launch(arrayOf("application/json")) }) {
                    Text(stringResource(R.string.backup_import))
                }
            }
            if (busy) {
                Spacer(Modifier.height(10.dp))
                CircularProgressIndicator()
            }
            status?.let {
                Spacer(Modifier.height(10.dp))
                Text(if (it == "ok") "✓" else it, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.backup_auto), fontWeight = FontWeight.SemiBold)
            AutoBackupInterval.entries.forEach { interval ->
                RadioRow(
                    label = stringResource(
                        when (interval) {
                            AutoBackupInterval.OFF -> R.string.backup_off
                            AutoBackupInterval.DAILY -> R.string.backup_daily
                            AutoBackupInterval.WEEKLY -> R.string.backup_weekly
                            AutoBackupInterval.MONTHLY -> R.string.backup_monthly
                        },
                    ),
                    selected = settings.autoBackupInterval == interval,
                    onClick = { container.settingsStore.update { it.copy(autoBackupInterval = interval) } },
                )
            }
        }
    }
}

// ------------------------------------------------------------------ sources

@Composable
private fun SourcesSection(container: AppContainer, settings: AppSettings) {
    val configs = container.registry.config.sources
    Column {
        Text(
            stringResource(R.string.sources_preferred),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        RadioRow(
            label = stringResource(R.string.sources_preferred_auto),
            selected = settings.preferredSourceId == null,
            onClick = { container.settingsStore.update { it.copy(preferredSourceId = null) } },
        )
        configs.forEach { config ->
            RadioRow(
                label = config.name,
                selected = settings.preferredSourceId == config.id,
                onClick = { container.settingsStore.update { it.copy(preferredSourceId = config.id) } },
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.sources_enabled),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        configs.forEach { config ->
            val enabled = settings.isSourceEnabled(config.id, config.enabledByDefault)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(config.name)
                    if (config.needsCaptcha) {
                        Text(
                            stringResource(R.string.work_source_needs_captcha),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                IosSwitch(
                    checked = enabled,
                    onCheckedChange = { on ->
                        container.settingsStore.update {
                            it.copy(sourceEnabled = it.sourceEnabled + (config.id to on))
                        }
                    },
                    settings = settings,
                )
            }
        }
    }
}
