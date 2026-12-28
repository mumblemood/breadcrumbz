package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop

/*
 * An- und Abreise: Die markierten Pins am Anfang der Route sind die Anreise,
 * die am Ende die Abreise. Beide dürfen aus mehreren Strecken bestehen, z. B.
 * Zuhause → Flughafen → Umstieg → Reise. Die Rolle ergibt sich nur aus der Lage
 * in der Route – gespeichert ist allein das Häkchen am Pin.
 *
 * Eine Strecke zählt zur Anreise, wenn ihr Startpin dazugehört, und zur
 * Abreise, wenn ihr Zielpin dazugehört.
 */

enum class TripEnd { ARRIVAL, DEPARTURE }

/** Ein neuer Anfang oder ein neues Ende liegt so weit neben dem Rest der Reise. */
private const val END_GAP_MS = 3L * 60L * 60L * 1000L

/** Beide Listen in Reiserichtung. */
data class TripEnds(
    val arrival: List<Stop>,
    val departure: List<Stop>,
    /** Markiert, liegt aber zeitlich mitten in der Reise. */
    val stray: List<Stop>,
) {
    fun at(end: TripEnd): List<Stop> = if (end == TripEnd.ARRIVAL) arrival else departure

    /** Startort der Anreise bzw. Zielort der Abreise. */
    fun outermost(end: TripEnd): Stop? =
        if (end == TripEnd.ARRIVAL) arrival.firstOrNull() else departure.lastOrNull()
}

/** [ordered]: die Pins aus [chronologicalStops]. */
fun tripEnds(ordered: List<Stop>): TripEnds {
    val leading = ordered.takeWhile { it.isArrivalDeparture }
    // Nur markierte Pins: Der letzte ist die Abreise, sobald es zwei gibt.
    if (leading.size == ordered.size) {
        return if (ordered.size < 2) {
            TripEnds(leading, emptyList(), emptyList())
        } else {
            TripEnds(ordered.dropLast(1), ordered.takeLast(1), emptyList())
        }
    }
    val trailing = ordered.takeLastWhile { it.isArrivalDeparture }
    return TripEnds(
        arrival = leading,
        departure = trailing,
        stray = ordered.subList(leading.size, ordered.size - trailing.size)
            .filter { it.isArrivalDeparture },
    )
}

/** Nummern der Strecken (Pin n → Pin n+1), die zur An- oder Abreise zählen. */
fun outerLegs(ordered: List<Stop>): Set<Int> {
    val ends = tripEnds(ordered)
    val legs = ordered.size - 1
    return (0 until legs)
        .filter { it < ends.arrival.size || it >= legs - ends.departure.size }
        .toSet()
}

/**
 * Pin, der die An- oder Abreise um eine Strecke verlängert: der erste bzw.
 * letzte Pin der eigentlichen Reise. Mindestens einer muss danach übrig bleiben.
 */
fun tripEndCandidate(end: TripEnd, ordered: List<Stop>): Stop? {
    if (ordered.count { !it.isArrivalDeparture } < 2) return null
    val ends = tripEnds(ordered)
    return if (end == TripEnd.ARRIVAL) {
        ordered[ends.arrival.size]
    } else {
        ordered[ordered.lastIndex - ends.departure.size]
    }
}

/**
 * Häkchen einer Strecke: true/false = zählt (nicht) zur An- bzw. Abreise,
 * null = kein Häkchen, weil die Strecke nicht an sie anschließt.
 */
fun legCountsTo(end: TripEnd, fromId: String, toId: String, ordered: List<Stop>): Boolean? {
    val ends = tripEnds(ordered)
    val from = ordered.indexOfFirst { it.id == fromId }
    if (from < 0 || ordered.getOrNull(from + 1)?.id != toId) return null
    val stop = ordered[if (end == TripEnd.ARRIVAL) from else from + 1]
    if (stop in ends.at(end)) return true
    // Bei nur zwei Pins darf dieselbe Strecke An- und Abreise sein.
    val isOutermost = if (end == TripEnd.ARRIVAL) from == 0 else from + 1 == ordered.lastIndex
    val opposite = if (end == TripEnd.ARRIVAL) ends.departure else ends.arrival
    val next = tripEndCandidate(end, ordered)?.id == stop.id
    return if (next || (isOutermost && stop !in opposite)) false else null
}

