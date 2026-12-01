package com.ahmed.mangatower.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.source.ProComicSource
import com.ahmed.mangatower.ui.CaptchaTarget
import com.ahmed.mangatower.ui.components.GlassIconButton
import kotlinx.coroutines.launch

/**
 * Verification flow (Mihon's WebView-challenge idea, approved adoption):
 * the source's site opens in a WebView; when the user passes the check and
 * taps Done, the WebView's cookies are copied into the backend's persistent
 * cookie store, so the scrapers (and Coil image loads) reuse them and the
 * user is not asked again. For ProComic, the Turnstile response token is
 * also extracted and handed to the source.
 *
 * v1.4.2 changes (the endless-loop fix):
 *  - the WebView gets full browser settings (wide viewport, overview mode,
 *    zoom) so sites render exactly like in Chrome — the user complained
 *    the pages "looked wrong" and challenges were hard to complete;
 *  - the WebView's own User-Agent is captured into the shared UA store:
 *    Cloudflare binds cf_clearance to the UA, and the scrapers must replay
 *    the cookies with THIS UA, not a fabricated constant;
 *  - Done no longer closes blindly: after harvesting, a REAL light request
 *    through the source's natural path (its first listing) must succeed.
 *    If the site still refuses, the screen stays open with a clear
 *    message instead of closing silently and looping forever.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaScreen(
    container: AppContainer,
    target: CaptchaTarget,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val appSettings = container.settingsStore.settings.value
    var webView: WebView? = null
    var verifying by remember { mutableStateOf(false) }
    var notAccepted by remember { mutableStateOf(false) }

    fun harvestCookies() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.flush()
        val urls = listOfNotNull(target.url, webView?.url).distinct()
        for (url in urls) {
            val header = cookieManager.getCookie(url) ?: continue
            container.cookieStore.saveFromWebView(url, header)
            // Cookies set for the host also apply to the source base URL.
            container.sourceById(target.sourceId)?.let { source ->
                container.cookieStore.saveFromWebView(source.baseUrl, header)
            }
        }
    }

    /** Prove the harvest worked: one real request through the source's own
     *  listing path. Any refusal (challenge/403/transport) = not accepted. */
    suspend fun verifyAccess(): Boolean {
        val source = container.sourceById(target.sourceId) ?: return true
        return runCatching { source.latestUpdates(1); true }.getOrDefault(false)
    }

    fun finishIfAccepted() {
        scope.launch {
            verifying = true
            notAccepted = false
            harvestCookies()
            val accepted = verifyAccess()
            verifying = false
            if (accepted) {
                // Refresh the shared UA from the very WebView that solved
                // the challenge — the cookies are bound to it.
                webView?.settings?.userAgentString?.let { container.userAgentStore.update(it) }
                onDone()
            } else {
                notAccepted = true
            }
        }
    }

    fun harvestAndFinish() {
        // ProComic: hand the solved Turnstile token to the source BEFORE
        // verifying, so the verification request itself uses it.
        val source = container.sourceById(target.sourceId)
        if (source is ProComicSource) {
            webView?.evaluateJavascript(
                "(function(){var el=document.querySelector('[name=\"cf-turnstile-response\"],textarea[name=\"g-recaptcha-response\"]');if(el&&el.value)return el.value;try{return (window.turnstile&&turnstile.getResponse())||'';}catch(e){return '';}})()",
            ) { raw ->
                val token = raw?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                if (token != null) source.setTurnstileToken(token)
                finishIfAccepted()
            } ?: finishIfAccepted()
        } else {
            finishIfAccepted()
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView?.destroy() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), appSettings, onDone)
            Spacer(Modifier.weight(1f))
            if (verifying) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp))
                Text(
                    stringResource(R.string.captcha_verifying),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp),
                )
            } else {
                Button(onClick = { harvestAndFinish() }) {
                    Text(stringResource(R.string.captcha_done))
                }
            }
        }
        Text(
            stringResource(if (notAccepted) R.string.captcha_not_accepted else R.string.captcha_hint),
            style = MaterialTheme.typography.bodySmall,
            color = if (notAccepted) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    webView = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Full browser shape (v1.4.2): pages must render like in
                    // Chrome — wide viewport + overview scaling + zoom.
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.textZoom = 100
                    webViewClient = WebViewClient()
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    loadUrl(target.url)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
