package com.ahmed.mangatower.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.library.LibraryEntry
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.source.ChallengeRequiredException
import com.ahmed.mangatower.ui.CaptchaTarget
import com.ahmed.mangatower.ui.WorkTarget
import com.ahmed.mangatower.ui.components.GlassCard
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.TabTopBar
import com.ahmed.mangatower.ui.theme.accentColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale

/** Display name of a source's content language, in the UI locale. */
@Composable
private fun sourceLanguageLabel(container: AppContainer, sourceId: String): String {
    // Extension sources (v2.0) are not in the registry config; the bundled
    // set is Arabic-only by construction.
    val code = container.registry.config.sources.firstOrNull { it.id == sourceId }?.language
        ?: if (sourceId.startsWith("ext-")) "ar" else return "—"
    val uiLocale = LocalConfiguration.current.locales[0]
    return Locale.forLanguageTag(code).getDisplayLanguage(uiLocale).ifBlank { code }
}

/**
 * Sources tab (v1.4.0): a grid of the ENABLED sources (letter badge, name,
 * content language). Tapping one opens its browse screen. Enabling,
 * disabling and reordering sources stays in Settings → Sources, exactly
 * as before — this tab is for browsing, not managing.
 */
@Composable
fun SourcesScreen(
    container: AppContainer,
    settings: AppSettings,
    onSearch: () -> Unit,
    onOpenSource: (String) -> Unit,
) {
    // Recompose when the background extension load lands (v2.0).
    val bridges by container.extensionBridges.collectAsState()
    val sources = remember(settings.sourceEnabled, settings.sourceOrder, settings.sourceMode, bridges) { container.enabledSources() }
    val accent = accentColor(
        settings.themeColor,
        settings.themeMode == com.ahmed.mangatower.settings.ThemeMode.DARK,
    )
    Column(Modifier.fillMaxSize()) {
        TabTopBar(stringResource(R.string.tab_sources), settings, onSearch, stringResource(R.string.search_hint))
        SourceModePicker(container, settings)
        ExtensionUpdateCard(container, settings)
        if (sources.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.sources_none_enabled),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(sources, key = { it.id }) { source ->
                GlassCard(settings, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenSource(source.id) }
                            .padding(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                source.name.trim().firstOrNull()?.uppercase() ?: "?",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            source.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        Text(
                            stringResource(
                                R.string.source_language_label,
                                sourceLanguageLabel(container, source.id),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Source-mode selector (v2.1 stage 3): the SAME persisted setting is
 * offered at the top of the Sources tab and in Settings → Sources. Four
 * states — All (default) or one of the three source sets. Switching
 * never touches pins, favourites or progress (keyed by work, not set).
 */
@Composable
fun SourceModePicker(container: AppContainer, settings: AppSettings) {
    val options = listOf(
        com.ahmed.mangatower.config.SourceMode.ALL to stringResource(R.string.source_mode_all),
        com.ahmed.mangatower.config.SourceMode.EXTENDED to stringResource(R.string.source_mode_extended),
        com.ahmed.mangatower.config.SourceMode.ALTERNATIVE to stringResource(R.string.source_mode_alternative),
        com.ahmed.mangatower.config.SourceMode.APP to stringResource(R.string.source_mode_app),
    )
    androidx.compose.foundation.lazy.LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        items(options, key = { it.first.name }) { (mode, label) ->
            val selected = settings.sourceMode == mode
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                        else Color.White.copy(alpha = 0.07f),
                    )
                    .clickable {
                        container.settingsStore.update { it.copy(sourceMode = mode) }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    label,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/**
 * Browse one source (v1.4.0): its latest updates, plus a search scoped to
 * this source only. Results open the normal work page (which then runs
 * the usual verified all-source check). A shielded source offers the
 * WebView verification instead of an error.
 */
@OptIn(FlowPreview::class)
@Composable
fun SourceBrowseScreen(
    container: AppContainer,
    settings: AppSettings,
    sourceId: String,
    onBack: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
    onOpenCaptcha: (CaptchaTarget) -> Unit,
) {
    val source = remember(sourceId) { container.sourceById(sourceId) }
    var query by remember { mutableStateOf("") }
    val results = remember { mutableStateListOf<Manga>() }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var siteDown by remember { mutableStateOf(false) }
    var challenge by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var retryTick by remember { mutableStateOf(0) }

    suspend fun load(block: suspend () -> List<Manga>) {
        loading = true
        failed = false
        siteDown = false
        challenge = false
        try {
            val found = block()
            results.clear()
            results.addAll(found)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ChallengeRequiredException) {
            challenge = true
        } catch (e: com.ahmed.mangatower.source.SourceSiteDownException) {
            // v1.4.2: honest state — the site itself is unreachable, which
            // is NOT "nothing here yet" and not a generic failure either.
            siteDown = true
        } catch (e: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(sourceId) {
        if (source == null) {
            failed = true
            loading = false
        }
    }
    // The query flow also performs the initial latest-updates load:
    // snapshotFlow emits the current (blank) query as soon as collection
    // starts, and a retry restarts collection via retryTick.
    LaunchedEffect(sourceId, retryTick) {
        snapshotFlow { query }
            .debounce(450)
            .distinctUntilChanged()
            .collect { q ->
                val src = source ?: return@collect
                searched = q.isNotBlank()
                if (q.isBlank()) {
                    load { src.latestUpdates() }
                } else {
                    load { src.search(q) }
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f))
            .statusBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack,
                )
                Text(
                    source?.name ?: "",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                    maxLines = 1,
                )
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(stringResource(R.string.source_browse_search_hint, source?.name ?: ""))
                    },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = {
                        if (loading) CircularProgressIndicator(modifier = Modifier.padding(8.dp))
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { }),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.12f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.08f),
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)),
                )
            }
            Spacer(Modifier.height(6.dp))
            when {
                challenge -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.height(24.dp))
                        Icon(
                            Icons.Filled.Shield, null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.source_browse_challenge),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(onClick = {
                            val src = source ?: return@Button
                            onOpenCaptcha(CaptchaTarget(src.id, src.verificationUrl))
                        }) {
                            Text(stringResource(R.string.source_browse_verify))
                        }
                    }
                }
                loading && results.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                siteDown -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                stringResource(R.string.source_site_down),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { retryTick++ }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
                failed -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                stringResource(R.string.source_browse_failed),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = { retryTick++ }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
                results.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(
                                if (searched) R.string.search_no_results else R.string.source_browse_empty,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    WorkGrid(
                        works = results.map { manga ->
                            WorkTarget(
                                workId = LibraryEntry.workIdFor(manga.title),
                                title = manga.title,
                                thumbnailUrl = manga.thumbnailUrl,
                                sourceId = manga.sourceId,
                                workUrl = manga.url,
                                // Opened from THIS source's browse / in-source
                                // search: it becomes the work's primary source.
                                fromSourceContext = true,
                            )
                        },
                        container = container,
                        settings = settings,
                        onOpenWork = onOpenWork,
                        emptyText = "",
                    )
                }
            }
        }
    }
}
