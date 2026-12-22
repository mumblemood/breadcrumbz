package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.TimelineItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Eine Zeile der senkrechten Zeitleiste: Tagesüberschrift oder Element. */
sealed interface TimelineRow {
    val key: String

    data class Day(override val key: String, val number: Int, val time: Long) : TimelineRow

    data class Element(val item: TimelineItem) : TimelineRow {
        override val key: String get() = item.id
    }
}

/**
 * Alle Elemente von früh nach spät, vor jedem neuen Tag eine Überschrift.
 * Gezählt wird wie in der waagerechten zl: nur Tage mit Inhalt.
 */
fun timelineRows(items: List<TimelineItem>): List<TimelineRow> {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
    var previousDay: String? = null
    var number = 0
    return buildList {
        items.sortedBy { it.time }.forEach { item ->
            val day = format.format(Date(item.time))
            if (day != previousDay) {
                previousDay = day
                number++
                add(TimelineRow.Day("day-$day", number, item.time))
            }
            add(TimelineRow.Element(item))
        }
    }
}

/**
 * Zeile zu einem zl-Schlüssel. Fotos in Einträgen („entryphoto-…“) haben keine
 * eigene Zeile; für sie zählt der Eintrag. -1, wenn nichts passt.
 */
fun rowIndexFor(
    rows: List<TimelineRow>,
    key: String?,
    photosByEntry: Map<String, List<String>>,
): Int {
    val photoId = key?.takeIf { it.startsWith("entryphoto-") }?.removePrefix("entryphoto-")
    val target = if (photoId != null) {
        photosByEntry.entries.firstOrNull { photoId in it.value }?.let { "entry-${it.key}" }
    } else {
        key
    }
    return rows.indexOfFirst { it.key == target }
}

/** Bilder zu zweit nebeneinander; ein übriges rückt mit in die letzte Reihe. */
fun <T> pairRows(items: List<T>): List<List<T>> {
    val rows = items.chunked(2)
    if (rows.size < 2 || rows.last().size == 2) return rows
    return rows.dropLast(2) + listOf(rows[rows.size - 2] + rows.last())
}
