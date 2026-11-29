package com.ahmed.mangareader.ui.screens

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ahmed.mangareader.R
import com.ahmed.mangareader.di.AppContainer
import com.ahmed.mangareader.source.ProComicSource
import com.ahmed.mangareader.ui.CaptchaTarget
import com.ahmed.mangareader.ui.components.GlassIconButton
import kotlinx.coroutines.launch

/**
 * Verification flow (Mihon's WebView-challenge idea, approved adoption):
 * the source's site opens in a WebView; when the user passes the check and
 * taps Done, the WebView's cookies are copied into the backend's persistent
 * cookie store, so the scrapers (and Coil image loads) reuse them and the
 * user is not asked again. For ProComic, the Turnstile response token is
 * also extracted and handed to the source.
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

    fun harvestAndFinish() {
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
        // ProComic: hand the solved Turnstile token to the source.
        val source = container.sourceById(target.sourceId)
        if (source is ProComicSource) {
            webView?.evaluateJavascript(
                "(function(){var el=document.querySelector('[name=\"cf-turnstile-response\"],textarea[name=\"g-recaptcha-response\"]');return el?el.value:'';})()",
            ) { raw ->
                val token = raw?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                if (token != null) source.setTurnstileToken(token)
                onDone()
            }
        } else {
            onDone()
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
            Button(onClick = { scope.launch { harvestAndFinish() } }) {
                Text(stringResource(R.string.captcha_done))
            }
        }
        Text(
            stringResource(R.string.captcha_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    webView = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    loadUrl(target.url)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
