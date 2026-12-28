package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop

/**
 * Alles, was zur An- und Abreise gehört. Karte und Tagebuch zeigen es, aber es
 * zählt nirgends zur eigentlichen Reise: nicht bei Datum, Kilometern, Orten,
 * Ländern und Rückblick, nicht in Zeitleiste und Liste und nicht im Ausschnitt
 * der Gesamtansicht.
 */
data class OuterContent(
    val stopIds: Set<String>,
    val entryIds: Set<String>,
    val photoIds: Set<String>,
)

/**
 * Zur An-/Abreise gehören ihre Pins mit allen Einträgen und Fotos daran. Dazu
 * kommt, was keinen Pin hat, aber unterwegs zwischen ihren Pins entstanden ist.
 */
fun outerContent(stops: List<Stop>, entries: List<Entry>, photos: List<Photo>): OuterContent {
    val outer = stops.filter { it.isArrivalDeparture }
    if (outer.isEmpty()) return OuterContent(emptySet(), emptySet(), emptySet())
    val stopIds = outer.map { it.id }.toSet()
    val spans = tripEndSpans(stops, entries, photos)
    fun underway(time: Long?) = time != null && spans.any { time in it }

    val allStopIds = stops.map { it.id }.toSet()
    val linkedToOuter = outer.mapNotNull { it.entryId }.toSet()
    val linkedToInner = stops.filterNot { it.isArrivalDeparture }.mapNotNull { it.entryId }.toSet()
    val entryIds = entries.filter { entry ->
        // Eintrag und Pin können in beide Richtungen verlinkt sein. Es gilt der
        // eigene Ort des Eintrags: Liegt der in der Reise, holt ihn eine
        // Zwischenstation, die zur Anreise zählt, nicht aus der Reise heraus.
        val place = entry.stopId?.takeIf { it in allStopIds }
        when {
            place != null -> place in stopIds
            entry.id in linkedToInner -> false
            entry.id in linkedToOuter -> true
            else -> underway(entry.entryAt)
        }
    }.map { it.id }.toSet()

    val photoIds = photos.filter { photo ->
        photo.stopId in stopIds || photo.entryId in entryIds ||
            (photo.stopId == null && photo.entryId == null && underway(photo.capturedAt))
    }.map { it.id }.toSet()
    return OuterContent(stopIds, entryIds, photoIds)
}

/** Zeit vom ersten bis zum letzten Pin der Anreise und der Abreise, ab zwei Pins. */
private fun tripEndSpans(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): List<LongRange> {
    if (stops.count { it.isArrivalDeparture } < 2) return emptyList()
    val times = stopTimes(stops, entries, photos)
    val ends = tripEnds(chronologicalStops(stops, entries, photos))
    return listOf(ends.arrival, ends.departure).filter { it.size > 1 }
        .map { times.getValue(it.first().id)..times.getValue(it.last().id) }
}

/**
 * Entsteht ein Pin mit dieser Zeit zwischen zwei Pins der An- oder Abreise?
 * Dann gehört er dazu – sonst würde er ihre Strecken auseinanderreißen.
 */
fun insideTripEnd(
    time: Long?,
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): Boolean = time != null &&
    tripEndSpans(stops, entries, photos).any { time > it.first && time < it.last }

/**
 * Zeitraum der eigentlichen Reise, ohne An- und Abreise ([outerContent]).
 * Zurückgegeben werden (frühester, letzter) Zeitpunkt; beide dürfen null sein.
 */
fun tripTimeRange(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): Pair<Long?, Long?> {
    val outer = outerContent(stops, entries, photos)
    val times = stops.filterNot { it.id in outer.stopIds }.mapNotNull { it.visitedAt } +
        entries.filterNot { it.id in outer.entryIds }.mapNotNull { it.entryAt } +
        photos.filterNot { it.id in outer.photoIds }.mapNotNull { it.capturedAt }
    return times.minOrNull() to times.maxOrNull()
}

/**
 * Orte (Breite, Länge), die in der Gesamtansicht zu sehen sein sollen. An- und
 * Abreise bestimmen den Ausschnitt nur, solange es sonst nichts gibt.
 */
fun overviewPoints(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): List<Pair<Double, Double>> {
    fun points(pins: List<Stop>, shots: List<Photo>) =
        pins.map { it.latitude to it.longitude } + shots.mapNotNull { photo ->
            photo.latitude?.let { latitude -> photo.longitude?.let { latitude to it } }
        }
    val outer = outerContent(stops, entries, photos)
    return points(
        stops.filterNot { it.id in outer.stopIds },
        photos.filterNot { it.id in outer.photoIds },
    ).ifEmpty { points(stops, photos) }
}
