package app.leggio.ui.reader

import android.webkit.WebResourceResponse
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile

/** A parsed `Range: bytes=...` header, resolved against the file size. */
data class ByteRange(
    val start: Long,
    val end: Long,
) {
    val length: Long get() = end - start + 1
}

val UNSATISFIABLE = ByteRange(-1, -2)

/** Parses a single-range `Range` header. Returns null when absent or not understood, [UNSATISFIABLE] when outside the file. */
fun parseRange(
    header: String?,
    size: Long,
): ByteRange? {
    val spec =
        header
            ?.trim()
            ?.takeIf { it.startsWith("bytes=") }
            ?.removePrefix("bytes=")
            ?.trim() ?: return null
    if (spec.contains(',')) return null
    val dash = spec.indexOf('-')
    if (dash < 0) return null
    val first = spec.substring(0, dash).trim()
    val last = spec.substring(dash + 1).trim()
    val range =
        if (first.isEmpty()) {
            last.toLongOrNull()?.takeIf { it > 0 }?.let { ByteRange(maxOf(0, size - it), size - 1) }
        } else {
            val start = first.toLongOrNull() ?: return null
            val end = if (last.isEmpty()) size - 1 else last.toLongOrNull()?.let { minOf(it, size - 1) } ?: return null
            ByteRange(start, end)
        } ?: return null
    return if (size == 0L || range.start >= size || range.end < range.start) UNSATISFIABLE else range
}

/**
 * Stream over [file] that ends at byte [endExclusive], reading from a [RandomAccessFile] (never buffers the file).
 *
 * The system WebView applies the request's `Range` itself to the stream it gets from `shouldInterceptRequest`: it
 * calls `skip(start)` and expects the stream to hold the whole resource. So the stream starts at byte 0 and `skip`
 * seeks. If a WebView version reads without skipping, the first read starts at [start] instead.
 */
private class FileRangeInputStream(
    file: File,
    private val start: Long,
    private val endExclusive: Long,
) : InputStream() {
    private val raf = RandomAccessFile(file, "r")
    private var untouched = true

    override fun skip(n: Long): Long {
        untouched = false
        val step = maxOf(0L, minOf(n, raf.length() - raf.filePointer))
        raf.seek(raf.filePointer + step)
        return step
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int {
        if (untouched) {
            untouched = false
            raf.seek(start)
        }
        val left = endExclusive - raf.filePointer
        if (left <= 0) return -1
        return raf.read(b, off, minOf(len.toLong(), left).toInt())
    }

    override fun close() = raf.close()
}

/** Serves [file] with HTTP Range support (200, 206 or 416). */
fun fileResponse(
    file: File,
    mime: String,
    rangeHeader: String?,
): WebResourceResponse {
    val size = file.length()
    val base = mapOf("Accept-Ranges" to "bytes", "Cache-Control" to "no-store")
    val range = parseRange(rangeHeader, size)
    return when {
        range == null ->
            WebResourceResponse(mime, null, 200, "OK", base + ("Content-Length" to size.toString()), FileRangeInputStream(file, 0, size))
        range === UNSATISFIABLE ->
            WebResourceResponse(
                mime,
                null,
                416,
                "Range Not Satisfiable",
                base + ("Content-Range" to "bytes */$size"),
                "".byteInputStream(),
            )
        else ->
            WebResourceResponse(
                mime,
                null,
                206,
                "Partial Content",
                base +
                    mapOf(
                        "Content-Range" to "bytes ${range.start}-${range.end}/$size",
                    ),
                FileRangeInputStream(file, range.start, range.end + 1),
            )
    }
}
