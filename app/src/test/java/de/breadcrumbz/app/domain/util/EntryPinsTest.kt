package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import org.junit.Assert.assertEquals
import org.junit.Test

class EntryPinsTest {
    private val hour = 60L * 60L * 1000L

    private fun stop(
        id: String,
        hours: Long,
        entryId: String? = null,
        latitude: Double = 0.0,
        source: StopSource = StopSource.MANUAL,
        outer: Boolean = false,
    ) = Stop(
        id = id, tripId = "t", entryId = entryId, isArrivalDeparture = outer, title = "",
        latitude = latitude, longitude = 0.0, sortIndex = 0, visitedAt = hours * hour,
        source = source, distanceFromPreviousMeters = null, distanceSource = null,
        distanceUpdatedAt = null, createdAt = 0L, updatedAt = 0L,
    )

    private fun entry(id: String, stopId: String? = null) = Entry(
        id = id, tripId = "t", stopId = stopId, entryAt = null, title = "", body = "",
        sortIndex = 0, createdAt = 0L, updatedAt = 0L,
    )

    private fun photo(
        id: String,
        hours: Long,
        entryId: String?,
        latitude: Double = 50.0,
        stopId: String? = null,
    ) = Photo(
        id = id, tripId = "t", stopId = stopId, entryId = entryId, fileName = "", mimeType = "",
        capturedAt = hours * hour, latitude = latitude, longitude = 0.0, caption = "",
        sortIndex = 0, createdAt = 0L,
    )

    @Test
    fun pinsZwischenErstemUndLetztemBildGehoerenZumEintrag() {
        val stops = listOf(
            stop("davor", 9), stop("ort", 10, entryId = "e"), stop("mitte", 12), stop("danach", 15),
        )
        val photos = listOf(photo("a", 10, "e"), photo("b", 14, "e"))
        assertEquals(mapOf("mitte" to "e"), pinHosts(stops, listOf(entry("e", "ort")), photos))
    }

    @Test
    fun zugeordnetePinsGehoerenDazuAberNieDerEigeneOrt() {
        val stops = listOf(
            stop("ort", 10, entryId = "e"), stop("extra", 30, entryId = "e"),
            stop("abreise", 11, outer = true),
        )
        val photos = listOf(photo("a", 10, "e"), photo("b", 14, "e"))
        assertEquals(mapOf("extra" to "e"), pinHosts(stops, listOf(entry("e", "ort")), photos))
    }

    @Test
    fun uebrigerFotoPinGehoertZumEintragSeinesBildes() {
        val stops = listOf(stop("ort", 10, "e"), stop("rest", 14, latitude = 50.0, source = StopSource.PHOTO))
        val moved = photo("b", 14, "e", stopId = "ort")
        assertEquals(mapOf("rest" to "e"), pinHosts(stops, listOf(entry("e", "ort")), listOf(moved)))
        // Hängt dort noch ein loses Foto, bleibt der Pin für sich.
        val loose = photo("c", 14, null, stopId = "rest")
        assertEquals(
            emptyMap<String, String>(),
            pinHosts(stops, listOf(entry("e", "ort")), listOf(moved, loose)),
        )
    }

    @Test
    fun beiUeberschneidungGewinntDerEngereEintrag() {
        val photos = listOf(
            photo("a", 1, "lang"), photo("b", 20, "lang"),
            photo("c", 9, "kurz"), photo("d", 11, "kurz"),
        )
        assertEquals(
            mapOf("p" to "kurz", "q" to "lang"),
            pinHosts(
                listOf(stop("p", 10), stop("q", 15)),
                listOf(entry("lang"), entry("kurz")), photos,
            ),
        )
    }
}
