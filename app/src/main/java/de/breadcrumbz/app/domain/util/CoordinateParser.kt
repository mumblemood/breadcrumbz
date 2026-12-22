package de.breadcrumbz.app.domain.util

/**
 * Erkennt eingetippte Koordinaten, z. B.
 * „48.1372, 11.5756“, „48,1372 11,5756“, „48.1372° N, 11.5756° E“
 * oder „48°8'14"N 11°34'32"E“. Gibt (Breite, Länge) zurück oder null.
 */
object CoordinateParser {
    private val decimal = Regex(
        """^\s*([-+]?\d{1,2}(?:[.,]\d+)?)\s*°?\s*([NSns])?\s*[,;\s]\s*([-+]?\d{1,3}(?:[.,]\d+)?)\s*°?\s*([EWOewo])?\s*$""",
    )
    private val dms = Regex(
        """(\d{1,3})\s*°\s*(\d{1,2})\s*['′]\s*(\d{1,2}(?:[.,]\d+)?)?\s*(?:["″]|'')?\s*([NSEWOnsewo])""",
    )

    fun parse(text: String): Pair<Double, Double>? {
        val input = text.trim()
        if (input.isEmpty()) return null

        dms.findAll(input).toList().takeIf { it.size == 2 }?.let { parts ->
            var lat: Double? = null
            var lon: Double? = null
            parts.forEach { match ->
                val (deg, min, sec, dir) = match.destructured
                val value = deg.toDouble() + min.toDouble() / 60.0 +
                    (sec.replace(',', '.').toDoubleOrNull() ?: 0.0) / 3600.0
                when (dir.uppercase()) {
                    "N" -> lat = value
                    "S" -> lat = -value
                    "E", "O" -> lon = value
                    "W" -> lon = -value
                }
            }
            val la = lat
            val lo = lon
            if (la != null && lo != null && valid(la, lo)) return la to lo
        }

        val match = decimal.find(input) ?: return null
        val (latText, latDir, lonText, lonDir) = match.destructured
        var lat = latText.replace(',', '.').toDoubleOrNull() ?: return null
        var lon = lonText.replace(',', '.').toDoubleOrNull() ?: return null
        if (latDir.equals("S", ignoreCase = true)) lat = -kotlin.math.abs(lat)
        if (lonDir.equals("W", ignoreCase = true)) lon = -kotlin.math.abs(lon)
        return if (valid(lat, lon)) lat to lon else null
    }

    private fun valid(lat: Double, lon: Double) = lat in -90.0..90.0 && lon in -180.0..180.0
}
