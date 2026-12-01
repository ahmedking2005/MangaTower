package com.ahmed.mangatower.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ahmed.mangatower.R
import kotlinx.coroutines.delay

/**
 * Rendered-reader page extraction (v1.4.2, Dilar): the site's reader API
 * demands a rotating encrypted session, so — the Keiyoushi approach — the
 * app opens the site's OWN web reader in a WebView, lets it render, and
 * reads back the page image URLs it sets, handing them to the normal
 * reader pipeline. The WebView is visible (the user watches the chapter
 * load on the site itself), extraction polls the DOM while scrolling so
 * lazy-loaded pages appear, and the whole attempt is bounded: if the
 * image set stabilises it is delivered; after the timeout whatever was
 * found is delivered, or [onFail] fires with an honest message.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RenderedReaderView(
    url: String,
    onPages: (List<String>) -> Unit,
    onFail: () -> Unit,
) {
    val pagesCallback by rememberUpdatedState(onPages)
    val failCallback by rememberUpdatedState(onFail)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageLoaded by remember { mutableStateOf(false) }
    var foundCount by remember { mutableStateOf(0) }

    DisposableEffect(Unit) {
        onDispose { webView?.destroy() }
    }

    // Poll the rendered DOM for page images until the set stabilises.
    LaunchedEffect(webView, pageLoaded) {
        val view = webView ?: return@LaunchedEffect
        if (!pageLoaded) return@LaunchedEffect
        var last: List<String> = emptyList()
        var stablePolls = 0
        val deadline = System.currentTimeMillis() + 90_000L
        while (System.currentTimeMillis() < deadline) {
            delay(1_500L)
            // Nudge lazy loading along, then read the images back.
            view.evaluateJavascript("window.scrollBy(0, Math.floor(window.innerHeight*0.9));", null)
            val urls = extractRenderedPageUrls(view)
            if (urls.isNotEmpty()) {
                foundCount = urls.size
                if (urls == last) {
                    stablePolls++
                    if (stablePolls >= 3) {
                        pagesCallback(urls)
                        return@LaunchedEffect
                    }
                } else {
                    stablePolls = 0
                    last = urls
                }
            }
        }
        if (last.isNotEmpty()) pagesCallback(last) else failCallback()
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.reader_preparing_pages),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (foundCount > 0) {
                Text(
                    stringResource(R.string.reader_preparing_found, foundCount),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        LinearProgressIndicator(Modifier.fillMaxWidth())
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.textZoom = 100
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, u: String?, favicon: Bitmap?) {
                            pageLoaded = false
                        }
                        override fun onPageFinished(view: WebView?, u: String?) {
                            pageLoaded = true
                        }
                    }
                    loadUrl(url)
                    webView = this
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * The page-image URLs the rendered reader has set so far, in DOM order:
 * real <img> elements pointing at the site's upload/CDN paths and wide
 * enough to be a manga page (filters out avatars, logos and thumbnails).
 */
private suspend fun extractRenderedPageUrls(view: WebView): List<String> {
    val raw = kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
        view.evaluateJavascript(RENDERED_PAGES_JS) { value ->
            if (cont.isActive) cont.resumeWith(Result.success(value))
        }
    } ?: return emptyList()
    val decoded = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull()
        ?: return emptyList()
    return decoded.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
}

private const val RENDERED_PAGES_JS = """
(function(){
  var out = [];
  var imgs = document.images;
  for (var i = 0; i < imgs.length; i++) {
    var im = imgs[i];
    var s = im.currentSrc || im.src || im.getAttribute('data-src') || '';
    if (s && (s.indexOf('/uploads/') >= 0 || s.indexOf('/cdn/') >= 0) && im.naturalWidth >= 200) {
      if (out.indexOf(s) < 0) out.push(s);
    }
  }
  return out.join('\n');
})()
"""
