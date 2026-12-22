package de.breadcrumbz.app.data.photo

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File

/** Ein gelesenes Foto samt Orts- und Zeitangaben, auch wenn sie nicht in den Bytes stehen. */
data class SourcePhoto(
    val bytes: ByteArray,
    val latitude: Double?,
    val longitude: Double?,
    val capturedAt: Long?,
)

/**
 * Liest die Bytes eines ausgewählten Fotos und zusätzlich die GPS-Daten aus dem
 * MediaStore. Seit Android 10 entfernt das System beim normalen Öffnen eines
 * Galerie-Fotos die GPS-Daten aus den EXIF-Informationen. Die App probiert
 * deshalb mehrere Wege:
 *
 * 1. das unveränderte Original über MediaStore.setRequireOriginal(),
 * 2. die Spalten latitude/longitude des MediaStore-Eintrags,
 * 3. die ganz normale Datei (wenn es sonst nichts gibt).
 */
object PhotoSourceReader {
    fun read(context: Context, uri: Uri): ByteArray? = readWithMetadata(context, uri)?.bytes

    fun readWithMetadata(context: Context, uri: Uri): SourcePhoto? {
        // Höchstens zwei Kopien gleichzeitig im Speicher (wichtig bei vielen Fotos).
        val bytes = bestOriginal(context, uri) ?: plainBytes(context, uri) ?: return null
        val exif = metadataOf(bytes) ?: PhotoMetadata(null, null, null)
        val store = mediaMetadata(context, uri)

        // Fehlt die Zeit, hilft oft noch die Spalte „datetaken“ der geteilten
        // Adresse selbst oder der Dateiname (z. B. PXL_20260812_143012.jpg).
        val capturedAt = exif.capturedAt ?: store?.capturedAt
            ?: dateTakenOf(context, uri)
            ?: FileNameTime.parse(displayName(context, uri))

        return SourcePhoto(
            bytes = bytes,
            latitude = exif.latitude ?: store?.latitude,
            longitude = exif.longitude ?: store?.longitude,
            capturedAt = capturedAt,
        )
    }

    /** Aufnahmezeit, wie die liefernde App sie angibt (Fotoauswahl, Google Fotos …). */
    private fun dateTakenOf(context: Context, uri: Uri): Long? {
        if (uri.scheme != "content") return null
        val rows = try {
            context.contentResolver.query(
                uri, arrayOf(MediaStore.MediaColumns.DATE_TAKEN), null, null, null,
            )
        } catch (_: Exception) {
            null
        } ?: return null
        return rows.use { cursor ->
            if (cursor.moveToFirst()) {
                cursor.getLongOrNull(MediaStore.MediaColumns.DATE_TAKEN)?.takeIf { it > 0L }
            } else {
                null
            }
        }
    }

    private fun metadataOf(bytes: ByteArray): PhotoMetadata? = try {
        PhotoImporter.read(bytes)
    } catch (_: Exception) {
        null
    }

    private fun hasLocation(bytes: ByteArray): Boolean {
        val meta = metadataOf(bytes)
        return meta?.latitude != null && meta.longitude != null
    }

