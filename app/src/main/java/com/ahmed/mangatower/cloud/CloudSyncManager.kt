package com.ahmed.mangatower.cloud

import com.ahmed.mangatower.library.LibraryEntry
import com.ahmed.mangatower.library.LibraryStore
import com.ahmed.mangatower.library.SourceBinding
import com.ahmed.mangatower.library.StoredChapter
import com.ahmed.mangatower.library.WorkProgress
import com.ahmed.mangatower.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.atomic.AtomicBoolean

sealed interface AuthState {
    data object SignedOut : AuthState
    data class SignedIn(val userId: String, val email: String?) : AuthState
    /** Sign-up succeeded but the project requires email confirmation
     *  before a session exists. */
    data class ConfirmationPending(val email: String) : AuthState
}

enum class SyncStatus { IDLE, SYNCING, DONE, FAILED }

/**
 * Local-first sync engine for favourites, reading progress, reading
 * stats, per-work source pins and the profile, backed by Supabase
 * (backend/cloud). The app is fully functional signed out; signing in
 * pulls the cloud state, merges it with the local state via the pure
 * [SyncMerger] rules, applies the result locally, and pushes it back.
 * While signed in, any local change schedules a debounced push. Every
 * failure is contained: the worst outcome is [SyncStatus.FAILED] and a
 * later retry — never a crash, never a raw error in the UI.
 */
