package com.ahmed.mangareader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ahmed.mangareader.ui.theme.GlassTokens
import com.ahmed.mangareader.ui.theme.accentColor
import com.ahmed.mangareader.settings.AppSettings

/** Translucent glass surface with a thin border and a large corner radius. */
@Composable
fun Modifier.glassSurface(settings: AppSettings, cornerDp: Int = GlassTokens.CornerMedium): Modifier {
    val dark = settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK
    val fill = if (dark) Color.White.copy(alpha = GlassTokens.GlassAlphaDark)
    else Color.White.copy(alpha = GlassTokens.GlassAlphaLight)
    val border = if (dark) Color.White.copy(alpha = GlassTokens.BorderAlpha)
    else Color.Black.copy(alpha = 0.08f)
    val shape = RoundedCornerShape(cornerDp.dp)
    return this.clip(shape).background(fill).border(1.dp, border, shape)
}

@Composable
fun GlassCard(
    settings: AppSettings,
    modifier: Modifier = Modifier,
    cornerDp: Int = GlassTokens.CornerMedium,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.glassSurface(settings, cornerDp)) { content() }
}

/** Screen background: base colour + soft accent glows behind the content (dark). */
@Composable
fun GlowBackground(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK
    val accent = accentColor(settings.themeColor, dark)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        if (dark) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.20f), Color.Transparent),
                            radius = 900f,
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, accent.copy(alpha = 0.05f), Color.Transparent),
                        ),
                    ),
            )
        }
        content()
    }
}

/** iOS-style switch (green on/off is replaced by the theme accent). */
@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, settings: AppSettings) {
    val accent = accentColor(settings.themeColor, settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK)
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = accent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color(0xFF767680).copy(alpha = 0.35f),
            checkedBorderColor = Color.Transparent,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** iOS segmented control over a glass track. */
@Composable
fun <T> SegmentedControl(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    settings: AppSettings,
    modifier: Modifier = Modifier,
) {
    val dark = settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
            .padding(3.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (isSelected) {
                            if (dark) Color.White.copy(alpha = 0.22f) else Color.White
                        } else Color.Transparent,
                    )
                    .clickable { onSelect(option) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label(option),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

/**
 * A work card used on every listing page: cover, title, and — per Ahmed's
 * spec — the reading-progress percentage whenever progress exists.
 */
@Composable
fun WorkCard(
    title: String,
    thumbnailUrl: String?,
    progressFraction: Float?,
    settings: AppSettings,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    /** "New chapters" badge count (v1.1); 0 hides the badge. */
    newChapters: Int = 0,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.08f)),
        ) {
            if (thumbnailUrl != null) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (newChapters > 0) {
                val accent = accentColor(
                    settings.themeColor,
                    settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(
                            com.ahmed.mangareader.R.string.card_new_badge, newChapters,
                        ),
                        color = if (settings.themeColor == com.ahmed.mangareader.settings.ThemeColor.WHITE &&
                            settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK
                        ) Color.Black else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0f) {
                val accent = accentColor(
                    settings.themeColor,
                    settings.themeMode == com.ahmed.mangareader.settings.ThemeMode.DARK,
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "${(progressFraction * 100).toInt()}%",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(3.dp))
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Circular glass icon button (search, back, …). */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    settings: AppSettings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(42.dp)
            .glassSurface(settings, 21)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
    }
}

/** "174" for whole chapter numbers, "174.5" for fractional ones. */
fun formatChapterNumber(number: Float?): String = when {
    number == null -> ""
    number % 1f == 0f -> number.toInt().toString()
    else -> number.toString()
}

/** Top bar for tab pages: title + search icon (opens the search overlay). */
@Composable
fun TabTopBar(
    title: String,
    settings: AppSettings,
    onSearch: () -> Unit,
    searchDescription: String,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(10.dp))
        }
        GlassIconButton(
            icon = Icons.Filled.Search,
            contentDescription = searchDescription,
            settings = settings,
            onClick = onSearch,
        )
    }
}
