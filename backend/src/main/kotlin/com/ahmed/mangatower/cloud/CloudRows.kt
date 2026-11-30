package com.ahmed.mangatower.cloud

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Row shapes of the MangaTower Supabase schema (v1.4.0). The tables were
 * created with exactly these columns:
 *   favourites(user_id, work_key, snapshot jsonb, created_at)
 *   progress(user_id, work_key, chapter_key, page, updated_at)
 *   reading_stats(user_id, work_key, snapshot jsonb, chapters_read,
 *                 total_seconds, updated_at)
 *   work_sources(user_id, work_key, source_id, updated_at)
 *   profiles(id, username, display_name, avatar_url, updated_at)
 * Every row is protected by an own-rows RLS policy (auth.uid() = user_id);
 * the app only ever sends the public anon key plus the user's own JWT.
 */

@Serializable
data class BindingDto(
    val sourceId: String,
    val mangaUrl: String,
    val chapterCount: Int? = null,
)

/** What a favourites row remembers about a work — enough to rebuild the
 *  library entry on a fresh device: identity, cover and source bindings. */
@Serializable
data class FavouriteSnapshotDto(
    val title: String,
    val thumbnailUrl: String? = null,
    val bindings: List<BindingDto> = emptyList(),
    val addedAtMillis: Long = 0,
)

@Serializable
data class FavouriteRow(
    @SerialName("user_id") val userId: String,
    @SerialName("work_key") val workKey: String,
    val snapshot: FavouriteSnapshotDto,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class ProgressRow(
    @SerialName("user_id") val userId: String,
    @SerialName("work_key") val workKey: String,
    @SerialName("chapter_key") val chapterKey: String,
    val page: Int = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** reading_stats.snapshot carries the two counters the table has no
 *  columns for: pages read and the last-read timestamp. */
@Serializable
data class StatsSnapshotDto(
    val pagesRead: Int = 0,
    val lastReadAtMillis: Long = 0,
)

@Serializable
data class StatsRow(
    @SerialName("user_id") val userId: String,
    @SerialName("work_key") val workKey: String,
    val snapshot: StatsSnapshotDto = StatsSnapshotDto(),
    @SerialName("chapters_read") val chaptersRead: Int = 0,
    @SerialName("total_seconds") val totalSeconds: Long = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class WorkSourceRow(
    @SerialName("user_id") val userId: String,
    @SerialName("work_key") val workKey: String,
    @SerialName("source_id") val sourceId: String,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class ProfileRow(
    val id: String,
    val username: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

/** PostgREST timestamps are ISO-8601 strings; the app reasons in epoch
 *  millis everywhere else, so conversions live in exactly one place. */
object CloudTime {
    fun epochToIso(millis: Long): String = Instant.ofEpochMilli(millis).toString()

    fun isoToEpoch(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(text).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }
}
