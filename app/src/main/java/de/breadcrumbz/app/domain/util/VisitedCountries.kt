package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import kotlin.math.roundToInt

/** Ein Punkt, an dem man auf der Reise wirklich war. */
data class VisitedPlace(
    val latitude: Double,
    val longitude: Double,
    /** Ortsname des Pins; Fotos ohne Pin haben keinen. */
    val name: String? = null,
)

/** Ein besuchtes Land und die Reisen dorthin. */
data class VisitedCountry(val country: Country, val tripTitles: List<String>)

/**
 * Pins und Fotos einer Reise. Wie überall zählen An- und Abreise nicht mit,
 * ebenso wenig Umstiege im Transit ([transit]) und geschätzte Foto-Orte.
 */
fun visitedPlaces(
    stops: List<Stop>,
    entries: List<Entry>,
    photos: List<Photo>,
    transit: List<TransitRun> = emptyList(),
): List<VisitedPlace> {
    val outer = outerContent(stops, entries, photos)
    val underway = transit.content
    val pins = stops.filterNot { it.isArrivalDeparture || it.id in underway.stopIds }
        .map { VisitedPlace(it.latitude, it.longitude, it.title) }
    val shots = photos.mapNotNull { photo ->
        val latitude = photo.latitude
        val longitude = photo.longitude
        if (latitude == null || longitude == null || photo.locationEstimated ||
            photo.id in outer.photoIds || photo.id in underway.photoIds
        ) {
            null
        } else {
            VisitedPlace(latitude, longitude)
        }
    }
    return pins + shots.distinctBy { cell(it) }
}

/** Alle Länder nach Namen sortiert. [trips]: Titel und Orte je Reise. */
fun visitedCountries(
    trips: List<Pair<String, List<VisitedPlace>>>,
    finder: CountryFinder,
): List<VisitedCountry> {
    val found = linkedMapOf<Country, MutableList<String>>()
    trips.forEach { (title, places) ->
        val countries = places.distinctBy { cell(it) to it.name }
            .mapNotNull { finder.find(it.latitude, it.longitude, it.name) }
            .distinct()
        countries.forEach { found.getOrPut(it) { mutableListOf() }.add(title) }
    }
    val german = java.text.Collator.getInstance(java.util.Locale.GERMANY)
    return found.map { (country, titles) -> VisitedCountry(country, titles) }
        .sortedWith { a, b -> german.compare(a.country.name, b.country.name) }
}

/** Fotos auf etwa 200 Metern müssen nur einmal nachgeschlagen werden. */
private fun cell(place: VisitedPlace): Pair<Int, Int> =
    (place.latitude * 500).roundToInt() to (place.longitude * 500).roundToInt()
