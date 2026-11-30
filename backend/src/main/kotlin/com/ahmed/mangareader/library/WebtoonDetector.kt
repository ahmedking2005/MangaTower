package com.ahmed.mangareader.library

/**
 * Automatic webtoon detection (research batch; TachiyomiSY/Komikku idea,
 * our own heuristic). Arabic sources are manhwa-heavy, so most works are
 * long-strip: when a work's pages are predominantly very tall images, the
 * reader should switch to webtoon mode by itself and remember the choice
 * per work (via the per-work reader settings).
 *
 * Input: height/width aspect ratios of the first few pages.
 * Verdict: at least [MIN_SAMPLES] samples and at least [TALL_FRACTION] of
 * them at or above [TALL_RATIO] → webtoon.
 */
object WebtoonDetector {
    const val MIN_SAMPLES = 3
    const val TALL_RATIO = 2.0f
    const val TALL_FRACTION = 0.6f

    fun isWebtoon(aspectRatios: List<Float>): Boolean {
        val samples = aspectRatios.filter { it > 0f }
        if (samples.size < MIN_SAMPLES) return false
        val tall = samples.count { it >= TALL_RATIO }
        return tall.toFloat() / samples.size >= TALL_FRACTION
    }
}
