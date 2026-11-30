package com.ahmed.mangatower.cloud

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer

/** Project coordinates. The anon key is Supabase's PUBLIC client key — it
 *  ships inside every client app by design; row-level security (own-rows
 *  policies on every table) is what protects the data. No service_role key
 *  exists anywhere in this codebase. */
data class SupabaseConfig(
    val url: String,
    val anonKey: String,
) {
    val base: String get() = url.trimEnd('/')
}

/** Failure kinds the UI maps onto localised, human messages. Raw server
 *  text is never surfaced (the v1.2.1 rule), so kinds are all we carry. */
enum class CloudErrorKind {
    NETWORK,
    INVALID_CREDENTIALS,
    USER_EXISTS,
    WEAK_PASSWORD,
    EMAIL_NOT_CONFIRMED,
    SESSION_EXPIRED,
    USERNAME_TAKEN,
    /** The user backed out of the provider's sign-in page (v1.4.1). */
    AUTH_CANCELLED,
    REJECTED,
    UNKNOWN,
}

sealed interface CloudResult<out T> {
    data class Ok<T>(val value: T) : CloudResult<T>
    data class Err(val kind: CloudErrorKind) : CloudResult<Nothing>
}

/** A live GoTrue session. The two provider fields carry the identity
 *  hints an OAuth provider (Google, v1.4.1) sent about the user — name
 *  and picture from `user_metadata`; they are null for e-mail sign-ins
 *  and are only used to prefill an empty local profile once. */
data class CloudSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMillis: Long,
    val userId: String,
    val email: String?,
    val providerDisplayName: String? = null,
    val providerAvatarUrl: String? = null,
)

/** The GoTrue user object (GET /auth/v1/user), metadata included. */
data class CloudUser(
    val id: String,
    val email: String?,
    val displayName: String?,
    val avatarUrl: String?,
)

sealed interface SignUpOutcome {
    data class SignedIn(val session: CloudSession) : SignUpOutcome
    /** The project requires e-mail confirmation: account created, no
     *  session yet. The UI shows the "confirm your e-mail" state. */
    data class ConfirmationRequired(val email: String) : SignUpOutcome
}

/**
 * Raw-REST Supabase client (v1.4.0): GoTrue auth + PostgREST + Storage over
 * the app's existing HTTP stack — deliberately no vendor SDK, so the APK
 * gains no Ktor/serialization duplicate and every request stays visible.
 * All calls are suspending, IO-bound and total: transport failures come
 * back as [CloudErrorKind.NETWORK], never as exceptions.
 */
