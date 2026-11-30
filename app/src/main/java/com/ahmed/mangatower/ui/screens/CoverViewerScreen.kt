package com.ahmed.mangatower.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ahmed.mangatower.R
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.CoverTarget
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.components.glassSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f

/**
 * Full-screen cover viewer (v1.3.0, modelled on the reference Ahmed sent —
 * black stage, the cover fitted to the screen, minimal chrome — in our own
 * glass language): pinch-to-zoom with pan, double-tap toggles between fit
 * and [DOUBLE_TAP_ZOOM]× centred on the tap, and a save button that writes
 * the original cover into the gallery (Pictures/MangaTower) with a localised
 * result capsule — no Snackbar, per the permanent theme's ممنوعات.
 */
@Composable
fun CoverViewerScreen(
    container: AppContainer,
    settings: AppSettings,
    target: CoverTarget,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var saving by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }

    val savedText = stringResource(R.string.cover_saved)
    val failedText = stringResource(R.string.cover_save_failed)

    LaunchedEffect(saveMessage) {
        if (saveMessage != null) {
            delay(2600)
            saveMessage = null
        }
    }

    fun clampOffsets() {
        val maxX = stageSize.width * (scale.value - 1f) / 2f
        val maxY = stageSize.height * (scale.value - 1f) / 2f
        scope.launch { offsetX.snapTo(offsetX.value.coerceIn(-maxX, maxX)) }
        scope.launch { offsetY.snapTo(offsetY.value.coerceIn(-maxY, maxY)) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding(),
    ) {
        if (target.imageUrl != null) {
            AsyncImage(
                model = target.imageUrl,
                contentDescription = target.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { stageSize = it }
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        translationX = offsetX.value
                        translationY = offsetY.value
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale.value * zoom).coerceIn(1f, MAX_ZOOM)
                            scope.launch { scale.snapTo(newScale) }
                            if (newScale <= 1f) {
                                scope.launch { offsetX.snapTo(0f) }
                                scope.launch { offsetY.snapTo(0f) }
                            } else {
                                scope.launch { offsetX.snapTo(offsetX.value + pan.x) }
                                scope.launch { offsetY.snapTo(offsetY.value + pan.y) }
                                clampOffsets()
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { tap ->
                                if (scale.value > 1.05f) {
                                    scope.launch {
                                        scale.animateTo(1f, spring(stiffness = Spring.StiffnessLow))
                                    }
                                    scope.launch {
                                        offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                                    }
                                    scope.launch {
                                        offsetY.animateTo(0f, spring(stiffness = Spring.StiffnessLow))
                                    }
                                } else {
                                    // Keep the tapped point under the finger:
                                    // offset = (centre − tap) × (newScale − 1)
                                    // for a centre-origin scale.
                                    val cx = stageSize.width / 2f
                                    val cy = stageSize.height / 2f
                                    scope.launch {
                                        scale.animateTo(
                                            DOUBLE_TAP_ZOOM,
                                            spring(stiffness = Spring.StiffnessLow),
                                        )
                                    }
                                    scope.launch {
                                        offsetX.animateTo(
                                            (cx - tap.x) * (DOUBLE_TAP_ZOOM - 1f),
                                            spring(stiffness = Spring.StiffnessLow),
                                        )
                                    }
                                    scope.launch {
                                        offsetY.animateTo(
                                            (cy - tap.y) * (DOUBLE_TAP_ZOOM - 1f),
                                            spring(stiffness = Spring.StiffnessLow),
                                        )
                                    }
                                }
                            },
                        )
                    },
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.cover_unavailable),
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
        }

        // ---- top chrome: back + title ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(
                Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onClose,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                target.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }

        // ---- bottom chrome: result capsule + save button ----
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                saveMessage?.let { message ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .glassSurface(settings, 20)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(message, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.size(10.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .glassSurface(settings, 24)
                        .clickable(enabled = !saving && target.imageUrl != null) {
                            saving = true
                            scope.launch {
                                val ok = container.coverSaver.saveToGallery(
                                    target.title, target.imageUrl, target.referer,
                                )
                                saveMessage = if (ok) savedText else failedText
                                saving = false
                            }
                        }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    if (saving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    } else {
                        Icon(
                            Icons.Filled.Download, null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.cover_save),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}