/** Markierte Pins, nachdem das Häkchen einer Strecke gesetzt oder entfernt wurde. */
fun withLegCounting(
    end: TripEnd,
    fromId: String,
    toId: String,
    counts: Boolean,
    ordered: List<Stop>,
): Set<String> {
    val ends = tripEnds(ordered)
    val ids = ordered.map { it.id }
    val arrival = ends.arrival.map { it.id }
    val departure = ends.departure.map { it.id }
    return if (end == TripEnd.ARRIVAL) {
        ids.take(ids.indexOf(fromId) + if (counts) 1 else 0) + departure
    } else {
        arrival + ids.drop(ids.indexOf(toId) + if (counts) 0 else 1)
    }.toSet()
}

/**
 * Zeit, mit der ein Pin sicher vor (Anreise) bzw. nach (Abreise) allen Pins,
 * Einträgen und Fotos liegt. In einer leeren Reise: jetzt.
 */
fun timeForTripEnd(
    end: TripEnd,
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
    now: Long = System.currentTimeMillis(),
): Long {
    val (start, finish) = tripTimeRange(stops, entries, photos)
    val times = stopTimes(stops, entries, photos).values + listOfNotNull(start, finish)
    return when {
        times.isEmpty() -> now
        end == TripEnd.ARRIVAL -> times.min() - END_GAP_MS
        else -> times.max() + END_GAP_MS
    }
}

/**
 * Platz eines Zwischenstopps: hinter dem Startort der Anreise bzw. vor dem
 * Zielort der Abreise, dort, wo er den kleinsten Umweg macht. Zurück kommt die
 * Nummer des Pins, vor dem er steht. null = keine An-/Abreise oder keine Reise.
 */
fun stopoverPosition(
    end: TripEnd,
    latitude: Double,
    longitude: Double,
    ordered: List<Stop>,
): Int? {
    val ends = tripEnds(ordered)
    if (ends.at(end).isEmpty() || ordered.all { it.isArrivalDeparture }) return null
    val positions = if (end == TripEnd.ARRIVAL) {
        1..ends.arrival.size
    } else {
        ordered.size - ends.departure.size..ordered.lastIndex
    }
    return positions.minByOrNull { position ->
        val before = ordered[position - 1]
        val after = ordered[position]
        haversineMeters(before.latitude, before.longitude, latitude, longitude) +
            haversineMeters(latitude, longitude, after.latitude, after.longitude) -
            haversineMeters(before.latitude, before.longitude, after.latitude, after.longitude)
    }
}

/** Bleibt der Pin mit dieser Zeit Teil der Anreise bzw. der Abreise? */
fun fitsTripEnd(
    end: TripEnd,
    stopId: String,
    time: Long,
    ordered: List<Stop>,
    stopTimes: Map<String, Long>,
): Boolean {
    val same = tripEnds(ordered).at(end).map { it.id }.toSet()
    return ordered.filter { it.id != stopId && it.id !in same }.all { other ->
        val otherTime = stopTimes[other.id] ?: other.createdAt
        if (end == TripEnd.ARRIVAL) time < otherTime else time > otherTime
    }
}

/**
 * Markierte Pins nach einer reinen Umsortierung. Was am Rand zusammenhängt,
 * bleibt An- bzw. Abreise. Rückt ein anderer Pin ganz nach außen, wandert die
 * Rolle an ihn. Ein markierter Pin mitten in der Reise verliert sie.
 */
fun outerStopsAfterReorder(old: List<Stop>, newIds: List<String>): Set<String> {
    val ends = tripEnds(old)
    val flagged = old.filter { it.isArrivalDeparture }.map { it.id }.toSet()
    val oldArrival = ends.arrival.map { it.id }.toSet()
    val oldDeparture = ends.departure.map { it.id }.toSet()
    val arrival = newIds.takeWhile { it in flagged && it !in oldDeparture }
        .ifEmpty { newIds.take(if (oldArrival.isEmpty()) 0 else 1) }
    val departure = newIds.takeLastWhile { it in flagged && it !in oldArrival }
        .ifEmpty { newIds.takeLast(if (oldDeparture.isEmpty()) 0 else 1) }
    return (arrival + departure).toSet()
}
