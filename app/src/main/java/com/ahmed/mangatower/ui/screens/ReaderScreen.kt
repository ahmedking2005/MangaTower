package com.ahmed.mangatower.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.library.ChapterSync
import com.ahmed.mangatower.library.PageBookmark
import com.ahmed.mangatower.library.WebtoonDetector
import com.ahmed.mangatower.library.WorkProgress
import com.ahmed.mangatower.library.WorkReaderSettings
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.settings.OrientationPolicy
import com.ahmed.mangatower.settings.PageTransition
import com.ahmed.mangatower.settings.ReaderBackground
import com.ahmed.mangatower.settings.ReadingMode
import com.ahmed.mangatower.settings.TapZonePreset
import com.ahmed.mangatower.source.ChallengeRequiredException
import com.ahmed.mangatower.source.ChapterLockedException
import com.ahmed.mangatower.ui.CaptchaTarget
import com.ahmed.mangatower.ui.ReaderTarget
import com.ahmed.mangatower.ui.components.SegmentedControl
import com.ahmed.mangatower.ui.components.formatChapterNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/** One displayable page: either a remote image (with CDN headers) or a local CBZ file. */
private data class ReaderPage(val remote: Page?, val file: File?)

private fun readerBgColor(bg: ReaderBackground): Color = when (bg) {
    ReaderBackground.BLACK -> Color.Black
    ReaderBackground.DARK_GRAY -> Color(0xFF1C1C1E)
    ReaderBackground.SEPIA -> Color(0xFFF4ECD8)
}

