package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TripDaysTest {
    private fun stop(id: String, latitude: Double, outer: Boolean = false) = Stop(
        id = id, tripId = "r", entryId = null, isArrivalDeparture = outer, title = id,
        latitude = latitude, longitude = 10.0, sortIndex = 0, visitedAt = null, source = StopSource.MANUAL,
        distanceFromPreviousMeters = null, distanceSource = null, distanceUpdatedAt = null,
        createdAt = 0, updatedAt = 0,
    )

    private fun time(text: String) = Instant.parse(text).toEpochMilli()

    @Test
    fun `Strecke zaehlt zum Tag der Ankunft, fremde Zeiten zum Tag davor, Transit extra`() {
        val visits = listOf(
            stop("anreise", 40.0, outer = true), stop("a", 50.0), stop("b", 51.0),
            stop("c", 52.0), stop("ohneZeit", 53.0), stop("d", 54.0),
        )
        val times = mapOf(
            "anreise" to time("2026-07-01T08:00:00Z"),
            "a" to time("2026-07-01T10:00:00Z"),
            "b" to time("2026-07-01T15:00:00Z"),
            // 00:30 Uhr deutscher Zeit: schon der nächste Tag.
            "c" to time("2026-07-01T22:30:00Z"),
            "ohneZeit" to time("2026-12-24T10:00:00Z"),
            "d" to time("2026-07-04T10:00:00Z"),
        )
        val days = tripDays(
            visits, times, times.getValue("a"), times.getValue("d"),
            setOf(segmentKey("ohneZeit", "d")), ZoneId.of("Europe/Berlin"),
        )
        assertEquals(listOf(1, 2, 4), days.map { it.number })
        assertEquals(listOf("b", "ohneZeit", "d"), days.map { it.end.id })
        assertEquals(listOf(111, 222, 0), days.map { it.kilometers.toInt() })
        assertEquals(listOf(0, 0, 111), days.map { it.transitKilometers.toInt() })
    }
}