class SupabaseClient(
    @PublishedApi internal val config: SupabaseConfig,
    private val transport: SupabaseTransport,
) {
    @PublishedApi
    internal val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // ------------------------------------------------------------ auth

    suspend fun signUp(email: String, password: String): CloudResult<SignUpOutcome> {
        val resp = call(
            "POST", "${config.base}/auth/v1/signup", auth = null,
            body = json.encodeToString(
                AuthRequest.serializer(),
                AuthRequest(email.trim(), password),
            ),
        ) ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code !in 200..299) return CloudResult.Err(authErrorKind(resp))
        val session = parseSession(resp.body)
        return if (session != null) {
            CloudResult.Ok(SignUpOutcome.SignedIn(session))
        } else {
            CloudResult.Ok(SignUpOutcome.ConfirmationRequired(email.trim()))
        }
    }

    suspend fun signIn(email: String, password: String): CloudResult<CloudSession> {
        val resp = call(
            "POST", "${config.base}/auth/v1/token?grant_type=password", auth = null,
            body = json.encodeToString(
                AuthRequest.serializer(),
                AuthRequest(email.trim(), password),
            ),
        ) ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code !in 200..299) return CloudResult.Err(authErrorKind(resp))
        val session = parseSession(resp.body)
            ?: return CloudResult.Err(CloudErrorKind.UNKNOWN)
        return CloudResult.Ok(session)
    }

    suspend fun refresh(refreshToken: String): CloudResult<CloudSession> {
        val resp = call(
            "POST", "${config.base}/auth/v1/token?grant_type=refresh_token", auth = null,
            body = json.encodeToString(
                RefreshRequest.serializer(),
                RefreshRequest(refreshToken),
            ),
        ) ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        val session = parseSession(resp.body)
            ?: return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        return CloudResult.Ok(session)
    }

    /** Best-effort: local sign-out proceeds even when this call fails. */
    suspend fun signOut(accessToken: String) {
        runCatching {
            call("POST", "${config.base}/auth/v1/logout", auth = accessToken, body = "{}")
        }
    }

    // ------------------------------------------------------- Google OAuth

    /** The browser URL that starts a Google sign-in (PKCE, v1.4.1). */
    fun googleAuthorizeUrl(codeChallenge: String): String =
        GoogleAuth.buildAuthorizeUrl(config.base, GoogleAuth.REDIRECT_URI, codeChallenge)

    /** Exchange the authorization code from the OAuth redirect for a
     *  session (grant_type=pkce, with the verifier generated when the
     *  flow started). */
    suspend fun exchangePkceCode(authCode: String, codeVerifier: String): CloudResult<CloudSession> {
        val resp = call(
            "POST", "${config.base}/auth/v1/token?grant_type=pkce", auth = null,
            body = json.encodeToString(
                PkceRequest.serializer(),
                PkceRequest(authCode, codeVerifier),
            ),
        ) ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code !in 200..299) return CloudResult.Err(authErrorKind(resp))
        val session = parseSession(resp.body)
            ?: return CloudResult.Err(CloudErrorKind.UNKNOWN)
        return CloudResult.Ok(session)
    }

    /** The signed-in user behind an access token. Used by the implicit
     *  fallback (fragment tokens carry no user object) and whenever the
     *  provider metadata (name/picture) is needed. */
    suspend fun fetchUser(accessToken: String): CloudResult<CloudUser> {
        val resp = call("GET", "${config.base}/auth/v1/user", auth = accessToken, body = null)
            ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code == 401 || resp.code == 403) {
            return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        }
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.UNKNOWN)
        val user = runCatching {
            parseUserObject(json.parseToJsonElement(resp.body).jsonObject)
        }.getOrNull() ?: return CloudResult.Err(CloudErrorKind.UNKNOWN)
        return CloudResult.Ok(user)
    }

    // ------------------------------------------------------------ PostgREST

    /** All rows of [table] belonging to the signed-in user (RLS also
     *  enforces this server-side; the filter keeps payloads minimal). */
    suspend inline fun <reified T> fetchOwnRows(
        table: String,
        userIdColumn: String,
        userId: String,
        accessToken: String,
    ): CloudResult<List<T>> {
        val url = "${config.base}/rest/v1/$table" +
            "?$userIdColumn=eq.${encodeQuery(userId)}&select=*"
        val resp = call("GET", url, auth = accessToken, body = null)
            ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code == 401 || resp.code == 403) {
            return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        }
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.UNKNOWN)
        val rows = runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(serializer<T>()), resp.body)
        }.getOrElse { return CloudResult.Err(CloudErrorKind.UNKNOWN) }
        return CloudResult.Ok(rows)
    }

    /** Insert-or-merge rows on the given conflict target (comma list). */
    suspend fun upsertRows(
        table: String,
        onConflict: String,
        rowsJson: String,
        accessToken: String,
    ): CloudResult<Unit> {
        val url = "${config.base}/rest/v1/$table?on_conflict=$onConflict"
        val resp = call(
            "POST", url, auth = accessToken, body = rowsJson,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
        ) ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code == 401 || resp.code == 403) {
            return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        }
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.UNKNOWN)
        return CloudResult.Ok(Unit)
    }

    /** Delete one work's pinned-source row (an unpin made while online). */
    suspend fun deleteWorkSource(userId: String, workKey: String, accessToken: String): CloudResult<Unit> {
        val url = "${config.base}/rest/v1/work_sources" +
            "?user_id=eq.${encodeQuery(userId)}&work_key=eq.${encodeQuery(workKey)}"
        val resp = call("DELETE", url, auth = accessToken, body = null)
            ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code == 401 || resp.code == 403) {
            return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        }
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.UNKNOWN)
        return CloudResult.Ok(Unit)
    }

    suspend fun fetchProfile(userId: String, accessToken: String): CloudResult<ProfileRow?> {
        val rows = when (
            val r = fetchOwnRows<ProfileRow>("profiles", "id", userId, accessToken)
        ) {
            is CloudResult.Err -> return r
            is CloudResult.Ok -> r.value
        }
        return CloudResult.Ok(rows.firstOrNull())
    }

    /** Username availability: true when some profile already holds it. */
    suspend fun usernameTaken(username: String, accessToken: String): CloudResult<Boolean> {
        val url = "${config.base}/rest/v1/profiles" +
            "?username=eq.${encodeQuery(username.trim())}&select=id"
        val resp = call("GET", url, auth = accessToken, body = null)
            ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code == 401 || resp.code == 403) {
            return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        }
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.UNKNOWN)
        val count = runCatching {
            json.parseToJsonElement(resp.body).jsonArray.size
        }.getOrElse { return CloudResult.Err(CloudErrorKind.UNKNOWN) }
        return CloudResult.Ok(count > 0)
    }

    suspend fun upsertProfile(row: ProfileRow, accessToken: String): CloudResult<Unit> {
        val body = json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(ProfileRow.serializer()),
            listOf(row),
        )
        return upsertRows("profiles", "id", body, accessToken)
    }

    // ------------------------------------------------------------ storage

    /** Upload (create-or-replace) the user's avatar at
     *  avatars/<uid>/avatar.jpg and return its public URL. The bucket is
     *  public-read with own-folder write policies. */
    suspend fun uploadAvatar(
        userId: String,
        jpegBytes: ByteArray,
        accessToken: String,
    ): CloudResult<String> {
        val path = "$userId/avatar.jpg"
        val url = "${config.base}/storage/v1/object/avatars/$path"
        val resp = runCatching {
            transport.requestBytes(
                "POST", url,
                headers = baseHeaders(accessToken) + ("x-upsert" to "true"),
                body = jpegBytes,
                contentType = "image/jpeg",
            )
        }.getOrNull() ?: return CloudResult.Err(CloudErrorKind.NETWORK)
        if (resp.code == 401 || resp.code == 403) {
            return CloudResult.Err(CloudErrorKind.SESSION_EXPIRED)
        }
        if (resp.code !in 200..299) return CloudResult.Err(CloudErrorKind.UNKNOWN)
        return CloudResult.Ok("${config.base}/storage/v1/object/public/avatars/$path")
    }

    fun publicAvatarUrl(userId: String): String =
        "${config.base}/storage/v1/object/public/avatars/$userId/avatar.jpg"

    // ------------------------------------------------------------ plumbing

    private fun baseHeaders(accessToken: String?): Map<String, String> = buildMap {
        put("apikey", config.anonKey)
        put("Authorization", "Bearer ${accessToken ?: config.anonKey}")
        put("Content-Type", "application/json")
    }

    @PublishedApi
    internal suspend fun call(
        method: String,
        url: String,
        auth: String?,
        body: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ): SupabaseHttpResponse? = runCatching {
        transport.request(method, url, baseHeaders(auth) + extraHeaders, body)
    }.getOrNull()

    private fun parseSession(body: String): CloudSession? = runCatching {
        val obj = json.parseToJsonElement(body).jsonObject
        val access = obj["access_token"]?.jsonPrimitive?.contentOrNull ?: return null
        val refresh = obj["refresh_token"]?.jsonPrimitive?.contentOrNull ?: return null
        val expiresIn = obj["expires_in"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 3600L
        val user = obj["user"]?.jsonObject
        val userId = user?.get("id")?.jsonPrimitive?.contentOrNull ?: return null
        val email = user["email"]?.jsonPrimitive?.contentOrNull
        CloudSession(
            accessToken = access,
            refreshToken = refresh,
            expiresAtMillis = System.currentTimeMillis() + expiresIn * 1000L,
            userId = userId,
            email = email,
            providerDisplayName = user?.let { metadataName(it) },
            providerAvatarUrl = user?.let { metadataAvatar(it) },
        )
    }.getOrNull()

    /** Parse a bare GoTrue user object (the /auth/v1/user shape, also the
     *  `user` member of a token response). */
    private fun parseUserObject(user: JsonObject): CloudUser? {
        val id = user["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return CloudUser(
            id = id,
            email = user["email"]?.jsonPrimitive?.contentOrNull,
            displayName = metadataName(user),
            avatarUrl = metadataAvatar(user),
        )
    }

    /** OAuth providers (Google) put the person's name in user_metadata
     *  as `full_name` (sometimes just `name`). */
    private fun metadataName(user: JsonObject): String? {
        val meta = runCatching { user["user_metadata"]?.jsonObject }.getOrNull() ?: return null
        return meta["full_name"]?.jsonPrimitive?.contentOrNull
            ?: meta["name"]?.jsonPrimitive?.contentOrNull
    }

    /** …and their picture as `avatar_url` (sometimes `picture`). */
    private fun metadataAvatar(user: JsonObject): String? {
        val meta = runCatching { user["user_metadata"]?.jsonObject }.getOrNull() ?: return null
        return meta["avatar_url"]?.jsonPrimitive?.contentOrNull
            ?: meta["picture"]?.jsonPrimitive?.contentOrNull
    }

    /** Map a GoTrue error payload onto a UI kind. GoTrue answers with
     *  {error_code, msg} (newer) or {error, error_description} (older). */
    private fun authErrorKind(resp: SupabaseHttpResponse): CloudErrorKind {
        val obj = runCatching { json.parseToJsonElement(resp.body).jsonObject }.getOrNull()
        val code = obj?.get("error_code")?.jsonPrimitive?.contentOrNull.orEmpty()
        val text = listOf(
            obj?.get("msg")?.jsonPrimitive?.contentOrNull,
            obj?.get("message")?.jsonPrimitive?.contentOrNull,
            obj?.get("error_description")?.jsonPrimitive?.contentOrNull,
            obj?.get("error")?.jsonPrimitive?.contentOrNull,
        ).joinToString(" ").lowercase()
        return when {
            code == "invalid_credentials" || "invalid login credentials" in text ->
                CloudErrorKind.INVALID_CREDENTIALS
            code == "user_already_exists" || "already registered" in text ||
                "already been registered" in text -> CloudErrorKind.USER_EXISTS
            code == "weak_password" || "password should be" in text ||
                "weak password" in text -> CloudErrorKind.WEAK_PASSWORD
            code == "email_not_confirmed" || "email not confirmed" in text ->
                CloudErrorKind.EMAIL_NOT_CONFIRMED
            resp.code == 401 || resp.code == 403 -> CloudErrorKind.SESSION_EXPIRED
            else -> CloudErrorKind.REJECTED
        }
    }

    @PublishedApi
    internal fun encodeQuery(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    @kotlinx.serialization.Serializable
    private data class AuthRequest(val email: String, val password: String)

    @kotlinx.serialization.Serializable
    private data class RefreshRequest(
        @kotlinx.serialization.SerialName("refresh_token") val refreshToken: String,
    )

    @kotlinx.serialization.Serializable
    private data class PkceRequest(
        @kotlinx.serialization.SerialName("auth_code") val authCode: String,
        @kotlinx.serialization.SerialName("code_verifier") val codeVerifier: String,
    )

    /** Exposed for the sync layer's row encoding (same Json instance). */
    fun encodeRows(rowsJson: (Json) -> String): String = rowsJson(json)
}
