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
 * Gezählt wird wie in der waagerechten zl: nur Tage mit Inhalt. [allItems]
 * enthält auch eingeklappte Pins, damit sich die Tagesnummern nie ändern.
 */
fun timelineRows(
    items: List<TimelineItem>,
    allItems: List<TimelineItem> = items,
): List<TimelineRow> {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
    var previousDay: String? = null
    val numbers = allItems.map { format.format(Date(it.time)) }.distinct().sorted()
        .withIndex().associate { (index, day) -> day to index + 1 }
    return buildList {
        items.sortedBy { it.time }.forEach { item ->
            val day = format.format(Date(item.time))
            if (day != previousDay) {
                previousDay = day
                add(TimelineRow.Day("day-$day", numbers[day] ?: 0, item.time))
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

/** Sichtbare Zeile der Liste: Nummer und Unterkante in Pixeln. */
data class VisibleRow(val index: Int, val bottom: Int)

/**
 * Wo steht man in der Liste? Das oberste Element, das unter der klebenden
 * Tagesüberschrift ([topPx]) noch zu sehen ist. Ganz unten zählt das letzte
 * Element, weil es nie bis nach oben rutschen kann.
 */
fun currentListKey(
    rows: List<TimelineRow>,
    visible: List<VisibleRow>,
    topPx: Int,
    atEnd: Boolean,
): String? {
    val elements = visible.filter { rows.getOrNull(it.index) is TimelineRow.Element }
        .sortedBy { it.index }
    val row = if (atEnd) {
        elements.lastOrNull()
    } else {
        elements.firstOrNull { it.bottom > topPx } ?: elements.lastOrNull()
    }
    return row?.let { rows[it.index].key }
}

/** Bilder zu zweit nebeneinander; ein übriges rückt mit in die letzte Reihe. */
fun <T> pairRows(items: List<T>): List<List<T>> {
    val rows = items.chunked(2)
    if (rows.size < 2 || rows.last().size == 2) return rows
    return rows.dropLast(2) + listOf(rows[rows.size - 2] + rows.last())
}
