package com.ahmed.mangatower.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.sp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.settings.OrientationPolicy
import com.ahmed.mangatower.settings.StartPage
import com.ahmed.mangatower.ui.components.GlowBackground
import com.ahmed.mangatower.ui.components.glassSurface
import com.ahmed.mangatower.ui.screens.CaptchaScreen
import com.ahmed.mangatower.ui.screens.CoverViewerScreen
import com.ahmed.mangatower.ui.screens.DownloadedWorkScreen
import com.ahmed.mangatower.ui.screens.FavouritesScreen
import com.ahmed.mangatower.ui.screens.HistoryScreen
import com.ahmed.mangatower.ui.screens.HomeScreen
import com.ahmed.mangatower.ui.screens.LatestScreen
import com.ahmed.mangatower.ui.screens.ProfileScreen
import com.ahmed.mangatower.ui.screens.ReaderScreen
import com.ahmed.mangatower.ui.screens.SearchOverlay
import com.ahmed.mangatower.ui.screens.SettingsHubScreen
import com.ahmed.mangatower.ui.screens.SettingsSection
import com.ahmed.mangatower.ui.screens.SettingsSectionScreen
import com.ahmed.mangatower.ui.screens.SourceBrowseScreen
import com.ahmed.mangatower.ui.screens.SourcesScreen
import com.ahmed.mangatower.ui.screens.WorkScreen
import com.ahmed.mangatower.ui.theme.MangaTowerTheme
import com.ahmed.mangatower.ui.theme.accentColor
import com.ahmed.mangatower.work.AutoBackupScheduler
import kotlinx.coroutines.launch

enum class Tab(val startPage: StartPage?) {
    LATEST(StartPage.LATEST),
    SOURCES(null),
    FAVOURITES(StartPage.FAVOURITES),
    HOME(StartPage.HOME),
    HISTORY(StartPage.HISTORY),
    SETTINGS(null),
}

