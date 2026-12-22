package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Photo

/** Unterschiede darunter sind nur Rundung, kein geänderter Ort. */
private const val SAME_PLACE_METERS = 5.0

/** Zeit und Ort, wie sie beim Import aus der Aufnahme kamen; null = unbekannt. */
data class PhotoOriginal(
    val capturedAt: Long?,
    val latitude: Double?,
    val longitude: Double?,
) {
    val hasPlace: Boolean get() = latitude != null && longitude != null

    /** Wurde die Zeit des Fotos von Hand geändert? */
    fun timeChanged(photo: Photo): Boolean = photo.capturedAt != capturedAt

    /**
     * Weicht der Ort vom ursprünglichen ab? Ohne ursprünglichen Ort zählt nur
     * ein von Hand gesetzter Ort eines losen Fotos: Geschätzte Orte und der
     * Ort des Eintrags kommen nicht vom Foto selbst.
     */
    fun placeChanged(photo: Photo): Boolean {
        val currentLatitude = photo.latitude
        val currentLongitude = photo.longitude
        if (latitude == null || longitude == null) {
            return photo.entryId == null && !photo.locationEstimated &&
                currentLatitude != null && currentLongitude != null
        }
        if (currentLatitude == null || currentLongitude == null) return true
        return haversineMeters(currentLatitude, currentLongitude, latitude, longitude) >
            SAME_PLACE_METERS
    }
}

/**
 * Ursprüngliche Werte eines Fotos: zuerst die beim Import gemerkten, sonst die
 * aus der Bilddatei. Letzteres gilt für Fotos, die vor v0.54 dazukamen.
 */
fun photoOriginal(
    photo: Photo,
    fileTime: Long?,
    fileLatitude: Double?,
    fileLongitude: Double?,
): PhotoOriginal {
    val stored = photo.originalLatitude != null && photo.originalLongitude != null
    return PhotoOriginal(
        capturedAt = photo.originalCapturedAt ?: fileTime,
        latitude = if (stored) photo.originalLatitude else fileLatitude,
        longitude = if (stored) photo.originalLongitude else fileLongitude,
    )
}
