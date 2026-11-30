package com.ahmed.mangatower.`import`

import java.security.MessageDigest

/**
 * Pure planning logic for the local CBZ/folder import (v1.4.0). The app
 * layer walks SAF/DocumentFile trees and zip archives into these neutral
 * shapes; everything decidable — file classification, natural ordering,
 * chapter numbering, the folder→chapters plan — lives here so it is
 * unit-testable without Android.
 */
object ImportPlanner {

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")
    private val ARCHIVE_EXTS = setOf("cbz", "zip")

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase()

    fun isImage(name: String): Boolean = extensionOf(name) in IMAGE_EXTS

    fun isArchive(name: String): Boolean = extensionOf(name) in ARCHIVE_EXTS

    /** File name without its extension ("Chapter 12.cbz" → "Chapter 12"). */
    fun baseName(name: String): String =
        if (name.contains('.')) name.substringBeforeLast('.') else name

    /**
     * Numeric-aware ("natural") ordering: runs of digits compare by value,
     * so "page2" sorts before "page10" and "Chapter 9" before "Chapter 10".
     * Case-insensitive; shorter-prefix-first on full ties.
     */
    fun naturalCompare(a: String, b: String): Int {
        val la = a.lowercase()
        val lb = b.lowercase()
        var i = 0
        var j = 0
        while (i < la.length && j < lb.length) {
            val ca = la[i]
            val cb = lb[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ea = i
                while (ea < la.length && la[ea].isDigit()) ea++
                var eb = j
                while (eb < lb.length && lb[eb].isDigit()) eb++
                val na = la.substring(i, ea).trimStart('0')
                val nb = lb.substring(j, eb).trimStart('0')
                // Longer digit run (after zero-strip) = larger number.
                if (na.length != nb.length) return na.length - nb.length
                val byDigits = na.compareTo(nb)
                if (byDigits != 0) return byDigits
                i = ea
                j = eb
            } else {
                if (ca != cb) return ca.compareTo(cb)
                i++
                j++
            }
        }
        return (la.length - i) - (lb.length - j)
    }

    fun sortNatural(names: List<String>): List<String> =
        names.sortedWith { x, y -> naturalCompare(x, y) }

    /**
     * The chapter number a file/folder name advertises: the first number
     * token in the name ("Chapter 12.5" → 12.5, "c012" → 12, "Vol.2 Ch.7"
     * → 2 — the volume wins by position, matching how the names are
     * usually written). Null when the name carries no number at all.
     */
    fun chapterNumberFrom(name: String): Float? {
        val match = Regex("""\d+(?:\.\d+)?""").find(name) ?: return null
        return match.value.toFloatOrNull()
    }

    /** Image entries of an archive listing, in reading (natural) order —
     *  directory entries and non-image files (txt/metadata) are dropped. */
    fun pageNamesInside(entryNames: List<String>): List<String> =
        sortNatural(entryNames.filter { isImage(it) })

    /** A node of a picked folder tree (name + children), SAF-agnostic. */
    data class TreeEntry(
        val name: String,
        val isDirectory: Boolean,
        val children: List<TreeEntry> = emptyList(),
    )

    enum class ChapterKind { ARCHIVE, IMAGE_FOLDER, LOOSE_IMAGES }

    /**
     * One planned chapter of a folder import.
     * @param path names from the picked root down to the chapter's node
     *  (the archive file itself, or the folder holding the page images).
     */
    data class PlannedChapter(
        val name: String,
        val number: Float?,
        val kind: ChapterKind,
        val path: List<String>,
    )

    /**
     * Folder-import plan (Ahmed's reference dialog): every archive inside
     * the picked folder is a chapter, every subfolder holding images is a
     * chapter, and loose images sitting directly in the root form a single
     * chapter named after the root. A subfolder holding archives yields
     * one chapter per archive (its own loose images still group into one
     * chapter). Deeper nesting below a chapter folder is not descended
     * into — those images belong to their chapter folder's subtree in the
     * app layer's page collection.
     */
    fun planFolderImport(root: TreeEntry): List<PlannedChapter> {
        val chapters = mutableListOf<PlannedChapter>()

        fun chapter(name: String, kind: ChapterKind, path: List<String>) {
            chapters += PlannedChapter(
                name = name,
                number = chapterNumberFrom(name),
                kind = kind,
                path = path,
            )
        }

        val sortedChildren = root.children.sortedWith { x, y -> naturalCompare(x.name, y.name) }
        var rootHasLooseImages = false
        for (child in sortedChildren) {
            when {
                !child.isDirectory && isArchive(child.name) ->
                    chapter(baseName(child.name), ChapterKind.ARCHIVE, listOf(child.name))
                !child.isDirectory && isImage(child.name) ->
                    rootHasLooseImages = true
                child.isDirectory -> {
                    val inner = child.children.sortedWith { x, y -> naturalCompare(x.name, y.name) }
                    var folderHasImages = false
                    for (grandchild in inner) {
                        when {
                            !grandchild.isDirectory && isArchive(grandchild.name) ->
                                chapter(
                                    baseName(grandchild.name), ChapterKind.ARCHIVE,
                                    listOf(child.name, grandchild.name),
                                )
                            !grandchild.isDirectory && isImage(grandchild.name) ->
                                folderHasImages = true
                        }
                    }
                    if (folderHasImages) {
                        chapter(child.name, ChapterKind.IMAGE_FOLDER, listOf(child.name))
                    }
                }
            }
        }
        if (rootHasLooseImages) {
            chapter(root.name, ChapterKind.LOOSE_IMAGES, emptyList())
        }
        // Reading order: by parsed number when both sides have one, else
        // natural name order (stable for equal keys).
        return chapters.sortedWith { x, y ->
            if (x.number != null && y.number != null && x.number != y.number) {
                x.number.compareTo(y.number)
            } else {
                naturalCompare(x.name, y.name)
            }
        }
    }

    /**
     * Stable local work id for an imported item, derived from a seed that
     * identifies the origin (picked file name + size, or folder name +
     * chapter count). Distinct from online works' "w:…" ids so imports
     * never collide with source-backed entries of the same title.
     */
    fun workIdForImport(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(seed.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "local-" + hex.take(16)
    }

    /** Chapter URL identity for an imported chapter (never a network URL;
     *  the reader resolves it through the downloads store instead). */
    fun chapterUrlFor(workId: String, chapterName: String, index: Int): String =
        "local://$workId/${index + 1}-${chapterName.hashCode().toUInt().toString(16)}"
}
