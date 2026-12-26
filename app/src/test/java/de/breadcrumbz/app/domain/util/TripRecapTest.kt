package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.OverlayMode
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TripRecapTest {
    private val zone = ZoneId.of("Europe/Berlin")

    private val trip = Trip(
        id = "reise", title = "Test", description = "", startDate = null, endDate = null,
        coverPhotoId = null, overlayMode = OverlayMode.STANDARD,
        defaultTransportMode = TransportMode.CAR, routeMode = RouteMode.AUTO,
        createdAt = 0, updatedAt = 0,
    )

    private fun stop(id: String, time: String, latitude: Double, title: String = id, outer: Boolean = false) =
        Stop(
            id = id, tripId = "reise", entryId = null, isArrivalDeparture = outer, title = title,
            latitude = latitude, longitude = 10.0, sortIndex = 0,
            visitedAt = Instant.parse(time).toEpochMilli(), source = StopSource.MANUAL,
            distanceFromPreviousMeters = null, distanceSource = null, distanceUpdatedAt = null,
            createdAt = 0, updatedAt = 0,
        )

    @Test
    fun `leere Reise hat keinen Rueckblick`() {
        assertNull(tripRecap(trip, emptyList(), emptyList(), emptyList(), emptyMap(), zone))
    }

    @Test
    fun `Tage zaehlen als Kalendertage und Orte nur einmal`() {
        val stops = listOf(
            // 23:30 Uhr und 00:30 Uhr deutscher Zeit: zwei Tage.
            stop("a", "2026-07-01T21:30:00Z", 50.0, "Fulda, Deutschland"),
            stop("b", "2026-07-01T22:30:00Z", 51.0, "Kassel, Deutschland"),
            stop("c", "2026-07-01T23:30:00Z", 50.0, "fulda, Deutschland "),
        )
        val recap = tripRecap(trip, stops, emptyList(), emptyList(), emptyMap(), zone)!!
        assertEquals(2, recap.days)
        assertEquals(2, recap.places)
    }

    @Test
    fun `Kilometer je Verkehrsmittel ohne Abreise`() {
        val stops = listOf(
            stop("a", "2026-07-01T08:00:00Z", 50.0),
            stop("b", "2026-07-02T08:00:00Z", 51.0),
            stop("c", "2026-07-03T08:00:00Z", 53.0),
            stop("heim", "2026-07-09T08:00:00Z", 60.0, outer = true),
        )
        val modes = mapOf(segmentKey("b", "c") to TransportMode.TRAIN)
        val recap = tripRecap(trip, stops, emptyList(), emptyList(), modes, zone)!!
        assertEquals(3, recap.days)
        assertEquals(listOf(TransportMode.TRAIN, TransportMode.CAR), recap.kilometers.map { it.first })
        assertEquals(222.4, recap.kilometers[0].second, 0.1)
        assertEquals(111.2, recap.kilometers[1].second, 0.1)
        assertEquals(333.6, recap.totalKilometers, 0.1)
    }
}
