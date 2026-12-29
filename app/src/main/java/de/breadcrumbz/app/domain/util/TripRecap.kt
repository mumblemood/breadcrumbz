package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.Trip
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Zahlen für den Reise-Rückblick im Tagebuch. An- und Abreise zählen nicht, Transit extra. */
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
    /** Luftlinie im Transit, nicht in [kilometers] enthalten. */
    val transitKilometers: Double = 0.0,
    /** Davon: Tage, an denen es nur Transit gab. In [days] enthalten. */
    val transitDays: Int = 0,
) {
    val totalKilometers: Double get() = kilometers.sumOf { it.second }
    val hasDistance: Boolean get() = kilometers.isNotEmpty() || transitKilometers > 0.0
}

/** Null, solange die Reise noch leer ist. */
fun tripRecap(
    trip: Trip,
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
    storedModes: Map<String, TransportMode>,
    zone: ZoneId = ZoneId.systemDefault(),
    /** Gespeicherte Schlüssel der Transit-Abschnitte. */
    transit: Set<String> = emptySet(),
): TripRecap? {
    if (stops.isEmpty() && entries.isEmpty() && photos.isEmpty()) return null
    val range = tripTimeRange(stops, entries, photos)
    val outer = outerContent(stops, entries, photos)
    val start = trip.startDate ?: range.first
    val end = trip.endDate ?: range.second
    val visits = routeVisits(
        chronologicalStops(stops, entries, photos), storedModes, trip.defaultTransportMode,
    )
    val runs = transitRuns(visits, transit, entries, photos)
    val transfers = runs.content.stopIds
    return TripRecap(
        startDate = start,
        endDate = end,
        days = if (start != null && end != null) calendarDays(start, end, zone) else null,
        places = stops.filterNot { it.isArrivalDeparture || it.id in transfers }
            .map { it.title.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct().size,
        photos = photos.count { it.id !in outer.photoIds },
        entries = entries.count { it.id !in outer.entryIds },
        kilometers = kilometersByMode(visits, storedModes, trip.defaultTransportMode, runs.legKeys),
        transitKilometers = runs.sumOf { it.kilometers },
        transitDays = transitDays(runs, stops, entries, photos, outer, zone),
    )
}

/** Tage innerhalb der Transit-Fahrten, an denen sonst nichts auf der Reise war. */
private fun transitDays(
    runs: List<TransitRun>,
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
    outer: PinContent,
    zone: ZoneId,
): Int {
    if (runs.isEmpty()) return 0
    fun dayOf(time: Long) = Instant.ofEpochMilli(time).atZone(zone).toLocalDate().toEpochDay()
    val underway = runs.content
    val times = stopTimes(stops, entries, photos)
    val normal = buildSet {
        stops.filterNot { it.id in outer.stopIds || it.id in underway.stopIds }
            .forEach { add(dayOf(times.getValue(it.id))) }
        entries.filterNot { it.id in outer.entryIds || it.id in underway.entryIds }
            .forEach { entry -> entry.entryAt?.let { add(dayOf(it)) } }
        photos.filterNot { it.id in outer.photoIds || it.id in underway.photoIds }
            .forEach { photo -> photo.capturedAt?.let { add(dayOf(it)) } }
    }
    return runs.flatMap { run ->
        val first = times.getValue(realStopId(run.stations.first().id))
        val last = times.getValue(realStopId(run.stations.last().id))
        (dayOf(first)..dayOf(last)).filterNot { it in normal }
    }.distinct().size
}

private fun calendarDays(start: Long, end: Long, zone: ZoneId): Int {
    val first = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val last = Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
    return ChronoUnit.DAYS.between(first, last).toInt().coerceAtLeast(0) + 1
}

/** Zusammen dieselbe Strecke wie auf der Reise-Kachel, aufgeteilt nach Verkehrsmittel. */
private fun kilometersByMode(
    visits: List<Stop>,
    stored: Map<String, TransportMode>,
    default: TransportMode,
    transitLegs: Set<String>,
): List<Pair<TransportMode, Double>> {
    val legs = routeLegs(visits)
    val modes = legModes(legs, stored, default)
    // Fällt ein markierter Pin mitten in der Reise weg, gilt für die Lücke das
    // Verkehrsmittel, mit dem man am nächsten Pin ankommt.
    val arrivalModes = legs.associate { it.to.id to modes[it.key] }
    val inner = visits.filterNot { it.isArrivalDeparture }
    val meters = mutableMapOf<TransportMode, Double>()
    inner.zipWithNext { from, to ->
        val key = segmentKey(from.id, to.id)
        if (key in transitLegs) return@zipWithNext
        val mode = modes[key] ?: arrivalModes[to.id] ?: default
        meters[mode] = (meters[mode] ?: 0.0) + legMeters(from, to)
    }
    return meters.map { (mode, value) -> mode to value / 1_000.0 }
        .filter { it.second > 0.0 }
        .sortedByDescending { it.second }
}
