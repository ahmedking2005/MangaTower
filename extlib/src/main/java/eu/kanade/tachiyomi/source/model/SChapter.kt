package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject

@Suppress("PropertyName")
interface SChapter {

    var url: String

    var name: String

    var chapter_number: Float

    var scanlator: String?

    var date_upload: Long

    /** Extra metadata for internal / source-specific purposes (lib 1.6). */
    var memo: JsonObject

    companion object {
        fun create(): SChapter = SChapterImpl()
    }
}

/** Host-side implementation backing [SChapter.create]. */
class SChapterImpl : SChapter {
    override var url: String = ""
    override var name: String = ""
    override var chapter_number: Float = -1f
    override var scanlator: String? = null
    override var date_upload: Long = 0L
    override var memo: JsonObject = JsonObject(emptyMap())
}
