package app.leggio.data.files

import android.graphics.BitmapFactory
import app.leggio.core.service.CoverImageDecoder

/** Decodes the JPEG of a rendered cover with BitmapFactory, at reduced size: enough to count colours. */
class AndroidCoverImageDecoder : CoverImageDecoder {
    override fun pixels(image: ByteArray): IntArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE && bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap =
            BitmapFactory.decodeByteArray(image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()
        return pixels
    }

    private companion object {
        const val MAX_SIDE = 200
    }
}
