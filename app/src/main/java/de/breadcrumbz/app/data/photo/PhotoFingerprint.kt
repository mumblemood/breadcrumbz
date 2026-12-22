package de.breadcrumbz.app.data.photo

import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import kotlin.math.abs

/**
 * „Fingerabdruck“ eines Fotos, um dasselbe Bild wiederzuerkennen – auch wenn
 * es als andere Datei kommt: Kopie aus Google Fotos ohne GPS, verkleinerte
 * WhatsApp-Version, gedrehte Datei. Verglichen werden ein kleines Graustufen-
 * Abbild (64 Bit), das Seitenverhältnis und – wenn vorhanden – die Zeit.
 */
data class PhotoFingerprint(
    /** dHash: hell/dunkel-Verlauf auf 9×8 Punkten. */
    val hash: Long,
    /** Breite / Höhe nach dem Drehen laut EXIF. */
    val aspect: Float,
    val capturedAt: Long?,
) {
    /** Ist das sehr wahrscheinlich dasselbe Foto? */
    fun sameAs(other: PhotoFingerprint): Boolean {
        if (abs(aspect - other.aspect) > 0.03f) return false
        val distance = java.lang.Long.bitCount(hash xor other.hash)
        val a = capturedAt
        val b = other.capturedAt
        // Ohne Zeit muss das Bild selbst noch genauer übereinstimmen.
        if (a == null || b == null) return distance <= STRICT_HASH_DISTANCE
        return distance <= MAX_HASH_DISTANCE && sameMoment(a, b)
    }

    companion object {
        private const val MAX_HASH_DISTANCE = 6
        private const val STRICT_HASH_DISTANCE = 3
        private const val TOLERANCE_MS = 2_000L
        private const val HALF_HOUR_MS = 30 * 60 * 1_000L
        private const val MAX_ZONE_SHIFT_MS = 15 * 60 * 60 * 1_000L

        /**
         * Gleicher Moment – oder um volle/halbe Stunden verschoben: Je nach
         * Quelle wird die Aufnahmezeit in Ortszeit oder Weltzeit gelesen.
         */
        fun sameMoment(a: Long, b: Long): Boolean {
            val diff = abs(a - b)
            if (diff <= TOLERANCE_MS) return true
            if (diff > MAX_ZONE_SHIFT_MS) return false
            val rest = diff % HALF_HOUR_MS
            return rest <= TOLERANCE_MS || HALF_HOUR_MS - rest <= TOLERANCE_MS
        }

        /** Liest den Fingerabdruck einer Bilddatei; null, wenn sie sich nicht lesen lässt. */
        fun of(file: File, capturedAt: Long?): PhotoFingerprint? {
            val bitmap = try {
                PhotoImporter.decode(file.absolutePath, maxSide = 96)
            } catch (_: Throwable) {
                null
            } ?: return null
            return try {
                if (bitmap.width <= 0 || bitmap.height <= 0) return null
                PhotoFingerprint(
                    hash = differenceHash(bitmap),
                    aspect = bitmap.width.toFloat() / bitmap.height,
                    capturedAt = capturedAt,
                )
            } finally {
                bitmap.recycle()
            }
        }

        private fun differenceHash(source: Bitmap): Long {
            val small = Bitmap.createScaledBitmap(source, 9, 8, true)
            var hash = 0L
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    hash = hash shl 1
                    if (gray(small.getPixel(x, y)) > gray(small.getPixel(x + 1, y))) hash = hash or 1L
                }
            }
            if (small !== source) small.recycle()
            return hash
        }

        private fun gray(pixel: Int): Int =
            (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
    }
}
