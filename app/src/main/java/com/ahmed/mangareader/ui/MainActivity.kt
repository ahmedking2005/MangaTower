package com.ahmed.mangareader.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.ahmed.mangareader.MangaReaderApp
import com.ahmed.mangareader.data.SettingsStore
import java.io.File
import java.util.Locale

/** FragmentActivity (not plain ComponentActivity) so the app-lock
 *  BiometricPrompt can attach (v1.1). */
class MainActivity : FragmentActivity() {

    private val container get() = (application as MangaReaderApp).container

    /** Manual language (Settings → Language) applied before the UI exists;
     *  null language = follow the system. */
    override fun attachBaseContext(newBase: Context) {
        val settings = runCatching {
            SettingsStore.peek(File(newBase.filesDir, "settings.json"))
        }.getOrNull()
        val lang = (settings?.language as? com.ahmed.mangareader.settings.LanguageSetting.Manual)?.code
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
        setContent { AppRoot(container) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWorkIntent(intent)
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
            c.settingsStore.settings.value.volumeKeyPaging != com.ahmed.mangareader.settings.VolumeKeyPaging.OFF &&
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
