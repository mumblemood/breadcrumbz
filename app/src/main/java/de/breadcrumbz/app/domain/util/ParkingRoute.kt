package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode

/*
 * Parkplatz-Pins: Nach einer Wanderung führt die Route von selbst zum Auto
 * zurück. Dafür kommt der Parkplatz ein zweites Mal in die Reihenfolge der
 * Route – nur berechnet, nie gespeichert. Auf der Karte bleibt es ein Pin.
 */

private const val RETURN_SUFFIX = "#zurueck"

/** Näher als das am Parkplatz: Man ist schon zurück, kein Rückweg nötig. */
private const val AT_PARKING_METERS = 30.0

/** Rückkehr zum Parkplatz – kein echter Pin, nur eine Station der Linie. */
val Stop.isParkingReturn: Boolean get() = id.endsWith(RETURN_SUFFIX)

/** Der echte Pin hinter einer Station der Linie. */
fun realStopId(id: String): String = id.removeSuffix(RETURN_SUFFIX)

/** Überträgt eine Pin-Umbenennung auch auf die Rückkehr zu diesem Pin. */
fun mapStopId(id: String, rename: (String) -> String?): String? =
    rename(realStopId(id))?.let { if (id.endsWith(RETURN_SUFFIX)) it + RETURN_SUFFIX else it }

/**
 * Reihenfolge der Linie: alle Pins und nach jeder Wanderung ab einem Parkplatz
 * die Rückkehr dorthin. Bedingung ist, dass man nicht zu Fuß angekommen ist und
 * der nächste Abschnitt zu Fuß geht. Die Wanderung endet vor dem ersten
 * Abschnitt mit einem anderen Verkehrsmittel oder am Ende der Reise.
 *
 * [ordered]: die Pins aus [chronologicalStops]. [stored]: gespeicherte
 * Verkehrsmittel je Abschnitt (Start>Ziel).
 */
fun routeVisits(
    ordered: List<Stop>,
    stored: Map<String, TransportMode>,
    default: TransportMode,
): List<Stop> {
    if (ordered.none { it.isParking }) return ordered
    fun walksFrom(index: Int): Boolean {
        val to = ordered.getOrNull(index + 1) ?: return false
        return (stored[segmentKey(ordered[index].id, to.id)] ?: default) == TransportMode.WALK
    }
    val result = mutableListOf<Stop>()
    var index = 0
    while (index < ordered.size) {
        val stop = ordered[index]
        result.add(stop)
        if (stop.isParking && (index == 0 || !walksFrom(index - 1)) && walksFrom(index)) {
            while (walksFrom(index)) {
                index++
                result.add(ordered[index])
            }
            val end = ordered[index]
            // Wer zu Fuß abreist, kommt nicht zum Parkplatz zurück.
            val leaves = end.isArrivalDeparture &&
                (index == ordered.lastIndex || !stop.isArrivalDeparture)
            val distance = haversineMeters(
                end.latitude, end.longitude, stop.latitude, stop.longitude,
            )
            if (!leaves && distance > AT_PARKING_METERS) {
                result.add(
                    stop.copy(
                        id = stop.id + RETURN_SUFFIX,
                        // Kein Eintrag, kein Punkt in der zl. An-/Abreise nur,
                        // wenn die ganze Wanderung dazugehört.
                        entryId = null,
                        isArrivalDeparture = stop.isArrivalDeparture && end.isArrivalDeparture,
                        showInTimeline = false,
                        isParking = false,
                    ),
                )
            }
        }
        index++
    }
    return result
}

/** Ein Abschnitt der Linie und die Pins, unter denen seine Wahl gespeichert ist. */
data class RouteLeg(
    val from: Stop,
    val to: Stop,
    val storedFromId: String,
    val storedToId: String,
) {
    /** Schlüssel für Karte, zl und Liste. */
    val key: String get() = segmentKey(from.id, to.id)

    /** Schlüssel in der Datenbank – immer aus echten Pins. */
    val storedKey: String get() = segmentKey(storedFromId, storedToId)
}

/**
 * Abschnitte zu [routeVisits]. Die Weiterfahrt vom Parkplatz ist unter
 * „letzter Fußpunkt > nächster Pin“ gespeichert, also dort, wo sie auch ohne
 * Parkplatz stünde. So bleibt die Wahl erhalten, wenn man die Markierung
 * setzt oder entfernt, und „Zu Fuß“ macht den Rückweg wieder rückgängig.
 */
fun routeLegs(visits: List<Stop>): List<RouteLeg> = (1 until visits.size).map { index ->
    val from = visits[index - 1]
    val to = visits[index]
    RouteLeg(
        from = from,
        to = to,
        storedFromId = if (from.isParkingReturn) visits[index - 2].id else from.id,
        storedToId = realStopId(to.id),
    )
}

/** Geltendes Verkehrsmittel je Abschnitt; der Rückweg ist ohne eigene Wahl zu Fuß. */
fun legModes(
    legs: List<RouteLeg>,
    stored: Map<String, TransportMode>,
    default: TransportMode,
): Map<String, TransportMode> = legs.associate { leg ->
    leg.key to (
        stored[leg.storedKey] ?: if (leg.to.isParkingReturn) TransportMode.WALK else default
        )
}

/**
 * Pins aus [routeVisits] ohne An-/Abreise, geteilt an jedem ausgeblendeten
 * Abschnitt. [hidden]: gespeicherte Schlüssel ([RouteLeg.storedKey]).
 */
fun visibleRuns(visits: List<Stop>, hidden: Set<String>): List<List<Stop>> {
    val runs = mutableListOf(mutableListOf<Stop>())
    val legs = routeLegs(visits)
    visits.forEachIndexed { index, stop ->
        if (index > 0 && legs[index - 1].storedKey in hidden) runs.add(mutableListOf())
        if (!stop.isArrivalDeparture) runs.last().add(stop)
    }
    return runs.filter { it.isNotEmpty() }
}
