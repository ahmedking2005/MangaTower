package com.ahmed.mangareader.source

/** Live health of a source, from a lightweight probe of its base URL. */
enum class SourceHealth { UNKNOWN, OK, CHALLENGE, UNREACHABLE }

data class SourceHealthResult(
    val sourceId: String,
    val health: SourceHealth,
    val httpCode: Int?,
    val latencyMillis: Long,
    val checkedAtMillis: Long,
)

/**
 * Source health checker (v1.1, Settings → إدارة المصادر). One GET of the
 * source's base URL, classified:
 *  - 2xx/3xx → [SourceHealth.OK] (شغال)
 *  - 401/403/429/503 → [SourceHealth.CHALLENGE] (يحتاج تحقق — anti-bot wall)
 *  - any other status or a transport failure → [SourceHealth.UNREACHABLE] (لا يرد)
 *
 * The status fetch is injected so the classification is unit-testable
 * without network.
 */
class SourceHealthChecker(
    private val fetchStatus: suspend (String) -> Int,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun check(source: MangaSource): SourceHealthResult {
        val started = nowMillis()
        return try {
            val code = fetchStatus(source.baseUrl)
            SourceHealthResult(
                sourceId = source.id,
                health = classify(code),
                httpCode = code,
                latencyMillis = nowMillis() - started,
                checkedAtMillis = nowMillis(),
            )
        } catch (e: Exception) {
            SourceHealthResult(
                sourceId = source.id,
                health = SourceHealth.UNREACHABLE,
                httpCode = null,
                latencyMillis = nowMillis() - started,
                checkedAtMillis = nowMillis(),
            )
        }
    }

    companion object {
        fun classify(httpCode: Int): SourceHealth = when (httpCode) {
            in 200..399 -> SourceHealth.OK
            401, 403, 429, 503 -> SourceHealth.CHALLENGE
            else -> SourceHealth.UNREACHABLE
        }
    }
}