class CloudSyncManager(
    private val client: SupabaseClient,
    private val sessionStore: SessionStore,
    val profileStore: ProfileStore,
    private val pendingGoogleAuth: PendingGoogleAuthStore,
    private val libraryStore: LibraryStore,
    private val favouritesStore: com.ahmed.mangatower.data.FavouritesStore,
    private val settingsStore: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val _authState = MutableStateFlow<AuthState>(
        sessionStore.session.value?.let { AuthState.SignedIn(it.userId, it.email) }
            ?: AuthState.SignedOut,
    )
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _syncStatus = MutableStateFlow(SyncStatus.IDLE)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _lastSyncMillis = MutableStateFlow(0L)
    val lastSyncMillis: StateFlow<Long> = _lastSyncMillis.asStateFlow()

    /** One-shot, localised account notice (a failure kind the UI maps to
     *  a string resource — never raw text). Set when a Google sign-in
     *  round-trip ends badly; the profile screen shows and clears it. */
    private val _authNotice = MutableStateFlow<CloudErrorKind?>(null)
    val authNotice: StateFlow<CloudErrorKind?> = _authNotice.asStateFlow()

    fun setAuthNotice(kind: CloudErrorKind?) {
        _authNotice.value = kind
    }

    fun clearAuthNotice() {
        _authNotice.value = null
    }

    private var debounceJob: Job? = null
    private val syncing = AtomicBoolean(false)

    init {
        // Signed in from a previous run → refresh the cloud state shortly
        // after startup (debounced like any other trigger).
        if (sessionStore.session.value != null) scheduleSync()
    }

    // ------------------------------------------------------------ auth

    suspend fun signUp(email: String, password: String): CloudResult<SignUpOutcome> {
        val result = client.signUp(email.trim(), password)
        if (result is CloudResult.Ok) {
            when (val outcome = result.value) {
                is SignUpOutcome.SignedIn -> {
                    sessionStore.save(outcome.session)
                    _authState.value = AuthState.SignedIn(outcome.session.userId, outcome.session.email)
                    syncNow()
                }
                is SignUpOutcome.ConfirmationRequired ->
                    _authState.value = AuthState.ConfirmationPending(outcome.email)
            }
        }
        return result
    }

    suspend fun signIn(email: String, password: String): CloudResult<CloudSession> {
        val result = client.signIn(email.trim(), password)
        if (result is CloudResult.Ok) {
            sessionStore.save(result.value)
            _authState.value = AuthState.SignedIn(result.value.userId, result.value.email)
            syncNow()
        }
        return result
    }

    fun signOut() {
        val session = sessionStore.session.value
        sessionStore.save(null)
        _authState.value = AuthState.SignedOut
        _syncStatus.value = SyncStatus.IDLE
        if (session != null) {
            scope.launch { runCatching { client.signOut(session.accessToken) } }
        }
    }

    // ------------------------------------------------- Google sign-in (v1.4.1)

    /**
     * Starts a Google sign-in: generates a fresh PKCE verifier, keeps it
     * in the pending store for the browser round-trip, and returns the
     * authorize URL the UI opens in a Custom Tab.
     */
    fun beginGoogleSignIn(): String {
        val verifier = GoogleAuth.generateCodeVerifier()
        pendingGoogleAuth.save(verifier)
        return client.googleAuthorizeUrl(GoogleAuth.codeChallengeS256(verifier))
    }

    /** Drops a pending verifier (e.g. the browser could not be opened). */
    fun cancelGoogleSignIn() {
        pendingGoogleAuth.clear()
    }

    /**
     * Completes a Google sign-in from the redirect URI the browser
     * returned with. PKCE code exchange is the main path; tokens in the
     * fragment (implicit) are accepted as a fallback and completed via
     * /auth/v1/user. On success the session lands in the same store the
     * e-mail flow uses and a full sync runs — identical downstream.
     * Every failure is a [CloudErrorKind]; nothing throws.
     */
    suspend fun completeGoogleSignIn(redirectUri: String): CloudResult<Unit> {
        val session: CloudSession = when (val parsed = GoogleAuth.parseRedirect(redirectUri)) {
            is AuthRedirect.Code -> {
                val verifier = pendingGoogleAuth.peek()
                if (verifier == null) {
                    pendingGoogleAuth.clear()
                    return CloudResult.Err(CloudErrorKind.REJECTED)
                }
                when (val exchanged = client.exchangePkceCode(parsed.code, verifier)) {
                    is CloudResult.Ok -> exchanged.value
                    is CloudResult.Err -> {
                        pendingGoogleAuth.clear()
                        return exchanged
                    }
                }
            }
            is AuthRedirect.Tokens -> {
                when (val user = client.fetchUser(parsed.accessToken)) {
                    is CloudResult.Ok -> CloudSession(
                        accessToken = parsed.accessToken,
                        refreshToken = parsed.refreshToken,
                        expiresAtMillis = System.currentTimeMillis() +
                            parsed.expiresInSeconds * 1000L,
                        userId = user.value.id,
                        email = user.value.email,
                        providerDisplayName = user.value.displayName,
                        providerAvatarUrl = user.value.avatarUrl,
                    )
                    is CloudResult.Err -> {
                        pendingGoogleAuth.clear()
                        return user
                    }
                }
            }
            is AuthRedirect.Failure -> {
                pendingGoogleAuth.clear()
                return CloudResult.Err(
                    if (parsed.cancelled) CloudErrorKind.AUTH_CANCELLED
                    else CloudErrorKind.REJECTED,
                )
            }
            AuthRedirect.Empty -> {
                pendingGoogleAuth.clear()
                return CloudResult.Err(CloudErrorKind.REJECTED)
            }
        }
        pendingGoogleAuth.clear()
        sessionStore.save(session)
        _authState.value = AuthState.SignedIn(session.userId, session.email)
        prefillFromProvider(session)
        syncNow()
        return CloudResult.Ok(Unit)
    }

    /** First Google sign-in: fill ONLY the still-empty local profile
     *  fields from the provider's metadata (name → display name, picture
     *  → avatar URL). Anything the user already set stays untouched, and
     *  a local avatar photo always wins over the provider picture. */
    private fun prefillFromProvider(session: CloudSession) {
        val name = session.providerDisplayName?.trim()?.ifEmpty { null }
        val avatar = session.providerAvatarUrl?.trim()?.ifEmpty { null }
        if (name == null && avatar == null) return
        val hasLocalPhoto = profileStore.hasLocalAvatar()
        profileStore.update {
            it.copy(
                displayName = it.displayName ?: name,
                avatarUrl = it.avatarUrl ?: if (hasLocalPhoto) null else avatar,
            )
        }
    }

    /** A session whose access token is usable, refreshing once when it
     *  has expired (or is about to). Null when signed out or when the
     *  refresh token itself is dead (the user is then signed out). */
    private suspend fun freshSession(): CloudSession? {
        val session = sessionStore.session.value ?: return null
        if (session.expiresAtMillis - System.currentTimeMillis() > 60_000) return session
        return when (val result = client.refresh(session.refreshToken)) {
            is CloudResult.Ok -> {
                sessionStore.save(result.value)
                result.value
            }
            is CloudResult.Err -> {
                if (result.kind == CloudErrorKind.NETWORK) {
                    // Offline: keep the stored session; the sync attempt
                    // will fail softly and retry later.
                    session
                } else {
                    sessionStore.save(null)
                    _authState.value = AuthState.SignedOut
                    null
                }
            }
        }
    }

    // ------------------------------------------------------------ sync

    /** Debounced push trigger: call on any local change while signed in. */
    fun scheduleSync() {
        if (sessionStore.session.value == null) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(4_000)
            syncNow()
        }
    }

    suspend fun syncNow() {
        if (!syncing.compareAndSet(false, true)) return
        try {
            var session = freshSession() ?: return
            _syncStatus.value = SyncStatus.SYNCING
            var ok = runFullSync(session)
            if (!ok) {
                // One transparent retry after a forced refresh covers the
                // "token expired mid-sync" case (spec: refresh on 401
                // once). freshSession() only refreshes near expiry, so
                // force it by expiring the stored copy in memory.
                val refreshed = client.refresh(session.refreshToken)
                if (refreshed is CloudResult.Ok) {
                    sessionStore.save(refreshed.value)
                    session = refreshed.value
                    ok = runFullSync(session)
                }
            }
            _syncStatus.value = if (ok) SyncStatus.DONE else SyncStatus.FAILED
            if (ok) _lastSyncMillis.value = System.currentTimeMillis()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _syncStatus.value = SyncStatus.FAILED
        } finally {
            syncing.set(false)
        }
    }

    /** @return false when any step failed (caller may retry once). */
    private suspend fun runFullSync(session: CloudSession): Boolean {
        val uid = session.userId
        val token = session.accessToken

        val remoteFavs = ok(client.fetchOwnRows<FavouriteRow>("favourites", "user_id", uid, token)) ?: return false
        val remoteProgress = ok(client.fetchOwnRows<ProgressRow>("progress", "user_id", uid, token)) ?: return false
        val remoteStats = ok(client.fetchOwnRows<StatsRow>("reading_stats", "user_id", uid, token)) ?: return false
        val remotePins = ok(client.fetchOwnRows<WorkSourceRow>("work_sources", "user_id", uid, token)) ?: return false
        val remoteProfileResult = client.fetchProfile(uid, token)
        if (remoteProfileResult is CloudResult.Err) return false
        val remoteProfile = (remoteProfileResult as CloudResult.Ok).value

        // ---- favourites: union, then apply + push
        val favState = favouritesStore.state.value
        val localFavs = favState.favouritedAtByWork.map { (workId, at) ->
            val entry = libraryStore.work(workId)
            FavSyncEntry(
                workKey = workId,
                snapshot = FavouriteSnapshotDto(
                    title = entry?.title ?: workId,
                    thumbnailUrl = entry?.thumbnailUrl,
                    bindings = entry?.bindings?.map {
                        BindingDto(it.sourceId, it.mangaUrl, it.chapterCount)
                    } ?: emptyList(),
                    addedAtMillis = entry?.addedAtMillis ?: at,
                ),
                favouritedAtMillis = at,
            )
        }
        val mergedFavs = SyncMerger.mergeFavourites(localFavs, remoteFavs)
        for (fav in mergedFavs) {
            val localAt = favState.favouritedAtByWork[fav.workKey]
            if (localAt == null) {
                // Cloud-only favourite: recreate the library entry from the
                // snapshot so the work page can open it offline.
                if (libraryStore.work(fav.workKey) == null) {
                    libraryStore.upsertWork(
                        LibraryEntry(
                            workId = fav.workKey,
                            title = fav.snapshot.title,
                            thumbnailUrl = fav.snapshot.thumbnailUrl,
                            bindings = fav.snapshot.bindings.map {
                                SourceBinding(it.sourceId, it.mangaUrl, it.chapterCount)
                            },
                            addedAtMillis = fav.snapshot.addedAtMillis ?: fav.favouritedAtMillis,
                        ),
                    )
                }
                favouritesStore.setFavouriteAt(fav.workKey, true, fav.favouritedAtMillis)
            } else if (fav.favouritedAtMillis != localAt) {
                favouritesStore.setFavouriteAt(fav.workKey, true, fav.favouritedAtMillis)
            }
        }
        val favRows = mergedFavs.map {
            FavouriteRow(uid, it.workKey, it.snapshot, CloudTime.epochToIso(it.favouritedAtMillis))
        }
        if (favRows.isNotEmpty()) {
            val pushed = client.upsertRows(
                "favourites", "user_id,work_key",
                client.encodeRows { json -> json.encodeToString(ListSerializer(FavouriteRow.serializer()), favRows) },
                token,
            )
            if (pushed is CloudResult.Err) return false
        }

        // ---- progress: newest mark wins
        val localProgress = libraryStore.history()
            .mapNotNull { p ->
                val url = p.lastChapterUrl ?: return@mapNotNull null
                p.workId to ProgressMark(url, p.lastPageIndex, p.lastReadAtMillis)
            }
            .toMap()
        val mergedProgress = SyncMerger.mergeProgress(localProgress, remoteProgress)
        for ((workId, mark) in mergedProgress) {
            val local = localProgress[workId]
            if (local != mark) {
                val existing = libraryStore.progress(workId)
                libraryStore.recordProgress(
                    WorkProgress(
                        workId = workId,
                        lastChapterUrl = mark.chapterKey,
                        lastChapterNumber = existing?.lastChapterNumber,
                        lastPageIndex = mark.page,
                        fractionRead = existing?.fractionRead ?: 0f,
                        lastReadAtMillis = mark.updatedAtMillis,
                    ),
                )
            }
        }
        val progressRows = mergedProgress.map { (workId, mark) ->
            ProgressRow(uid, workId, mark.chapterKey, mark.page, CloudTime.epochToIso(mark.updatedAtMillis))
        }
        if (progressRows.isNotEmpty()) {
            val pushed = client.upsertRows(
                "progress", "user_id,work_key",
                client.encodeRows { json -> json.encodeToString(ListSerializer(ProgressRow.serializer()), progressRows) },
                token,
            )
            if (pushed is CloudResult.Err) return false
        }

        // ---- reading stats: max of every counter
        val localStats = libraryStore.allReadingStats().associateBy { it.workId }
        val mergedStats = SyncMerger.mergeStats(localStats, remoteStats)
        for ((workId, stats) in mergedStats) {
            if (localStats[workId] != stats) libraryStore.setReadingStats(stats)
        }
        val statsRows = mergedStats.values.map { s ->
            StatsRow(
                userId = uid,
                workKey = s.workId,
                snapshot = StatsSnapshotDto(s.pagesRead, s.lastReadAtMillis),
                chaptersRead = s.chaptersFinished,
                totalSeconds = s.readingSeconds,
                updatedAt = CloudTime.epochToIso(s.lastReadAtMillis),
            )
        }
        if (statsRows.isNotEmpty()) {
            val pushed = client.upsertRows(
                "reading_stats", "user_id,work_key",
                client.encodeRows { json -> json.encodeToString(ListSerializer(StatsRow.serializer()), statsRows) },
                token,
            )
            if (pushed is CloudResult.Err) return false
        }

        // ---- per-work source pins: newest pin/unpin event wins
        val settings = settingsStore.settings.value
        val localPins = settings.perWorkSourceOverride.mapValues { (workId, sourceId) ->
            PinMark(sourceId, settings.perWorkSourcePinnedAt[workId] ?: 0L)
        }
        val pinResult = SyncMerger.mergePins(localPins, settings.perWorkSourceUnpinnedAt, remotePins)
        val mergedPinMap = pinResult.pins.mapValues { it.value.sourceId }
        val mergedPinTimes = pinResult.pins.mapValues { it.value.updatedAtMillis }
        if (mergedPinMap != settings.perWorkSourceOverride ||
            mergedPinTimes != settings.perWorkSourcePinnedAt
        ) {
            settingsStore.update {
                it.copy(
                    perWorkSourceOverride = mergedPinMap,
                    perWorkSourcePinnedAt = mergedPinTimes,
                    perWorkSourceUnpinnedAt = it.perWorkSourceUnpinnedAt.filterKeys { k -> k !in pinResult.pins },
                )
            }
        }
        val pinRows = pinResult.pins.map { (workId, mark) ->
            WorkSourceRow(uid, workId, mark.sourceId, CloudTime.epochToIso(mark.updatedAtMillis))
        }
        if (pinRows.isNotEmpty()) {
            val pushed = client.upsertRows(
                "work_sources", "user_id,work_key",
                client.encodeRows { json -> json.encodeToString(ListSerializer(WorkSourceRow.serializer()), pinRows) },
                token,
            )
            if (pushed is CloudResult.Err) return false
        }
        for (workKey in pinResult.remoteDeletes) {
            client.deleteWorkSource(uid, workKey, token)
        }

        // ---- profile: cloud wins on pull; a local-only profile is pushed
        val localProfile = profileStore.state.value
        if (remoteProfile != null) {
            profileStore.update {
                it.copy(
                    username = remoteProfile.username ?: it.username,
                    displayName = remoteProfile.displayName ?: it.displayName,
                    avatarUrl = remoteProfile.avatarUrl ?: it.avatarUrl,
                )
            }
        } else if (localProfile.username != null || localProfile.displayName != null ||
            localProfile.avatarUrl != null
        ) {
            val pushed = client.upsertProfile(
                ProfileRow(
                    id = uid, username = localProfile.username,
                    displayName = localProfile.displayName,
                    avatarUrl = localProfile.avatarUrl,
                    updatedAt = CloudTime.epochToIso(System.currentTimeMillis()),
                ),
                token,
            )
            if (pushed is CloudResult.Err) return false
        }

        // ---- pending avatar upload (photo picked while signed out)
        val afterProfile = profileStore.state.value
        if (afterProfile.pendingAvatarUpload && profileStore.hasLocalAvatar()) {
            val bytes = runCatching { profileStore.avatarFile.readBytes() }.getOrNull()
            if (bytes != null) {
                when (val uploaded = client.uploadAvatar(uid, bytes, token)) {
                    is CloudResult.Ok -> {
                        profileStore.update { it.copy(avatarUrl = uploaded.value, pendingAvatarUpload = false) }
                        client.upsertProfile(
                            ProfileRow(
                                id = uid, username = profileStore.state.value.username,
                                displayName = profileStore.state.value.displayName,
                                avatarUrl = uploaded.value,
                                updatedAt = CloudTime.epochToIso(System.currentTimeMillis()),
                            ),
                            token,
                        )
                    }
                    is CloudResult.Err -> Unit // stays pending; next sync retries
                }
            }
        }
        return true
    }

    // ------------------------------------------------------------ profile

    /**
     * Sets the avatar photo: always saved locally first (so it shows
     * immediately and works signed out); uploaded right away when signed
     * in, otherwise flagged pending for the next sync.
     */
    suspend fun setAvatar(jpegBytes: ByteArray) {
        profileStore.avatarFile.parentFile?.mkdirs()
        runCatching { profileStore.avatarFile.writeBytes(jpegBytes) }
        profileStore.update { it.copy(pendingAvatarUpload = true) }
        val session = freshSession() ?: return
        when (val uploaded = client.uploadAvatar(session.userId, jpegBytes, session.accessToken)) {
            is CloudResult.Ok -> {
                profileStore.update { it.copy(avatarUrl = uploaded.value, pendingAvatarUpload = false) }
                client.upsertProfile(
                    ProfileRow(
                        id = session.userId, username = profileStore.state.value.username,
                        displayName = profileStore.state.value.displayName,
                        avatarUrl = uploaded.value,
                        updatedAt = CloudTime.epochToIso(System.currentTimeMillis()),
                    ),
                    session.accessToken,
                )
            }
            is CloudResult.Err -> Unit // pending flag stays; sync retries
        }
    }

    /**
     * Saves a username: checked against `profiles` when signed in
     * (USERNAME_TAKEN without touching local state), stored locally
     * either way, and upserted to the cloud when a session exists.
     */
    suspend fun saveUsername(rawName: String): CloudResult<Unit> {
        val name = rawName.trim()
        val session = freshSession()
        if (session != null && name.isNotEmpty()) {
            val current = client.fetchProfile(session.userId, session.accessToken)
            val currentName = (current as? CloudResult.Ok)?.value?.username
            if (!name.equals(currentName, ignoreCase = true)) {
                when (val taken = client.usernameTaken(name, session.accessToken)) {
                    is CloudResult.Ok -> if (taken.value) {
                        return CloudResult.Err(CloudErrorKind.USERNAME_TAKEN)
                    }
                    is CloudResult.Err -> return taken
                }
            }
        }
        profileStore.update { it.copy(username = name.ifEmpty { null }) }
        if (session != null) {
            val pushed = client.upsertProfile(
                ProfileRow(
                    id = session.userId, username = profileStore.state.value.username,
                    displayName = profileStore.state.value.displayName,
                    avatarUrl = profileStore.state.value.avatarUrl,
                    updatedAt = CloudTime.epochToIso(System.currentTimeMillis()),
                ),
                session.accessToken,
            )
            if (pushed is CloudResult.Err) return pushed
        }
        return CloudResult.Ok(Unit)
    }

    private fun <T> ok(result: CloudResult<T>): T? = (result as? CloudResult.Ok)?.value
}
