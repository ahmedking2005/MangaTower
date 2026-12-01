package com.ahmed.mangatower.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.data.APP_DOWNLOADS_FOLDER
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.settings.AutoBackupInterval
import com.ahmed.mangatower.settings.LanguageSetting
import com.ahmed.mangatower.settings.OrientationPolicy
import com.ahmed.mangatower.settings.ReadingMode
import com.ahmed.mangatower.settings.StartPage
import com.ahmed.mangatower.settings.StorageLayout
import com.ahmed.mangatower.settings.ThemeColor
import com.ahmed.mangatower.settings.ThemeMode
import com.ahmed.mangatower.settings.VolumeKeyPaging
import com.ahmed.mangatower.ui.components.GlassCard
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.glassSurface
import com.ahmed.mangatower.ui.components.IosSwitch
import com.ahmed.mangatower.ui.components.SegmentedControl
import com.ahmed.mangatower.ui.theme.accentColor
import kotlinx.coroutines.launch
import java.util.Locale

enum class SettingsSection {
    READING, VOLUME, ORIENTATION, APPEARANCE, LANGUAGE, START_PAGE, STORAGE, BACKUP, SOURCES,
    READER_PRO, NOTIFICATIONS, STATS, APP_LOCK, ABOUT,
}

// ------------------------------------------------------------------ hub

