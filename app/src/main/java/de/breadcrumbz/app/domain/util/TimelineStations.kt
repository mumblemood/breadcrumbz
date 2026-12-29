package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Ein Ereignis in Filmstreifen und Lupe: Eintrag, Foto, einzelner Pin oder Ticket. */
data class TimelineStation(
    val item: TimelineItem,
    /** Platz in der Reihe aller Elemente der zl. */
    val index: Int,
    /** Der eigene Pin oder der, an dem dieses Foto hängt. */
    val pin: TimelineItem?,
    val photoIds: List<String>,
    /** Nummer des Reisetags, ab 1. */
    val day: Int,
    val startsDay: Boolean,
)

/** [allItems]: auch die eingeklappten Elemente, sie halten die Tagesnummern fest. */
fun timelineStations(
    items: List<TimelineItem>,
    allItems: List<TimelineItem>,
    photosByEntry: Map<String, List<String>>,
): List<TimelineStation> {
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
    fun dayOf(item: TimelineItem) = format.format(Date(item.time))
    val days = (allItems + items).map(::dayOf).distinct().sorted()
    val result = mutableListOf<TimelineStation>()
    items.withIndex().groupBy { dayOf(it.value) }.toSortedMap().forEach { (day, inDay) ->
        val carriers = pinCarriers(inDay.map { it.value })
        val pinOf = inDay.map { it.value }.filter { it.id in carriers }.associateBy { carriers[it.id] }
        inDay.filter { it.value.id !in carriers }.forEachIndexed { at, (index, item) ->
            result.add(
                TimelineStation(
                    item = item,
                    index = index,
                    pin = when (item.kind) {
                        TimelineKind.PHOTO -> pinOf[item.id]
                        TimelineKind.TRANSIT -> null
                        else -> item.takeIf { it.stopId != null }
                    },
                    photoIds = when (item.kind) {
                        TimelineKind.ENTRY -> photosByEntry[item.entryId].orEmpty()
                        TimelineKind.PHOTO -> listOfNotNull(item.photoId)
                        else -> emptyList()
                    },
                    day = days.indexOf(day) + 1,
                    startsDay = at == 0,
                ),
            )
        }
    }
    return result
}

/**
 * Lage jedes Pins der Route in einer Zeitleiste. [xOf]: Lage einer Station.
 * Eingeklappte Pins liegen an ihrem Eintrag, siehe [stopPositions].
 */
fun stationPositions(
    stops: List<Stop>,
    stations: List<TimelineStation>,
    pinHosts: Map<String, String>,
    start: Float,
    end: Float,
    xOf: (Int) -> Float,
): List<Float> = stopPositions(
    known = stops.map { stop ->
        val entryId = pinHosts[stop.id] ?: stop.entryId
        val at = stations.indexOfFirst { it.pin?.stopId == stop.id }.takeIf { it >= 0 }
            ?: stations.indexOfFirst { it.item.stopId == stop.id }.takeIf { it >= 0 }
            ?: entryId?.let { id -> stations.indexOfFirst { it.item.entryId == id } }?.takeIf { it >= 0 }
        at?.let(xOf)
    },
    start = start,
    end = end,
)

/** Abschnitt (Pin n → n+1), der bei [x] gilt. An einem Pin schon der, der dort losgeht. */
fun legAt(stopXs: List<Float>, x: Float, reach: Float): Int =
    stopXs.indexOfLast { it <= x + reach }.coerceIn(0, (stopXs.size - 2).coerceAtLeast(0))

/** Nummer des Werts, der [x] am nächsten liegt; -1 bei leerer Liste. [xs] ist sortiert. */
fun nearestIndex(xs: List<Float>, x: Float): Int {
    if (xs.isEmpty()) return -1
    val found = xs.binarySearch(x)
    if (found >= 0) return found
    val next = -found - 1
    return when {
        next == 0 -> 0
        next > xs.lastIndex -> xs.lastIndex
        abs(x - xs[next - 1]) <= abs(xs[next] - x) -> next - 1
        else -> next
    }
}

private fun between(from: List<Float>, to: List<Float>, value: Float): Float {
    if (from.isEmpty()) return 0f
    val next = from.indexOfFirst { it >= value }
    if (next < 0) return to.last()
    if (next == 0) return to.first()
    val span = from[next] - from[next - 1]
    val part = if (span > 0f) (value - from[next - 1]) / span else 1f
    return to[next - 1] + (to[next] - to[next - 1]) * part
}

/** Anteil der Reise (0..1) beim Scrollstand [x]; [positions] gehört zu [xs]. */
fun fractionAt(xs: List<Float>, positions: List<Float>, x: Float): Float {
    val length = (positions.lastOrNull() ?: 0f) - (positions.firstOrNull() ?: 0f)
    if (length <= 0f) return 0f
    return ((between(xs, positions, x) - positions.first()) / length).coerceIn(0f, 1f)
}

/** Umkehrung von [fractionAt]. */
fun valueAt(xs: List<Float>, positions: List<Float>, fraction: Float): Float {
    if (positions.isEmpty()) return 0f
    val length = positions.last() - positions.first()
    return between(positions, xs, positions.first() + fraction.coerceIn(0f, 1f) * length)
}
