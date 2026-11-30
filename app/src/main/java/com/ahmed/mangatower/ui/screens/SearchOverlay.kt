package com.ahmed.mangatower.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.search.SearchEvent
import com.ahmed.mangatower.search.UnifiedWork
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.WorkTarget
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.WorkCard
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Google-like search overlay: a rounded capsule on a glass sheet. Typing runs
 * the backend unified search — the first responding source's results render
 * immediately and keep merging in the background (preferred copy = the one
 * with the most chapters).
 */
@OptIn(FlowPreview::class)
@Composable
fun SearchOverlay(
    container: AppContainer,
    settings: AppSettings,
    onClose: () -> Unit,
    onOpenWork: (WorkTarget) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val results = remember { mutableStateListOf<UnifiedWork>() }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    // Focus is requested from the TextField's onGloballyPositioned (below),
    // NOT from a LaunchedEffect: requestFocus() before the focusRequester
    // modifier node is attached throws IllegalStateException ("FocusRequester
    // is not initialized") and, uncaught in an effect, kills the app the
    // moment the overlay opens (v1.2.1 crash on tapping the search icon).
    var focusRequested by remember { mutableStateOf(false) }

    LaunchedEffect(settings.sourceEnabled, settings.preferredSourceId) {
        snapshotFlow { query }
            .debounce(450)
            .distinctUntilChanged()
            .collect { q ->
                results.clear()
                searched = q.isNotBlank()
                if (q.isBlank()) {
                    searching = false
                    return@collect
                }
                searching = true
                // The search path must never crash the app: the aggregator
                // already converts per-source failures into events, and this
                // guard contains anything else (aggregator construction
                // included). A contained failure just ends the search —
                // whatever results already arrived stay on screen.
                try {
                    container.aggregator().search(q).collect { event ->
                        when (event) {
                            is SearchEvent.Snapshot -> {
                                results.clear()
                                results.addAll(event.works)
                            }
                            is SearchEvent.SourceFailed -> Unit
                            is SearchEvent.Complete -> searching = false
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Degrade silently to the results/no-results state.
                } finally {
                    searching = false
                }
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
            .statusBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onClose)
                Spacer(Modifier.height(0.dp).weight(0f))
                Box(Modifier.weight(1f).padding(start = 12.dp)) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = {
                            if (searching) CircularProgressIndicator(modifier = Modifier.padding(8.dp))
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .focusRequester(focusRequester)
                            .onGloballyPositioned {
                                // The node is laid out here, so the
                                // FocusRequester is attached; runCatching
                                // covers a detach racing this callback.
                                if (!focusRequested) {
                                    focusRequested = true
                                    runCatching { focusRequester.requestFocus() }
                                }
                            },
                    )
                }
            }
            if (searched && results.isEmpty() && !searching) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.search_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(results, key = { it.workId }) { work ->
                        val preferred = work.preferred
                        WorkCard(
                            title = work.title,
                            thumbnailUrl = preferred.manga.thumbnailUrl,
                            progressFraction = container.libraryStore.progress(work.workId)
                                ?.fractionRead?.takeIf { it > 0f },
                            settings = settings,
                            subtitle = stringResource(
                                R.string.search_chapters_count,
                                work.copies.maxOfOrNull { it.chapterCount ?: 0 } ?: 0,
                            ),
                            onClick = {
                                onOpenWork(
                                    WorkTarget(
                                        workId = work.workId,
                                        title = work.title,
                                        thumbnailUrl = preferred.manga.thumbnailUrl,
                                        sourceId = preferred.manga.sourceId,
                                        workUrl = preferred.manga.url,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
