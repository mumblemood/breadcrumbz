package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop

/**
 * Zeitraum der eigentlichen Reise. Als An-/Abreise markierte Pins zählen nicht
 * mit – genauso wenig wie Einträge und Fotos, die an diesen Pins hängen.
 * Zurückgegeben werden (frühester, letzter) Zeitpunkt; beide dürfen null sein.
 */
fun tripTimeRange(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): Pair<Long?, Long?> {
    val excludedStops: Set<String> = stops.filter { it.isArrivalDeparture }
        .map { it.id }.toSet()
    val excludedEntries = outerEntryIds(stops, entries)

    val times = mutableListOf<Long>()
    stops.filterNot { it.isArrivalDeparture }
        .mapNotNull { it.visitedAt }
        .let(times::addAll)
    entries.filterNot { it.id in excludedEntries }
        .mapNotNull { it.entryAt }
        .let(times::addAll)
    photos.filter { photo ->
        photo.stopId !in excludedStops && photo.entryId !in excludedEntries
    }.mapNotNull { it.capturedAt }
        .let(times::addAll)
    val sorted = times.sorted()
    return sorted.firstOrNull() to sorted.lastOrNull()
}

/**
 * Einträge an An-/Abreise-Pins. Eintrag und Pin können in beide Richtungen
 * verlinkt sein; beide Fälle zählen, sonst bliebe eine Abreise im Datum.
 */
fun outerEntryIds(stops: List<Stop>, entries: List<Entry>): Set<String> {
    val outer = stops.filter { it.isArrivalDeparture }
    val outerIds = outer.map { it.id }.toSet()
    return buildSet {
        outer.mapNotNullTo(this) { it.entryId }
        entries.filter { it.stopId in outerIds }.mapTo(this) { it.id }
    }
}
