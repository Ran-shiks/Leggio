package app.leggio.core.support

import app.leggio.core.model.Annotation
import app.leggio.core.model.AnnotationKind
import app.leggio.core.model.Book
import app.leggio.core.model.BookFormat
import app.leggio.core.model.DeletionImpact
import app.leggio.core.model.ExportedFile
import app.leggio.core.service.AnnotationService
import app.leggio.core.service.ColorLabelService
import app.leggio.core.service.MarkdownExporter
import app.leggio.core.service.OWNER_PROFILE_ID
import app.leggio.core.service.ReaderSettingsService

/** T2 additions to [World]: new fakes and services. Rebuilt by `reset()` after `World.reset()`. */
object WorldT2 {
    lateinit var annotations: FakeAnnotationRepository
    lateinit var deviceSettings: FakeDeviceSettingsRepository
    lateinit var annotationService: AnnotationService
    lateinit var colorService: ColorLabelService
    lateinit var exporter: MarkdownExporter
    lateinit var settingsService: ReaderSettingsService
    var export: ExportedFile? = null
    var impact: DeletionImpact? = null
    private var counter = 0

    fun reset() {
        annotations = FakeAnnotationRepository()
        deviceSettings = FakeDeviceSettingsRepository()
        annotationService = AnnotationService(annotations, World.clock, World.ids)
        colorService = ColorLabelService(World.colorLabels)
        exporter = MarkdownExporter(World.books, annotations, World.colorLabels)
        settingsService = ReaderSettingsService(deviceSettings)
        export = null
        impact = null
        counter = 0
    }

    private fun esc(text: String) = text.replace("\\", "\\\\").replace("\"", "\\\"")

    /** Locator of the contract (DESIGN.md "Formato del locator") for an EPUB. */
    fun epubLocator(
        kind: String,
        progression: Double,
        chapter: String?,
        quote: String?,
    ): String {
        val chapterJson = chapter?.let { ""","chapter":"${esc(it)}"""" } ?: ""
        val quoteJson = quote?.let { ""","quote":{"exact":"${esc(it)}","prefix":"","suffix":""}""" } ?: ""
        val cfi = "epubcfi(/6/14!/4/2,/1:0,/1:25)"
        return """{"v":1,"kind":"$kind","epub":{"cfi":"$cfi"},"pdf":null,"progression":$progression$chapterJson$quoteJson}"""
    }

    fun pdfLocator(
        page: Int,
        quote: String,
    ): String =
        """{"v":1,"kind":"range","epub":null,"pdf":{"page":$page,"start":340,"end":402},"progression":0.1,""" +
            """"quote":{"exact":"${esc(quote)}","prefix":"","suffix":""}}"""

    @Suppress("LongParameterList")
    fun annotation(
        book: Book,
        kind: AnnotationKind,
        locatorJson: String,
        color: Int? = null,
        quote: String? = null,
        note: String? = null,
        deleted: Boolean = false,
        profileId: String = OWNER_PROFILE_ID,
    ): Annotation {
        val now = World.clock.now()
        return Annotation(
            id = "ann-${++counter}",
            bookId = book.id,
            profileId = profileId,
            kind = kind,
            color = color,
            locatorJson = locatorJson,
            quote = quote,
            note = note,
            createdAt = now,
            updatedAt = now,
            deletedAt = if (deleted) now else null,
            updatedByDeviceId = "local",
        ).also { annotations.upsert(it) }
    }

    fun asPdf(book: Book): Book = book.copy(format = BookFormat.PDF).also { World.books.update(it) }
}
