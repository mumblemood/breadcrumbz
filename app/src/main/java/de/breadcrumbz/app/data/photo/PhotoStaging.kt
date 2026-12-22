package de.breadcrumbz.app.data.photo

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Liest ein fremdes Foto (Teilen, Fotoauswahl) und legt es sofort als
 * vorläufige Datei im Cache ab. Im Speicher ist dabei immer nur ein Bild –
 * vorher lagen bei großen Importen alle Bilder gleichzeitig im
 * Arbeitsspeicher, und bei vielen Fotos brach der Import ab.
 */
object PhotoStaging {
    private const val DIR = "import_staging"
    private const val MAX_AGE_MS = 24 * 60 * 60 * 1_000L

    private fun dir(context: Context): File =
        File(context.applicationContext.cacheDir, DIR).apply { mkdirs() }

    /** Liest das Foto samt Zeit und Ort; null, wenn es kein lesbares Bild ist. */
    fun stage(context: Context, uri: Uri): ImportedPhoto? {
        val mimeType = context.contentResolver.getType(uri) ?: "image/jpeg"
        // Videos und andere Dateien lassen wir aus.
        if (!mimeType.startsWith("image/")) return null
        val source = PhotoSourceReader.readWithMetadata(context, uri) ?: return null
        if (source.bytes.isEmpty()) return null
        val file = File(dir(context), UUID.randomUUID().toString())
        try {
            file.writeBytes(source.bytes)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
        return ImportedPhoto(
            file = file,
            mimeType = mimeType,
            latitude = source.latitude,
            longitude = source.longitude,
            capturedAt = source.capturedAt,
        )
    }

    /** Verwirft vorläufige Dateien, z. B. wenn der Import abgebrochen wurde. */
    fun discard(photos: List<ImportedPhoto>) {
        photos.forEach { runCatching { it.file.delete() } }
    }

    /** Reste alter, abgebrochener Importe löschen (älter als ein Tag). */
    fun cleanUp(context: Context) {
        val now = System.currentTimeMillis()
        dir(context).listFiles()?.forEach { file ->
            if (now - file.lastModified() > MAX_AGE_MS) runCatching { file.delete() }
        }
    }
}
