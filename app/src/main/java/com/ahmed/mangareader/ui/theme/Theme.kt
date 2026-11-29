package com.ahmed.mangareader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.settings.ThemeColor
import com.ahmed.mangareader.settings.ThemeMode

/** iOS-glass design tokens (Shaghal-style system, per Ahmed's spec). */
object GlassTokens {
    val DarkBackground = Color(0xFF000000)          // pure black
    val LightBackground = Color(0xFFF2F2F7)         // iOS system grouped background
    val CornerLarge = 28                            // dp, cards / sheets
    val CornerMedium = 24                           // dp, list cards
    val GlassAlphaDark = 0.14f                      // white glass over black
    val GlassAlphaLight = 0.65f                     // white glass over #F2F2F7
    val BorderAlpha = 0.18f
}

fun accentColor(color: ThemeColor, dark: Boolean): Color = when (color) {
    ThemeColor.WHITE -> Color(0xFFFFFFFF)
    ThemeColor.BLUE -> Color(0xFF0A84FF)
    ThemeColor.RED -> if (dark) Color(0xFFFF453A) else Color(0xFFFF3B30)
    ThemeColor.GREEN -> if (dark) Color(0xFF30D158) else Color(0xFF34C759)
    ThemeColor.PURPLE -> if (dark) Color(0xFFBF5AF2) else Color(0xFF5E5CE6)
    ThemeColor.PINK -> if (dark) Color(0xFFFF375F) else Color(0xFFFF2D55)
}

@Composable
fun MangaReaderTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val accent = accentColor(settings.themeColor, dark)
    val scheme = if (dark) {
        darkColorScheme(
            primary = accent,
            onPrimary = if (settings.themeColor == ThemeColor.WHITE) Color.Black else Color.White,
            background = GlassTokens.DarkBackground,
            onBackground = Color(0xFFF5F5F7),
            surface = Color(0xFF1C1C1E),
            onSurface = Color(0xFFF5F5F7),
            surfaceVariant = Color(0xFF2C2C2E),
            onSurfaceVariant = Color(0xFFAEAEB2),
            outline = Color(0xFF48484A),
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = Color.White,
            background = GlassTokens.LightBackground,
            onBackground = Color(0xFF1C1C1E),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF1C1C1E),
            surfaceVariant = Color(0xFFE5E5EA),
            onSurfaceVariant = Color(0xFF636366),
            outline = Color(0xFFC6C6C8),
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun isDark(settings: AppSettings): Boolean = settings.themeMode == ThemeMode.DARK
