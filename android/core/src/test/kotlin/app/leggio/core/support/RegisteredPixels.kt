package app.leggio.core.support

import app.leggio.core.service.CoverImageDecoder
import java.io.ByteArrayInputStream

/**
 * US-1.13: what the page-1 rendering of a PDF looks like. The fake renderer's bytes carry no pixels, so the test says
 * which pixels each rendering stands for; the decoder hands them to the production [app.leggio.core.service.CoverQuality].
 */
class RegisteredPixels : CoverImageDecoder {
    private val byRendering = mutableMapOf<String, IntArray>()

    fun register(
        pdf: ByteArray,
        pixels: IntArray,
    ) {
        byRendering[key(FakePdfInspector().renderFirstPage(ByteArrayInputStream(pdf))!!)] = pixels
    }

    override fun pixels(image: ByteArray): IntArray? = byRendering[key(image)]

    private fun key(bytes: ByteArray) = String(bytes, Charsets.ISO_8859_1)

    companion object {
        private const val WIDTH = 200
        private const val HEIGHT = 300
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val DARK = 0xFF202020.toInt()

        /** A white page where 1.5% of the pixels are dark: at least 98% one colour. */
        fun blankPage(): IntArray = IntArray(WIDTH * HEIGHT) { if (it % 200 < 3) DARK else WHITE }

        /** A picture (smooth colour ramps) with lines of text on it: no colour reaches 98%. */
        fun pictureAndText(): IntArray =
            IntArray(WIDTH * HEIGHT) {
                val x = it % WIDTH
                val y = it / WIDTH
                val text = y % 20 < 6 && x % 7 < 4
                if (text) DARK else (0xFF shl 24) or ((x * 255 / WIDTH) shl 16) or ((y * 255 / HEIGHT) shl 8) or ((x + y) % 256)
            }
    }
}
