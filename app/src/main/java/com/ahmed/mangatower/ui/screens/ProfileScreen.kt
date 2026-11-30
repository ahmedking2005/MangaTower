package com.ahmed.mangatower.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ahmed.mangatower.R
import com.ahmed.mangatower.cloud.AuthState
import com.ahmed.mangatower.cloud.CloudErrorKind
import com.ahmed.mangatower.cloud.CloudResult
import com.ahmed.mangatower.cloud.SignUpOutcome
import com.ahmed.mangatower.cloud.SyncStatus
import com.ahmed.mangatower.di.AppContainer
import com.ahmed.mangatower.library.ReadingTimeEstimator
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.ui.components.GlassCard
import com.ahmed.mangatower.ui.components.GlassIconButton
import com.ahmed.mangatower.ui.theme.accentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/**
 * Profile screen (v1.4.0), opened from the profile card at the top of
 * Settings: avatar photo + username (both work fully offline), the
 * optional Supabase account (sign in/up/out + cloud sync status), and
 * reading statistics as Ahmed's reference layout — a donut of reading
 * time per work over per-work rows.
 */
@Composable
fun ProfileScreen(
    container: AppContainer,
    settings: AppSettings,
    onBack: () -> Unit,
) {
    val profile by container.profileStore.state.collectAsState()
    val authState by container.cloudSync.authState.collectAsState()
    val authNotice by container.cloudSync.authNotice.collectAsState()
    val syncStatus by container.cloudSync.syncStatus.collectAsState()
    val lastSync by container.cloudSync.lastSyncMillis.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isArabic = LocalConfiguration.current.locales[0].language == "ar"

    var avatarTick by remember { mutableStateOf(0) }
    var avatarBusy by remember { mutableStateOf(false) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            avatarBusy = true
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    runCatching { processAvatarJpeg(context, uri) }.getOrNull()
                }
                if (bytes != null) container.cloudSync.setAvatar(bytes)
                avatarTick++
                avatarBusy = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.97f))
            .statusBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), settings, onBack,
                )
                Text(
                    stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ---------- identity: avatar + username ----------
                GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AvatarView(
                            container = container,
                            settings = settings,
                            avatarTick = avatarTick,
                            displayName = profile.displayName
                                ?: profile.username
                                ?: (authState as? AuthState.SignedIn)?.email,
                            size = 88,
                        )
                        profile.displayName?.takeIf { it.isNotBlank() }?.let { name ->
                            Spacer(Modifier.height(8.dp))
                            Text(
                                name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            enabled = !avatarBusy,
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                        ) {
                            if (avatarBusy) {
                                CircularProgressIndicator(Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(stringResource(R.string.profile_change_photo))
                        }
                        Spacer(Modifier.height(14.dp))
                        var usernameInput by remember(profile.username) {
                            mutableStateOf(profile.username ?: "")
                        }
                        var usernameFeedback by remember { mutableStateOf<String?>(null) }
                        var usernameError by remember { mutableStateOf(false) }
                        var usernameBusy by remember { mutableStateOf(false) }
                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it; usernameFeedback = null },
                            label = { Text(stringResource(R.string.profile_username)) },
                            placeholder = { Text(stringResource(R.string.profile_username_hint)) },
                            singleLine = true,
                            isError = usernameError,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            enabled = !usernameBusy,
                            onClick = {
                                val name = usernameInput.trim()
                                val valid = name.isEmpty() ||
                                    (name.length in 3..24 && name.all { it.isLetterOrDigit() || it in "_." })
                                if (!valid) {
                                    usernameError = true
                                    usernameFeedback = context.getString(R.string.profile_username_invalid)
                                    return@Button
                                }
                                usernameError = false
                                usernameBusy = true
                                scope.launch {
                                    when (val result = container.cloudSync.saveUsername(name)) {
                                        is CloudResult.Ok -> {
                                            usernameFeedback =
                                                context.getString(R.string.profile_username_saved)
                                        }
                                        is CloudResult.Err -> {
                                            usernameFeedback =
                                                context.getString(cloudErrorRes(result.kind))
                                        }
                                    }
                                    usernameBusy = false
                                }
                            },
                        ) { Text(stringResource(R.string.profile_username_save)) }
                        usernameFeedback?.let { feedback ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                feedback,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (usernameError) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                // ---------- account ----------
                GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            stringResource(R.string.profile_account),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        when (val state = authState) {
                            is AuthState.SignedIn -> {
                                Text(
                                    stringResource(
                                        R.string.profile_signed_in_as,
                                        state.email ?: "",
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val syncText = when (syncStatus) {
                                    SyncStatus.SYNCING -> stringResource(R.string.profile_syncing)
                                    SyncStatus.DONE -> stringResource(R.string.profile_sync_done) +
                                        if (lastSync > 0) " • " + SimpleDateFormat("HH:mm", Locale.getDefault())
                                            .format(Date(lastSync))
                                        else ""
                                    SyncStatus.FAILED -> stringResource(R.string.profile_sync_failed)
                                    SyncStatus.IDLE -> ""
                                }
                                if (syncText.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        syncText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        enabled = syncStatus != SyncStatus.SYNCING,
                                        onClick = { scope.launch { container.cloudSync.syncNow() } },
                                    ) { Text(stringResource(R.string.profile_sync_now)) }
                                    OutlinedButton(onClick = { container.cloudSync.signOut() }) {
                                        Text(stringResource(R.string.profile_sign_out))
                                    }
                                }
                            }
                            is AuthState.ConfirmationPending, AuthState.SignedOut -> {
                                if (state is AuthState.ConfirmationPending) {
                                    Text(
                                        stringResource(R.string.profile_confirm_email, state.email),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                }
                                // A Google round-trip that ended badly
                                // (cancelled, rejected, offline) reports
                                // here — localised, never raw text.
                                authNotice?.let { kind ->
                                    Text(
                                        stringResource(cloudErrorRes(kind)),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                }
                                var email by remember { mutableStateOf("") }
                                var password by remember { mutableStateOf("") }
                                var authBusy by remember { mutableStateOf(false) }
                                var authError by remember { mutableStateOf<String?>(null) }
                                OutlinedTextField(
                                    value = email,
                                    onValueChange = { email = it },
                                    label = { Text(stringResource(R.string.profile_email)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text(stringResource(R.string.profile_password)) },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                authError?.let { error ->
                                    Spacer(Modifier.height(8.dp))
                                    Text(error, color = MaterialTheme.colorScheme.error)
                                }
                                Spacer(Modifier.height(12.dp))
                                fun attempt(signUp: Boolean) {
                                    val mail = email.trim()
                                    container.cloudSync.clearAuthNotice()
                                    when {
                                        !mail.contains("@") || mail.length < 5 -> {
                                            authError = context.getString(R.string.profile_err_invalid_email)
                                            return
                                        }
                                        password.length < 6 -> {
                                            authError = context.getString(R.string.profile_err_weak_password)
                                            return
                                        }
                                    }
                                    authBusy = true
                                    authError = null
                                    scope.launch {
                                        if (signUp) {
                                            when (val r = container.cloudSync.signUp(mail, password)) {
                                                is CloudResult.Ok -> {
                                                    if (r.value is SignUpOutcome.SignedIn) password = ""
                                                }
                                                is CloudResult.Err ->
                                                    authError = context.getString(cloudErrorRes(r.kind))
                                            }
                                        } else {
                                            when (val r = container.cloudSync.signIn(mail, password)) {
                                                is CloudResult.Ok -> password = ""
                                                is CloudResult.Err ->
                                                    authError = context.getString(cloudErrorRes(r.kind))
                                            }
                                        }
                                        authBusy = false
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(enabled = !authBusy, onClick = { attempt(signUp = false) }) {
                                        if (authBusy) {
                                            CircularProgressIndicator(Modifier.size(16.dp))
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(stringResource(R.string.profile_sign_in))
                                    }
                                    OutlinedButton(enabled = !authBusy, onClick = { attempt(signUp = true) }) {
                                        Text(stringResource(R.string.profile_sign_up))
                                    }
                                }
                                // ---- Google sign-in (v1.4.1): PKCE in a
                                // Custom Tab; the deep link returns to
                                // MainActivity and AppRoot completes it.
                                var googleWaiting by remember { mutableStateOf(false) }
                                LaunchedEffect(authState) {
                                    if (authState is AuthState.SignedIn) googleWaiting = false
                                }
                                LaunchedEffect(authNotice) {
                                    if (authNotice != null) googleWaiting = false
                                }
                                Spacer(Modifier.height(14.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    HorizontalDivider(Modifier.weight(1f))
                                    Text(
                                        stringResource(R.string.profile_or),
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    HorizontalDivider(Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(
                                    enabled = !authBusy,
                                    onClick = {
                                        authError = null
                                        container.cloudSync.clearAuthNotice()
                                        val url = container.cloudSync.beginGoogleSignIn()
                                        if (launchGoogleSignIn(context, url)) {
                                            googleWaiting = true
                                        } else {
                                            container.cloudSync.cancelGoogleSignIn()
                                            authError = context.getString(R.string.profile_err_generic)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_google_g),
                                        contentDescription = null,
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(stringResource(R.string.profile_google_continue))
                                }
                                if (googleWaiting) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        stringResource(R.string.profile_google_waiting),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    stringResource(R.string.profile_signin_optional),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // ---------- statistics ----------
                GlassCard(settings, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(
                            stringResource(R.string.settings_stats),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(12.dp))
                        ProfileStatsContent(container, isArabic)
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/** Circular avatar: the local photo when one exists, else the uploaded
 *  photo's public URL, else the first letter of the name on the accent. */
@Composable
fun AvatarView(
    container: AppContainer,
    settings: AppSettings,
    avatarTick: Int = 0,
    displayName: String?,
    size: Int,
) {
    val profile by container.profileStore.state.collectAsState()
    val accent = accentColor(
        settings.themeColor,
        settings.themeMode == com.ahmed.mangatower.settings.ThemeMode.DARK,
    )
    val localFile = container.profileStore.avatarFile
    val hasLocal = remember(avatarTick, profile.pendingAvatarUpload) {
        container.profileStore.hasLocalAvatar()
    }
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            hasLocal -> AsyncImage(
                model = remember(avatarTick) {
                    coil3.request.ImageRequest.Builder(container.appContext)
                        .data(localFile)
                        .memoryCacheKey("avatar-$avatarTick")
                        .diskCacheKey("avatar-$avatarTick")
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            profile.avatarUrl != null -> AsyncImage(
                model = profile.avatarUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Text(
                (displayName?.trim()?.firstOrNull()?.uppercase() ?: "?"),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
        }
    }
}

private val DONUT_COLORS = listOf(
    Color(0xFF0A84FF), Color(0xFF30D158), Color(0xFFBF5AF2),
    Color(0xFFFF9F0A), Color(0xFFFF375F), Color(0xFF64D2FF),
)

/** Donut of reading-time share per work (top 5 + "Other") with the total
 *  in the middle, then one row per work: cover, title, chapters read,
 *  formatted time — sorted by time, longest first. */
@Composable
private fun ProfileStatsContent(container: AppContainer, isArabic: Boolean) {
    val syncStatus by container.cloudSync.syncStatus.collectAsState()
    val allStats = remember(syncStatus) {
        container.libraryStore.allReadingStats()
            .filter { it.readingSeconds > 0 }
            .sortedByDescending { it.readingSeconds }
    }
    if (allStats.isEmpty()) {
        Text(
            stringResource(R.string.stats_none),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val totalSeconds = allStats.sumOf { it.readingSeconds }
    val top = allStats.take(5)
    val otherSeconds = allStats.drop(5).sumOf { it.readingSeconds }
    val segments = buildList {
        top.forEachIndexed { index, stats ->
            add(Triple(stats.workId, stats.readingSeconds, DONUT_COLORS[index % DONUT_COLORS.size]))
        }
        if (otherSeconds > 0) add(Triple(null, otherSeconds, Color(0xFF8E8E93)))
    }
    fun formatTime(seconds: Long): String {
        val minutes = seconds / 60
        return if (isArabic) ReadingTimeEstimator.formatArabic(minutes)
        else ReadingTimeEstimator.formatEnglish(minutes)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(180.dp)) {
            val stroke = 26.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            var start = -90f
            for ((_, seconds, color) in segments) {
                val sweep = (seconds.toFloat() / totalSeconds.toFloat()) * 360f
                drawArc(
                    color = color,
                    startAngle = start,
                    sweepAngle = (sweep - 2f).coerceAtLeast(1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke),
                )
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                formatTime(totalSeconds),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.stats_time),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    // Legend for the donut segments.
    segments.forEach { (workId, seconds, color) ->
        val label = if (workId == null) {
            stringResource(R.string.profile_stats_other)
        } else {
            container.libraryStore.work(workId)?.title ?: workId
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Text(
                "${(seconds * 100 / totalSeconds)}%",
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
    Spacer(Modifier.height(12.dp))
    // Per-work rows.
    allStats.forEach { stats ->
        val entry = container.libraryStore.work(stats.workId)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
            ) {
                if (entry?.thumbnailUrl != null) {
                    AsyncImage(
                        model = entry.thumbnailUrl,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry?.title ?: stats.workId,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    stringResource(R.string.stats_chapters_read) + ": " + stats.chaptersFinished,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatTime(stats.readingSeconds),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** String-resource id for a cloud failure kind — never raw text. Kept
 *  non-composable so click handlers can resolve it via Context too. */
private fun cloudErrorRes(kind: CloudErrorKind): Int = when (kind) {
    CloudErrorKind.INVALID_CREDENTIALS -> R.string.profile_err_invalid_credentials
    CloudErrorKind.USER_EXISTS -> R.string.profile_err_user_exists
    CloudErrorKind.WEAK_PASSWORD -> R.string.profile_err_weak_password
    CloudErrorKind.EMAIL_NOT_CONFIRMED -> R.string.profile_err_email_not_confirmed
    CloudErrorKind.NETWORK -> R.string.profile_err_network
    CloudErrorKind.USERNAME_TAKEN -> R.string.profile_username_taken
    CloudErrorKind.SESSION_EXPIRED -> R.string.profile_err_session
    CloudErrorKind.AUTH_CANCELLED -> R.string.profile_err_auth_cancelled
    CloudErrorKind.REJECTED, CloudErrorKind.UNKNOWN -> R.string.profile_err_generic
}

/** Localized, human message for a cloud failure kind — never raw text. */
@Composable
private fun cloudErrorText(kind: CloudErrorKind): String = stringResource(cloudErrorRes(kind))

/** Opens the OAuth authorize page in a Custom Tab; falls back to the
 *  default browser when no Custom-Tabs provider can take it, and
 *  reports false when nothing can open the page at all. Contained:
 *  a failed launch is a message in the UI, never a crash. */
private fun launchGoogleSignIn(context: Context, url: String): Boolean {
    val uri = Uri.parse(url)
    val customTab = runCatching {
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }
    if (customTab.isSuccess) return true
    return runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
}

/** Center-crop to a square, cap at 512px, JPEG-encode — the avatar
 *  pipeline for both the local file and the Storage upload. */
private fun processAvatarJpeg(context: Context, uri: Uri): ByteArray? {
    val bitmap = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it)
    } ?: return null
    val side = min(bitmap.width, bitmap.height)
    val cropped = Bitmap.createBitmap(
        bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side,
    )
    val scaled = if (side > 512) Bitmap.createScaledBitmap(cropped, 512, 512, true) else cropped
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
    return out.toByteArray()
}
