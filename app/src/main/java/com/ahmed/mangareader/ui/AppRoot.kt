package com.ahmed.mangareader.ui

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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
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
import com.ahmed.mangareader.R
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.settings.OrientationPolicy
import com.ahmed.mangareader.settings.StartPage
import com.ahmed.mangareader.ui.components.GlowBackground
import com.ahmed.mangareader.ui.components.glassSurface
import com.ahmed.mangareader.ui.screens.CaptchaScreen
import com.ahmed.mangareader.ui.screens.FavouritesScreen
import com.ahmed.mangareader.ui.screens.HistoryScreen
import com.ahmed.mangareader.ui.screens.HomeScreen
import com.ahmed.mangareader.ui.screens.LatestScreen
import com.ahmed.mangareader.ui.screens.ReaderScreen
import com.ahmed.mangareader.ui.screens.SearchOverlay
import com.ahmed.mangareader.ui.screens.SettingsHubScreen
import com.ahmed.mangareader.ui.screens.SettingsSection
import com.ahmed.mangareader.ui.screens.SettingsSectionScreen
import com.ahmed.mangareader.ui.screens.WorkScreen
import com.ahmed.mangareader.ui.theme.MangaReaderTheme
import com.ahmed.mangareader.ui.theme.accentColor
import com.ahmed.mangareader.work.AutoBackupScheduler

enum class Tab(val startPage: StartPage?) {
    LATEST(StartPage.LATEST),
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

    MangaReaderTheme(settings) {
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
        var settingsSection by remember { mutableStateOf<SettingsSection?>(null) }
        // Re-read library state (progress %, history) whenever an overlay closes.
        var refreshKey by remember { mutableStateOf(0) }
        LaunchedEffect(workTarget, readerTarget) {
            if (workTarget == null && readerTarget == null) refreshKey++
        }

        val openWork: (WorkTarget) -> Unit = { workTarget = it }
        val openCaptcha: (CaptchaTarget) -> Unit = { captchaTarget = it }

        GlowBackground(settings) {
            Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Box(modifier = Modifier.weight(1f)) {
                    androidx.compose.runtime.key(refreshKey) {
                    when (tab) {
                        Tab.LATEST -> LatestScreen(container, settings, onSearch = { searchOpen = true }, onOpenWork = openWork)
                        Tab.FAVOURITES -> FavouritesScreen(container, settings, onSearch = { searchOpen = true }, onOpenWork = openWork)
                        Tab.HOME -> HomeScreen(
                            container, settings,
                            onSearch = { searchOpen = true },
                            onOpenWork = openWork,
                            onReadDownload = { record, chapter ->
                                readerTarget = ReaderTarget(
                                    workId = record.workId,
                                    workTitle = record.workTitle,
                                    sourceId = record.sourceId,
                                    chapter = chapter,
                                    download = record,
                                )
                            },
                        )
                        Tab.HISTORY -> HistoryScreen(container, settings, onSearch = { searchOpen = true }, onOpenWork = openWork)
                        Tab.SETTINGS -> {
                            val section = settingsSection
                            if (section == null) {
                                SettingsHubScreen(settings, onOpenSection = { settingsSection = it })
                            } else {
                                SettingsSectionScreen(
                                    container, settings, section,
                                    onBack = { settingsSection = null },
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
        workTarget?.let { target ->
            BackHandler(enabled = readerTarget == null && captchaTarget == null) { workTarget = null }
            WorkScreen(
                container, settings, target,
                onBack = { workTarget = null },
                onOpenReader = { readerTarget = it },
                onOpenCaptcha = openCaptcha,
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
    }
}

/** Glass bottom bar — EXACTLY 5 destinations (Ahmed's spec; Material caps at 5). */
@Composable
private fun GlassBottomBar(tab: Tab, onSelect: (Tab) -> Unit, settings: com.ahmed.mangareader.settings.AppSettings) {
    val items: List<Triple<Tab, ImageVector, String>> = listOf(
        Triple(Tab.LATEST, Icons.Filled.Update, stringResource(R.string.tab_latest)),
        Triple(Tab.FAVOURITES, Icons.Filled.Favorite, stringResource(R.string.tab_favourites)),
        Triple(Tab.HOME, Icons.Filled.Home, stringResource(R.string.tab_home)),
        Triple(Tab.HISTORY, Icons.Filled.History, stringResource(R.string.tab_history)),
        Triple(Tab.SETTINGS, Icons.Filled.Settings, stringResource(R.string.tab_settings)),
    )
    val accent = accentColor(settings.themeColor, settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK)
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
                    Icon(
                        icon, label,
                        tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(23.dp),
                    )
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