    private fun plainBytes(context: Context, uri: Uri): ByteArray? = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }

    /**
     * Das unveränderte Original: das erste mit GPS, sonst das erste überhaupt.
     * Hört auf, sobald ein Original mit GPS gefunden ist.
     */
    private fun bestOriginal(context: Context, uri: Uri): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }

        var fallback: ByteArray? = null
        fun consider(bytes: ByteArray?): ByteArray? {
            if (bytes == null || bytes.isEmpty()) return null
            if (hasLocation(bytes)) return bytes
            if (fallback == null) fallback = bytes
            return null
        }
        candidates(context, uri).distinct().forEach { candidate ->
            val bytes = try {
                val original = MediaStore.setRequireOriginal(candidate)
                context.contentResolver.openInputStream(original)?.use { it.readBytes() }
            } catch (_: Exception) {
                null // Nächste Möglichkeit probieren.
            }
            consider(bytes)?.let { return it }
        }
        rawFile(context, uri)?.let { file ->
            val bytes = try {
                file.readBytes()
            } catch (_: Exception) {
                null // Kein direkter Dateizugriff möglich.
            }
            consider(bytes)?.let { return it }
        }
        return fallback
    }

    private fun candidates(context: Context, uri: Uri): List<Uri> = buildList {
        if (uri.scheme == "content" && uri.authority == "media") add(uri)
        embeddedMediaUri(uri)?.let { add(it) }
        pickerMediaUri(uri)?.let { add(it) }
        // getMediaUri gibt es erst ab API 30 – ältere Geräte dürfen nicht abstürzen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()?.let { add(it) }
        }
        documentId(context, uri)?.let { id ->
            val mediaId = id.substringAfterLast(':').toLongOrNull() ?: return@let
            add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId))
            add(ContentUris.withAppendedId(MediaStore.Images.Media.INTERNAL_CONTENT_URI, mediaId))
        }
    }

    /**
     * Liest lat/long aus dem MediaStore – auch wenn die Datei selbst
     * GPS-verstümmelt ist. Bei SAF-Kopien wird zusätzlich anhand des
     * Dateinamens im MediaStore gesucht; dort stehen die GPS-Daten oft noch.
     */
    private fun mediaMetadata(context: Context, uri: Uri): SourcePhoto? {
        val projection = arrayOf("latitude", "longitude", "datetaken")
        val direct = queryMetadata(
            context, candidates(context, uri).distinct(), projection, null, null,
        )
        if (direct?.hasLocation == true) return direct

        val name = displayName(context, uri)
        val byName = if (name.isNullOrBlank()) null else queryMetadata(
            context,
            listOf(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Images.Media.INTERNAL_CONTENT_URI,
            ),
            projection,
            "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
            arrayOf(name),
        )
        if (byName?.hasLocation == true) return byName
        if (direct == null) return byName
        if (byName == null) return direct
        return SourcePhoto(
            ByteArray(0),
            direct.latitude ?: byName.latitude,
            direct.longitude ?: byName.longitude,
            direct.capturedAt ?: byName.capturedAt,
        )
    }

    private val SourcePhoto.hasLocation: Boolean
        get() = latitude != null && longitude != null

    /** Erste brauchbare Zeile: volle GPS-Daten vor Zeit vor Teilangaben. */
    private fun queryMetadata(
        context: Context,
        uris: List<Uri>,
        projection: Array<String>,
        selection: String?,
        args: Array<String>?,
    ): SourcePhoto? {
        var partial: SourcePhoto? = null
        uris.forEach { candidate ->
            val rows = try {
                context.contentResolver.query(candidate, projection, selection, args, null)
            } catch (_: Exception) {
                null
            } ?: return@forEach
            rows.use { cursor ->
                while (cursor.moveToNext()) {
                    val lat = cursor.getDoubleOrNull("latitude")
                    val lon = cursor.getDoubleOrNull("longitude")
                    val time = cursor.getLongOrNull("datetaken")?.takeIf { it > 0L }
                    val found = SourcePhoto(ByteArray(0), lat, lon, time)
                    if (found.hasLocation) return found
                    if (found.capturedAt != null && partial?.capturedAt == null) {
                        partial = found
                    } else if (partial == null) {
                        partial = found
                    }
                }
            }
        }
        return partial
    }

    private fun displayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.path?.let { File(it).name }
        val rows = try {
            context.contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
            )
        } catch (_: Exception) {
            null
        } ?: return null
        rows.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index < 0 || cursor.isNull(index)) return null
            return cursor.getString(index)
        }
    }

    private fun android.database.Cursor.getDoubleOrNull(name: String): Double? = try {
        val index = getColumnIndex(name)
        if (index >= 0 && !isNull(index)) getDouble(index) else null
    } catch (_: Exception) {
        null
    }

    private fun android.database.Cursor.getLongOrNull(name: String): Long? = try {
        val index = getColumnIndex(name)
        if (index >= 0 && !isNull(index)) getLong(index) else null
    } catch (_: Exception) {
        null
    }

    /**
     * Google Fotos teilt Bilder vom Handy als eigene Adresse, in der die
     * eigentliche Galerie-Adresse verschlüsselt steckt, z. B.
     * content://com.google.android.apps.photos.contentprovider/-1/1/
     * content%3A%2F%2Fmedia%2Fexternal%2Fimages%2Fmedia%2F1234/ORIGINAL/NONE/…
     * Über diese Galerie-Adresse kommen wir an das Original mit GPS.
     */
    private fun embeddedMediaUri(uri: Uri): Uri? {
        if (uri.scheme != "content" || uri.authority == "media") return null
        val inner = uri.pathSegments.firstOrNull { it.startsWith("content://media/") }
            ?: return null
        val parsed = runCatching { Uri.parse(inner) }.getOrNull() ?: return null
        // Nur echte Foto-Einträge mit Nummer am Ende.
        if (parsed.lastPathSegment?.toLongOrNull() == null) return null
        return parsed
    }

    /**
     * Die Android-Fotoauswahl liefert Adressen wie
     * content://media/picker/0/com.android.providers.media.photopicker/media/1234.
     * Bei Fotos, die auf dem Handy liegen, ist die Zahl am Ende die normale
     * Galerie-Nummer – darüber kommen wir ans Original mit GPS. Fotos aus der
     * Cloud (anderer Anbieter im Pfad) lassen wir hier aus.
     */
    private fun pickerMediaUri(uri: Uri): Uri? {
        if (uri.scheme != "content" || uri.authority != "media") return null
        val segments = uri.pathSegments
        if (segments.none { it.startsWith("picker") }) return null
        if (segments.none { it == "com.android.providers.media.photopicker" }) return null
        val id = uri.lastPathSegment?.toLongOrNull() ?: return null
        return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
    }

    private fun documentId(context: Context, uri: Uri): String? {
        if (!DocumentsContract.isDocumentUri(context, uri)) return null
        return runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
    }

    private fun rawFile(context: Context, uri: Uri): File? {
        if (uri.scheme == "file") return uri.path?.let { File(it) }
        val id = documentId(context, uri) ?: return null
        if (!id.startsWith("raw:", ignoreCase = true)) return null
        return File(id.removePrefix("raw:"))
    }
}
