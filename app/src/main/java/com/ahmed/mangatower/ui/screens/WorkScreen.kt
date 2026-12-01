package com.ahmed.mangatower.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.library.ChapterSync
import com.ahmed.mangatower.library.LibraryEntry
import com.ahmed.mangatower.library.ReadingTimeEstimator
import com.ahmed.mangatower.library.SourceBinding
import com.ahmed.mangatower.library.WorkProgress
import com.ahmed.mangatower.library.WorkUpdates
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.search.CopyCandidate
import com.ahmed.mangatower.search.DefaultSourcePolicy
import com.ahmed.mangatower.search.WorkCopyResolver
import com.ahmed.mangatower.search.WorkIdentityVerifier
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.source.ChallengeRequiredException
import com.ahmed.mangatower.ui.CaptchaTarget
import com.ahmed.mangatower.ui.ChaptersTarget
import com.ahmed.mangatower.ui.CoverTarget
import com.ahmed.mangatower.ui.ReaderTarget
import com.ahmed.mangatower.ui.WorkTarget
import com.ahmed.mangatower.ui.components.DownloadsQueueCard
import com.ahmed.mangatower.ui.components.GlassCard
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.GlowBackground
import com.ahmed.mangatower.ui.components.formatChapterNumber
import com.ahmed.mangatower.ui.components.glassSurface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A verified copy of the work, as shown in the source selector. Only
 *  copies that passed [WorkIdentityVerifier] ever appear here (v1.2.1). */
private data class UiCopy(
    val candidate: CopyCandidate,
    val sourceName: String,
    val needsCaptcha: Boolean = false,
    val challengeHit: Boolean = false,
) {
    val sourceId: String get() = candidate.manga.sourceId
    val chapterCount: Int? get() = candidate.chapterCount
}

/** Load failure kinds — rendered from string resources only. Raw exception
 *  text must never reach the UI (v1.2.1: a raw coroutine-cancellation
 *  message was drawn on this screen). */
private enum class LoadErrorKind { CHALLENGE, FAILED }

/**
 * Work page. Opening it runs the deep all-source check (Ahmed's spec): every
 * enabled source is searched for this work, copies merge here, and the copy
 * with the most chapters is preferred unless the user pinned a source
 * (globally, per work, or right here). Sources are otherwise invisible —
 * this selector is the one place they surface, as spec'd.
 *
 * v1.1 layout (Ahmed's points 2–5 + B): downloads progress on top; status +
 * estimated reading time ABOVE the description; genres BELOW it; one
 * primary button that is "بدء القراءة" before any reading and morphs into
 * "أكمل • الفصل N" afterwards; a download-all card (all / unread only);
 * chapters live on their own screen behind the chapters entry row.
 *
 * v1.2.1 identity model (P0 fix): the copy the user OPENED is the identity
 * anchor — title, cover, description, genres, status and author always
 * come from it and are never replaced. The deep check runs in the
 * background and may only upgrade the displayed CHAPTERS, and only to a
 * copy that [WorkIdentityVerifier] proved is the same work (exact
 * normalised-title match plus an independent second signal); the upgrade
 * is applied in a single atomic state swap. Unverified candidates are
 * ignored entirely. (v1.2.0 let an unrelated work from another source —
 * different title, 168 chapters — take over this page.)
 */
