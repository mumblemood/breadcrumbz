package de.breadcrumbz.app.data.route

import org.osmdroid.util.GeoPoint
import java.io.File
import java.security.MessageDigest

/**
 * Eine gespeicherte Online-Route. [complete] = false: Sie kam nur vom
 * Ersatzdienst und wird beim nächsten App-Start noch einmal angefragt.
 */
data class StoredRoute(val route: OnlineRoute, val complete: Boolean)

/**
 * Merkt sich geladene Routen dauerhaft auf dem Handy, je Abschnitt eine Datei.
 * Der Schlüssel enthält Routenart und alle Koordinaten: Ändert sich ein Pin,
 * passt nur sein Abschnitt nicht mehr und wird neu geladen.
 *
 * Alles hier lässt sich jederzeit neu laden und gehört deshalb in kein Backup.
 */
class RouteStore(
    private val directory: File,
    private val maxBytes: Long = 50L * 1024L * 1024L,
) {
    fun load(key: String): StoredRoute? {
        val file = fileFor(key)
        if (!file.isFile) return null
        return try {
            val route = decode(key, file.readText())
            // Zuletzt benutzte Routen bleiben beim Aufräumen am längsten.
            if (route != null) file.setLastModified(System.currentTimeMillis()) else file.delete()
            route
        } catch (_: Exception) {
            // Beschädigte Datei: weg damit, die Route wird neu geladen.
            file.delete()
            null
        }
    }

    /** Speichern darf scheitern (Speicher voll) – die Route wird trotzdem gezeigt. */
    fun save(key: String, stored: StoredRoute) {
        try {
            directory.mkdirs()
            // Erst fertig schreiben, dann umbenennen: nie eine halbe Datei.
            val draft = File.createTempFile("route", ".tmp", directory)
            try {
                draft.writeText(encode(key, stored))
                draft.renameTo(fileFor(key))
            } finally {
                draft.delete()
            }
            trim()
        } catch (_: Exception) {
            return
        }
    }

    private fun trim() {
        val files = directory.listFiles().orEmpty().filter { it.isFile }
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            total -= file.length()
            file.delete()
            if (total <= maxBytes) return
        }
    }

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return File(directory, hash.joinToString("") { "%02x".format(it) } + ".route")
    }

    private fun encode(key: String, stored: StoredRoute): String = buildString {
        append(FORMAT).append('\n')
        append(key).append('\n')
        append(if (stored.complete) COMPLETE else PROVISIONAL)
        stored.route.pieces.forEach { piece ->
            append('\n').append(if (piece.offroad) OFFROAD else ROAD)
            piece.points.forEach { append(' ').append(it.latitude).append(',').append(it.longitude) }
        }
    }

    private fun decode(key: String, text: String): StoredRoute? {
        val lines = text.split('\n')
        if (lines.size < 4 || lines[0] != FORMAT || lines[1] != key) return null
        val pieces = lines.drop(3).map { line ->
            val parts = line.split(' ')
            val points = parts.drop(1).map { pair ->
                val (latitude, longitude) = pair.split(',')
                GeoPoint(latitude.toDouble(), longitude.toDouble())
            }
            if (points.size < 2) return null
            RoutePiece(points, offroad = parts[0] == OFFROAD)
        }
        return StoredRoute(OnlineRoute(pieces), complete = lines[2] == COMPLETE)
    }

    private companion object {
        const val FORMAT = "breadcrumbz-route-1"
        const val COMPLETE = "complete"
        const val PROVISIONAL = "provisional"
        const val ROAD = "R"
        const val OFFROAD = "O"
    }
}
