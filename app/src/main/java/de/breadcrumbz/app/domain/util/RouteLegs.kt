package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop

/**
 * Lage aller Pins entlang der zl, von links nach rechts nie rückwärts.
 * [known] ist null, wenn ein Pin dort keinen eigenen Punkt hat: am Rand gilt
 * dann [start] bzw. [end], dazwischen wird gleichmäßig aufgeteilt. So bekommt
 * jeder Abschnitt der Karte auch in der zl sein eigenes Stück Linie.
 */
fun stopPositions(known: List<Float?>, start: Float, end: Float): List<Float> {
    if (known.isEmpty()) return emptyList()
    val fixed = known.toMutableList()
    if (fixed.first() == null) fixed[0] = start
    if (fixed.last() == null) fixed[fixed.lastIndex] = end
    var highest = start
    for (index in fixed.indices) {
        val value = fixed[index] ?: continue
        highest = maxOf(highest, minOf(value, end))
        fixed[index] = highest
    }
    val result = mutableListOf<Float>()
    var index = 0
    while (index < fixed.size) {
        val value = fixed[index]
        if (value != null) {
            result.add(value)
            index++
            continue
        }
        val from = result.last()
        val next = (index until fixed.size).first { fixed[it] != null }
        val to = fixed[next] ?: end
        val gaps = next - index + 1
        for (step in 1 until gaps) result.add(from + (to - from) * step / gaps)
        index = next
    }
    return result
}

/** Nummern der Abschnitte (Pin n → Pin n+1) ober- und unterhalb einer Listenzeile. */
data class RowLegs(
    val above: Int?,
    val below: Int?,
    /** Beginnt hier ein neuer Abschnitt? Dann bekommt er hier sein Symbol. */
    val startsLeg: Boolean,
)

/**
 * Ordnet jeder Zeile der senkrechten zl die Abschnitte der Route zu.
 * [hosts]: eingeklappte Pins (Pin-ID → Eintrag-ID) zählen zur Zeile ihres Eintrags.
 */
fun rowLegs(
    rows: List<TimelineRow>,
    stops: List<Stop>,
    hosts: Map<String, String> = emptyMap(),
): List<RowLegs> {
    val lastLeg = stops.size - 2
    if (lastLeg < 0) return rows.map { RowLegs(null, null, startsLeg = false) }
    // Jeder Pin gehört zur ersten Zeile, die ihn zeigt – wie in der zl.
    val stopsOfRow = stops.indices.groupBy { index ->
        val stop = stops[index]
        val own = rows.indexOfFirst { it is TimelineRow.Element && it.item.stopId == stop.id }
        val entryId = hosts[stop.id] ?: stop.entryId
        if (own >= 0 || entryId == null) {
            own
        } else {
            rows.indexOfFirst { it is TimelineRow.Element && it.item.entryId == entryId }
        }
    }
    var current = 0
    return rows.indices.map { row ->
        val here = stopsOfRow[row]
        if (here == null) {
            RowLegs(current, current, startsLeg = false)
        } else {
            val above = (here.min() - 1).coerceAtLeast(0)
            current = here.max().coerceAtMost(lastLeg)
            RowLegs(above, current, startsLeg = here.max() <= lastLeg)
        }
    }
}
