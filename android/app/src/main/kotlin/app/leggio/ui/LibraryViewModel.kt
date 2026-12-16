package app.leggio.ui

import android.app.Application
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.leggio.AppContainer
import app.leggio.LeggioApplication
import app.leggio.core.MessageCatalog
import app.leggio.core.model.BookSource
import app.leggio.core.model.DeletionImpact
import app.leggio.core.model.LibraryEntry
import app.leggio.core.model.Message
import app.leggio.core.model.Outcome
import app.leggio.core.model.ReadingStatus
import app.leggio.core.model.Shelf
import app.leggio.core.service.ImportCandidate
import app.leggio.core.service.ImportReport
import app.leggio.core.service.ImportResult
import app.leggio.core.service.LibraryQuery
import app.leggio.core.service.SkipReason
import app.leggio.core.service.SortOrder
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** What the import summary shows: the one-line summary and the message of every skipped file. */
class ImportSummaryUi(
    val summary: String,
    val skipped: List<String>,
)

/** All library state lives here; every domain and Room call runs on one background thread. */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val app = application as LeggioApplication
    val container: AppContainer get() = app.container
    private val prefs = application.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val io: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val catalog by lazy { MessageCatalog.load() }

    var loading by mutableStateOf(true)
        private set
    var entries by mutableStateOf<List<LibraryEntry>>(emptyList())
        private set
    var totalBooks by mutableStateOf(0)
        private set
    var shelves by mutableStateOf<List<Shelf>>(emptyList())
        private set
    var search by mutableStateOf("")
        private set
    var status by mutableStateOf<ReadingStatus?>(null)
        private set
    var shelfId by mutableStateOf<String?>(null)
        private set
    var uploadedOnly by mutableStateOf(false)
        private set
    var hasUploads by mutableStateOf(false)
        private set

    /** US-1.14: up to 5 books being read, most recent first; empty while any search or filter is active. */
    var continueEntries by mutableStateOf<List<LibraryEntry>>(emptyList())
        private set
    var sort by mutableStateOf(sortFromKey(prefs.getString(SORT_KEY, null)))
        private set
    var highlighted by mutableStateOf<Set<String>>(emptySet())
        private set
    var importSummary by mutableStateOf<ImportSummaryUi?>(null)
        private set

    /** Changes when a cover is replaced, so the same file path is read again. */
    var coverStamp by mutableStateOf(0)
        private set
    var coverTargetBookId: String? = null

    fun refresh() {
        viewModelScope.launch(io) {
            app.ready.await()
            val query = LibraryQuery(search, status, shelfId, sort)
            val all = container.data.books.list()
            val uploads = all.any { it.source == BookSource.UPLOAD }
            val onlyUploads = uploadedOnly && uploads
            val found =
                container.library.query(query).filter { !onlyUploads || it.book.source == BookSource.UPLOAD }
            val total = all.size
            val unfiltered = search.isBlank() && status == null && shelfId == null && !onlyUploads
            val reading =
                if (unfiltered) {
                    container.library
                        .query(LibraryQuery(status = ReadingStatus.READING, sort = SortOrder.LAST_READ))
                        .take(CONTINUE_MAX)
                } else {
                    emptyList()
                }
            val allShelves = container.shelves.list().sortedBy { it.sortOrder }
            withContext(Dispatchers.Main) {
                entries = found
                continueEntries = reading
                hasUploads = uploads
                if (!uploads) uploadedOnly = false
                totalBooks = total
                shelves = allShelves
                if (shelfId != null && allShelves.none { it.id == shelfId }) {
                    shelfId = null
                    refresh()
                }
                loading = false
            }
        }
    }

    fun updateSearch(text: String) {
        search = text
        refresh()
    }

    fun updateStatus(value: ReadingStatus?) {
        status = value
        refresh()
    }

    fun filterUploaded(value: Boolean) {
        uploadedOnly = value
        refresh()
    }

    fun setBookStatus(
        bookId: String,
        value: ReadingStatus,
    ) {
        viewModelScope.launch(io) {
            container.reading.setStatus(bookId, value)
            refresh()
        }
    }

    fun setShelf(id: String?) {
        shelfId = id
        refresh()
    }

    fun updateSort(order: SortOrder) {
        sort = order
        prefs.edit().putString(SORT_KEY, keyOf(order)).apply()
        refresh()
    }

    fun clearHighlights() {
        highlighted = emptySet()
    }

    fun dismissImportSummary() {
        importSummary = null
    }

    fun importUris(
        uris: List<Uri>,
        source: BookSource,
        highlight: Boolean,
    ) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch(io) {
            app.ready.await()
            val candidates =
                uris.map { uri ->
                    ImportCandidate(displayName(uri)) {
                        resolver.openInputStream(uri) ?: throw IOException("cannot open $uri")
                    }
                }
            val report =
                try {
                    container.importService.import(candidates, source)
                } catch (e: Exception) {
                    ImportReport(
                        candidates.map {
                            ImportResult.Skipped(it.name, SkipReason.DAMAGED, Message("import.damaged", mapOf("file" to it.name)))
                        },
                    )
                }
            val summary =
                ImportSummaryUi(
                    catalog.format(report.summary()),
                    report.skipped.map { catalog.format(it.message) },
                )
            withContext(Dispatchers.Main) {
                if (highlight) highlighted = highlighted + report.imported.map { it.id }
                importSummary = summary
            }
            refresh()
        }
    }

    fun editDetails(
        bookId: String,
        title: String,
        author: String,
        onResult: (String?) -> Unit,
    ) {
        viewModelScope.launch(io) {
            val outcome = container.editor.changeDetails(bookId, title, author)
            val error = (outcome as? Outcome.Failed)?.let { catalog.format(it.message) }
            withContext(Dispatchers.Main) { onResult(error) }
            if (error == null) refresh()
        }
    }

    fun replaceCover(
        bookId: String,
        uri: Uri,
    ) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch(io) {
            val jpeg = resolver.openInputStream(uri)?.use { toJpeg(it.readBytes()) } ?: return@launch
            container.editor.replaceCover(bookId, jpeg)
            withContext(Dispatchers.Main) { coverStamp++ }
            refresh()
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch(io) {
            container.deleter.delete(bookId)
            refresh()
        }
    }

    suspend fun deletionImpact(bookId: String): DeletionImpact = withContext(io) { container.annotations.deletionImpact(bookId) }

    /** Writes the Markdown export to the cache and opens the share sheet for it. */
    fun shareExport(
        bookId: String,
        context: Context,
    ) {
        viewModelScope.launch(io) {
            val exported = container.exporter.export(bookId)
            val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, exported.fileName.replace('/', '_').replace('\\', '_'))
            file.writeText(exported.content)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            withContext(Dispatchers.Main) {
                val send =
                    Intent(Intent.ACTION_SEND)
                        .setType("text/markdown")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .putExtra(Intent.EXTRA_SUBJECT, exported.fileName)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                chooser.clipData = ClipData.newRawUri(exported.fileName, uri)
                context.startActivity(chooser)
            }
        }
    }

    suspend fun shelfIdsOf(bookId: String): List<String> = withContext(io) { container.data.shelves.shelfIds(bookId) }

    fun setBookShelves(
        bookId: String,
        ids: List<String>,
    ) {
        viewModelScope.launch(io) {
            container.shelves.setBookShelves(bookId, ids)
            refresh()
        }
    }

    fun createShelf(
        name: String,
        onResult: (String?) -> Unit,
    ) = shelfAction(onResult) { container.shelves.create(name) }

    fun renameShelf(
        id: String,
        name: String,
        onResult: (String?) -> Unit,
    ) = shelfAction(onResult) { container.shelves.rename(id, name) }

    fun deleteShelf(id: String) {
        viewModelScope.launch(io) {
            container.shelves.delete(id)
            refresh()
        }
    }

    fun moveShelf(
        id: String,
        position: Int,
    ) {
        viewModelScope.launch(io) {
            container.shelves.move(id, position)
            refresh()
        }
    }

    private fun shelfAction(
        onResult: (String?) -> Unit,
        action: () -> Outcome<Shelf>,
    ) {
        viewModelScope.launch(io) {
            val error = (action() as? Outcome.Failed)?.let { catalog.format(it.message) }
            withContext(Dispatchers.Main) { onResult(error) }
            refresh()
        }
    }

    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        val name =
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment.orEmpty()
        if (name.substringAfterLast('.', "").isNotEmpty()) return name
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolver.getType(uri))
        return if (extension == null) name else "$name.$extension"
    }

    private fun toJpeg(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_COVER_SIDE || bounds.outHeight / sample > MAX_COVER_SIDE) sample *= 2
        val bitmap =
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return out.toByteArray()
    }

    /** Formats a core message with the catalog (used by the screens for messages that are not in a result). */
    fun text(message: Message): String = catalog.format(message)

    companion object {
        const val SORT_KEY = "library_sort"
        private const val MAX_COVER_SIDE = 1200
        private const val CONTINUE_MAX = 5

        fun keyOf(order: SortOrder) =
            when (order) {
                SortOrder.LAST_READ -> "last_read"
                SortOrder.TITLE -> "title"
                SortOrder.AUTHOR -> "author"
                SortOrder.DATE_ADDED -> "date_added"
            }

        fun sortFromKey(key: String?) = SortOrder.entries.firstOrNull { keyOf(it) == key } ?: SortOrder.LAST_READ
    }
}
