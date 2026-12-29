package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind

/*
 * Transit: Strecken mitten in der Reise, die nur von einem Ort zum nächsten
 * bringen. Sie zählen getrennt von der Reise. Gespeichert ist allein das
 * Häkchen am Abschnitt. Aufeinanderfolgende Transit-Strecken gehören zusammen,
 * die Pins dazwischen sind Umstiege: Sie zählen nicht als Orte oder Länder,
 * ihre Fotos und Einträge aber ganz normal.
 */

/** Zusammenhängende Transit-Strecken. */
data class TransitRun(
    /** Bleibt gleich, solange die erste Strecke gleich bleibt. */
    val id: String,
    /** Alle Stationen vom Start bis zum Ziel, in Reiserichtung. */
    val stations: List<Stop>,
    /** Abschnitte ([RouteLeg.key]). */
    val legKeys: Set<String>,
    /** Luftlinie. */
    val kilometers: Double,
    /** Umstiege und was dort oder zwischen ihnen entstanden ist. */
    val content: PinContent,
)

/** Alle Transit-Abschnitte ([RouteLeg.key]) dieser Strecken. */
val List<TransitRun>.legKeys: Set<String> get() = flatMapTo(mutableSetOf()) { it.legKeys }

/** Alle Umstiege samt ihren Einträgen und Fotos. */
val List<TransitRun>.content: PinContent
    get() = PinContent(
        stopIds = flatMapTo(mutableSetOf()) { it.content.stopIds },
        entryIds = flatMapTo(mutableSetOf()) { it.content.entryIds },
        photoIds = flatMapTo(mutableSetOf()) { it.content.photoIds },
    )

/**
 * [visits]: Stationen aus [routeVisits]. [transit]: gespeicherte Schlüssel
 * ([RouteLeg.storedKey]). Was zur An- oder Abreise gehört, ist nie Transit.
 */
fun transitRuns(
    visits: List<Stop>,
    transit: Set<String>,
    entries: List<Entry>,
    photos: List<Photo>,
): List<TransitRun> {
    if (transit.isEmpty()) return emptyList()
    val groups = mutableListOf<MutableList<RouteLeg>>()
    var joins = false
    routeLegs(visits).forEach { leg ->
        val counts = leg.storedKey in transit &&
            !leg.from.isArrivalDeparture && !leg.to.isArrivalDeparture
        if (counts) {
            if (!joins) groups.add(mutableListOf())
            groups.last().add(leg)
        }
        joins = counts
    }
    if (groups.isEmpty()) return emptyList()

    // Kommt ein Pin noch an anderer Stelle vor (Parkplatz), bleibt er ein Ort der Reise.
    val transfers = groups.map { legs -> legs.drop(1).map { it.from } }
    val uses = visits.groupingBy { realStopId(it.id) }.eachCount()
    val transferUses = transfers.flatten().groupingBy { realStopId(it.id) }.eachCount()
    val stops = visits.filterNot { it.isParkingReturn }
    val times = stopTimes(stops, entries, photos)
    return groups.mapIndexed { index, legs ->
        val stopIds = transfers[index].map { realStopId(it.id) }
            .filter { uses[it] == transferUses[it] }.toSet()
        val between = stopIds.mapNotNull { times[it] }
        TransitRun(
            id = legs.first().storedKey,
            stations = listOf(legs.first().from) + legs.map { it.to },
            legKeys = legs.mapTo(mutableSetOf()) { it.key },
            kilometers = legs.sumOf { legMeters(it.from, it.to) } / 1_000.0,
            content = contentOf(
                stopIds = stopIds,
                spans = if (between.size > 1) listOf(between.min()..between.max()) else emptyList(),
                stops = stops,
                entries = entries,
                photos = photos,
            ),
        )
    }
}

internal fun legMeters(from: Stop, to: Stop): Double =
    haversineMeters(from.latitude, from.longitude, to.latitude, to.longitude)

/** Luftlinie der eigentlichen Reise in km: ohne An-/Abreise und ohne Transit. */
fun tripKilometers(visits: List<Stop>, transitLegs: Set<String>): Double =
    visits.filterNot { it.isArrivalDeparture }.zipWithNext()
        .filterNot { (from, to) -> segmentKey(from.id, to.id) in transitLegs }
        .sumOf { (from, to) -> legMeters(from, to) } / 1_000.0

/**
 * Setzt vor jede Transit-Fahrt ihr Ticket und merkt bei den Elementen unterwegs,
 * unter welchem Ticket sie ein- und ausklappen. Das Ticket übernimmt die Zeit
 * seines Nachfolgers, damit nie ein zusätzlicher Tag entsteht.
 * [items] ist nach Zeit sortiert, das Ergebnis auch.
 */
fun withTransit(items: List<TimelineItem>, runs: List<TransitRun>): List<TimelineItem> {
    if (runs.isEmpty() || items.isEmpty()) return items
    val result = items.toMutableList()
    runs.forEach { run ->
        fun isUnderway(item: TimelineItem): Boolean {
            // Zwischenstationen eines Eintrags klappen mit ihm ein und aus.
            if (item.hostEntryId != null && item.hostEntryId !in run.content.entryIds) return false
            return when (item.kind) {
                TimelineKind.STOP -> item.stopId in run.content.stopIds
                TimelineKind.ENTRY -> item.entryId in run.content.entryIds
                TimelineKind.PHOTO -> item.photoId in run.content.photoIds
                TimelineKind.TRANSIT -> false
            }
        }
        val underway = result.indices.filter { isUnderway(result[it]) }
        underway.forEach { result[it] = result[it].copy(transitId = run.id) }
        val to = run.stations.last()
        val at = underway.firstOrNull()
            ?: result.indexOfFirst { !to.isParkingReturn && it.stopId == to.id }.takeIf { it >= 0 }
            ?: (result.indexOfLast { it.stopId == realStopId(run.stations.first().id) } + 1)
                .takeIf { it > 0 }
            ?: result.size
        result.add(
            at,
            TimelineItem(
                id = "transit-${run.id}",
                time = (result.getOrNull(at) ?: result.last()).time,
                kind = TimelineKind.TRANSIT,
                title = "Transit",
                subtitle = "",
                stopId = null,
                entryId = null,
                photoId = null,
                hasLocation = true,
                pinCount = if (underway.isEmpty()) 0 else run.stations.size - 2,
                kilometers = run.kilometers,
                transitId = run.id,
            ),
        )
    }
    return result
}
