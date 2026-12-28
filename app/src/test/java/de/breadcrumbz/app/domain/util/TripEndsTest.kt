package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripEndsTest {
    private val hour = 60L * 60L * 1000L

    private fun stop(id: String, time: Long, outer: Boolean = false) = Stop(
        id = id, tripId = "t", entryId = null, isArrivalDeparture = outer, title = id,
        latitude = 47.0, longitude = 8.0, sortIndex = 0, visitedAt = time,
        source = StopSource.MANUAL, distanceFromPreviousMeters = null, distanceSource = null,
        distanceUpdatedAt = null, createdAt = 0L, updatedAt = 0L,
    )

    @Test
    fun rollenKommenAusDerLage() {
        val ends = tripEnds(
            listOf(stop("a", 1, true), stop("b", 2), stop("c", 3, true), stop("d", 4, true)),
        )
        assertEquals("a", ends.arrival?.id)
        assertEquals("d", ends.departure?.id)
        assertEquals(listOf("c"), ends.stray.map { it.id })
    }

    @Test
    fun einzelnerMarkierterPinIstNurAnreise() {
        val ends = tripEnds(listOf(stop("a", 1, true)))
        assertEquals("a", ends.arrival?.id)
        assertNull(ends.departure)
        assertTrue(ends.stray.isEmpty())
    }

    @Test
    fun vorhandenerPinNurWennReiseUebrigBleibt() {
        val a = stop("a", 1)
        val b = stop("b", 2)
        assertEquals("a", tripEndCandidate(TripEnd.ARRIVAL, listOf(a, b))?.id)
        assertEquals("b", tripEndCandidate(TripEnd.DEPARTURE, listOf(a, b))?.id)
        assertNull(tripEndCandidate(TripEnd.DEPARTURE, listOf(stop("z", 0, true), a)))
        assertNull(tripEndCandidate(TripEnd.ARRIVAL, listOf(stop("z", 0, true), a, b)))
    }

    @Test
    fun neueZeitLiegtAusserhalbAllerPins() {
        val stops = listOf(stop("a", 10 * hour), stop("b", 20 * hour, true))
        assertEquals(7 * hour, timeForTripEnd(TripEnd.ARRIVAL, stops, emptyList(), emptyList()))
        assertEquals(23 * hour, timeForTripEnd(TripEnd.DEPARTURE, stops, emptyList(), emptyList()))
        assertEquals(
            5L,
            timeForTripEnd(TripEnd.ARRIVAL, emptyList(), emptyList(), emptyList(), now = 5L),
        )
    }

    @Test
    fun zeitMussAusserhalbBleiben() {
        val times = mapOf("a" to 1L, "b" to 5L, "c" to 9L)
        assertTrue(fitsTripEnd(TripEnd.ARRIVAL, "a", 4L, times))
        assertFalse(fitsTripEnd(TripEnd.ARRIVAL, "a", 5L, times))
        assertTrue(fitsTripEnd(TripEnd.DEPARTURE, "c", 6L, times))
        assertFalse(fitsTripEnd(TripEnd.DEPARTURE, "c", 2L, times))
    }

    @Test
    fun umsortierenNimmtRollenMit() {
        assertEquals(
            "b" to "c",
            tripEndsAfterReorder(listOf("a", "b", "c"), listOf("b", "a", "c"), setOf("a", "c")),
        )
        // Nur Abreise: Rückt sie nach vorn, wird der neue letzte Pin zur Abreise.
        assertEquals(
            null to "b",
            tripEndsAfterReorder(listOf("a", "b", "c"), listOf("c", "a", "b"), setOf("c")),
        )
    }

    @Test
    fun markierterPinAusDerMitteBehaeltSeineMarkierung() {
        assertEquals(
            "b" to "c",
            tripEndsAfterReorder(listOf("a", "b", "c"), listOf("b", "a", "c"), setOf("b", "c")),
        )
        assertEquals(
            null to "b",
            tripEndsAfterReorder(listOf("a", "b", "c"), listOf("a", "c", "b"), setOf("b")),
        )
    }
}