/**
 * Immersive reader (v1.1 rewrite — Ahmed's points 6+7 and the pro/research
 * additions): centre-tap overlay (top bar + bottom panel), chapter drawer,
 * reader-settings sheet with per-work memory, brightness, keep-screen-on,
 * reader backgrounds, tap-zone presets, page preload, transitions,
 * double-tap zoom, auto-scroll, reading statistics, incognito gating,
 * per-page retry + "try another copy", and automatic webtoon detection.
 *
 * Chapter lists are newest-first (descending): the NEXT chapter to read
 * sits at index−1, the previous at index+1 (v1.0.0 had them swapped).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    container: AppContainer,
    settings: AppSettings,
    target: ReaderTarget,
    onBack: () -> Unit,
    onOpenCaptcha: (CaptchaTarget) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = context as? Activity
    val incognito = settings.incognitoMode

    var chapter by remember { mutableStateOf(target.chapter) }
    var navChapters by remember { mutableStateOf(target.chapters) }
    var activeSourceId by remember { mutableStateOf(target.sourceId) }
    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var challengeSource by remember { mutableStateOf<String?>(null) }
    // v1.4.2: Dilar's pages come from its rendered web reader (WebView).
    var renderUrl by remember { mutableStateOf<String?>(null) }
    var retryTick by remember { mutableStateOf(0) }
    var currentPage by remember { mutableStateOf(target.startPage) }
    var overlayVisible by remember { mutableStateOf(false) }
    var overlayTick by remember { mutableStateOf(0) }
    var drawerOpen by remember { mutableStateOf(false) }
    var readerSettingsOpen by remember { mutableStateOf(false) }
    var brightness by remember { mutableStateOf<Float?>(null) }
    var noOtherCopy by remember { mutableStateOf(false) }
    var webtoonNotice by remember { mutableStateOf(false) }

    // ---- per-work reader settings (point 6) ----
    var workOverride by remember {
        mutableStateOf(container.libraryStore.work(target.workId)?.readerSettings)
    }
    val rememberForWork = workOverride != null
    val effMode = workOverride?.readingMode ?: settings.readingMode
    val effOrientation = workOverride?.orientationPolicy ?: settings.orientationPolicy
    val effAutoScroll = workOverride?.autoScrollEnabled ?: false
    val effAutoScrollSpeed = workOverride?.autoScrollSpeed ?: settings.readerAutoScrollSpeed

    fun persistOverride(next: WorkReaderSettings?) {
        workOverride = next
        val entry = container.libraryStore.work(target.workId) ?: return
        container.libraryStore.upsertWork(entry.copy(readerSettings = next))
        container.flushLibrary()
    }

    fun applyMode(mode: ReadingMode) {
        if (rememberForWork) {
            persistOverride((workOverride ?: WorkReaderSettings()).copy(readingMode = mode))
        } else {
            container.settingsStore.update { it.copy(readingMode = mode) }
        }
    }

    // ---- immersive mode, keep-screen-on, orientation, brightness ----
    DisposableEffect(Unit) {
        container.readerActive = true
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            container.readerActive = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }
    DisposableEffect(settings.readerKeepScreenOn) {
        val window = activity?.window
        if (settings.readerKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(effOrientation) {
        activity?.requestedOrientation = when (effOrientation) {
            OrientationPolicy.FREE_ROTATION -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            OrientationPolicy.FIXED_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationPolicy.FIXED_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        onDispose {
            activity?.requestedOrientation = when (settings.orientationPolicy) {
                OrientationPolicy.FREE_ROTATION -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                OrientationPolicy.FIXED_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                OrientationPolicy.FIXED_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
        }
    }
    LaunchedEffect(brightness) {
        val window = activity?.window ?: return@LaunchedEffect
        window.attributes = window.attributes.apply {
            screenBrightness = brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    // ---- reading statistics accumulators (flushed on chapter switch/dispose) ----
    val sessionMaxPage = remember { mutableStateMapOf<String, Int>() }
    val sessionFinished = remember { mutableStateOf(mutableSetOf<String>()) }
    var sessionStart by remember { mutableStateOf(System.currentTimeMillis()) }
    var statsFlushedUpTo by remember { mutableStateOf(System.currentTimeMillis()) }

    fun flushStats() {
        if (incognito) return
        val now = System.currentTimeMillis()
        val seconds = ((now - statsFlushedUpTo) / 1000).coerceIn(0, 120)
        val pagesDelta = sessionMaxPage.values.sumOf { it + 1 }
        val finishedDelta = sessionFinished.value.size
        if (pagesDelta > 0 || finishedDelta > 0 || seconds > 0) {
            container.libraryStore.recordReading(
                workId = target.workId,
                pagesDelta = pagesDelta,
                chaptersFinishedDelta = finishedDelta,
                secondsDelta = seconds,
            )
            container.flushLibrary()
        }
        sessionMaxPage.clear()
        sessionFinished.value = mutableSetOf()
        statsFlushedUpTo = now
    }
    DisposableEffect(Unit) { onDispose { flushStats() } }

    fun recordProgress(pageIndex: Int, pageCount: Int) {
        if (incognito || pageCount <= 0) return
        // Statistics: track the deepest page reached per chapter this session.
        val prevMax = sessionMaxPage[chapter.url] ?: -1
        if (pageIndex > prevMax) sessionMaxPage[chapter.url] = pageIndex
        if (pageIndex >= pageCount - 1) sessionFinished.value += chapter.url

        val store = container.libraryStore
        val stored = store.chapters(target.workId).toMutableList()
        val idx = stored.indexOfFirst { it.url == chapter.url }
        val fraction = (pageIndex + 1).toFloat() / pageCount
        val becameRead = pageIndex >= pageCount - 1
        val updated = if (idx >= 0) {
            val old = stored[idx]
            old.copy(
                read = becameRead || old.read,
                lastPageFraction = maxOf(old.lastPageFraction, fraction),
                lastReadAtMillis = System.currentTimeMillis(),
            )
        } else {
            com.ahmed.mangatower.library.StoredChapter(
                url = chapter.url, name = chapter.name, number = chapter.number,
                read = becameRead,
                lastPageFraction = fraction,
                lastReadAtMillis = System.currentTimeMillis(),
            )
        }
        if (idx >= 0) stored[idx] = updated else stored += updated
        store.setChapters(target.workId, stored)
        store.recordProgress(
            WorkProgress(
                workId = target.workId,
                lastChapterUrl = chapter.url,
                lastChapterNumber = chapter.number,
                lastPageIndex = pageIndex,
                fractionRead = ChapterSync.progressOf(stored),
                lastReadAtMillis = System.currentTimeMillis(),
            ),
        )
        // Keep the work's last-read timestamp fresh for the continue card.
        store.work(target.workId)?.let {
            store.upsertWork(it.copy(lastReadAtMillis = System.currentTimeMillis()))
        }
        container.flushLibrary()
        if (becameRead) container.runDeleteAfterReadCleanup(target.workId)
    }

    // ---- load pages for the current chapter ----
    LaunchedEffect(chapter.url, activeSourceId, retryTick) {
        loading = true
        error = null
        challengeSource = null
        renderUrl = null
        noOtherCopy = false
        pages = emptyList()
        currentPage = if (chapter.url == target.chapter.url) target.startPage else 0
        sessionStart = System.currentTimeMillis()
        try {
            // v1.4.0: a downloaded copy of THIS chapter always wins — the
            // reader checks the downloads store for every chapter, not
            // just the one the screen was opened with. That is what makes
            // imported works (every chapter local) and partially
            // downloaded works read fully offline from any entry point.
            // A record whose file vanished externally extracts to zero
            // pages and falls through to the previous behaviour.
            val record = container.downloadsStore.recordFor(target.workId, chapter.url)
            val offlineFiles = if (record != null) {
                try {
                    container.downloadsRepository.extractCbzPages(record)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            } else {
                emptyList()
            }
            pages = when {
                offlineFiles.isNotEmpty() ->
                    offlineFiles.map { ReaderPage(remote = null, file = it) }
                target.download != null && chapter.url == target.chapter.url &&
                    activeSourceId == target.sourceId -> {
                    container.downloadsRepository.extractCbzPages(target.download)
                        .map { ReaderPage(remote = null, file = it) }
                }
                else -> {
                    val source = container.sourceById(activeSourceId) ?: error("source unavailable")
                    source.pageList(chapter.url).map { ReaderPage(remote = it, file = null) }
                }
            }
            if (pages.isEmpty()) error = "empty"
        } catch (e: CancellationException) {
            throw e
        } catch (e: ChallengeRequiredException) {
            challengeSource = e.sourceId
        } catch (e: com.ahmed.mangatower.source.DilarSessionRequiredException) {
            // v1.4.2: hand over to the rendered web reader (RenderedReaderView).
            if (e.renderUrl != null) renderUrl = e.renderUrl else error = "failed"
        } catch (e: ChapterLockedException) {
            error = "locked"
        } catch (e: Exception) {
            // Localised generic state only — raw exception text never renders.
            error = "failed"
        } finally {
            loading = false
        }
    }

    // ---- preload upcoming pages (remote only) ----
    LaunchedEffect(pages, currentPage, settings.readerPreloadPages) {
        if (settings.readerPreloadPages <= 0) return@LaunchedEffect
        val loader = coil3.SingletonImageLoader.get(context)
        val upcoming = pages.drop(currentPage + 1).take(settings.readerPreloadPages)
        for (page in upcoming) {
            val remote = page.remote ?: continue
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(remote.imageUrl)
                    .httpHeaders(
                        NetworkHeaders.Builder().apply {
                            remote.headers.forEach { (k, v) -> set(k, v) }
                        }.build(),
                    )
                    .build(),
            )
        }
    }

    // ---- automatic webtoon detection (research batch #8) ----
    LaunchedEffect(pages, chapter.url) {
        if (pages.isEmpty() || workOverride?.readingMode != null) return@LaunchedEffect
        if (effMode == ReadingMode.WEBTOON) return@LaunchedEffect
        val loader = coil3.SingletonImageLoader.get(context)
        val aspects = mutableListOf<Float>()
        for (page in pages.take(5)) {
            val ratio = runCatching {
                if (page.file != null) {
                    val opts = android.graphics.BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    android.graphics.BitmapFactory.decodeFile(page.file.absolutePath, opts)
                    if (opts.outWidth > 0) opts.outHeight.toFloat() / opts.outWidth else 0f
                } else {
                    val remote = page.remote ?: return@runCatching 0f
                    val result = loader.execute(
                        ImageRequest.Builder(context)
                            .data(remote.imageUrl)
                            .httpHeaders(
                                NetworkHeaders.Builder().apply {
                                    remote.headers.forEach { (k, v) -> set(k, v) }
                                }.build(),
                            )
                            .build(),
                    )
                    if (result is SuccessResult) {
                        val img = result.image
                        if (img.width > 0) img.height.toFloat() / img.width else 0f
                    } else {
                        0f
                    }
                }
            }.getOrDefault(0f)
            if (ratio > 0f) aspects += ratio
        }
        if (WebtoonDetector.isWebtoon(aspects)) {
            // Remembered per work via the per-work reader settings.
            persistOverride(
                (workOverride ?: WorkReaderSettings()).copy(readingMode = ReadingMode.WEBTOON),
            )
            webtoonNotice = true
        }
    }
    LaunchedEffect(webtoonNotice) {
        if (webtoonNotice) {
            delay(4000)
            webtoonNotice = false
        }
    }

    // ---- overlay auto-hide ----
    LaunchedEffect(overlayVisible, overlayTick) {
        if (overlayVisible) {
            delay(4000)
            overlayVisible = false
        }
    }

    val chapterIndex = navChapters.indexOfFirst { it.url == chapter.url }
    // Descending list: next-to-read is index−1, previous is index+1.
    val nextChapter = navChapters.getOrNull(chapterIndex - 1)
    val prevChapter = navChapters.getOrNull(chapterIndex + 1)

    fun gotoChapter(next: Chapter) {
        flushStats()
        chapter = next
        overlayVisible = false
    }

    /** Research batch #5: re-fetch this chapter from another bound copy. */
    fun tryOtherCopy() {
        scope.launch {
            val entry = container.libraryStore.work(target.workId) ?: run {
                noOtherCopy = true; return@launch
            }
            val others = entry.bindings.filter { it.sourceId != activeSourceId }
            var switched = false
            for (binding in others) {
                val source = container.sourceById(binding.sourceId) ?: continue
                val list = runCatching { source.chapterList(binding.mangaUrl) }.getOrNull()
                    ?: continue
                val match = list.firstOrNull {
                    it.number != null && chapter.number != null && it.number == chapter.number
                } ?: list.getOrNull(chapterIndex).takeIf { navChapters.isNotEmpty() }
                if (match != null) {
                    activeSourceId = binding.sourceId
                    navChapters = list
                    chapter = match
                    switched = true
                    break
                }
            }
            if (!switched) noOtherCopy = true
        }
    }

    val hasOtherCopy = remember(chapter.url, activeSourceId) {
        (container.libraryStore.work(target.workId)?.bindings?.size ?: 0) > 1
    }
    val entryBookmarks = container.libraryStore.work(target.workId)?.bookmarks ?: emptyList()
    val currentPageBookmarked = entryBookmarks.any {
        it.chapterUrl == chapter.url && it.pageIndex == currentPage
    }

    fun toggleBookmark() {
        val entry = container.libraryStore.work(target.workId) ?: return
        val next = if (currentPageBookmarked) {
            entry.bookmarks.filterNot {
                it.chapterUrl == chapter.url && it.pageIndex == currentPage
            }
        } else {
            entry.bookmarks + PageBookmark(
                chapterUrl = chapter.url,
                chapterName = chapter.name,
                pageIndex = currentPage,
                createdAtMillis = System.currentTimeMillis(),
            )
        }
        container.libraryStore.upsertWork(entry.copy(bookmarks = next))
        container.flushLibrary()
        overlayTick++
    }

    val bg = readerBgColor(settings.readerBackground)

    Box(Modifier.fillMaxSize().background(bg)) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            challengeSource != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.reader_challenge_msg), color = MaterialTheme.colorScheme.onSurface)
                    Button(
                        onClick = {
                            val source = container.sourceById(challengeSource!!)
                            if (source != null) onOpenCaptcha(CaptchaTarget(challengeSource!!, source.verificationUrl))
                        },
                        modifier = Modifier.padding(top = 12.dp),
                    ) { Text(stringResource(R.string.reader_verify_now)) }
                    Button(onClick = { retryTick++ }, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                    if (hasOtherCopy) {
                        TextButton(onClick = { tryOtherCopy() }) {
                            Text(stringResource(R.string.reader_try_other_copy))
                        }
                    }
                }
            }
            renderUrl != null -> RenderedReaderView(
                url = renderUrl!!,
                onPages = { urls ->
                    val referer = renderUrl!!
                    pages = urls.mapIndexed { i, u -> ReaderPage(remote = Page(i, u, mapOf("Referer" to referer)), file = null) }
                    renderUrl = null
                    if (pages.isEmpty()) error = "empty"
                },
                onFail = {
                    renderUrl = null
                    error = "render_failed"
                },
            )
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (error) {
                            "locked" -> stringResource(R.string.reader_locked_msg)
                            "empty" -> stringResource(R.string.reader_no_pages)
                            "render_failed" -> stringResource(R.string.reader_prepare_failed)
                            else -> stringResource(R.string.error_load_failed)
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Button(onClick = { retryTick++ }, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                    if (hasOtherCopy) {
                        TextButton(onClick = { tryOtherCopy() }) {
                            Text(stringResource(R.string.reader_try_other_copy))
                        }
                    }
                    if (noOtherCopy) {
                        Text(
                            stringResource(R.string.reader_other_copy_none),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            else -> ReaderBody(
                pages = pages,
                mode = effMode,
                startPage = currentPage,
                volumeKeys = container,
                settings = settings,
                autoScroll = effAutoScroll,
                autoScrollSpeed = effAutoScrollSpeed,
                hasOtherCopy = hasOtherCopy,
                onTryOtherCopy = { tryOtherCopy() },
                onPageChanged = { page ->
                    currentPage = page
                    recordProgress(page, pages.size)
                },
                onToggleControls = {
                    overlayVisible = !overlayVisible
                    overlayTick++
                },
                onOpenControls = {
                    overlayVisible = true
                    overlayTick++
                },
            )
        }

        if (webtoonNotice) {
            Box(
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.reader_webtoon_auto), color = Color.White)
            }
        }

        // ---- centre-tap overlay (point 7): fades in/out (smooth motion,
        // permanent theme) instead of popping. ----
        androidx.compose.animation.AnimatedVisibility(
            visible = overlayVisible,
            enter = androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.fadeOut(),
        ) {
            Column(Modifier.fillMaxSize()) {
                // Top bar: back, titles, incognito quick toggle, settings.
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            target.workTitle, color = Color.White, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            chapter.name, color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = {
                        container.settingsStore.update { it.copy(incognitoMode = !it.incognitoMode) }
                        overlayTick++
                    }) {
                        Icon(
                            Icons.Filled.VisibilityOff, stringResource(R.string.reader_incognito),
                            tint = if (incognito) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                    IconButton(onClick = { readerSettingsOpen = true; overlayTick++ }) {
                        Icon(Icons.Filled.Settings, stringResource(R.string.reader_settings), tint = Color.White)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (incognito) {
                    Text(
                        stringResource(R.string.reader_incognito_on),
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                }
                // Bottom panel.
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.reader_page_of, currentPage + 1, pages.size.coerceAtLeast(1)),
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            stringResource(R.string.reader_brightness), color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = brightness ?: 0.5f,
                            onValueChange = { brightness = it.coerceIn(0.05f, 1f); overlayTick++ },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { brightness = null; overlayTick++ }) {
                            Text(stringResource(R.string.reader_brightness_system), color = Color.White)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { prevChapter?.let { gotoChapter(it) } },
                            enabled = prevChapter != null,
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, null, tint = Color.White)
                            Text(stringResource(R.string.reader_prev_chapter), color = Color.White)
                        }
                        IconButton(onClick = { toggleBookmark() }) {
                            Icon(
                                if (currentPageBookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                stringResource(
                                    if (currentPageBookmarked) R.string.reader_bookmark_remove
                                    else R.string.reader_bookmark_add,
                                ),
                                tint = if (currentPageBookmarked) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }
                        IconButton(onClick = { drawerOpen = true; overlayTick++ }) {
                            Icon(Icons.Filled.List, stringResource(R.string.reader_chapter_list), tint = Color.White)
                        }
                        TextButton(
                            onClick = { nextChapter?.let { gotoChapter(it) } },
                            enabled = nextChapter != null,
                        ) {
                            Text(stringResource(R.string.reader_next_chapter), color = Color.White)
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, null, tint = Color.White)
                        }
                    }
                }
            }
        }
    }

    // ---- chapter drawer (point 7) ----
    if (drawerOpen) {
        ModalBottomSheet(onDismissRequest = { drawerOpen = false }, containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
            ChapterDrawer(
                chapters = navChapters,
                current = chapter,
                bookmarks = entryBookmarks,
                onPick = { picked ->
                    drawerOpen = false
                    gotoChapter(picked)
                },
            )
        }
    }

    // ---- reader settings sheet (point 6 + pro additions) ----
    if (readerSettingsOpen) {
        ModalBottomSheet(onDismissRequest = { readerSettingsOpen = false }, containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
            ReaderSettingsSheet(
                settings = settings,
                effMode = effMode,
                effOrientation = effOrientation,
                effAutoScroll = effAutoScroll,
                effAutoScrollSpeed = effAutoScrollSpeed,
                rememberForWork = rememberForWork,
                onRememberChange = { on ->
                    if (on) {
                        persistOverride(
                            WorkReaderSettings(
                                readingMode = effMode,
                                orientationPolicy = effOrientation,
                                autoScrollEnabled = effAutoScroll,
                                autoScrollSpeed = effAutoScrollSpeed,
                            ),
                        )
                    } else {
                        persistOverride(null)
                    }
                },
                onModeChange = { applyMode(it) },
                onOrientationChange = { policy ->
                    if (rememberForWork) {
                        persistOverride((workOverride ?: WorkReaderSettings()).copy(orientationPolicy = policy))
                    } else {
                        container.settingsStore.update { it.copy(orientationPolicy = policy) }
                    }
                },
                onAutoScrollChange = { on, speed ->
                    if (rememberForWork) {
                        persistOverride(
                            (workOverride ?: WorkReaderSettings()).copy(
                                autoScrollEnabled = on, autoScrollSpeed = speed,
                            ),
                        )
                    } else {
                        container.settingsStore.update { it.copy(readerAutoScrollSpeed = speed) }
                    }
                },
                onGlobalChange = { transform -> container.settingsStore.update(transform) },
            )
        }
    }
}