@Composable
fun AppRoot(container: AppContainer) {
    val settings by container.settingsStore.settings.collectAsState()
    val context = LocalContext.current

    // Orientation policy (Settings → Orientation).
    LaunchedEffect(settings.orientationPolicy) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = when (settings.orientationPolicy) {
            OrientationPolicy.FREE_ROTATION -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            OrientationPolicy.FIXED_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationPolicy.FIXED_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }
    // Automatic backup schedule follows the setting.
    LaunchedEffect(settings.autoBackupInterval) {
        AutoBackupScheduler.apply(context, settings.autoBackupInterval)
    }
    // New-chapter check schedule follows the notification settings.
    LaunchedEffect(settings.chapterUpdatesEnabled, settings.chapterUpdateInterval) {
        com.ahmed.mangatower.work.NewChaptersScheduler.apply(context, settings)
    }

    // ---- app lock state (v1.1): locked on cold start when enabled, and
    // again after the configured timeout in the background. Fails open when
    // the setting is off. ----
    var locked by remember { mutableStateOf(settings.appLockEnabled) }
    var backgroundedAt by remember { mutableStateOf<Long?>(null) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, settings.appLockEnabled, settings.appLockTimeoutMinutes) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    if (settings.appLockEnabled) backgroundedAt = System.currentTimeMillis()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    val since = backgroundedAt
                    if (settings.appLockEnabled && since != null) {
                        val elapsedMinutes = (System.currentTimeMillis() - since) / 60_000
                        if (settings.appLockTimeoutMinutes == 0 ||
                            elapsedMinutes >= settings.appLockTimeoutMinutes
                        ) {
                            locked = true
                        }
                    }
                    backgroundedAt = null
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(settings.appLockEnabled) {
        if (!settings.appLockEnabled) locked = false
    }

    // ---- in-app update checker (research batch #9): poll GitHub Releases
    // at most once a day; a skipped version never nags again. ----
    var updateInfo by remember {
        mutableStateOf<com.ahmed.mangatower.update.ReleaseInfo?>(null)
    }
    val currentVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "0"
    }
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        if (now - settings.lastUpdateCheckMillis > 24 * 3_600_000L) {
            container.settingsStore.update { it.copy(lastUpdateCheckMillis = now) }
            runCatching {
                val payload = container.fetchLatestReleaseJson()
                val info = com.ahmed.mangatower.update.UpdateChecker.parseLatestRelease(payload)
                if (info != null &&
                    com.ahmed.mangatower.update.UpdateChecker.isNewer(info.version, currentVersion) &&
                    info.version != settings.skippedUpdateVersion
                ) {
                    updateInfo = info
                }
            }
        }
    }
    // ---- extension source update check (v2.0): silent, at most once a
    // day; the result only drives the Sources badge count in settings. ----
    LaunchedEffect(Unit) {
        val now = System.currentTimeMillis()
        if (now - settings.extensionLastCheckMillis > 24 * 3_600_000L) {
            runCatching { container.extensionUpdateService.check() }
        }
    }

    MangaTowerTheme(settings) {
        var tab by remember {
            mutableStateOf(
                when (settings.startPage) {
                    StartPage.LATEST -> Tab.LATEST
                    StartPage.FAVOURITES -> Tab.FAVOURITES
                    StartPage.HOME -> Tab.HOME
                    StartPage.HISTORY -> Tab.HISTORY
                },
            )
        }
        var searchOpen by remember { mutableStateOf(false) }
        var workTarget by remember { mutableStateOf<WorkTarget?>(null) }
        var readerTarget by remember { mutableStateOf<ReaderTarget?>(null) }
        var captchaTarget by remember { mutableStateOf<CaptchaTarget?>(null) }
        var chaptersTarget by remember { mutableStateOf<ChaptersTarget?>(null) }
        var downloadedWorkId by remember { mutableStateOf<String?>(null) }
        var coverTarget by remember { mutableStateOf<CoverTarget?>(null) }
        var settingsSection by remember { mutableStateOf<SettingsSection?>(null) }
        var sourceBrowseId by remember { mutableStateOf<String?>(null) }
        var profileOpen by remember { mutableStateOf(false) }

        // Notification tap → open the work page it announced.
        val pendingWork by container.pendingWork.collectAsState()
        LaunchedEffect(pendingWork) {
            pendingWork?.let {
                workTarget = it
                container.pendingWork.value = null
            }
        }
        // Google sign-in return (v1.4.1): the deep link landed — complete
        // the PKCE exchange. Success flips the auth state by itself; a
        // failure becomes a localised notice on the profile screen.
        val pendingAuthRedirect by container.pendingAuthRedirect.collectAsState()
        LaunchedEffect(pendingAuthRedirect) {
            pendingAuthRedirect?.let { uri ->
                container.pendingAuthRedirect.value = null
                val result = container.cloudSync.completeGoogleSignIn(uri)
                if (result is com.ahmed.mangatower.cloud.CloudResult.Err) {
                    container.cloudSync.setAuthNotice(result.kind)
                }
            }
        }
        // Re-read library state (progress %, history) whenever an overlay closes.
        var refreshKey by remember { mutableStateOf(0) }
        LaunchedEffect(workTarget, readerTarget) {
            if (workTarget == null && readerTarget == null) refreshKey++
        }
        // Cloud sync (v1.4.0): reading sessions change progress/stats —
        // when overlays close, schedule a debounced push (signed-in only;
        // the manager no-ops when signed out).
        LaunchedEffect(refreshKey) {
            if (refreshKey > 0) container.cloudSync.scheduleSync()
        }

        val openWork: (WorkTarget) -> Unit = { workTarget = it }
        val openCaptcha: (CaptchaTarget) -> Unit = { captchaTarget = it }

        GlowBackground(settings) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                // Continue-reading hero card (point B): only on the start
                // tab, only when something has actually been read.
                val isStartTab = Tab.entries.firstOrNull { it.startPage == settings.startPage } == tab
                if (isStartTab && readerTarget == null && workTarget == null) {
                    ContinueReadingCard(
                        container = container,
                        settings = settings,
                        onContinue = { target -> readerTarget = target },
                        onOpenWork = { target -> workTarget = target },
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    androidx.compose.runtime.key(refreshKey) {
                    when (tab) {
                        Tab.LATEST -> LatestScreen(container, settings, onSearch = { searchOpen = true }, onOpenWork = openWork)
                        Tab.SOURCES -> SourcesScreen(
                            container, settings,
                            onSearch = { searchOpen = true },
                            onOpenSource = { sourceBrowseId = it },
                        )
                        Tab.FAVOURITES -> FavouritesScreen(container, settings, onSearch = { searchOpen = true }, onOpenWork = openWork)
                        Tab.HOME -> HomeScreen(
                            container, settings,
                            onSearch = { searchOpen = true },
                            onOpenDownloadedWork = { downloadedWorkId = it },
                        )
                        Tab.HISTORY -> HistoryScreen(container, settings, onSearch = { searchOpen = true }, onOpenWork = openWork)
                        Tab.SETTINGS -> {
                            val section = settingsSection
                            if (section == null) {
                                SettingsHubScreen(
                                    container, settings,
                                    onOpenSection = { settingsSection = it },
                                    onOpenProfile = { profileOpen = true },
                                )
                            } else {
                                SettingsSectionScreen(
                                    container, settings, section,
                                    onBack = { settingsSection = null },
                                    onOpenCaptcha = openCaptcha,
                                )
                            }
                        }
                    }
                    }
                }
                if (readerTarget == null) {
                    GlassBottomBar(
                        tab = tab,
                        onSelect = { tab = it; settingsSection = null },
                        settings = settings,
                    )
                }
            }
        }

        // ---- full-screen overlays ----
        if (searchOpen) {
            BackHandler { searchOpen = false }
            SearchOverlay(
                container, settings,
                onClose = { searchOpen = false },
                onOpenWork = { searchOpen = false; openWork(it) },
            )
        }
        sourceBrowseId?.let { sourceId ->
            BackHandler(enabled = workTarget == null && captchaTarget == null) { sourceBrowseId = null }
            SourceBrowseScreen(
                container, settings, sourceId,
                onBack = { sourceBrowseId = null },
                onOpenWork = openWork,
                onOpenCaptcha = openCaptcha,
            )
        }
        if (profileOpen) {
            BackHandler { profileOpen = false }
            ProfileScreen(
                container, settings,
                onBack = { profileOpen = false },
            )
        }
        workTarget?.let { target ->
            BackHandler(
                enabled = readerTarget == null && captchaTarget == null &&
                    chaptersTarget == null && coverTarget == null,
            ) { workTarget = null }
            WorkScreen(
                container, settings, target,
                onBack = { workTarget = null },
                onOpenReader = { readerTarget = it },
                onOpenCaptcha = openCaptcha,
                onOpenChapters = { chaptersTarget = it },
                onOpenCover = { coverTarget = it },
            )
        }
        downloadedWorkId?.let { workId ->
            BackHandler(
                enabled = readerTarget == null && chaptersTarget == null && coverTarget == null,
            ) { downloadedWorkId = null }
            DownloadedWorkScreen(
                container, settings, workId,
                onBack = { downloadedWorkId = null },
                onOpenReader = { readerTarget = it },
                onOpenChapters = { chaptersTarget = it },
                onOpenCover = { coverTarget = it },
            )
        }
        coverTarget?.let { target ->
            BackHandler { coverTarget = null }
            CoverViewerScreen(
                container, settings, target,
                onClose = { coverTarget = null },
            )
        }
        chaptersTarget?.let { target ->
            BackHandler(enabled = readerTarget == null) { chaptersTarget = null }
            com.ahmed.mangatower.ui.screens.ChaptersScreen(
                container, settings, target,
                onBack = { chaptersTarget = null },
                onOpenReader = { readerTarget = it },
            )
        }
        captchaTarget?.let { target ->
            BackHandler { captchaTarget = null }
            CaptchaScreen(container, target, onDone = { captchaTarget = null })
        }
        readerTarget?.let { target ->
            BackHandler { readerTarget = null }
            ReaderScreen(
                container, settings, target,
                onBack = { readerTarget = null },
                onOpenCaptcha = openCaptcha,
            )
        }

        // ---- update dialog (research batch #9 + backup-before-update #3) ----
        updateInfo?.let { info ->
            UpdateDialog(
                container = container,
                info = info,
                currentVersion = currentVersion,
                onDismiss = { updateInfo = null },
                onSkip = {
                    container.settingsStore.update { it.copy(skippedUpdateVersion = info.version) }
                    updateInfo = null
                },
            )
        }

        // ---- crash report from the previous run (v1.3.1 diagnostic build):
        // shown once per recorded crash; Settings → About keeps it until
        // deleted. A Dialog window, so it renders above the lock gate too —
        // Ahmed must be able to reach it and send the report out. ----
        var crashReport by remember { mutableStateOf<String?>(null) }
        var crashChecked by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (!crashChecked) {
                crashChecked = true
                crashReport = runCatching {
                    com.ahmed.mangatower.diagnostics.CrashRecorder.pendingReport(context)
                }.getOrNull()
            }
        }
        crashReport?.let { report ->
            com.ahmed.mangatower.ui.components.CrashReportDialog(
                report = report,
                onClose = {
                    runCatching {
                        com.ahmed.mangatower.diagnostics.CrashRecorder.markShown(context)
                    }
                    crashReport = null
                },
            )
        }

        // ---- app lock gate: covers everything until unlocked ----
        if (locked && settings.appLockEnabled) {
            LockScreen(settings = settings, onUnlocked = { locked = false })
        }
    }
}