@Composable
fun SettingsHubScreen(
    container: AppContainer,
    settings: AppSettings,
    onOpenSection: (SettingsSection) -> Unit,
    onOpenProfile: () -> Unit,
) {
    val profile by container.profileStore.state.collectAsState()
    val authState by container.cloudSync.authState.collectAsState()
    val rows: List<Triple<SettingsSection, ImageVector, String>> = listOf(
        Triple(SettingsSection.READING, Icons.Filled.MenuBook, stringResource(R.string.reading_mode)),
        Triple(SettingsSection.VOLUME, Icons.Filled.VolumeUp, stringResource(R.string.volume_keys)),
        Triple(SettingsSection.ORIENTATION, Icons.Filled.ScreenRotation, stringResource(R.string.orientation)),
        Triple(SettingsSection.APPEARANCE, Icons.Filled.Palette, stringResource(R.string.settings_appearance)),
        Triple(SettingsSection.LANGUAGE, Icons.Filled.Language, stringResource(R.string.settings_language)),
        Triple(SettingsSection.START_PAGE, Icons.Filled.Home, stringResource(R.string.settings_start_page)),
        Triple(SettingsSection.STORAGE, Icons.Filled.Storage, stringResource(R.string.settings_storage)),
        Triple(SettingsSection.BACKUP, Icons.Filled.Backup, stringResource(R.string.settings_backup)),
        Triple(SettingsSection.READER_PRO, Icons.Filled.AutoStories, stringResource(R.string.settings_reader)),
        Triple(SettingsSection.NOTIFICATIONS, Icons.Filled.Notifications, stringResource(R.string.settings_notifications)),
        Triple(SettingsSection.STATS, Icons.Filled.BarChart, stringResource(R.string.settings_stats)),
        Triple(SettingsSection.APP_LOCK, Icons.Filled.Lock, stringResource(R.string.settings_lock)),
        Triple(SettingsSection.SOURCES, Icons.Filled.Source, stringResource(R.string.settings_sources)),
        Triple(SettingsSection.ABOUT, Icons.Filled.Info, stringResource(R.string.settings_about)),
    )
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.tab_settings),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
        )
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            // Profile card (v1.4.0): avatar + username + account state,
            // pinned above every settings section; opens the profile.
            item(key = "profile") {
                GlassCard(settings, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { onOpenProfile() }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                    ) {
                        AvatarView(
                            container = container,
                            settings = settings,
                            displayName = profile.displayName
                                ?: profile.username
                                ?: (authState as? com.ahmed.mangatower.cloud.AuthState.SignedIn)?.email,
                            size = 52,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                profile.displayName ?: profile.username
                                    ?: stringResource(R.string.profile_guest),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                when (val state = authState) {
                                    is com.ahmed.mangatower.cloud.AuthState.SignedIn ->
                                        state.email ?: stringResource(R.string.profile_title)
                                    is com.ahmed.mangatower.cloud.AuthState.ConfirmationPending ->
                                        stringResource(R.string.profile_confirm_short)
                                    com.ahmed.mangatower.cloud.AuthState.SignedOut ->
                                        stringResource(R.string.profile_guest_subtitle)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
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
                        if (section == SettingsSection.SOURCES && settings.extensionUpdatesAvailable > 0) {
                            Text(
                                settings.extensionUpdatesAvailable.toString(),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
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
    onOpenCaptcha: (com.ahmed.mangatower.ui.CaptchaTarget) -> Unit = {},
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
        SettingsSection.READER_PRO -> ReaderProSection(container, settings, onBack)
        SettingsSection.NOTIFICATIONS -> NotificationsSection(container, settings, onBack)
        SettingsSection.STATS -> StatsSection(container, settings, onBack)
        SettingsSection.APP_LOCK -> AppLockSection(container, settings, onBack)
        SettingsSection.SOURCES -> SectionShell(stringResource(R.string.settings_sources), settings, onBack) {
            SourceManagementSection(container, settings, onOpenCaptcha)
        }
        SettingsSection.ABOUT -> AboutSection(settings, onBack)
    }
}

// ------------------------------------------------------------------ about

/** v1.3.1: About — app version plus the permanent home of the built-in
 *  crash report (view / copy / share / delete). */
@Composable
private fun AboutSection(settings: AppSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val (versionName, versionCode) = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            (info.versionName ?: "?") to info.longVersionCode.toInt()
        }.getOrDefault("?" to 0)
    }
    var report by remember {
        mutableStateOf(com.ahmed.mangatower.diagnostics.CrashRecorder.readReport(context))
    }
    SectionShell(stringResource(R.string.settings_about), settings, onBack) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(
                stringResource(R.string.about_version, versionName, versionCode),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(16.dp))
            val current = report
            if (current == null) {
                Text(
                    stringResource(R.string.crash_report_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                com.ahmed.mangatower.ui.components.CrashReportBlock(
                    settings = settings,
                    report = current,
                    onDelete = {
                        com.ahmed.mangatower.diagnostics.CrashRecorder.clear(context)
                        report = null
                    },
                )
            }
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
        Column(
            Modifier.padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(stringResource(R.string.storage_usage), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.storage_usage_text, formatBytes(totalBytes), formatBytes(deviceBytes)))
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (deviceBytes > 0) (totalBytes.toFloat() / deviceBytes).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            // Re-show switch for the downloads storage bar (v1.4.0): the
            // bar's ✕ hides it permanently; this brings it back. (Manual
            // row: SwitchRow carries its own horizontal padding and this
            // section's column is already padded.)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.storage_bar_show))
                    Text(
                        stringResource(R.string.storage_bar_show_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IosSwitch(
                    checked = !settings.storageBarHidden,
                    onCheckedChange = { on ->
                        container.settingsStore.update { it.copy(storageBarHidden = !on) }
                    },
                    settings = settings,
                )
            }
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
            Spacer(Modifier.height(20.dp))
            // ---- v1.1 pro + research additions ----
            SwitchRow(
                label = stringResource(R.string.storage_wifi_only),
                checked = settings.wifiOnlyDownloads, settings = settings,
                onCheckedChange = { on ->
                    container.settingsStore.update { it.copy(wifiOnlyDownloads = on) }
                },
                subtitle = stringResource(R.string.storage_wifi_only_desc),
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.storage_delete_after_read), fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.storage_delete_after_read_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RadioRow(
                label = stringResource(R.string.storage_delete_off),
                selected = settings.deleteAfterRead ==
                    com.ahmed.mangatower.settings.DeleteAfterRead.OFF,
                onClick = {
                    container.settingsStore.update {
                        it.copy(deleteAfterRead = com.ahmed.mangatower.settings.DeleteAfterRead.OFF)
                    }
                },
            )
            RadioRow(
                label = stringResource(R.string.storage_delete_keep, settings.deleteKeepLastN),
                selected = settings.deleteAfterRead ==
                    com.ahmed.mangatower.settings.DeleteAfterRead.KEEP_LAST_N,
                onClick = {
                    container.settingsStore.update {
                        it.copy(deleteAfterRead = com.ahmed.mangatower.settings.DeleteAfterRead.KEEP_LAST_N)
                    }
                },
            )
            if (settings.deleteAfterRead ==
                com.ahmed.mangatower.settings.DeleteAfterRead.KEEP_LAST_N
            ) {
                Text(
                    stringResource(R.string.storage_delete_keep_label) + ": " + settings.deleteKeepLastN,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.Slider(
                    value = settings.deleteKeepLastN.toFloat(),
                    onValueChange = { v ->
                        container.settingsStore.update { it.copy(deleteKeepLastN = v.toInt()) }
                    },
                    valueRange = 1f..20f,
                    steps = 18,
                )
            }
            Spacer(Modifier.height(16.dp))
            CacheRow(container)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Image cache size + clear (v1.1 pro addition), via the shared Coil loader. */
@Composable
private fun CacheRow(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var cleared by remember { mutableStateOf(false) }
    LaunchedEffect(cleared) {
        val loader = coil3.SingletonImageLoader.get(context)
        val mem = loader.memoryCache?.size?.toLong() ?: 0L
        val disk = loader.diskCache?.size ?: 0L
        cacheBytes = mem + disk
    }
    Text(stringResource(R.string.storage_cache), fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    Text(
        formatBytes(cacheBytes ?: 0L),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = {
            scope.launch {
                val loader = coil3.SingletonImageLoader.get(context)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
                cleared = !cleared
            }
        }) { Text(stringResource(R.string.storage_cache_clear)) }
        if (cleared) {
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.storage_cache_cleared),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                }.onSuccess { status = "ok" }.onFailure { status = "failed" }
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
                }.onSuccess { status = "ok" }.onFailure { status = "failed" }
                busy = false
            }
        }
    }
    val backupTreePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            container.settingsStore.update { it.copy(autoBackupFolderUri = uri.toString()) }
        }
    }

    SectionShell(stringResource(R.string.settings_backup), settings, onBack) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row {
                Button(enabled = !busy, onClick = { exporter.launch("mangatower-backup.json") }) {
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
                Text(
                    if (it == "ok") "✓" else stringResource(R.string.backup_failed),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(20.dp))
            // Research batch #3: user-chosen auto-backup destination.
            Text(stringResource(R.string.backup_folder), fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.backup_folder_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                settings.autoBackupFolderUri ?: stringResource(R.string.backup_folder_default),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row {
                Button(onClick = { backupTreePicker.launch(null) }) {
                    Text(stringResource(R.string.backup_folder_choose))
                }
                if (settings.autoBackupFolderUri != null) {
                    Spacer(Modifier.width(10.dp))
                    Button(onClick = {
                        container.settingsStore.update { it.copy(autoBackupFolderUri = null) }
                    }) { Text(stringResource(R.string.backup_folder_default)) }
                }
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

// ------------------------------------------------------------------ sources (إدارة المصادر)

/**
 * Full source management (scope expansion C): per-source health chip from
 * real checks, enable toggles, drag-to-reorder (order breaks chapter-count
 * ties and sets first-responder preference — the most-chapters rule still
 * wins), domain overrides, cookie clearing, custom Madara sites. Sources
 * appear NOWHERE else in the app.
 */
@Composable
private fun SourceManagementSection(
    container: AppContainer,
    settings: AppSettings,
    onOpenCaptcha: (com.ahmed.mangatower.ui.CaptchaTarget) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val health by container.healthStore.state.collectAsState()
    // Re-derive the row list when the background extension load lands (v2.0).
    val bridges by container.extensionBridges.collectAsState()
    var order by remember(settings.sourceOrder, bridges) {
        mutableStateOf(
            container.orderedSources().map { it.id },
        )
    }
    var checkingAll by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var addSiteOpen by remember { mutableStateOf(false) }
    var domainEditFor by remember { mutableStateOf<String?>(null) }
    var menuFor by remember { mutableStateOf<String?>(null) }

    fun commitOrder(newOrder: List<String>) {
        order = newOrder
        container.settingsStore.update { it.copy(sourceOrder = newOrder) }
    }

    fun recheck(sourceId: String) {
        val source = container.sourceById(sourceId) ?: return
        scope.launch {
            val result = container.healthChecker.check(source)
            container.healthStore.put(result)
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        ExtensionUpdateCard(container, settings)
        // Source mode (v2.1 stage 3): the same persisted setting as the
        // picker at the top of the Sources tab — two entry points, one value.
        Text(
            stringResource(R.string.source_mode_title),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
        )
        Text(
            stringResource(R.string.source_mode_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        SourceModePicker(container, settings)
        Spacer(Modifier.height(8.dp))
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
        container.registry.config.sources.forEach { config ->
            RadioRow(
                label = config.name,
                selected = settings.preferredSourceId == config.id,
                onClick = { container.settingsStore.update { it.copy(preferredSourceId = config.id) } },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 20.dp),
        ) {
            Button(
                enabled = checkingAll == null,
                onClick = {
                    val ids = order
                    scope.launch {
                        ids.forEachIndexed { index, id ->
                            checkingAll = index to ids.size
                            container.sourceById(id)?.let { source ->
                                container.healthStore.put(container.healthChecker.check(source))
                            }
                        }
                        checkingAll = null
                    }
                },
            ) { Text(stringResource(R.string.sources_check_all)) }
            Spacer(Modifier.width(10.dp))
            Button(onClick = { addSiteOpen = true }) {
                Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.source_add))
            }
        }
        checkingAll?.let { (done, total) ->
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (total > 0) done.toFloat() / total else 0f },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
        }
        Text(
            stringResource(R.string.source_drag_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        order.forEachIndexed { index, sourceId ->
            val source = container.sourceById(sourceId) ?: return@forEachIndexed
            val config = container.registry.config.sources.firstOrNull { it.id == sourceId }
            val enabled = settings.isSourceEnabled(sourceId, config?.enabledByDefault ?: true)
            val record = health.results[sourceId]
            val healthEnum = record?.health?.let {
                runCatching { com.ahmed.mangatower.source.SourceHealth.valueOf(it) }.getOrNull()
            } ?: com.ahmed.mangatower.source.SourceHealth.UNKNOWN
            var dragOffset by remember(sourceId) { mutableStateOf(0f) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .offset { androidx.compose.ui.unit.IntOffset(0, dragOffset.toInt()) }
                    .glassSurface(settings, 16)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                // Drag handle: vertical drag swaps with the neighbour row.
                Icon(
                    Icons.Filled.DragHandle, stringResource(R.string.source_drag_hint),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp).pointerInput(sourceId, index) {
                        detectDragGestures(
                            onDragEnd = { dragOffset = 0f },
                            onDragCancel = { dragOffset = 0f },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragOffset += dragAmount.y
                                val rowPx = 76.dp.toPx()
                                if (dragOffset > rowPx && index < order.lastIndex) {
                                    val next = order.toMutableList()
                                    next.removeAt(index)
                                    next.add(index + 1, sourceId)
                                    commitOrder(next)
                                    dragOffset -= rowPx
                                } else if (dragOffset < -rowPx && index > 0) {
                                    val next = order.toMutableList()
                                    next.removeAt(index)
                                    next.add(index - 1, sourceId)
                                    commitOrder(next)
                                    dragOffset += rowPx
                                }
                            },
                        )
                    },
                )
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(
                        config?.name ?: sourceId,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        source.baseUrl.removePrefix("https://").removePrefix("http://"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val chipColor = when (healthEnum) {
                            com.ahmed.mangatower.source.SourceHealth.OK -> Color(0xFF30D158)
                            com.ahmed.mangatower.source.SourceHealth.CHALLENGE -> Color(0xFFFF9F0A)
                            com.ahmed.mangatower.source.SourceHealth.UNREACHABLE -> MaterialTheme.colorScheme.error
                            com.ahmed.mangatower.source.SourceHealth.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Box(
                            Modifier.size(8.dp).clip(CircleShape).background(chipColor),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(
                                when (healthEnum) {
                                    com.ahmed.mangatower.source.SourceHealth.OK -> R.string.health_ok
                                    com.ahmed.mangatower.source.SourceHealth.CHALLENGE -> R.string.health_challenge
                                    com.ahmed.mangatower.source.SourceHealth.UNREACHABLE -> R.string.health_down
                                    com.ahmed.mangatower.source.SourceHealth.UNKNOWN -> R.string.health_unknown
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = chipColor,
                        )
                        record?.let {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(
                                    R.string.sources_last_check,
                                    java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
                                        .format(java.util.Date(it.checkedAtMillis)),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                IosSwitch(
                    checked = enabled,
                    onCheckedChange = { on ->
                        container.settingsStore.update {
                            it.copy(sourceEnabled = it.sourceEnabled + (sourceId to on))
                        }
                    },
                    settings = settings,
                )
                Box {
                    IconButton(onClick = { menuFor = sourceId }) {
                        Icon(
                            Icons.Filled.MoreVert, null,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    androidx.compose.material3.DropdownMenu(
                        expanded = menuFor == sourceId,
                        onDismissRequest = { menuFor = null },
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(R.string.source_open_captcha)) },
                            onClick = {
                                menuFor = null
                                onOpenCaptcha(
                                    com.ahmed.mangatower.ui.CaptchaTarget(sourceId, source.verificationUrl),
                                )
                            },
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(R.string.source_recheck)) },
                            onClick = { menuFor = null; recheck(sourceId) },
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(R.string.source_clear_cookies)) },
                            onClick = {
                                menuFor = null
                                val hosts = ((config?.domains ?: emptyList()) +
                                    (config?.mirrorDomains ?: emptyList()) +
                                    listOf(source.baseUrl))
                                    .mapNotNull { runCatching { java.net.URI(it).host }.getOrNull() }
                                container.cookieJar.clearCookiesForHosts(hosts)
                            },
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(R.string.source_domain_edit)) },
                            onClick = { menuFor = null; domainEditFor = sourceId },
                        )
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(stringResource(R.string.source_reset)) },
                            onClick = {
                                menuFor = null
                                container.settingsStore.update {
                                    it.copy(sourceDomainOverrides = it.sourceDomainOverrides - sourceId)
                                }
                                val hosts = ((config?.domains ?: emptyList()) +
                                    (config?.mirrorDomains ?: emptyList()))
                                    .mapNotNull { runCatching { java.net.URI(it).host }.getOrNull() }
                                container.cookieJar.clearCookiesForHosts(hosts)
                            },
                        )
                        if (settings.customSources.any { it.id == sourceId }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.source_delete_custom)) },
                                onClick = {
                                    menuFor = null
                                    container.settingsStore.update {
                                        it.copy(
                                            customSources = it.customSources.filterNot { c -> c.id == sourceId },
                                            sourceEnabled = it.sourceEnabled - sourceId,
                                            sourceOrder = it.sourceOrder - sourceId,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    domainEditFor?.let { sourceId ->
        DomainEditDialog(container, settings, sourceId) { domainEditFor = null }
    }
    if (addSiteOpen) {
        AddSiteDialog(container) { addSiteOpen = false }
    }
}

@Composable
private fun DomainEditDialog(
    container: AppContainer,
    settings: AppSettings,
    sourceId: String,
    onDismiss: () -> Unit,
) {
    val config = container.registry.config.sources.firstOrNull { it.id == sourceId }
    var custom by remember {
        mutableStateOf(settings.sourceDomainOverrides[sourceId] ?: "")
    }
    var selected by remember {
        mutableStateOf(settings.sourceDomainOverrides[sourceId] ?: config?.domains?.firstOrNull() ?: "")
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.source_domain_edit)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.source_domain_current) + ": " +
                        (container.sourceById(sourceId)?.baseUrl ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                val mirrors = ((config?.domains ?: emptyList()) + (config?.mirrorDomains ?: emptyList())).distinct()
                mirrors.forEach { domain ->
                    RadioRow(
                        label = domain,
                        selected = selected == domain && custom.isBlank(),
                        onClick = { selected = domain; custom = "" },
                    )
                }
                androidx.compose.material3.OutlinedTextField(
                    value = custom,
                    onValueChange = { custom = it },
                    label = { Text(stringResource(R.string.source_domain_custom)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                val value = custom.trim().ifBlank { selected }
                if (value.isNotBlank()) {
                    val normalized = com.ahmed.mangatower.config.CustomSourceDef
                        .normalizeBaseUrl(value)
                    if (normalized != null) {
                        container.settingsStore.update {
                            it.copy(
                                sourceDomainOverrides =
                                    it.sourceDomainOverrides + (sourceId to normalized),
                            )
                        }
                    }
                }
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun AddSiteDialog(container: AppContainer, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var probing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val addedText = stringResource(R.string.source_add_added)
    val incompatibleText = stringResource(R.string.source_add_incompatible)
    val networkText = stringResource(R.string.source_add_network)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.source_add)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.source_add_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("https://example.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (probing) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.source_add_probing))
                    }
                }
                message?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                enabled = url.isNotBlank() && !probing,
                onClick = {
                    probing = true
                    message = null
                    scope.launch {
                        val normalized = com.ahmed.mangatower.config.CustomSourceDef
                            .normalizeBaseUrl(url.trim())
                        if (normalized == null) {
                            probing = false
                            message = incompatibleText
                            return@launch
                        }
                        val result = container.madaraProbe.probe(normalized)
                        probing = false
                        when {
                            result.compatible -> {
                                val host = runCatching { java.net.URI(normalized).host }
                                    .getOrNull() ?: normalized
                                val def = com.ahmed.mangatower.config.CustomSourceDef(
                                    id = com.ahmed.mangatower.config.CustomSourceDef.idFor(normalized),
                                    name = result.siteName?.takeIf { it.isNotBlank() } ?: host,
                                    baseUrl = normalized,
                                )
                                container.settingsStore.update {
                                    it.copy(
                                        customSources = it.customSources
                                            .filterNot { c -> c.id == def.id } + def,
                                        sourceEnabled = it.sourceEnabled + (def.id to true),
                                    )
                                }
                                message = addedText
                            }
                            result.failureReason == "network" -> message = networkText
                            else -> message = incompatibleText
                        }
                    }
                },
            ) { Text(stringResource(R.string.source_add_probe)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.done))
            }
        },
    )
}

// ------------------------------------------------------- reader pro / notifications / stats / lock

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    settings: AppSettings,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IosSwitch(checked = checked, onCheckedChange = onCheckedChange, settings = settings)
    }
}

@Composable
private fun ReaderProSection(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val update: ((AppSettings) -> AppSettings) -> Unit = { container.settingsStore.update(it) }
    SectionShell(stringResource(R.string.settings_reader), settings, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SwitchRow(
                label = stringResource(R.string.reader_keep_screen_on),
                checked = settings.readerKeepScreenOn, settings = settings,
                onCheckedChange = { on -> update { it.copy(readerKeepScreenOn = on) } },
            )
            SwitchRow(
                label = stringResource(R.string.reader_double_tap_zoom),
                checked = settings.readerDoubleTapZoom, settings = settings,
                onCheckedChange = { on -> update { it.copy(readerDoubleTapZoom = on) } },
            )
            SwitchRow(
                label = stringResource(R.string.reader_incognito),
                checked = settings.incognitoMode, settings = settings,
                onCheckedChange = { on -> update { it.copy(incognitoMode = on) } },
                subtitle = stringResource(R.string.settings_incognito_desc),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.reader_background),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            com.ahmed.mangatower.settings.ReaderBackground.entries.forEach { bg ->
                RadioRow(
                    label = stringResource(
                        when (bg) {
                            com.ahmed.mangatower.settings.ReaderBackground.BLACK -> R.string.reader_bg_black
                            com.ahmed.mangatower.settings.ReaderBackground.DARK_GRAY -> R.string.reader_bg_gray
                            com.ahmed.mangatower.settings.ReaderBackground.SEPIA -> R.string.reader_bg_sepia
                        },
                    ),
                    selected = settings.readerBackground == bg,
                    onClick = { update { it.copy(readerBackground = bg) } },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.reader_tap_zones),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            com.ahmed.mangatower.settings.TapZonePreset.entries.forEach { preset ->
                RadioRow(
                    label = stringResource(
                        when (preset) {
                            com.ahmed.mangatower.settings.TapZonePreset.STANDARD -> R.string.reader_tap_standard
                            com.ahmed.mangatower.settings.TapZonePreset.INVERTED -> R.string.reader_tap_inverted
                            com.ahmed.mangatower.settings.TapZonePreset.PAGES_ONLY -> R.string.reader_tap_pages_only
                        },
                    ),
                    selected = settings.tapZonePreset == preset,
                    onClick = { update { it.copy(tapZonePreset = preset) } },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.reader_transition),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            com.ahmed.mangatower.settings.PageTransition.entries.forEach { transition ->
                RadioRow(
                    label = stringResource(
                        when (transition) {
                            com.ahmed.mangatower.settings.PageTransition.SLIDE -> R.string.reader_transition_slide
                            com.ahmed.mangatower.settings.PageTransition.FADE -> R.string.reader_transition_fade
                            com.ahmed.mangatower.settings.PageTransition.NONE -> R.string.reader_transition_none
                        },
                    ),
                    selected = settings.readerPageTransition == transition,
                    onClick = { update { it.copy(readerPageTransition = transition) } },
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.reader_preload) + ": " +
                    stringResource(R.string.reader_preload_value, settings.readerPreloadPages),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            androidx.compose.material3.Slider(
                value = settings.readerPreloadPages.toFloat(),
                onValueChange = { v -> update { it.copy(readerPreloadPages = v.toInt()) } },
                valueRange = 0f..10f,
                steps = 9,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NotificationsSection(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val log by container.updateCheckLog.state.collectAsState()
    var batteryExempt by remember {
        mutableStateOf(isBatteryExempt(context))
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }
    SectionShell(stringResource(R.string.settings_notifications), settings, onBack) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            SwitchRow(
                label = stringResource(R.string.notif_enable),
                checked = settings.chapterUpdatesEnabled, settings = settings,
                onCheckedChange = { on ->
                    container.settingsStore.update { it.copy(chapterUpdatesEnabled = on) }
                    if (on && android.os.Build.VERSION.SDK_INT >= 33) {
                        permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                subtitle = stringResource(R.string.notif_permission_note),
            )
            if (settings.chapterUpdatesEnabled) {
                Text(
                    stringResource(R.string.notif_interval),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                com.ahmed.mangatower.settings.ChapterUpdateInterval.entries.forEach { interval ->
                    RadioRow(
                        label = stringResource(
                            when (interval) {
                                com.ahmed.mangatower.settings.ChapterUpdateInterval.EVERY_6_HOURS -> R.string.notif_interval_6h
                                com.ahmed.mangatower.settings.ChapterUpdateInterval.EVERY_12_HOURS -> R.string.notif_interval_12h
                                com.ahmed.mangatower.settings.ChapterUpdateInterval.DAILY -> R.string.notif_interval_daily
                            },
                        ),
                        selected = settings.chapterUpdateInterval == interval,
                        onClick = {
                            container.settingsStore.update { it.copy(chapterUpdateInterval = interval) }
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.notif_battery),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Text(
                    stringResource(R.string.notif_battery_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                if (batteryExempt) {
                    Text(
                        stringResource(R.string.notif_battery_ok),
                        color = Color(0xFF30D158),
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                } else {
                    Button(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                context.startActivity(intent)
                            }
                            batteryExempt = isBatteryExempt(context)
                        },
                        modifier = Modifier.padding(horizontal = 20.dp),
                    ) { Text(stringResource(R.string.notif_battery_fix)) }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    if (log.lastCheckMillis > 0) {
                        stringResource(
                            R.string.notif_last_check,
                            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                                .format(java.util.Date(log.lastCheckMillis)),
                        )
                    } else {
                        stringResource(R.string.notif_last_check_never)
                    },
                    modifier = Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (log.lines.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.notif_check_log),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    log.lines.forEach { line ->
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun isBatteryExempt(context: android.content.Context): Boolean = runCatching {
    val pm = context.getSystemService(android.os.PowerManager::class.java)
    pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
}.getOrDefault(true)

@Composable
private fun StatsSection(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    val summary = remember(refresh) {
        com.ahmed.mangatower.library.ReadingStatsAggregator.summarize(
            stats = container.libraryStore.allReadingStats(),
            works = container.libraryStore.allWorks(),
            progress = container.libraryStore.history(),
        )
    }
    val isArabic = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language == "ar"
    val timeText = if (summary.readingSeconds > 0) {
        val minutes = summary.readingSeconds / 60
        if (isArabic) {
            com.ahmed.mangatower.library.ReadingTimeEstimator.formatArabic(minutes)
        } else {
            com.ahmed.mangatower.library.ReadingTimeEstimator.formatEnglish(minutes)
        }
    } else {
        stringResource(R.string.stats_none)
    }
    SectionShell(stringResource(R.string.settings_stats), settings, onBack) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            StatRow(stringResource(R.string.stats_chapters_read), summary.chaptersRead.toString())
            StatRow(stringResource(R.string.stats_pages_read), summary.pagesRead.toString())
            StatRow(stringResource(R.string.stats_time), timeText)
            StatRow(stringResource(R.string.stats_in_progress), summary.worksInProgress.toString())
            StatRow(stringResource(R.string.stats_completed), summary.worksCompleted.toString())
            StatRow(stringResource(R.string.stats_top_genre), summary.topGenre ?: stringResource(R.string.stats_none))
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                scope.launch {
                    container.libraryStore.clearReadingStats()
                    container.flushLibrary()
                    refresh++
                }
            }) { Text(stringResource(R.string.stats_reset)) }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        Text(value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun AppLockSection(container: AppContainer, settings: AppSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    val canAuth = remember {
        runCatching {
            val manager = androidx.biometric.BiometricManager.from(context)
            manager.canAuthenticate(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            ) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        }.getOrDefault(false)
    }
    SectionShell(stringResource(R.string.settings_lock), settings, onBack) {
        Column {
            if (!canAuth) {
                Text(
                    stringResource(R.string.lock_unavailable),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            SwitchRow(
                label = stringResource(R.string.lock_enable),
                checked = settings.appLockEnabled && canAuth, settings = settings,
                onCheckedChange = { on ->
                    if (canAuth) {
                        container.settingsStore.update { it.copy(appLockEnabled = on) }
                    }
                },
                subtitle = stringResource(R.string.settings_lock_desc),
            )
            if (settings.appLockEnabled) {
                Text(
                    stringResource(R.string.lock_timeout),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                listOf(0, 1, 5, 15).forEach { minutes ->
                    RadioRow(
                        label = if (minutes == 0) stringResource(R.string.lock_timeout_now)
                        else stringResource(R.string.lock_timeout_min, minutes),
                        selected = settings.appLockTimeoutMinutes == minutes,
                        onClick = {
                            container.settingsStore.update { it.copy(appLockTimeoutMinutes = minutes) }
                        },
                    )
                }
            }
        }
    }
}
