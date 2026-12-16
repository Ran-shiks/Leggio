package app.leggio.test

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** `content://app.leggio.test.fixtures/<file name>` gives the bytes of `assets/fixtures/<file name>`. */
class FixtureProvider : ContentProvider() {
    override fun onCreate() = true

    private fun fileFor(uri: Uri): File {
        val name = checkNotNull(uri.lastPathSegment)
        val copy = File(checkNotNull(context).cacheDir, "fixture-$name")
        if (!copy.exists()) {
            checkNotNull(context).assets.open("fixtures/$name").use { input -> copy.outputStream().use { input.copyTo(it) } }
        }
        return copy
    }

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor = ParcelFileDescriptor.open(fileFor(uri), ParcelFileDescriptor.MODE_READ_ONLY)

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val file = fileFor(uri)
        val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        cursor.addRow(arrayOf<Any>(file.name.removePrefix("fixture-"), file.length()))
        return cursor
    }

    override fun getType(uri: Uri): String? =
        when (uri.lastPathSegment?.substringAfterLast('.')) {
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "jpg" -> "image/jpeg"
            else -> "application/octet-stream"
        }

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = null

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0
}
