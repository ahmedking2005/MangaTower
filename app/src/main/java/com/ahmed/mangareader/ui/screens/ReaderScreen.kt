package com.ahmed.mangareader.ui.screens

import android.app.Activity
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import com.ahmed.mangareader.R
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.library.ChapterSync
import com.ahmed.mangareader.library.WorkProgress
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.settings.ReadingMode
import com.ahmed.mangareader.source.ChallengeRequiredException
import com.ahmed.mangareader.source.ChapterLockedException
import com.ahmed.mangareader.ui.CaptchaTarget
import com.ahmed.mangareader.ui.ReaderTarget
import kotlinx.coroutines.launch
import java.io.File

/** One displayable page: either a remote image (with CDN headers) or a local CBZ file. */
private data class ReaderPage(val remote: Page?, val file: File?)

/**
 * Immersive reader: RTL / LTR paged, vertical paged, and webtoon (continuous,
 * width-fitted, gapless). Progress is written back through the backend
 * ChapterSync model on every page change, feeding History and the progress
 * percentage shown on every work card.
 */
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
    var chapter by remember { mutableStateOf(target.chapter) }
    var pages by remember { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var challengeSource by remember { mutableStateOf<String?>(null) }
    var controlsVisible by remember { mutableStateOf(false) }
    var retryTick by remember { mutableStateOf(0) }
    var currentPage by remember { mutableStateOf(target.startPage) }

    // Immersive mode + volume-key ownership while the reader is open.
    DisposableEffect(Unit) {
        container.readerActive = true
        val window = (context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            container.readerActive = false
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun recordProgress(pageIndex: Int, pageCount: Int) {
        if (pageCount <= 0) return
        val store = container.libraryStore
        val stored = store.chapters(target.workId).toMutableList()
        val idx = stored.indexOfFirst { it.url == chapter.url }
        val fraction = (pageIndex + 1).toFloat() / pageCount
        val updated = if (idx >= 0) {
            val old = stored[idx]
            old.copy(
                read = pageIndex >= pageCount - 1 || old.read,
                lastPageFraction = maxOf(old.lastPageFraction, fraction),
                lastReadAtMillis = System.currentTimeMillis(),
            )
        } else {
            com.ahmed.mangareader.library.StoredChapter(
                url = chapter.url, name = chapter.name, number = chapter.number,
                read = pageIndex >= pageCount - 1,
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
        container.flushLibrary()
    }

    // Load pages for the current chapter (streamed or from the downloaded CBZ).
    LaunchedEffect(chapter.url, retryTick) {
        loading = true
        error = null
        challengeSource = null
        pages = emptyList()
        currentPage = if (chapter.url == target.chapter.url) target.startPage else 0
        try {
            pages = if (target.download != null && chapter.url == target.chapter.url) {
                container.downloadsRepository.extractCbzPages(target.download)
                    .map { ReaderPage(remote = null, file = it) }
            } else {
                val source = container.sourceById(target.sourceId)
                    ?: error("source unavailable")
                source.pageList(chapter.url).map { ReaderPage(remote = it, file = null) }
            }
            if (pages.isEmpty()) error = "empty"
        } catch (e: ChallengeRequiredException) {
            challengeSource = e.sourceId
        } catch (e: ChapterLockedException) {
            error = "locked"
        } catch (e: Exception) {
            error = e.message ?: "error"
        } finally {
            loading = false
        }
    }

    val chapterIndex = target.chapters.indexOfFirst { it.url == chapter.url }
    val prevChapter = target.chapters.getOrNull(chapterIndex - 1)
    val nextChapter = target.chapters.getOrNull(chapterIndex + 1)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
            challengeSource != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.reader_challenge_msg), color = Color.White)
                    Button(
                        onClick = {
                            val source = container.sourceById(challengeSource!!)
                            if (source != null) onOpenCaptcha(CaptchaTarget(challengeSource!!, source.baseUrl))
                        },
                        modifier = Modifier.padding(top = 12.dp),
                    ) { Text(stringResource(R.string.reader_verify_now)) }
                    Button(onClick = { retryTick++ }, modifier = Modifier.padding(top = 8.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when (error) {
                            "locked" -> stringResource(R.string.reader_locked_msg)
                            "empty" -> stringResource(R.string.reader_no_pages)
                            else -> error!!
                        },
                        color = Color.White,
                    )
                    Button(onClick = { retryTick++ }, modifier = Modifier.padding(top = 12.dp)) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
            else -> {
                val mode = settings.readingMode
                ReaderBody(
                    pages = pages,
                    mode = mode,
                    startPage = currentPage,
                    volumeKeys = container,
                    onPageChanged = { page ->
                        currentPage = page
                        recordProgress(page, pages.size)
                    },
                    onToggleControls = { controlsVisible = !controlsVisible },
                )
            }
        }

        // Minimal auto-hiding chrome (nothing glass over the pages themselves).
        if (controlsVisible) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    Text(target.workTitle, color = Color.White, maxLines = 1)
                    Text(
                        "${chapter.name} • ${currentPage + 1}/${pages.size}",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (prevChapter != null) {
                    IconButton(onClick = { chapter = prevChapter }) {
                        Icon(Icons.AutoMirrored.Filled.NavigateBefore, stringResource(R.string.reader_prev_chapter), tint = Color.White)
                    }
                }
                if (nextChapter != null) {
                    IconButton(onClick = { chapter = nextChapter }) {
                        Icon(Icons.AutoMirrored.Filled.NavigateNext, stringResource(R.string.reader_next_chapter), tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderBody(
    pages: List<ReaderPage>,
    mode: ReadingMode,
    startPage: Int,
    volumeKeys: AppContainer,
    onPageChanged: (Int) -> Unit,
    onToggleControls: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    when (mode) {
        ReadingMode.WEBTOON -> {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
            LaunchedEffect(listState) {
                snapshotFlow { listState.firstVisibleItemIndex }
                    .collect { onPageChanged(it) }
            }
            LaunchedEffect(volumeKeys) {
                volumeKeys.volumeKeys.collect { key ->
                    val delta = if (key == KeyEvent.KEYCODE_VOLUME_DOWN) 3 else -3
                    val next = (listState.firstVisibleItemIndex + delta).coerceIn(0, pages.lastIndex)
                    listState.animateScrollToItem(next)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().tapToggle(onToggleControls),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                items(pages, key = { it.remote?.imageUrl ?: it.file!!.absolutePath }) { page ->
                    ReaderPageImage(page, webtoon = true)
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
            VerticalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().tapToggle(onToggleControls),
            ) { pageIndex -> ReaderPageImage(pages[pageIndex], webtoon = false) }
        }
        ReadingMode.RTL, ReadingMode.LTR -> {
            val rtl = mode == ReadingMode.RTL
            val pagerState = rememberPagerState(initialPage = startPage.coerceIn(0, pages.lastIndex)) { pages.size }
            LaunchedEffect(pagerState) {
                snapshotFlow { pagerState.currentPage }.collect { onPageChanged(it) }
            }
            LaunchedEffect(volumeKeys) {
                volumeKeys.volumeKeys.collect { key ->
                    val forward = if (rtl) -1 else 1
                    val delta = if (key == KeyEvent.KEYCODE_VOLUME_DOWN) forward else -forward
                    val next = pagerState.currentPage + delta
                    if (next in pages.indices) scope.launch { pagerState.animateScrollToPage(next) }
                }
            }
            Box(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pagerState,
                    reverseLayout = rtl,
                    modifier = Modifier.fillMaxSize(),
                ) { pageIndex -> ReaderPageImage(pages[pageIndex], webtoon = false) }
                // Tap zones: sides page (direction-aware), centre toggles chrome.
                Row(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.weight(1f).fillMaxSize().pointerInput(rtl) {
                            detectTapGestures(onTap = {
                                val next = pagerState.currentPage + if (rtl) 1 else -1
                                if (next in pages.indices) scope.launch { pagerState.animateScrollToPage(next) }
                            })
                        },
                    )
                    Box(
                        Modifier.weight(1.2f).fillMaxSize()
                            .pointerInput(Unit) { detectTapGestures(onTap = { onToggleControls() }) },
                    )
                    Box(
                        Modifier.weight(1f).fillMaxSize().pointerInput(rtl) {
                            detectTapGestures(onTap = {
                                val next = pagerState.currentPage + if (rtl) -1 else 1
                                if (next in pages.indices) scope.launch { pagerState.animateScrollToPage(next) }
                            })
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderPageImage(page: ReaderPage, webtoon: Boolean) {
    val context = LocalContext.current
    val model = if (page.file != null) {
        page.file
    } else {
        val remote = page.remote!!
        ImageRequest.Builder(context)
            .data(remote.imageUrl)
            .httpHeaders(
                NetworkHeaders.Builder().apply {
                    remote.headers.forEach { (k, v) -> set(k, v) }
                }.build(),
            )
            .build()
    }
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = if (webtoon) ContentScale.FillWidth else ContentScale.Fit,
        modifier = if (webtoon) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
    )
}

private fun Modifier.tapToggle(onToggle: () -> Unit): Modifier = pointerInput(Unit) {
    detectTapGestures(onTap = { onToggle() })
}
