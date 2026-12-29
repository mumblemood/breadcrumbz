package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop

/** Pins mit allem, was an ihnen hängt oder zwischen ihnen unterwegs entstanden ist. */
data class PinContent(
    val stopIds: Set<String>,
    val entryIds: Set<String>,
    val photoIds: Set<String>,
)

/**
 * Alles, was zur An- und Abreise gehört. Karte und Tagebuch zeigen es, aber es
 * zählt nirgends zur eigentlichen Reise: nicht bei Datum, Kilometern, Orten,
 * Ländern und Rückblick, nicht in Zeitleiste und Liste und nicht im Ausschnitt
 * der Gesamtansicht.
 */
fun outerContent(stops: List<Stop>, entries: List<Entry>, photos: List<Photo>): PinContent =
    contentOf(
        stopIds = stops.filter { it.isArrivalDeparture }.map { it.id }.toSet(),
        spans = tripEndSpans(stops, entries, photos),
        stops = stops,
        entries = entries,
        photos = photos,
    )

/**
 * Zu den Pins [stopIds] gehören alle Einträge und Fotos daran. Dazu kommt, was
 * keinen Pin hat, aber in einer der Zeitspannen [spans] unterwegs entstanden ist.
 */
internal fun contentOf(
    stopIds: Set<String>,
    spans: List<LongRange>,
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): PinContent {
    if (stopIds.isEmpty()) return PinContent(emptySet(), emptySet(), emptySet())
    fun underway(time: Long?) = time != null && spans.any { time in it }

    val allStopIds = stops.map { it.id }.toSet()
    val linkedToOuter = stops.filter { it.id in stopIds }.mapNotNull { it.entryId }.toSet()
    val linkedToInner = stops.filterNot { it.id in stopIds }.mapNotNull { it.entryId }.toSet()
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
    return PinContent(stopIds, entryIds, photoIds)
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
 * Abreise bestimmen den Ausschnitt nur, solange es sonst nichts gibt. Umstiege
 * im Transit ([transit]) gar nicht: Start und Ziel der Fahrt sind immer dabei.
 */
fun overviewPoints(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
    transit: List<TransitRun> = emptyList(),
): List<Pair<Double, Double>> {
    fun points(pins: List<Stop>, shots: List<Photo>) =
        pins.map { it.latitude to it.longitude } + shots.mapNotNull { photo ->
            photo.latitude?.let { latitude -> photo.longitude?.let { latitude to it } }
        }
    val outer = outerContent(stops, entries, photos)
    val underway = transit.content
    return points(
        stops.filterNot { it.id in outer.stopIds || it.id in underway.stopIds },
        photos.filterNot { it.id in outer.photoIds || it.id in underway.photoIds },
    ).ifEmpty { points(stops, photos) }
}
