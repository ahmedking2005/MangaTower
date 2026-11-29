package com.ahmed.mangareader.search

import java.text.Normalizer

/**
 * Title normalisation used to recognise "the same work" across sources.
 *
 * Arabic manga sites mix Arabic and English titles, decorative punctuation,
 * season/part suffixes and diacritics, so matching is done on a heavily
 * normalised form: lower-cased, diacritics/tatweel stripped, Arabic letter
 * variants folded (أإآ→ا, ة→ه, ى→ي), punctuation removed, whitespace folded.
 */
object TitleNormalizer {
    private val combiningMarks = Regex("\\p{Mn}+")
    private val nonWord = Regex("[^\\p{L}\\p{N} ]+")
    private val multiSpace = Regex("\\s+")

    fun normalize(raw: String): String {
        var s = Normalizer.normalize(raw, Normalizer.Form.NFKD)
        s = combiningMarks.replace(s, "")
        s = s.replace('ـ', ' ') // tatweel
        s = s.map { ch ->
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ة' -> 'ه'
                'ى' -> 'ي'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                else -> ch
            }
        }.joinToString("")
        s = s.lowercase()
        s = nonWord.replace(s, " ")
        return multiSpace.replace(s, " ").trim()
    }

    /** Key used for dedup: normalised title with trailing season/part markers removed. */
    fun matchKey(raw: String): String {
        var s = normalize(raw)
        // "Solo Leveling Season 2" / "… الموسم الثاني" / "… Part 3" → same work family,
        // but seasons are usually listed as separate entries per site too; only
        // strip a trailing season marker when it is purely numeric in Latin form.
        s = Regex("""\s+(season|part)\s+\d+$""").replace(s, "")
        return s.trim()
    }

    /** Same-work equality: identical match keys. A looser prefix rule was
     *  tried and rejected — it merged sequels/spinoffs into the parent work
     *  ("Solo Leveling: Ragnarok" is a different series from "Solo Leveling",
     *  with its own chapters), which corrupts chapter counts and the
     *  preferred-copy choice. Trailing season/part markers are already
     *  stripped by [matchKey], which covers the legitimate variant case. */
    fun isSameWork(a: String, b: String): Boolean {
        val ka = matchKey(a); val kb = matchKey(b)
        return ka.isNotEmpty() && ka == kb
    }
}
