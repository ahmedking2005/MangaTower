package com.ahmed.mangareader

import com.ahmed.mangareader.config.SourceRegistry
import com.ahmed.mangareader.config.SourcesConfig
import com.ahmed.mangareader.download.CbzDownloader
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import com.ahmed.mangareader.search.SearchAggregator
import com.ahmed.mangareader.source.MangaSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.util.zip.ZipFile

/**
 * Live proof harness (run manually, NOT part of the unit-test suite).
 * For every source in sources.json it runs latest/search/details/chapters/
 * pages against the real site at a gentle pace, times each operation
 * (median of the successful attempts), and writes BACKEND-REPORT.md.
 * It also runs one real end-to-end: unified search -> preferred copy ->
 * chapter pages -> CBZ download -> verify the archive's image count.
 */
private class Op<T>(val value: T?, val error: String?, val timesMs: List<Long>) {
    val ok get() = value != null
    val medianMs: Long? get() = if (timesMs.isEmpty()) null else timesMs.sorted()[timesMs.size / 2]
}

private suspend fun <T> timedOp(attempts: Int, block: suspend () -> T): Op<T> {
    val times = mutableListOf<Long>()
    var lastError: String? = null
    repeat(attempts) { attempt ->
        val t0 = System.nanoTime()
        try {
            val v = withTimeout(60_000) { block() }
            times += (System.nanoTime() - t0) / 1_000_000
            return Op(v, null, times)
        } catch (e: Exception) {
            times += (System.nanoTime() - t0) / 1_000_000
            lastError = "${e.javaClass.simpleName}: ${e.message?.take(220)}"
            if (attempt < attempts - 1) delay(3_000)
        }
    }
    return Op(null, lastError, times)
}

private data class SourceProof(
    val source: MangaSource,
    val latest: Op<List<Manga>>,
    val search: Op<List<Manga>>,
    val sample: Manga?,
    val details: Op<Manga>?,
    val chapters: Op<List<Chapter>>?,
    val sampleChapter: Chapter?,
    val pages: Op<List<Page>>?,
)

private suspend fun proveSource(source: MangaSource, query: String): SourceProof {
    val latest = timedOp(2) { source.latestUpdates(1) }
    delay(2_000)
    val search = timedOp(2) { source.search(query, 1) }
    val sample = search.value?.firstOrNull() ?: latest.value?.firstOrNull()
    var details: Op<Manga>? = null
    var chapters: Op<List<Chapter>>? = null
    var pages: Op<List<Page>>? = null
    var sampleChapter: Chapter? = null
    if (sample != null) {
        delay(2_000)
        details = timedOp(2) { source.mangaDetails(sample.url) }
        delay(2_000)
        chapters = timedOp(2) { source.chapterList(sample.url) }
        val list = chapters?.value
        if (!list.isNullOrEmpty()) {
            // Gentlest useful sample: the earliest freely readable chapter.
            sampleChapter = list.filter { !it.locked }.minByOrNull { it.number ?: Float.MAX_VALUE } ?: list.last()
            delay(2_000)
            pages = timedOp(1) { source.pageList(sampleChapter.url) }
        }
    }
    return SourceProof(source, latest, search, sample, details, chapters, sampleChapter, pages)
}

