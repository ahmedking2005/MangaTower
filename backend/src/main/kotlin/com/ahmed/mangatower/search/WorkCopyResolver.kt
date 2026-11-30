package com.ahmed.mangatower.search

import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga

/**
 * One source's copy of a work, as considered by the work page's deep
 * all-source check. [chapters] is the copy's chapter list when it has
 * already been fetched (the deep check fetches it to count chapters);
 * [chapterCount] is the count used for upgrade decisions.
 */
data class CopyCandidate(
    val manga: Manga,
    val chapterCount: Int?,
    val chapters: List<Chapter> = emptyList(),
)

/**
 * Strict same-work verification for the deep check (v1.2.1 fix).
 *
 * The v1.2.0 work page accepted a source's first search hit as a "copy" of
 * the opened work even when nothing matched, and then let the copy with the
 * most chapters replace the work's identity — a completely different work
 * from another source (different title, description, genres, 168 chapters)
 * took over the page of a 50-chapter work. This verifier is the gate that
 * prevents that: a candidate counts as the same work ONLY when
 *
 *  1. its normalised title key equals the base work's title key or one of
 *     the alternative titles on either side (exact key equality — the
 *     prefix rule stays rejected, see [TitleNormalizer.isSameWork]), AND
 *  2. at least one independent second signal agrees: the first chapter's
 *     title, the author, or the cover image file.
 *
 * A candidate that cannot be verified is ignored entirely — it does not
 * contribute chapters, counts, or identity data anywhere.
 */
object WorkIdentityVerifier {

    fun titleMatches(base: Manga, candidate: Manga): Boolean {
        val baseKeys = (listOf(base.title) + base.alternativeTitles)
            .map { TitleNormalizer.matchKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()
        if (baseKeys.isEmpty()) return false
        val candidateKeys = (listOf(candidate.title) + candidate.alternativeTitles)
            .map { TitleNormalizer.matchKey(it) }
        return candidateKeys.any { it.isNotEmpty() && it in baseKeys }
    }

    /** The work's first chapter: lowest chapter number, else first listed. */
    fun firstChapter(chapters: List<Chapter>): Chapter? {
        if (chapters.isEmpty()) return null
        return chapters.minByOrNull { it.number ?: Float.MAX_VALUE } ?: chapters.firstOrNull()
    }

    private val chapterWordPrefix =
        Regex("^(chapter|chap|ch|episode|ep|volume|vol|الفصل|الحلقة|المجلد)\\s*\\d+(\\.\\d+)?\\s*")
    private val leadingNumber = Regex("^\\d+(\\.\\d+)?\\s*")

    /** Chapter name with the leading "Chapter N" / "الفصل N" / "N" token removed. */
    fun chapterNameCore(name: String): String {
        var s = TitleNormalizer.normalize(name)
        s = chapterWordPrefix.replace(s, "")
        s = leadingNumber.replace(s, "")
        return s.trim()
    }

    fun firstChapterMatches(baseChapters: List<Chapter>, candidateChapters: List<Chapter>): Boolean {
        val b = firstChapter(baseChapters) ?: return false
        val c = firstChapter(candidateChapters) ?: return false
        val bn = TitleNormalizer.normalize(b.name)
        val cn = TitleNormalizer.normalize(c.name)
        if (bn.isNotEmpty() && bn == cn) return true
        val bc = chapterNameCore(b.name)
        val cc = chapterNameCore(c.name)
        if (bc.isNotEmpty() && bc == cc) return true
        // Subtitle containment ("…the beginning" vs "…the beginning extended")
        // only for non-trivial cores, so generic names can't fake a match.
        if (bc.length >= 4 && cc.length >= 4 && (bc.contains(cc) || cc.contains(bc))) return true
        return false
    }

    fun authorMatches(base: Manga, candidate: Manga): Boolean {
        val a = base.author?.let { TitleNormalizer.normalize(it) }.orEmpty()
        val b = candidate.author?.let { TitleNormalizer.normalize(it) }.orEmpty()
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        return a.length >= 3 && b.length >= 3 && (a.contains(b) || b.contains(a))
    }

    /** Cover signal: same image file name (mirrors/CDNs often keep it). */
    fun coverMatches(base: Manga, candidate: Manga): Boolean {
        val a = coverKey(base.thumbnailUrl) ?: return false
        val b = coverKey(candidate.thumbnailUrl) ?: return false
        return a == b
    }

    private fun coverKey(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val file = url.substringBefore('?').substringBefore('#')
            .substringAfterLast('/').substringBeforeLast('.')
        val key = file.lowercase().filter { it.isLetterOrDigit() }
        return key.takeIf { it.length >= 6 }
    }

    fun hasSecondSignal(
        base: Manga,
        baseChapters: List<Chapter>,
        candidate: Manga,
        candidateChapters: List<Chapter>,
    ): Boolean =
        firstChapterMatches(baseChapters, candidateChapters) ||
            authorMatches(base, candidate) ||
            coverMatches(base, candidate)

    fun isVerifiedSameWork(
        base: Manga,
        baseChapters: List<Chapter>,
        candidate: Manga,
        candidateChapters: List<Chapter>,
    ): Boolean {
        if (candidate.sourceId == base.sourceId && candidate.url == base.url) return true
        if (!titleMatches(base, candidate)) return false
        return hasSecondSignal(base, baseChapters, candidate, candidateChapters)
    }
}

/**
 * The resolved, immutable outcome of a deep check. The base copy is the
 * identity anchor: title/cover/description/genres/status always come from
 * it. Only the CHAPTERS may be upgraded to a verified copy with more
 * chapters (or to the user's pinned copy when it is verified). The UI
 * applies a [ResolvedWork] in a single state swap — no intermediate
 * mixed states.
 */
data class ResolvedWork(
    val base: CopyCandidate,
    /** Verified same-work copies only, base first. Unverified candidates
     *  from the deep check are absent — completely ignored. */
    val verifiedCopies: List<CopyCandidate>,
    /** The copy whose chapters are displayed: pinned (if verified), else
     *  the verified copy with the most chapters, else the base. */
    val chaptersCopy: CopyCandidate,
)

object WorkCopyResolver {
    fun resolve(
        base: CopyCandidate,
        candidates: List<CopyCandidate>,
        pinnedSourceId: String? = null,
    ): ResolvedWork {
        val verified = LinkedHashMap<String, CopyCandidate>()
        verified[base.manga.sourceId] = base
        for (candidate in candidates) {
            val sourceId = candidate.manga.sourceId
            if (sourceId == base.manga.sourceId || verified.containsKey(sourceId)) continue
            if (WorkIdentityVerifier.isVerifiedSameWork(
                    base.manga, base.chapters, candidate.manga, candidate.chapters,
                )
            ) {
                verified[sourceId] = candidate
            }
        }
        val copies = verified.values.toList()
        val pinned = pinnedSourceId?.let { verified[it] }
        val chaptersCopy = pinned ?: copies.maxWithOrNull(
            compareBy<CopyCandidate> { it.chapterCount ?: -1 }
                // Ties keep the base copy (the one the user opened).
                .thenBy { if (it.manga.sourceId == base.manga.sourceId) 1 else 0 },
        ) ?: base
        return ResolvedWork(base = base, verifiedCopies = copies, chaptersCopy = chaptersCopy)
    }
}
