package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.Trip
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Zahlen für den Reise-Rückblick im Tagebuch. An- und Abreise zählen nicht. */
data class TripRecap(
    val startDate: Long?,
    val endDate: Long?,
    /** Kalendertage vom ersten bis zum letzten Tag, beide mitgezählt. */
    val days: Int?,
    val places: Int,
    val photos: Int,
    val entries: Int,
    /** Luftlinie je Verkehrsmittel, längste Strecke zuerst. */
    val kilometers: List<Pair<TransportMode, Double>>,
) {
    val totalKilometers: Double get() = kilometers.sumOf { it.second }
}

/** Null, solange die Reise noch leer ist. */
fun tripRecap(
    trip: Trip,
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
    storedModes: Map<String, TransportMode>,
    zone: ZoneId = ZoneId.systemDefault(),
): TripRecap? {
    if (stops.isEmpty() && entries.isEmpty() && photos.isEmpty()) return null
    val range = tripTimeRange(stops, entries, photos)
    val outer = outerContent(stops, entries, photos)
    val start = trip.startDate ?: range.first
    val end = trip.endDate ?: range.second
    return TripRecap(
        startDate = start,
        endDate = end,
        days = if (start != null && end != null) calendarDays(start, end, zone) else null,
        places = stops.filterNot { it.isArrivalDeparture }
            .map { it.title.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct().size,
        photos = photos.count { it.id !in outer.photoIds },
        entries = entries.count { it.id !in outer.entryIds },
        kilometers = kilometersByMode(
            chronologicalStops(stops, entries, photos), storedModes, trip.defaultTransportMode,
        ),
    )
}

private fun calendarDays(start: Long, end: Long, zone: ZoneId): Int {
    val first = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val last = Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(first, last).toInt().coerceAtLeast(0) + 1
}

/** Zusammen dieselbe Strecke wie auf der Reise-Kachel, aufgeteilt nach Verkehrsmittel. */
private fun kilometersByMode(
    ordered: List<Stop>,
    stored: Map<String, TransportMode>,
    default: TransportMode,
): List<Pair<TransportMode, Double>> {
    val visits = routeVisits(ordered, stored, default)
    val legs = routeLegs(visits)
    val modes = legModes(legs, stored, default)
    // Fällt ein markierter Pin mitten in der Reise weg, gilt für die Lücke das
    // Verkehrsmittel, mit dem man am nächsten Pin ankommt.
    val arrivalModes = legs.associate { it.to.id to modes[it.key] }
    val inner = visits.filterNot { it.isArrivalDeparture }
    val meters = mutableMapOf<TransportMode, Double>()
    inner.zipWithNext { from, to ->
        val mode = modes[segmentKey(from.id, to.id)] ?: arrivalModes[to.id] ?: default
        val distance = haversineMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        meters[mode] = (meters[mode] ?: 0.0) + distance
    }
    return meters.map { (mode, value) -> mode to value / 1_000.0 }
        .filter { it.second > 0.0 }
        .sortedByDescending { it.second }
}