/** Biometric / device-credential gate (v1.1). Fails open: if the platform
 *  reports nothing can authenticate, the lock lifts instead of trapping
 *  the user outside their own app. */
@Composable
private fun LockScreen(
    settings: com.ahmed.mangatower.settings.AppSettings,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? androidx.fragment.app.FragmentActivity
    var attempted by remember { mutableStateOf(false) }

    fun prompt() {
        val act = activity ?: run { onUnlocked(); return }
        val manager = androidx.biometric.BiometricManager.from(act)
        val authenticators = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG or
            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (manager.canAuthenticate(authenticators) !=
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
        ) {
            onUnlocked()
            return
        }
        val promptInfo = androidx.biometric.BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(R.string.lock_prompt_title))
            .setSubtitle(context.getString(R.string.lock_prompt_subtitle))
            .setAllowedAuthenticators(authenticators)
            .build()
        val biometric = androidx.biometric.BiometricPrompt(
            act,
            androidx.core.content.ContextCompat.getMainExecutor(act),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: androidx.biometric.BiometricPrompt.AuthenticationResult,
                ) {
                    onUnlocked()
                }
            },
        )
        runCatching { biometric.authenticate(promptInfo) }.onFailure { onUnlocked() }
    }

    LaunchedEffect(Unit) {
        if (!attempted) {
            attempted = true
            prompt()
        }
    }
    GlowBackground(settings) {
    Box(
        modifier = Modifier.fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Filled.Lock, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                stringResource(R.string.lock_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.Button(onClick = { prompt() }) {
                Text(stringResource(R.string.lock_unlock))
            }
        }
    }
    }
}

