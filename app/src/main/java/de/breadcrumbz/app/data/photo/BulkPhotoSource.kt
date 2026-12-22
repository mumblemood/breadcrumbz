package de.breadcrumbz.app.data.photo

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.util.Calendar

/**
 * Findet viele Fotos auf einmal – ohne die 100er-Grenze der Fotoauswahl:
 * alle Handy-Fotos eines Zeitraums oder alle Bilder eines Ordners.
 */
object BulkPhotoSource {

    /** Tagesanfang (00:00) des Tages, in dem [time] liegt. */
    fun startOfDay(time: Long): Long = Calendar.getInstance().apply {
        timeInMillis = time
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Tagesende (23:59:59,999) des Tages, in dem [time] liegt. */
    fun endOfDay(time: Long): Long = startOfDay(time) + 24 * 60 * 60 * 1_000L - 1

    /**
     * Alle Fotos auf dem Handy, deren Aufnahmezeit zwischen [from] und [to]
     * liegt, älteste zuerst. Fotos nur in der Cloud kennt das Handy nicht.
     */
    fun photosBetween(context: Context, from: Long, to: Long): List<Uri> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val result = mutableListOf<Uri>()
        val rows = try {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.Images.Media._ID),
                "${MediaStore.Images.Media.DATE_TAKEN} >= ? AND " +
                    "${MediaStore.Images.Media.DATE_TAKEN} <= ?",
                arrayOf(from.toString(), to.toString()),
                "${MediaStore.Images.Media.DATE_TAKEN} ASC",
            )
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        rows.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            while (cursor.moveToNext()) {
                result.add(ContentUris.withAppendedId(collection, cursor.getLong(idColumn)))
            }
        }
        return result
    }

    /**
     * Alle Bilder in einem gewählten Ordner, auch in Unterordnern (bis zu
     * drei Ebenen tief). Videos und andere Dateien bleiben draußen.
     */
    fun imagesInFolder(context: Context, treeUri: Uri): List<Uri> {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
            .getOrNull() ?: return emptyList()
        val result = mutableListOf<Uri>()
        collect(context, treeUri, rootId, depth = 0, result = result)
        return result
    }

    private fun collect(
        context: Context,
        treeUri: Uri,
        parentId: String,
        depth: Int,
        result: MutableList<Uri>,
    ) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val rows = try {
            context.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )
        } catch (_: Exception) {
            null
        } ?: return
        val folders = mutableListOf<String>()
        rows.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val mime = cursor.getString(1).orEmpty()
                // Versteckte Ordner wie „.thumbnails“ enthalten nur Vorschaubilder.
                if (cursor.getString(2).orEmpty().startsWith(".")) continue
                when {
                    mime == DocumentsContract.Document.MIME_TYPE_DIR -> folders.add(id)
                    mime.startsWith("image/") ->
                        result.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, id))
                }
            }
        }
        if (depth < 3) {
            folders.forEach { collect(context, treeUri, it, depth + 1, result) }
        }
    }
}
