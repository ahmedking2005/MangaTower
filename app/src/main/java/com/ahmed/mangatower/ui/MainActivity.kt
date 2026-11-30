package com.ahmed.mangatower.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.ahmed.mangatower.MangaTowerApp
import com.ahmed.mangatower.cloud.GoogleAuth
import com.ahmed.mangatower.data.SettingsStore
import java.io.File
import java.util.Locale

/** FragmentActivity (not plain ComponentActivity) so the app-lock
 *  BiometricPrompt can attach (v1.1). */
class MainActivity : FragmentActivity() {

    private val container get() = (application as MangaTowerApp).container

    /** Manual language (Settings → Language) applied before the UI exists;
     *  null language = follow the system. */
    override fun attachBaseContext(newBase: Context) {
        val settings = runCatching {
            SettingsStore.peek(File(newBase.filesDir, "settings.json"))
        }.getOrNull()
        val lang = (settings?.language as? com.ahmed.mangatower.settings.LanguageSetting.Manual)?.code
        if (lang == null) {
            super.attachBaseContext(newBase)
        } else {
            val locale = Locale.forLanguageTag(lang)
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(locale)
            config.setLayoutDirection(locale)
            super.attachBaseContext(newBase.createConfigurationContext(config))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleWorkIntent(intent)
        handleAuthRedirect(intent)
        setContent { AppRoot(container) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWorkIntent(intent)
        handleAuthRedirect(intent)
    }

    /** Google sign-in return (v1.4.1): the browser lands on
     *  com.ahmed.mangatower://auth-callback — hand the full URI to
     *  AppRoot, which completes the PKCE exchange. Anything else with
     *  a data URI is ignored. */
    private fun handleAuthRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (GoogleAuth.isAuthRedirect(data.toString())) {
            container.pendingAuthRedirect.value = data.toString()
        }
    }

    /** New-chapter notification tap → open that work's page. */
    private fun handleWorkIntent(intent: Intent?) {
        val workId = intent?.getStringExtra(EXTRA_WORK_ID) ?: return
        val title = intent.getStringExtra(EXTRA_WORK_TITLE) ?: return
        container.pendingWork.value = WorkTarget(
            workId = workId,
            title = title,
            thumbnailUrl = intent.getStringExtra(EXTRA_WORK_THUMB),
            sourceId = intent.getStringExtra(EXTRA_WORK_SOURCE),
            workUrl = intent.getStringExtra(EXTRA_WORK_URL),
        )
    }

    /** Volume-key paging: while the reader is open and the setting is on,
     *  volume keys page instead of changing the volume. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val c = container
        if (c.readerActive &&
            c.settingsStore.settings.value.volumeKeyPaging != com.ahmed.mangatower.settings.VolumeKeyPaging.OFF &&
            event.action == KeyEvent.ACTION_DOWN &&
            (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        ) {
            c.emitVolumeKey(event.keyCode)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        const val EXTRA_WORK_ID = "mr.extra.WORK_ID"
        const val EXTRA_WORK_TITLE = "mr.extra.WORK_TITLE"
        const val EXTRA_WORK_THUMB = "mr.extra.WORK_THUMB"
        const val EXTRA_WORK_SOURCE = "mr.extra.WORK_SOURCE"
        const val EXTRA_WORK_URL = "mr.extra.WORK_URL"
    }
}