/** "أكمل القراءة" hero card (point B): the last-read work, one tap straight
 *  back into the reader at the saved page. Absent when nothing was read. */
@Composable
private fun ContinueReadingCard(
    container: AppContainer,
    settings: com.ahmed.mangatower.settings.AppSettings,
    onContinue: (ReaderTarget) -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { tick++ }
    val last = remember(tick) {
        container.libraryStore.history().firstOrNull()?.let { progress ->
            val entry = container.libraryStore.work(progress.workId)
            if (entry != null && progress.lastChapterUrl != null) Triple(entry, progress, tick) else null
        }
    } ?: return
    val (entry, progress, _) = last
    val binding = entry.preferredBinding
    com.ahmed.mangatower.ui.components.GlassCard(
        settings,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .clickable {
                    // Rebuild the reader target from stored chapters; fall
                    // back to the work page when the copy is unknown.
                    val stored = container.libraryStore.chapters(entry.workId)
                    val bindingNow = entry.preferredBinding
                    if (bindingNow != null && stored.isNotEmpty()) {
                        val chapters = stored.map {
                            com.ahmed.mangatower.model.Chapter(
                                url = it.url, name = it.name, number = it.number,
                            )
                        }
                        val chapter = chapters.firstOrNull { it.url == progress.lastChapterUrl }
                            ?: chapters.first()
                        onContinue(
                            ReaderTarget(
                                workId = entry.workId,
                                workTitle = entry.title,
                                sourceId = bindingNow.sourceId,
                                chapter = chapter,
                                chapters = chapters,
                                startPage = progress.lastPageIndex,
                            ),
                        )
                    } else {
                        onOpenWork(
                            WorkTarget(
                                workId = entry.workId,
                                title = entry.title,
                                thumbnailUrl = entry.thumbnailUrl,
                                sourceId = binding?.sourceId,
                                workUrl = binding?.mangaUrl,
                            ),
                        )
                    }
                }
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Box(
                modifier = Modifier.size(width = 46.dp, height = 64.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            ) {
                if (entry.thumbnailUrl != null) {
                    coil3.compose.AsyncImage(
                        model = entry.thumbnailUrl,
                        contentDescription = entry.title,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.continue_card_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    entry.title,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    stringResource(
                        R.string.continue_card_chapter,
                        com.ahmed.mangatower.ui.components.formatChapterNumber(progress.lastChapterNumber),
                    ) + " • " + stringResource(
                        R.string.progress_percent, (progress.fractionRead * 100).toInt(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Filled.PlayArrow, null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/** Update-available dialog with the back-up-before-updating surface. */
@Composable
private fun UpdateDialog(
    container: AppContainer,
    info: com.ahmed.mangatower.update.ReleaseInfo,
    currentVersion: String,
    onDismiss: () -> Unit,
    onSkip: () -> Unit,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var backedUp by remember { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_available_title)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.update_available_text, info.version, currentVersion),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        info.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6,
                    )
                }
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.OutlinedButton(
                    enabled = !backedUp,
                    onClick = {
                        scope.launch {
                            runCatching { container.backupRepository.writeAutoBackup() }
                            backedUp = true
                        }
                    },
                ) {
                    Text(
                        stringResource(
                            if (backedUp) R.string.update_backup_done else R.string.update_backup_first,
                        ),
                    )
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(info.downloadUrl),
                        ),
                    )
                }
                onDismiss()
            }) { Text(stringResource(R.string.update_download)) }
        },
        dismissButton = {
            Row {
                androidx.compose.material3.TextButton(onClick = onSkip) {
                    Text(stringResource(R.string.update_skip))
                }
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.update_later))
                }
            }
        },
    )
}

