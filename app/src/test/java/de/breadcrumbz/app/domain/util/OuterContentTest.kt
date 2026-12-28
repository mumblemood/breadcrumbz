package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Anreise: zuhause (1) → flughafen (3). Reise: hotel (5), strand (7). Abreise: heim (9). */
class OuterContentTest {

    private fun stop(id: String, time: Long, outer: Boolean = false, entryId: String? = null) = Stop(
        id = id, tripId = "t", entryId = entryId, isArrivalDeparture = outer, title = id,
        latitude = time.toDouble(), longitude = 8.0, sortIndex = 0, visitedAt = time,
        source = StopSource.MANUAL, distanceFromPreviousMeters = null, distanceSource = null,
        distanceUpdatedAt = null, createdAt = 0L, updatedAt = 0L,
    )

    private fun entry(id: String, time: Long, stopId: String? = null) = Entry(
        id = id, tripId = "t", stopId = stopId, entryAt = time, title = id, body = "",
        sortIndex = 0, createdAt = 0L, updatedAt = 0L,
    )

    private fun photo(id: String, time: Long, stopId: String? = null, entryId: String? = null) = Photo(
        id = id, tripId = "t", stopId = stopId, entryId = entryId, fileName = id,
        mimeType = "image/jpeg", capturedAt = time, latitude = time.toDouble(), longitude = 8.0,
        caption = "", sortIndex = 0, createdAt = 0L,
    )

    private val stops = listOf(
        stop("zuhause", 1, outer = true), stop("flughafen", 3, outer = true),
        stop("hotel", 5), stop("strand", 7), stop("heim", 9, outer = true),
    )

    @Test
    fun `alles an den Pins und unterwegs gehoert zur Anreise`() {
        val entries = listOf(
            entry("gate", 3, stopId = "flughafen"), entry("im Zug", 2), entry("Ankunft", 5, stopId = "hotel"),
        )
        val photos = listOf(
            photo("am Gate", 3, stopId = "flughafen"), photo("Eintrag", 3, entryId = "gate"),
            photo("aus dem Zug", 2), photo("Hotel", 5, stopId = "hotel"), photo("Meer", 6),
        )
        val outer = outerContent(stops, entries, photos)
        assertEquals(setOf("zuhause", "flughafen", "heim"), outer.stopIds)
        assertEquals(setOf("gate", "im Zug"), outer.entryIds)
        assertEquals(setOf("am Gate", "Eintrag", "aus dem Zug"), outer.photoIds)
        assertEquals(5L to 7L, tripTimeRange(stops, entries, photos))
        assertEquals(
            setOf(5.0, 6.0, 7.0),
            overviewPoints(stops, entries, photos).map { it.first }.toSet(),
        )
    }

    @Test
    fun `Eintrag mit Ort in der Reise bleibt trotz Zwischenstation in der Anreise`() {
        val pins = listOf(stop("flughafen", 3, outer = true, entryId = "tag 1"), stop("hotel", 5, entryId = "tag 1"))
        assertTrue(outerContent(pins, listOf(entry("tag 1", 5, stopId = "hotel")), emptyList()).entryIds.isEmpty())
    }

    @Test
    fun `neuer Foto-Pin zwischen zwei Anreise-Pins gehoert dazu`() {
        assertTrue(insideTripEnd(2, stops, emptyList(), emptyList()))
        assertFalse(insideTripEnd(4, stops, emptyList(), emptyList()))
        // Die Abreise hat nur einen Pin: davor ist noch Reise.
        assertFalse(insideTripEnd(8, stops, emptyList(), emptyList()))
        assertFalse(insideTripEnd(null, stops, emptyList(), emptyList()))
    }

    @Test
    fun `nur An- und Abreise wird ganz gezeigt`() {
        val only = stops.filter { it.isArrivalDeparture }
        assertEquals(3, overviewPoints(only, emptyList(), emptyList()).size)
    }
}