fun main() = runBlocking {
    val json = Json { ignoreUnknownKeys = true }
    val configText = object {}.javaClass.getResourceAsStream("/sources.json")!!.readBytes().decodeToString()
    val config = json.decodeFromString(SourcesConfig.serializer(), configText)
    val http = MangaHttpClient()
    val registry = SourceRegistry(http, config)

    val queries = mapOf(
        "azora" to "solo leveling",
        "mangalek" to "solo leveling",
        "manga3asq" to "one piece",
        "swat" to "mercenary",
        "teamx" to "invincible",
        "dilar" to "solo leveling",
        "ares" to "leviathan",
        "procomic" to "solo",
    )

    val proofs = mutableListOf<SourceProof>()
    for (source in registry.sources) {
        println("== proving ${source.id} ==")
        proofs += proveSource(source, queries[source.id] ?: "solo leveling")
        delay(3_000)
    }

    // ---- End-to-end: unified search -> preferred copy -> CBZ ----
    val e2e = StringBuilder()
    var cbzFile: File? = null
    try {
        val aggregator = SearchAggregator(registry.sources)
        var finalWorks = emptyList<com.ahmed.mangareader.search.UnifiedWork>()
        aggregator.search("solo leveling").collect { ev ->
            if (ev is com.ahmed.mangareader.search.SearchEvent.Snapshot && ev.works.isNotEmpty()) finalWorks = ev.works
        }
        e2e.appendLine("Unified search \"solo leveling\": ${finalWorks.size} unique works after entity dedup.")
        finalWorks.take(5).forEach { w ->
            e2e.appendLine("- ${w.title} — copies: " +
                w.copies.joinToString { "${it.manga.sourceId}(${it.chapterCount ?: "?"} ch)" } +
                " — preferred: ${w.preferred.manga.sourceId}")
        }
        // Pick the first work whose preferred source can actually serve pages.
        var done = false
        for (work in finalWorks) {
            if (done) break
            val src = registry.sources.firstOrNull { it.id == work.preferred.manga.sourceId } ?: continue
            val chapters = runCatching { withTimeout(60_000) { src.chapterList(work.preferred.manga.url) } }.getOrNull() ?: continue
            val chapter = chapters.filter { !it.locked }.minByOrNull { it.number ?: Float.MAX_VALUE } ?: continue
            val pages = runCatching { withTimeout(60_000) { src.pageList(chapter.url) } }.getOrNull() ?: continue
            if (pages.isEmpty()) continue
            val subset = pages.take(12)
            val outDir = File("build/e2e").apply { mkdirs() }
            val dl = CbzDownloader(http)
            val safeName = "e2e-" + work.workId.replace(Regex("[^A-Za-z0-9-]"), "_")
            val file = dl.downloadChapter(subset, outDir, safeName)
            val zipCount = ZipFile(file).use { z -> z.entries().asSequence().count() }
            e2e.appendLine()
            e2e.appendLine("End-to-end via ${src.id}: work \"${work.title}\", chapter \"${chapter.name}\" — " +
                "${subset.size} pages downloaded, CBZ = ${file.name} (${file.length()} bytes), " +
                "entries in archive = $zipCount, expected = ${subset.size}, match = ${zipCount == subset.size}.")
            cbzFile = file
            done = true
        }
        if (!done) e2e.appendLine("End-to-end could not complete: no preferred copy served a readable chapter's pages (see per-source results).")
    } catch (e: Exception) {
        e2e.appendLine("End-to-end failed: ${e.javaClass.simpleName}: ${e.message?.take(300)}")
    }

    // ---- Report ----
    val sb = StringBuilder()
    sb.appendLine("# Backend Report — New Arabic Manga Reader (com.ahmed.mangareader)")
    sb.appendLine()
    sb.appendLine("Generated by the live proof harness on ${Instant.now()} from this machine's network")
    sb.appendLine("(datacenter egress — some sites treat it differently from a phone on a home network;")
    sb.appendLine("failures below state the exact error so they can be re-checked on-device).")
    sb.appendLine("Pace: sequential sources, ~2s between operations, 60s timeouts, one retry per operation.")
    sb.appendLine("Timings are the median of the successful attempts (2 attempts per op, 1 for page lists).")
    sb.appendLine()
    sb.appendLine("## Per-source live proof")
    for (p in proofs) {
        val s = p.source
        sb.appendLine()
        sb.appendLine("### ${s.name} (`${s.id}`) — ${s.baseUrl}")
        sb.appendLine("- needsCaptcha (config): ${s.needsCaptcha}")
        fun <T> line(label: String, op: Op<T>?, render: (T) -> String) {
            when {
                op == null -> sb.appendLine("- $label: not attempted (no sample work)")
                op.ok -> sb.appendLine("- $label: OK in ${op.medianMs} ms — ${render(op.value!!)}")
                else -> sb.appendLine("- $label: FAILED — ${op.error}")
            }
        }
        line("latest updates (page 1)", p.latest) { "${it.size} works; first: ${it.take(3).joinToString(" | ") { m -> m.title }}" }
        line("search", p.search) { "${it.size} results; first: ${it.take(3).joinToString(" | ") { m -> m.title }}" }
        line("details", p.details) { "title=\"${it.title}\", status=${it.status}, knownChapterCount=${it.knownChapterCount}" }
        line("chapter list", p.chapters) { list ->
            val locked = list.count { it.locked }
            "${list.size} chapters ($locked flagged locked); newest: ${list.firstOrNull()?.name}; oldest: ${list.lastOrNull()?.name}"
        }
        line("page list of \"${p.sampleChapter?.name ?: "?"}\"", p.pages) { pages ->
            val host = pages.firstOrNull()?.imageUrl?.substringAfter("://")?.substringBefore("/")
            "${pages.size} pages; first image host: $host"
        }
    }
    sb.appendLine()
    sb.appendLine("## Unified search + end-to-end")
    sb.appendLine(e2e.toString().trim())
    sb.appendLine()
    sb.appendLine("<!-- TESTS-AND-NOTES -->")
    File("BACKEND-REPORT.md").writeText(sb.toString())
    println("Wrote BACKEND-REPORT.md (e2e cbz: ${cbzFile?.absolutePath})")
}
