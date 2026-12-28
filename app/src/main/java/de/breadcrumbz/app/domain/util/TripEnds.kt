package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop

/*
 * An- und Abreise: höchstens der erste und der letzte Pin der Reise tragen die
 * Markierung. Welche Rolle ein markierter Pin hat, ergibt sich nur aus seiner
 * Lage in der Route – gespeichert ist allein das Häkchen.
 */

enum class TripEnd { ARRIVAL, DEPARTURE }

/** Ein neuer Anfang oder ein neues Ende liegt so weit neben dem Rest der Reise. */
private const val END_GAP_MS = 3L * 60L * 60L * 1000L

data class TripEnds(
    val arrival: Stop?,
    val departure: Stop?,
    /** Markiert, liegt aber zeitlich mitten in der Reise. */
    val stray: List<Stop>,
) {
    fun at(end: TripEnd): Stop? = if (end == TripEnd.ARRIVAL) arrival else departure
}

/** [ordered]: die Pins aus [chronologicalStops]. */
fun tripEnds(ordered: List<Stop>): TripEnds {
    val arrival = ordered.firstOrNull()?.takeIf { it.isArrivalDeparture }
    val departure = ordered.lastOrNull()?.takeIf { it.isArrivalDeparture && it.id != arrival?.id }
    return TripEnds(
        arrival = arrival,
        departure = departure,
        stray = ordered.filter {
            it.isArrivalDeparture && it.id != arrival?.id && it.id != departure?.id
        },
    )
}

/**
 * Der vorhandene erste bzw. letzte Pin, der An- oder Abreise werden kann.
 * Mindestens ein Pin der eigentlichen Reise muss danach übrig bleiben.
 */
fun tripEndCandidate(end: TripEnd, ordered: List<Stop>): Stop? {
    if (ordered.count { !it.isArrivalDeparture } < 2) return null
    val stop = if (end == TripEnd.ARRIVAL) ordered.first() else ordered.last()
    return stop.takeIf { !it.isArrivalDeparture }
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

/** Bleibt die Anreise mit dieser Zeit der erste bzw. die Abreise der letzte Pin? */
fun fitsTripEnd(end: TripEnd, stopId: String, time: Long, stopTimes: Map<String, Long>): Boolean =
    stopTimes.filterKeys { it != stopId }.values.all {
        if (end == TripEnd.ARRIVAL) time < it else time > it
    }

/**
 * An- und Abreise nach einer reinen Umsortierung: Die Rollen wandern an die
 * neuen Endpunkte. War eine Seite frei und rückt ein schon markierter Pin aus
 * der Mitte dorthin, behält er seine Markierung und übernimmt die Rolle.
 */
fun tripEndsAfterReorder(
    oldIds: List<String>,
    newIds: List<String>,
    flagged: Set<String>,
): Pair<String?, String?> {
    val oldFirst = oldIds.firstOrNull()
    val oldLast = oldIds.lastOrNull()
    val newFirst = newIds.firstOrNull()
    val newLast = newIds.lastOrNull()
    val hadArrival = oldFirst in flagged
    val hadDeparture = oldLast in flagged && oldLast != oldFirst
    val arrival = newFirst?.takeIf { hadArrival || (it in flagged && it != oldLast) }
    val departure = newLast?.takeIf { hadDeparture || (it in flagged && it != oldFirst) }
    // Bei einem Pin gibt es nur eine Rolle. Zwei Rollen auf demselben Pin
    // wären bei der nächsten Reihenfolgeänderung nicht mehr zuzuordnen.
    return arrival to departure?.takeIf { it != arrival }
}