@Composable
fun WorkScreen(
    container: AppContainer,
    settings: AppSettings,
    target: WorkTarget,
    onBack: () -> Unit,
    onOpenReader: (ReaderTarget) -> Unit,
    onOpenCaptcha: (CaptchaTarget) -> Unit,
    onOpenChapters: (ChaptersTarget) -> Unit,
    onOpenCover: (CoverTarget) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val favourites by container.favouritesStore.state.collectAsState()
    val downloads by container.downloadsStore.state.collectAsState()

    // ---- v1.2.1 state: identity anchored to the opened copy ----
    /** Details of the OPENED copy only — the sole source of identity data. */
    var baseDetails by remember { mutableStateOf<Manga?>(null) }
    /** Verified same-work copies (base first); unverified candidates never land here. */
    var uiCopies by remember { mutableStateOf<List<UiCopy>>(emptyList()) }
    /** The copy the resolver chose for chapters in Auto mode. */
    var autoSourceId by remember { mutableStateOf<String?>(null) }
    /** Sources whose deep-check search hit a verification challenge. They
     *  contribute nothing but a shield chip that opens the captcha screen. */
    var challengeSourceIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var checkingSources by remember { mutableStateOf(true) }
    /** null = Auto (resolver's choice / user pin), otherwise an explicit source id chosen here. */
    var manualSource by remember { mutableStateOf<String?>(null) }
    var displayChapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
    var displaySourceId by remember { mutableStateOf<String?>(null) }
    var chaptersLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<LoadErrorKind?>(null) }
    var loadRetryTick by remember { mutableStateOf(0) }
    var listsDialog by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var downloadMessage by remember { mutableStateOf<String?>(null) }

    val isFavourite = favourites.favouritedAtByWork.containsKey(target.workId)
    // (The effective pin is computed fresh inside the load effect — v1.4.3
    // Fix 1 — because a source-context entry writes a new pin there first.)

    /** The opened copy as a seed (before its details load): the navigation
     *  target's copy, else the stored preferred binding. */
    val seedManga = remember(target.workId, target.sourceId, target.workUrl) {
        val stored = container.libraryStore.work(target.workId)
        val sid = target.sourceId ?: stored?.preferredBinding?.sourceId
        val surl = target.workUrl ?: stored?.preferredBinding?.mangaUrl
        if (sid != null && surl != null) {
            Manga(
                sourceId = sid, url = surl,
                title = target.title, thumbnailUrl = target.thumbnailUrl,
            )
        } else null
    }

    fun sourceName(id: String): String =
        container.registry.config.sources.firstOrNull { it.id == id }?.name ?: id

    /** v1.3.0: persist the identity copy's details (description, status,
     *  genres, source language) into the library entry, so the offline
     *  downloaded-work details screen can render them later. Identity copy
     *  ONLY — the v1.2.1 rule: no other copy's data ever lands here. */
    fun captureDetails(identity: Manga?) {
        if (identity == null) return
        val entry = container.libraryStore.work(target.workId) ?: return
        var updated = entry
        val genres = identity.genres.filter { it.isNotBlank() }
        if (genres.isNotEmpty() && updated.genres != genres) {
            updated = updated.copy(genres = genres)
        }
        val desc = identity.description?.takeIf { it.isNotBlank() }
        if (desc != null && updated.description != desc) {
            updated = updated.copy(description = desc)
        }
        if (identity.status != MangaStatus.UNKNOWN && updated.status != identity.status) {
            updated = updated.copy(status = identity.status)
        }
        val lang = container.registry.config.sources
            .firstOrNull { it.id == identity.sourceId }?.language
        if (lang != null && updated.language != lang) {
            updated = updated.copy(language = lang)
        }
        if (updated != entry) {
            container.libraryStore.upsertWork(updated)
            container.flushLibrary()
        }
    }

    /** Sync a displayed chapter list into the library (read markers follow
     *  chapter numbers across sources), clear the new-chapters badge, and
     *  capture details — from the identity (base) copy only. */
    fun syncDisplayedChapters(fresh: List<Chapter>, identity: Manga?) {
        val stored = container.libraryStore.chapters(target.workId)
        val synced = ChapterSync.sync(stored, fresh)
        container.libraryStore.setChapters(target.workId, synced.chapters)
        container.libraryStore.work(target.workId)?.let { entry ->
            val updated = WorkUpdates.onWorkOpened(entry, fresh.size)
            if (updated != entry) container.libraryStore.upsertWork(updated)
        }
        captureDetails(identity)
        container.flushLibrary()
    }

    /** Persist source bindings (verified copies only) so History/Favourites
     *  can reopen this work. Existing entry fields are preserved. */
    fun persistBindings(copies: List<CopyCandidate>, preferredSourceId: String?) {
        if (copies.isEmpty()) return
        val bindings = copies.map {
            SourceBinding(
                it.manga.sourceId, it.manga.url, it.chapterCount,
                it.manga.sourceId == preferredSourceId,
            )
        }
        val existing = container.libraryStore.work(target.workId)
        val entry = existing?.copy(
            title = target.title,
            thumbnailUrl = target.thumbnailUrl ?: existing.thumbnailUrl,
            bindings = bindings,
        ) ?: LibraryEntry(
            workId = target.workId,
            title = target.title,
            thumbnailUrl = target.thumbnailUrl ?: copies.firstOrNull()?.manga?.thumbnailUrl,
            bindings = bindings,
            addedAtMillis = System.currentTimeMillis(),
        )
        container.libraryStore.upsertWork(entry)
        container.flushLibrary()
    }

    // ---- base load + deep all-source check (v1.2.1) ----
    LaunchedEffect(target.workId, loadRetryTick) {
        checkingSources = true
        loadError = null
        challengeSourceIds = emptySet()
        // v1.4.3 (Fix 1): entering from a specific source's own browse /
        // in-source search makes THAT source this work's primary source.
        // Persist it through the exact v1.4.0 pin write pattern (so it is
        // kept and synced via work_sources) BEFORE the deep check runs,
        // and resolve below with the fresh in-effect value — the
        // composition-captured `pinnedSource` cannot see this write yet.
        val freshSettings = container.settingsStore.settings.value
        val storedPin = freshSettings.perWorkSourceOverride[target.workId]
        val pinToPersist = DefaultSourcePolicy.pinToPersistOnEntry(
            entrySourceId = target.sourceId,
            fromSourceContext = target.fromSourceContext,
            currentPin = storedPin,
        )
        if (pinToPersist != null) {
            container.settingsStore.update { s ->
                s.copy(
                    perWorkSourceOverride = s.perWorkSourceOverride + (target.workId to pinToPersist),
                    perWorkSourcePinnedAt = s.perWorkSourcePinnedAt +
                        (target.workId to System.currentTimeMillis()),
                    perWorkSourceUnpinnedAt = s.perWorkSourceUnpinnedAt - target.workId,
                )
            }
            container.cloudSync.scheduleSync()
        }
        val effectivePin = DefaultSourcePolicy.effectivePinnedSourceId(
            manualSourceId = null,
            perWorkPin = DefaultSourcePolicy.pinAfterEntry(
                target.sourceId, target.fromSourceContext, storedPin,
            ),
            globalPreference = freshSettings.preferredSourceId,
        )
        val seed = seedManga
        val baseSourceId = seed?.sourceId
        val baseUrl = seed?.url

        var baseManga: Manga? = seed
        var baseChapters: List<Chapter> = emptyList()
        var baseChallenge = false
        if (baseSourceId != null && baseUrl != null) {
            val src = container.sourceById(baseSourceId)
            if (src != null) {
                chaptersLoading = true
                try {
                    baseManga = try {
                        src.mangaDetails(baseUrl)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        seed!!
                    }
                    baseChapters = src.chapterList(baseUrl)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ChallengeRequiredException) {
                    loadError = LoadErrorKind.CHALLENGE
                    baseChallenge = true
                } catch (e: Exception) {
                    loadError = LoadErrorKind.FAILED
                } finally {
                    chaptersLoading = false
                }
            }
        }
        val baseCandidate = baseManga?.let {
            CopyCandidate(
                manga = it,
                chapterCount = if (baseChapters.isNotEmpty()) baseChapters.size
                else it.knownChapterCount,
                chapters = baseChapters,
            )
        }

        // Atomic publish of the base state: identity + the base copy's chapters.
        baseDetails = baseManga
        if (baseCandidate != null && baseSourceId != null) {
            uiCopies = listOf(
                UiCopy(
                    baseCandidate, sourceName(baseSourceId),
                    needsCaptcha = container.sourceById(baseSourceId)?.needsCaptcha ?: false,
                    challengeHit = baseChallenge,
                ),
            )
            autoSourceId = baseSourceId
            if (manualSource == null && (displaySourceId == null || displaySourceId == baseSourceId)) {
                displayChapters = baseChapters
                displaySourceId = baseSourceId
                if (baseChapters.isNotEmpty()) syncDisplayedChapters(baseChapters, baseManga)
            }
            persistBindings(listOf(baseCandidate), displaySourceId ?: baseSourceId)
            captureDetails(baseManga)
        }

        // Deep check in the background. It NEVER touches identity: hits are
        // pre-filtered by exact title match, verified strictly by the
        // resolver, and applied in one swap at the end.
        if (baseCandidate != null) {
            val anchor = baseCandidate.manga
            class Outcome(val sourceId: String, val candidate: CopyCandidate?, val challenged: Boolean)
            val outcomes = coroutineScope {
                container.enabledSources()
                    .filter { it.id != baseSourceId }
                    .map { source ->
                        async {
                            try {
                                val hits = source.search(target.title)
                                val hit = hits.firstOrNull { h ->
                                    WorkIdentityVerifier.titleMatches(anchor, h)
                                } ?: return@async Outcome(source.id, null, false)
                                val candidateChapters = runCatching { source.chapterList(hit.url) }
                                    .getOrDefault(emptyList())
                                Outcome(
                                    source.id,
                                    CopyCandidate(
                                        manga = hit,
                                        chapterCount = if (candidateChapters.isNotEmpty()) {
                                            candidateChapters.size
                                        } else hit.knownChapterCount,
                                        chapters = candidateChapters,
                                    ),
                                    false,
                                )
                            } catch (e: ChallengeRequiredException) {
                                Outcome(source.id, null, true)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                // A failing source is simply absent from the check.
                                Outcome(source.id, null, false)
                            }
                        }
                    }.awaitAll()
            }
            val resolved = WorkCopyResolver.resolve(
                base = baseCandidate,
                candidates = outcomes.mapNotNull { it.candidate },
                // The entry-aware pin (Fix 1): the deep check and the
                // most-chapters rule must not override the primary source.
                pinnedSourceId = if (manualSource == null) effectivePin else null,
            )
            // ONE atomic swap: the verified copy list. Chapter upgrades are
            // applied by the display effect below, also as a single swap.
            uiCopies = resolved.verifiedCopies.map { c ->
                UiCopy(
                    c, sourceName(c.manga.sourceId),
                    needsCaptcha = container.sourceById(c.manga.sourceId)?.needsCaptcha ?: false,
                    challengeHit = c.manga.sourceId == baseSourceId && baseChallenge,
                )
            }
            challengeSourceIds = outcomes.filter { it.challenged }.map { it.sourceId }.toSet()
            autoSourceId = resolved.chaptersCopy.manga.sourceId
            persistBindings(resolved.verifiedCopies, displaySourceId)
        }
        checkingSources = false
    }

    // ---- displayed-chapters owner: Auto (resolver/pin) or the manual pick.
    // Every change lands as ONE state swap — no mixed intermediate states. ----
    LaunchedEffect(manualSource, autoSourceId, uiCopies) {
        val wanted = manualSource ?: autoSourceId ?: return@LaunchedEffect
        if (wanted == displaySourceId) return@LaunchedEffect
        val copy = uiCopies.firstOrNull { it.sourceId == wanted } ?: return@LaunchedEffect
        if (copy.candidate.chapters.isNotEmpty()) {
            displayChapters = copy.candidate.chapters
            displaySourceId = wanted
            syncDisplayedChapters(displayChapters, baseDetails)
            return@LaunchedEffect
        }
        val source = container.sourceById(wanted) ?: return@LaunchedEffect
        chaptersLoading = true
        try {
            val fresh = source.chapterList(copy.candidate.manga.url)
            displayChapters = fresh
            displaySourceId = wanted
            if (fresh.isNotEmpty()) syncDisplayedChapters(fresh, baseDetails)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ChallengeRequiredException) {
            loadError = LoadErrorKind.CHALLENGE
            uiCopies = uiCopies.map {
                if (it.sourceId == wanted) it.copy(challengeHit = true, needsCaptcha = true) else it
            }
        } catch (e: Exception) {
            loadError = LoadErrorKind.FAILED
        } finally {
            chaptersLoading = false
        }
    }

    val shownManga = baseDetails ?: seedManga
    val progress = container.libraryStore.progress(target.workId)
    val storedChapters = container.libraryStore.chapters(target.workId)
    val readByUrl = storedChapters.associateBy { it.url }

    // Primary-button model (point B): start vs continue.
    val firstChapter = displayChapters.minByOrNull { it.number ?: Float.MAX_VALUE }
        ?: displayChapters.lastOrNull()
    val continueChapter = progress?.lastChapterUrl?.let { url ->
        displayChapters.firstOrNull { it.url == url }
    }
    val hasProgress = progress != null && progress.lastChapterUrl != null && continueChapter != null

    fun openReader(chapter: Chapter, startPage: Int) {
        val sid = displaySourceId ?: return
        onOpenReader(
            ReaderTarget(
                workId = target.workId, workTitle = target.title,
                sourceId = sid, chapter = chapter,
                chapters = displayChapters, startPage = startPage,
            ),
        )
    }

    fun enqueueChapters(list: List<Chapter>) {
        val sid = displaySourceId ?: return
        val unlocked = list.filter { !it.locked }
        val lockedSkipped = list.size - unlocked.size
        val added = container.downloadsRepository.enqueue(
            settings = settings,
            workId = target.workId,
            workTitle = target.title,
            thumbnailUrl = target.thumbnailUrl,
            sourceId = sid,
            chapters = unlocked,
        )
        downloadMessage = buildString {
            if (added > 0) append(context.getString(R.string.work_download_queued, added))
            if (lockedSkipped > 0) {
                if (isNotEmpty()) append(" • ")
                append(context.getString(R.string.work_download_skipped_locked, lockedSkipped))
            }
            if (added == 0 && lockedSkipped == 0) {
                append(context.getString(R.string.work_download_none_new))
            }
        }
    }

    fun markAll(read: Boolean) {
        scope.launch {
            val current = container.libraryStore.chapters(target.workId)
            if (current.isEmpty()) return@launch
            val updated = current.map {
                it.copy(read = read, lastPageFraction = if (read) 1f else 0f)
            }
            container.libraryStore.setChapters(target.workId, updated)
            val old = container.libraryStore.progress(target.workId)
            container.libraryStore.recordProgress(
                WorkProgress(
                    workId = target.workId,
                    lastChapterUrl = old?.lastChapterUrl,
                    lastChapterNumber = old?.lastChapterNumber,
                    lastPageIndex = if (read) old?.lastPageIndex ?: 0 else 0,
                    fractionRead = ChapterSync.progressOf(updated),
                    lastReadAtMillis = old?.lastReadAtMillis ?: System.currentTimeMillis(),
                ),
            )
            container.flushLibrary()
        }
    }

    // Standing design order: the glow-orb glass background on EVERY screen.
    GlowBackground(settings) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = {
                        scope.launch {
                            container.libraryStore.work(target.workId)
                                ?: container.libraryStore.upsertWork(
                                    LibraryEntry(
                                        workId = target.workId, title = target.title,
                                        thumbnailUrl = target.thumbnailUrl,
                                        addedAtMillis = System.currentTimeMillis(),
                                    ),
                                )
                            container.favouritesStore.setFavourite(target.workId, !isFavourite)
                        }
                    }) {
                        Icon(
                            if (isFavourite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            stringResource(R.string.favourite_add),
                            tint = if (isFavourite) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = { listsDialog = true }) {
                        Icon(Icons.Filled.List, stringResource(R.string.lists_add_to), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, null, tint = MaterialTheme.colorScheme.onSurface)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.work_mark_all_read)) },
                                onClick = { menuOpen = false; markAll(true) },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.work_mark_all_unread)) },
                                onClick = { menuOpen = false; markAll(false) },
                            )
                            // Research batch #6: per-work auto-download toggle
                            // (iOS-style checkmark row — no checkboxes, per the
                            // permanent theme's ممنوعات).
                            val entryNow = container.libraryStore.work(target.workId)
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(R.string.work_auto_download),
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (entryNow?.autoDownloadNew == true) {
                                            Icon(
                                                Icons.Filled.Check, null,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    val entry = container.libraryStore.work(target.workId)
                                    if (entry != null) {
                                        container.libraryStore.upsertWork(
                                            entry.copy(autoDownloadNew = !entry.autoDownloadNew),
                                        )
                                        container.flushLibrary()
                                    }
                                    menuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.work_share)) },
                                onClick = {
                                    menuOpen = false
                                    val shareText = buildString {
                                        append(target.title)
                                        shownManga?.url?.let { append("\n").append(it) }
                                    }
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(intent, null))
                                },
                            )
                        }
                    }
                }
            }
            // ---- active downloads for this work, at the very top (point 5) ----
            item {
                DownloadsQueueCard(
                    container = container,
                    settings = settings,
                    workId = target.workId,
                    showControls = true,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            item {
                Row(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Box(
                        modifier = Modifier.size(width = 110.dp, height = 155.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable(enabled = shownManga?.thumbnailUrl != null) {
                                shownManga?.let { m ->
                                    onOpenCover(
                                        CoverTarget(
                                            title = target.title,
                                            imageUrl = m.thumbnailUrl,
                                            referer = container.sourceById(m.sourceId)?.baseUrl,
                                        ),
                                    )
                                }
                            },
                    ) {
                        if (shownManga?.thumbnailUrl != null) {
                            AsyncImage(
                                model = shownManga.thumbnailUrl, contentDescription = target.title,
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            target.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        shownManga?.author?.let {
                            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (progress != null && progress.fractionRead > 0f) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(R.string.progress_percent, (progress.fractionRead * 100).toInt()),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (checkingSources) {
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    stringResource(R.string.work_checking_sources),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            // ---- status + estimated reading time ABOVE the description (point 4) ----
            val status = shownManga?.status
            if (status != null && status != MangaStatus.UNKNOWN || displayChapters.isNotEmpty()) {
                item {
                    val isArabic = LocalConfiguration.current.locales[0].language == "ar"
                    val knownPages = downloads.records
                        .filter { it.workId == target.workId }
                        .map { it.pageCount }
                    val minutes = ReadingTimeEstimator.estimateMinutes(displayChapters.size, knownPages)
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            if (status != null && status != MangaStatus.UNKNOWN) {
                                Row {
                                    Text(
                                        stringResource(R.string.work_status) + ": ",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        stringResource(
                                            when (status) {
                                                MangaStatus.ONGOING -> R.string.work_status_ongoing
                                                MangaStatus.COMPLETED -> R.string.work_status_completed
                                                MangaStatus.HIATUS -> R.string.work_status_hiatus
                                                MangaStatus.CANCELLED -> R.string.work_status_cancelled
                                                MangaStatus.UNKNOWN -> R.string.work_status_unknown
                                            },
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            if (displayChapters.isNotEmpty() && minutes > 0) {
                                Spacer(Modifier.height(4.dp))
                                Row {
                                    Text(
                                        stringResource(R.string.work_reading_time) + ": ",
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        if (isArabic) ReadingTimeEstimator.formatArabic(minutes)
                                        else ReadingTimeEstimator.formatEnglish(minutes),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            shownManga?.description?.takeIf { it.isNotBlank() }?.let { desc ->
                item {
                    Text(
                        desc,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // ---- genres BELOW the description (point 4) ----
            val genres = shownManga?.genres?.filter { it.isNotBlank() }.orEmpty()
            if (genres.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.work_genres),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(genres, key = { it }) { genre ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .glassSurface(settings, 16)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    genre,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
            // ---- source selector (Auto + one chip per VERIFIED copy) ----
            item {
                Text(
                    stringResource(R.string.work_source),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        SourceChip(
                            label = stringResource(R.string.work_source_auto),
                            selected = manualSource == null,
                            badge = false,
                            settings = settings,
                            onClick = {
                                manualSource = null
                                // v1.4.0: choosing Auto also clears a saved
                                // per-work pin (with an unpin tombstone so
                                // cloud sync does not resurrect it).
                                if (settings.perWorkSourceOverride.containsKey(target.workId)) {
                                    container.settingsStore.update { s ->
                                        s.copy(
                                            perWorkSourceOverride = s.perWorkSourceOverride - target.workId,
                                            perWorkSourcePinnedAt = s.perWorkSourcePinnedAt - target.workId,
                                            perWorkSourceUnpinnedAt = s.perWorkSourceUnpinnedAt +
                                                (target.workId to System.currentTimeMillis()),
                                        )
                                    }
                                    container.cloudSync.scheduleSync()
                                }
                            },
                        )
                    }
                    items(
                        uiCopies.sortedByDescending { it.chapterCount ?: -1 },
                        key = { "copy-" + it.sourceId },
                    ) { copy ->
                        SourceChip(
                            label = buildString {
                                append(copy.sourceName)
                                copy.chapterCount?.let { append(" • $it") }
                            },
                            selected = manualSource == copy.sourceId,
                            badge = copy.needsCaptcha || copy.challengeHit,
                            pinned = settings.perWorkSourceOverride[target.workId] == copy.sourceId,
                            settings = settings,
                            onClick = {
                                if (copy.needsCaptcha || copy.challengeHit) {
                                    val source = container.sourceById(copy.sourceId)
                                    if (source != null) {
                                        onOpenCaptcha(CaptchaTarget(copy.sourceId, source.verificationUrl))
                                    }
                                }
                                manualSource = copy.sourceId
                            },
                        )
                    }
                    // Sources that hit a verification challenge during the
                    // check: a shield chip to verify them — they contribute
                    // nothing else (unverified, v1.2.1).
                    items(challengeSourceIds.sorted(), key = { "challenge-" + it }) { sid ->
                        SourceChip(
                            label = sourceName(sid),
                            selected = false,
                            badge = true,
                            settings = settings,
                            onClick = {
                                val source = container.sourceById(sid)
                                if (source != null) onOpenCaptcha(CaptchaTarget(sid, source.verificationUrl))
                            },
                        )
                    }
                }
                // Pin / unpin (v1.4.0): pinning makes the picked copy this
                // work's default (chapters/reading/downloads) and syncs via
                // work_sources; unpinning returns the work to Auto.
                val pinnedId = settings.perWorkSourceOverride[target.workId]
                when {
                    manualSource != null && manualSource != pinnedId -> {
                        TextButton(
                            onClick = {
                                val id = manualSource!!
                                container.settingsStore.update { s ->
                                    s.copy(
                                        perWorkSourceOverride = s.perWorkSourceOverride + (target.workId to id),
                                        perWorkSourcePinnedAt = s.perWorkSourcePinnedAt +
                                            (target.workId to System.currentTimeMillis()),
                                        perWorkSourceUnpinnedAt = s.perWorkSourceUnpinnedAt - target.workId,
                                    )
                                }
                                container.cloudSync.scheduleSync()
                                manualSource = null
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text(stringResource(R.string.work_pin_source)) }
                    }
                    pinnedId != null -> {
                        TextButton(
                            onClick = {
                                container.settingsStore.update { s ->
                                    s.copy(
                                        perWorkSourceOverride = s.perWorkSourceOverride - target.workId,
                                        perWorkSourcePinnedAt = s.perWorkSourcePinnedAt - target.workId,
                                        perWorkSourceUnpinnedAt = s.perWorkSourceUnpinnedAt +
                                            (target.workId to System.currentTimeMillis()),
                                    )
                                }
                                container.cloudSync.scheduleSync()
                                manualSource = null
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) { Text(stringResource(R.string.work_unpin_source)) }
                    }
                }
                // v2.1 stage 3: the displayed copy's set sits outside the
                // active source mode. The copy still loads — it is THIS
                // work's own copy and library state is keyed by work —
                // but the page says so instead of silently substituting
                // another source's copy (v1.2.1 rule).
                val shownSourceId = displaySourceId ?: seedManga?.sourceId
                if (shownSourceId != null && !container.isModeVisible(shownSourceId)) {
                    Text(
                        stringResource(R.string.work_source_outside_mode),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
            }
            // ---- THE primary button (points 2 + B): start → morphs to continue ----
            if (displaySourceId != null && (firstChapter != null || hasProgress)) {
                item {
                    Button(
                        onClick = {
                            if (hasProgress) openReader(continueChapter!!, progress?.lastPageIndex ?: 0)
                            else if (firstChapter != null) openReader(firstChapter, 0)
                        },
                        enabled = if (hasProgress) true else firstChapter?.locked == false,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Filled.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (hasProgress) {
                                stringResource(
                                    R.string.work_continue_numbered,
                                    formatChapterNumber(progress?.lastChapterNumber ?: continueChapter?.number),
                                )
                            } else {
                                stringResource(R.string.work_start)
                            },
                        )
                    }
                }
            }
            // ---- download-all card (point 3) ----
            if (displaySourceId != null && displayChapters.isNotEmpty()) {
                item {
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Button(
                                onClick = { enqueueChapters(displayChapters) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Download, null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.work_download_all_count, displayChapters.size))
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    enqueueChapters(
                                        displayChapters.filter { readByUrl[it.url]?.read != true },
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Download, null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.work_download_unread))
                            }
                            downloadMessage?.let { message ->
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            // ---- chapters entry → dedicated Chapters screen (point 5) ----
            item {
                GlassCard(
                    settings,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = displaySourceId != null && displayChapters.isNotEmpty()) {
                                val sid = displaySourceId ?: return@clickable
                                onOpenChapters(
                                    ChaptersTarget(
                                        workId = target.workId,
                                        workTitle = target.title,
                                        thumbnailUrl = target.thumbnailUrl,
                                        sourceId = sid,
                                        chapters = displayChapters,
                                    ),
                                )
                            }
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                    ) {
                        Text(
                            stringResource(R.string.work_chapters),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (chaptersLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text(
                                displayChapters.size.toString(),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (loadError == LoadErrorKind.CHALLENGE && displaySourceId != null) {
                item {
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.reader_challenge_msg),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                val sid = displaySourceId!!
                                val source = container.sourceById(sid)
                                if (source != null) onOpenCaptcha(CaptchaTarget(sid, source.verificationUrl))
                            }) { Text(stringResource(R.string.work_verify_source)) }
                        }
                    }
                }
            } else if (loadError == LoadErrorKind.FAILED && displayChapters.isEmpty()) {
                // Localised failure + retry only — never raw exception text.
                item {
                    GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                stringResource(R.string.error_load_failed),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { loadRetryTick++ }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                }
            } else if (!chaptersLoading && displayChapters.isEmpty() && !checkingSources) {
                item {
                    Text(
                        stringResource(R.string.work_no_chapters),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
    }

    if (listsDialog) {
        AddToListDialog(container, target.workId) { listsDialog = false }
    }
}

@Composable
private fun SourceChip(
    label: String,
    selected: Boolean,
    badge: Boolean,
    settings: AppSettings,
    onClick: () -> Unit,
    pinned: Boolean = false,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .glassSurface(settings, 20)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pinned) {
                Icon(
                    Icons.Filled.PushPin, stringResource(R.string.work_source_pinned),
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (badge) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Filled.Shield, stringResource(R.string.work_source_needs_captcha),
                    tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun AddToListDialog(container: AppContainer, workId: String, onDismiss: () -> Unit) {
    val entry = container.libraryStore.work(workId)
    var selected by remember { mutableStateOf(entry?.categoryIds ?: emptySet()) }
    val categories = remember { container.libraryStore.categories() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lists_add_to)) },
        text = {
            Column {
                if (categories.isEmpty()) {
                    Text(stringResource(R.string.empty_favourites))
                }
                categories.forEach { category ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            selected = if (selected.contains(category.id)) selected - category.id
                            else selected + category.id
                        },
                    ) {
                        Checkbox(checked = selected.contains(category.id), onCheckedChange = { checked ->
                            selected = if (checked) selected + category.id else selected - category.id
                        })
                        Text(category.name, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                container.libraryStore.setWorkCategories(workId, selected)
                container.flushLibrary()
                onDismiss()
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
