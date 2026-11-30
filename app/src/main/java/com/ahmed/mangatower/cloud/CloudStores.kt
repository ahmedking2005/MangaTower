package com.ahmed.mangatower.cloud

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

private val cloudJson = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

@Serializable
private data class SessionFile(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val userId: String,
    val email: String? = null,
)

/** The signed-in Supabase session, persisted in the app's private files
 *  so sign-in survives restarts. Tokens are refreshed transparently by
 *  [CloudSyncManager]; signing out deletes the file. */
class SessionStore(private val file: File) {
    private val _session = MutableStateFlow(load())
    val session: StateFlow<CloudSession?> = _session.asStateFlow()

    private fun load(): CloudSession? {
        if (!file.exists()) return null
        return runCatching {
            val dto = cloudJson.decodeFromString(SessionFile.serializer(), file.readText())
            CloudSession(dto.accessToken, dto.refreshToken, dto.expiresAtMillis, dto.userId, dto.email)
        }.getOrNull()
    }

    fun save(session: CloudSession?) {
        _session.value = session
        if (session == null) {
            runCatching { file.delete() }
            return
        }
        val dto = SessionFile(
            session.accessToken, session.refreshToken, session.expiresAtMillis,
            session.userId, session.email,
        )
        file.parentFile?.mkdirs()
        runCatching { file.writeText(cloudJson.encodeToString(SessionFile.serializer(), dto)) }
    }
}

@Serializable
data class ProfileFile(
    val username: String? = null,
    /** Public URL of the uploaded avatar; null until the first upload. */
    val avatarUrl: String? = null,
    /** A local avatar photo exists that the cloud has not received yet. */
    val pendingAvatarUpload: Boolean = false,
)

/**
 * The user's local profile (username + avatar). It exists and works with
 * NO account: the username is kept on-device and the avatar photo is a
 * local file; both are pushed to Supabase when the user signs in.
 */
class ProfileStore(private val file: File, val avatarFile: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<ProfileFile> = _state.asStateFlow()

    private fun load(): ProfileFile =
        if (!file.exists()) ProfileFile()
        else runCatching { cloudJson.decodeFromString(ProfileFile.serializer(), file.readText()) }
            .getOrDefault(ProfileFile())

    fun update(transform: (ProfileFile) -> ProfileFile) {
        val next = transform(_state.value)
        _state.value = next
        file.parentFile?.mkdirs()
        runCatching { file.writeText(cloudJson.encodeToString(ProfileFile.serializer(), next)) }
    }

    fun hasLocalAvatar(): Boolean = avatarFile.exists() && avatarFile.length() > 0
}
