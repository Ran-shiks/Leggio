package app.leggio.core.service

/** Share of one colour from which a rendered first page counts as blank (US-1.13). */
const val BLANK_PAGE_SHARE = 0.98

/** Turns an image (the JPEG of page 1) into ARGB pixels; Android implements it with BitmapFactory. Null if not decodable. */
fun interface CoverImageDecoder {
    fun pixels(image: ByteArray): IntArray?
}

/** US-1.13: decides whether a rendered first page is worth showing as a cover. */
class CoverQuality(
    private val decoder: CoverImageDecoder,
    private val blankShare: Double = BLANK_PAGE_SHARE,
) {
    /** True when at least [blankShare] of the pixels are one single colour. */
    fun isBlank(image: ByteArray): Boolean {
        val pixels = decoder.pixels(image)?.takeIf { it.isNotEmpty() } ?: return false
        // The low bits of each channel are dropped so that JPEG noise on a white page does not count as another colour.
        val counts = HashMap<Int, Int>()
        var most = 0
        for (p in pixels) {
            val n = (counts[p and QUANTISE_MASK] ?: 0) + 1
            counts[p and QUANTISE_MASK] = n
            if (n > most) most = n
        }
        return most >= blankShare * pixels.size
    }

    private companion object {
        const val QUANTISE_MASK = 0xFFF8F8F8.toInt()
    }
}
