package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource

/**
 * Welche Pins sind Zwischenstationen eines Tagebucheintrags? Pin-ID → Eintrag-ID.
 * In zl und Liste lassen sie sich dort ein- und ausklappen. Dazu gehören:
 * 1. Pins, die dem Eintrag zugeordnet sind, aber nicht sein eigener Ort sind,
 * 2. Foto-Pins, deren Bilder in den Eintrag gewandert sind,
 * 3. Pins, die zeitlich zwischen dem ersten und letzten Bild liegen.
 * Der eigene Ort eines Eintrags und An-/Abreise gehören nie dazu.
 */
fun pinHosts(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
): Map<String, String> {
    val ownPlaces = entries.mapNotNull { it.stopId }.toSet()
    val entryIds = entries.map { it.id }.toSet()
    val photosByEntry = photos.filter { it.entryId in entryIds }.groupBy { it.entryId.orEmpty() }
    // Hängt noch ein loses Foto am Pin, ist es dessen Pin und nicht übrig geblieben.
    val stopsWithLoosePhoto = photos.filter { it.entryId == null }.mapNotNull { it.stopId }.toSet()
    // Kürzeste Zeitspanne zuerst: bei Überschneidung gewinnt der engere Eintrag.
    val spans = photosByEntry.mapNotNull { (entryId, list) ->
        val times = list.mapNotNull { it.capturedAt }
        if (times.size < 2) null else entryId to times.min()..times.max()
    }.sortedBy { (_, span) -> span.last - span.first }

    fun hostOf(stop: Stop): String? {
        if (stop.isArrivalDeparture || stop.id in ownPlaces) return null
        stop.entryId?.let { id -> return id.takeIf { it in entryIds } }
        if (!stop.showInTimeline) return null
        if (stop.source == StopSource.PHOTO && stop.id !in stopsWithLoosePhoto) {
            photosByEntry.entries.firstOrNull { (_, list) ->
                list.any { photo ->
                    photoMatchesStop(
                        photo.latitude, photo.longitude, photo.capturedAt,
                        stop.latitude, stop.longitude, stop.visitedAt,
                    )
                }
            }?.let { return it.key }
        }
        val time = stop.visitedAt ?: stop.createdAt
        return spans.firstOrNull { (_, span) -> time in span }?.first
    }

    return buildMap {
        stops.forEach { stop -> hostOf(stop)?.let { put(stop.id, it) } }
    }
}
