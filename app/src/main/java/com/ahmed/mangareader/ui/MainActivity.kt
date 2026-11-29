package com.ahmed.mangareader.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.ahmed.mangareader.MangaReaderApp
import com.ahmed.mangareader.data.SettingsStore
import java.io.File
import java.util.Locale

class MainActivity : ComponentActivity() {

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
        setContent { AppRoot(container) }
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
}