/** Glass bottom bar — SIX destinations since v1.4.0 (Ahmed's order:
 *  latest, sources, downloads, favourites, history, settings). The bar is
 *  a custom Row, not Material's NavigationBar, so six items fit fine. */
@Composable
private fun GlassBottomBar(tab: Tab, onSelect: (Tab) -> Unit, settings: com.ahmed.mangatower.settings.AppSettings) {
    val items: List<Triple<Tab, ImageVector, String>> = listOf(
        Triple(Tab.LATEST, Icons.Filled.Update, stringResource(R.string.tab_latest)),
        Triple(Tab.SOURCES, Icons.Filled.Source, stringResource(R.string.tab_sources)),
        Triple(Tab.HOME, Icons.Filled.Download, stringResource(R.string.tab_home)),
        Triple(Tab.FAVOURITES, Icons.Filled.Favorite, stringResource(R.string.tab_favourites)),
        Triple(Tab.HISTORY, Icons.Filled.History, stringResource(R.string.tab_history)),
        Triple(Tab.SETTINGS, Icons.Filled.Settings, stringResource(R.string.tab_settings)),
    )
    val accent = accentColor(settings.themeColor, settings.themeMode == com.ahmed.mangatower.settings.ThemeMode.DARK)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .glassSurface(settings, 28)
                .padding(vertical = 8.dp, horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (itemTab, icon, label) ->
                val selected = itemTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onSelect(itemTab) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            icon, label,
                            tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(23.dp),
                        )
                        if (itemTab == Tab.SOURCES && settings.extensionUpdatesAvailable > 0) {
                            Box(
                                modifier = Modifier
                                    .size(15.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accent),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    settings.extensionUpdatesAvailable.toString(),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