@Composable
private fun ChapterDrawer(
    chapters: List<com.ahmed.mangatower.model.Chapter>,
    current: com.ahmed.mangatower.model.Chapter,
    bookmarks: List<PageBookmark>,
    onPick: (com.ahmed.mangatower.model.Chapter) -> Unit,
) {
    var grid by remember { mutableStateOf(false) }
    var bookmarksOnly by remember { mutableStateOf(false) }
    val bookmarkedUrls = bookmarks.map { it.chapterUrl }.toSet()
    val shown = if (bookmarksOnly) chapters.filter { it.url in bookmarkedUrls } else chapters
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.reader_chapter_list),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { bookmarksOnly = !bookmarksOnly }) {
                Text(
                    stringResource(R.string.drawer_bookmarks_only),
                    color = if (bookmarksOnly) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (bookmarksOnly) FontWeight.Bold else FontWeight.Normal,
                )
            }
            TextButton(onClick = { grid = !grid }) {
                Text(
                    stringResource(if (grid) R.string.drawer_view_list else R.string.drawer_view_grid),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxWidth().height(360.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridItems(shown, key = { it.url }) { ch ->
                    val isCurrent = ch.url == current.url
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant,
                            )
                            .clickable { onPick(ch) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            formatChapterNumber(ch.number),
                            color = if (isCurrent) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                items(shown, key = { it.url }) { ch ->
                    val isCurrent = ch.url == current.url
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else Color.Transparent,
                            )
                            .clickable { onPick(ch) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            ch.name,
                            color = if (isCurrent) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (ch.url in bookmarkedUrls) {
                            Icon(
                                Icons.Filled.Bookmark, null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        if (isCurrent) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(R.string.drawer_current),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ReaderSettingsSheet(
    settings: AppSettings,
    effMode: ReadingMode,
    effOrientation: OrientationPolicy,
    effAutoScroll: Boolean,
    effAutoScrollSpeed: Float,
    rememberForWork: Boolean,
    onRememberChange: (Boolean) -> Unit,
    onModeChange: (ReadingMode) -> Unit,
    onOrientationChange: (OrientationPolicy) -> Unit,
    onAutoScrollChange: (Boolean, Float) -> Unit,
    onGlobalChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    // SegmentedControl labels are plain (non-composable) lambdas — resolve
    // all strings up front.
    val modeLabels = ReadingMode.entries.associateWith {
        stringResource(
            when (it) {
                ReadingMode.RTL -> R.string.reading_mode_rtl
                ReadingMode.LTR -> R.string.reading_mode_ltr
                ReadingMode.VERTICAL_PAGED -> R.string.reading_mode_vertical
                ReadingMode.WEBTOON -> R.string.reading_mode_webtoon
            },
        )
    }
    val orientationLabels = OrientationPolicy.entries.associateWith {
        stringResource(
            when (it) {
                OrientationPolicy.FREE_ROTATION -> R.string.orientation_free
                OrientationPolicy.FIXED_PORTRAIT -> R.string.orientation_portrait
                OrientationPolicy.FIXED_LANDSCAPE -> R.string.orientation_landscape
            },
        )
    }
    val backgroundLabels = ReaderBackground.entries.associateWith {
        stringResource(
            when (it) {
                ReaderBackground.BLACK -> R.string.reader_bg_black
                ReaderBackground.DARK_GRAY -> R.string.reader_bg_gray
                ReaderBackground.SEPIA -> R.string.reader_bg_sepia
            },
        )
    }
    val tapLabels = TapZonePreset.entries.associateWith {
        stringResource(
            when (it) {
                TapZonePreset.STANDARD -> R.string.reader_tap_standard
                TapZonePreset.INVERTED -> R.string.reader_tap_inverted
                TapZonePreset.PAGES_ONLY -> R.string.reader_tap_pages_only
            },
        )
    }
    val transitionLabels = PageTransition.entries.associateWith {
        stringResource(
            when (it) {
                PageTransition.SLIDE -> R.string.reader_transition_slide
                PageTransition.FADE -> R.string.reader_transition_fade
                PageTransition.NONE -> R.string.reader_transition_none
            },
        )
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            stringResource(R.string.reader_settings),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        SegmentedControl(
            options = ReadingMode.entries,
            selected = effMode,
            label = { modeLabels.getValue(it) },
            onSelect = onModeChange,
            settings = settings,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.reader_remember_work),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    stringResource(R.string.reader_remember_work_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            com.ahmed.mangatower.ui.components.IosSwitch(
                checked = rememberForWork, onCheckedChange = onRememberChange, settings = settings,
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.orientation),
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        SegmentedControl(
            options = OrientationPolicy.entries,
            selected = effOrientation,
            label = { orientationLabels.getValue(it) },
            onSelect = onOrientationChange,
            settings = settings,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.reader_auto_scroll),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            com.ahmed.mangatower.ui.components.IosSwitch(
                checked = effAutoScroll,
                onCheckedChange = { onAutoScrollChange(it, effAutoScrollSpeed) },
                settings = settings,
            )
        }
        if (effAutoScroll) {
            Text(
                stringResource(R.string.reader_auto_scroll_speed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SegmentedControl(
                options = listOf(0.5f, 1.0f, 2.0f),
                selected = effAutoScrollSpeed,
                label = {
                    when (it) {
                        0.5f -> "0.5×"
                        2.0f -> "2×"
                        else -> "1×"
                    }
                },
                onSelect = { onAutoScrollChange(true, it) },
                settings = settings,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.reader_background),
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        SegmentedControl(
            options = ReaderBackground.entries,
            selected = settings.readerBackground,
            label = { backgroundLabels.getValue(it) },
            onSelect = { bg -> onGlobalChange { s -> s.copy(readerBackground = bg) } },
            settings = settings,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.reader_tap_zones),
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        SegmentedControl(
            options = TapZonePreset.entries,
            selected = settings.tapZonePreset,
            label = { tapLabels.getValue(it) },
            onSelect = { preset -> onGlobalChange { s -> s.copy(tapZonePreset = preset) } },
            settings = settings,
            modifier = Modifier.fillMaxWidth(),
        )
        if (settings.tapZonePreset == TapZonePreset.PAGES_ONLY) {
            Text(
                stringResource(R.string.reader_tap_pages_only_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.reader_keep_screen_on),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            com.ahmed.mangatower.ui.components.IosSwitch(
                checked = settings.readerKeepScreenOn,
                onCheckedChange = { on -> onGlobalChange { s -> s.copy(readerKeepScreenOn = on) } },
                settings = settings,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.reader_double_tap_zoom),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            com.ahmed.mangatower.ui.components.IosSwitch(
                checked = settings.readerDoubleTapZoom,
                onCheckedChange = { on -> onGlobalChange { s -> s.copy(readerDoubleTapZoom = on) } },
                settings = settings,
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.reader_preload) + ": " +
                stringResource(R.string.reader_preload_value, settings.readerPreloadPages),
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
        )
        Slider(
            value = settings.readerPreloadPages.toFloat(),
            onValueChange = { v ->
                onGlobalChange { s -> s.copy(readerPreloadPages = v.toInt()) }
            },
            valueRange = 0f..10f,
            steps = 9,
        )
        Text(
            stringResource(R.string.reader_transition),
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(6.dp))
        SegmentedControl(
            options = PageTransition.entries,
            selected = settings.readerPageTransition,
            label = { transitionLabels.getValue(it) },
            onSelect = { t -> onGlobalChange { s -> s.copy(readerPageTransition = t) } },
            settings = settings,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun ReaderBody(
    pages: List<ReaderPage>,
    mode: ReadingMode,
    startPage: Int,
    volumeKeys: AppContainer,
    settings: AppSettings,
    autoScroll: Boolean,
    autoScrollSpeed: Float,
    hasOtherCopy: Boolean,
    onTryOtherCopy: () -> Unit,
    onPageChanged: (Int) -> Unit,
    onToggleControls: () -> Unit,
    onOpenControls: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val preset = settings.tapZonePreset
    when (mode) {
        ReadingMode.WEBTOON -> {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }.collect { onPageChanged(it) }
            }
            LaunchedEffect(volumeKeys) {
                volumeKeys.volumeKeys.collect { key ->
                    val delta = if (key == KeyEvent.KEYCODE_VOLUME_DOWN) 3 else -3
                    val next = (listState.firstVisibleItemIndex + delta).coerceIn(0, pages.lastIndex)
                    listState.animateScrollToItem(next)
                }
            }
            LaunchedEffect(autoScroll, autoScrollSpeed) {
                if (!autoScroll) return@LaunchedEffect
                while (true) {
                    delay(50)
                    listState.scrollBy(6f * autoScrollSpeed)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().pointerInput(preset) {
                    detectTapGestures(
                        onTap = {
                            if (preset == TapZonePreset.PAGES_ONLY) {
                                scope.launch {
                                    val next = (listState.firstVisibleItemIndex + 1)
                                        .coerceIn(0, pages.lastIndex)
                                    listState.animateScrollToItem(next)
                                }
                            } else {
                                onToggleControls()
                            }
                        },
                        onLongPress = { if (preset == TapZonePreset.PAGES_ONLY) onOpenControls() },
                    )
                },
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                items(pages, key = { it.remote?.imageUrl ?: it.file!!.absolutePath }) { page ->
                    ReaderPageImage(page, webtoon = true, hasOtherCopy, onTryOtherCopy)
                }
            }
        }
        ReadingMode.VERTICAL_PAGED -> {
            val pagerState = rememberPagerState(initialPage = startPage.coerceIn(0, pages.lastIndex)) { pages.size }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.currentPage }.collect { onPageChanged(it) }
            }
            LaunchedEffect(volumeKeys) {
                volumeKeys.volumeKeys.collect { key ->
                    val next = pagerState.currentPage + if (key == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1
                    if (next in pages.indices) scope.launch { pagerState.animateScrollToPage(next) }
                }
            }
            LaunchedEffect(autoScroll, autoScrollSpeed) {
                if (!autoScroll) return@LaunchedEffect
                while (true) {
                    delay((6000 / autoScrollSpeed).toLong().coerceAtLeast(1000))
                    val next = pagerState.currentPage + 1
                    if (next in pages.indices) pagerState.animateScrollToPage(next) else break
                }
            }
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().pointerInput(preset) {
                    detectTapGestures(
                        onTap = { onToggleControls() },
                        onLongPress = { if (preset == TapZonePreset.PAGES_ONLY) onOpenControls() },
                    )
                },
            ) { pageIndex ->
                ReaderPageImage(pages[pageIndex], webtoon = false, hasOtherCopy, onTryOtherCopy)
            }
        }
        ReadingMode.RTL, ReadingMode.LTR -> {
            val rtl = mode == ReadingMode.RTL
            val pagerState = rememberPagerState(initialPage = startPage.coerceIn(0, pages.lastIndex)) { pages.size }
            var zoomedPage by remember { mutableStateOf<Int?>(null) }
            var zoomOrigin by remember { mutableStateOf(TransformOrigin.Center) }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.currentPage }.collect {
                    onPageChanged(it)
                    if (zoomedPage != it) zoomedPage = null
                }
            }
            LaunchedEffect(volumeKeys) {
                volumeKeys.volumeKeys.collect { key ->
                    val forward = if (rtl) -1 else 1
                    val delta = if (key == KeyEvent.KEYCODE_VOLUME_DOWN) forward else -forward
                    val next = pagerState.currentPage + delta
                    if (next in pages.indices) scope.launch { pagerState.animateScrollToPage(next) }
                }
            }
            LaunchedEffect(autoScroll, autoScrollSpeed) {
                if (!autoScroll) return@LaunchedEffect
                while (true) {
                    delay((6000 / autoScrollSpeed).toLong().coerceAtLeast(1000))
                    val next = pagerState.currentPage + 1
                    if (next in pages.indices) pagerState.animateScrollToPage(next) else break
                }
            }
            fun goTo(next: Int) {
                if (next in pages.indices) {
                    scope.launch {
                        if (settings.readerPageTransition == PageTransition.NONE) {
                            pagerState.scrollToPage(next)
                        } else {
                            pagerState.animateScrollToPage(next)
                        }
                    }
                }
            }
            // Direction semantics: in RTL the left side advances (pages flow
            // right→left); INVERTED swaps the two sides.
            val leftAdvances = (rtl && preset != TapZonePreset.INVERTED) ||
                (!rtl && preset == TapZonePreset.INVERTED)
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = rtl,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex ->
                    val zoomed = zoomedPage == pageIndex
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            if (zoomed) {
                                scaleX = 2f
                                scaleY = 2f
                                transformOrigin = zoomOrigin
                            }
                            if (settings.readerPageTransition == PageTransition.FADE) {
                                val offset = kotlin.math.abs(
                                    (pagerState.currentPage - pageIndex) +
                                        pagerState.currentPageOffsetFraction,
                                )
                                alpha = (1f - offset).coerceIn(0.15f, 1f)
                            }
                        },
                    ) {
                        ReaderPageImage(pages[pageIndex], webtoon = false, hasOtherCopy, onTryOtherCopy)
                    }
                }
                Row(Modifier.fillMaxSize()) {
                    // Left zone.
                    Box(
                        Modifier.weight(1f).fillMaxSize().pointerInput(preset, rtl) {
                            detectTapGestures(
                                onTap = {
                                    when (preset) {
                                        TapZonePreset.PAGES_ONLY ->
                                            goTo(pagerState.currentPage + if (leftAdvances) 1 else -1)
                                        else ->
                                            goTo(pagerState.currentPage + if (leftAdvances) 1 else -1)
                                    }
                                },
                                onLongPress = { if (preset == TapZonePreset.PAGES_ONLY) onOpenControls() },
                            )
                        },
                    )
                    // Centre zone.
                    Box(
                        Modifier.weight(1.2f).fillMaxSize().pointerInput(preset, rtl) {
                            detectTapGestures(
                                onTap = {
                                    if (preset == TapZonePreset.PAGES_ONLY) {
                                        goTo(pagerState.currentPage + 1)
                                    } else {
                                        onToggleControls()
                                    }
                                },
                                onDoubleTap = { offset ->
                                    if (settings.readerDoubleTapZoom) {
                                        if (zoomedPage == pagerState.currentPage) {
                                            zoomedPage = null
                                        } else {
                                            zoomOrigin = TransformOrigin(
                                                (offset.x / size.width).coerceIn(0f, 1f),
                                                (offset.y / size.height).coerceIn(0f, 1f),
                                            )
                                            zoomedPage = pagerState.currentPage
                                        }
                                    }
                                },
                                onLongPress = { if (preset == TapZonePreset.PAGES_ONLY) onOpenControls() },
                            )
                        },
                    )
                    // Right zone (mirror of the left).
                    Box(
                        Modifier.weight(1f).fillMaxSize().pointerInput(preset, rtl) {
                            detectTapGestures(
                                onTap = {
                                    goTo(pagerState.currentPage + if (leftAdvances) -1 else 1)
                                },
                                onLongPress = { if (preset == TapZonePreset.PAGES_ONLY) onOpenControls() },
                            )
                        },
                    )
                }
            }
        }
    }
}

/** One page image with its own failure state (research batch #5): a failed
 *  page offers an in-place retry and, when the work has other copies, a
 *  "try another copy" escape hatch. */
@Composable
private fun ReaderPageImage(
    page: ReaderPage,
    webtoon: Boolean,
    hasOtherCopy: Boolean,
    onTryOtherCopy: () -> Unit,
) {
    val context = LocalContext.current
    var retry by remember(page.remote?.imageUrl, page.file?.absolutePath) { mutableStateOf(0) }
    val model = if (page.file != null) {
        page.file
    } else {
        val remote = page.remote!!
        ImageRequest.Builder(context)
            .data(remote.imageUrl)
            .memoryCacheKey(remote.imageUrl + "#" + retry)
            .diskCacheKey(remote.imageUrl + "#" + retry)
            .httpHeaders(
                NetworkHeaders.Builder().apply {
                    remote.headers.forEach { (k, v) -> set(k, v) }
                }.build(),
            )
            .build()
    }
    var failed by remember(page.remote?.imageUrl, page.file?.absolutePath, retry) {
        mutableStateOf(false)
    }
    if (failed) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.reader_page_failed),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { failed = false; retry++ }) {
                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.retry))
            }
            if (hasOtherCopy) {
                TextButton(onClick = onTryOtherCopy) {
                    Icon(Icons.Filled.SwapHoriz, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.reader_try_other_copy))
                }
            }
        }
    } else {
        coil3.compose.AsyncImage(
            model = model,
            contentDescription = null,
            contentScale = if (webtoon) ContentScale.FillWidth else ContentScale.Fit,
            modifier = if (webtoon) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            onState = { state ->
                if (state is AsyncImagePainter.State.Error) failed = true
            },
        )
    }
}


