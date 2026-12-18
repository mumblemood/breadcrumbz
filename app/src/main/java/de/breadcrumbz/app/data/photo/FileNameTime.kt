package de.breadcrumbz.app.data.photo

import java.util.Calendar
import java.util.TimeZone

/**
 * Liest die Aufnahmezeit aus dem Dateinamen, wenn das Foto selbst keine Zeit
 * mehr mitbringt (z. B. nach dem Teilen aus Google Fotos). Typische Namen:
 *
 * - `PXL_20260812_143012345.jpg` (Pixel – Zeit in UTC)
 * - `IMG_20260812_143012.jpg`, `20260812_143012.jpg`, `IMG20260812143012.jpg`
 * - `Screenshot_20260812-143012.png`, `Screenshot_2026-08-12-14-30-12.png`
 * - `IMG-20260812-WA0001.jpg` (WhatsApp – nur das Datum, dann 12:00 Uhr)
 */
object FileNameTime {
    private val withTime = Regex(
        """(?<!\d)((?:19|20)\d{2})[-_]?(\d{2})[-_]?(\d{2})[-_ T]?(\d{2})[-_.:]?(\d{2})[-_.:]?(\d{2})""",
    )
    private val dateOnly = Regex("""(?<!\d)((?:19|20)\d{2})[-_]?(\d{2})[-_]?(\d{2})(?!\d)""")

    fun parse(fileName: String?): Long? {
        if (fileName.isNullOrBlank()) return null
        val name = fileName.substringAfterLast('/')
        val utc = name.startsWith("PXL_", ignoreCase = true)

        withTime.find(name)?.let { match ->
            val v = match.groupValues.drop(1).map { it.toInt() }
            build(v[0], v[1], v[2], v[3], v[4], v[5], utc)?.let { return it }
        }
        dateOnly.find(name)?.let { match ->
            val v = match.groupValues.drop(1).map { it.toInt() }
            return build(v[0], v[1], v[2], 12, 0, 0, utc = false)
        }
        return null
    }

    private fun build(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int,
        utc: Boolean,
    ): Long? {
        if (month !in 1..12 || day !in 1..31) return null
        if (hour !in 0..23 || minute !in 0..59 || second !in 0..59) return null
        val calendar = if (utc) {
            Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        } else {
            Calendar.getInstance()
        }
        calendar.isLenient = false
        calendar.clear()
        calendar.set(year, month - 1, day, hour, minute, second)
        val time = runCatching { calendar.timeInMillis }.getOrNull() ?: return null
        // Zukunftsdaten sind kein Aufnahmedatum.
        if (time > System.currentTimeMillis() + 24 * 60 * 60 * 1_000L) return null
        return time
    }
}
