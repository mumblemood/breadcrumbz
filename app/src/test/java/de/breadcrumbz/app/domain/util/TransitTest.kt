package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.OverlayMode
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.Trip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/** Florenz (Tag 1), Siena (Tag 1), Neapel (Tag 2), Palermo (Tag 4). Ein Breitengrad = 111,2 km. */
class TransitTest {
    private val day = 86_400_000L

    private fun stop(id: String, time: Long, latitude: Double, outer: Boolean = false) = Stop(
        id = id, tripId = "t", entryId = null, isArrivalDeparture = outer, title = id,
        latitude = latitude, longitude = 10.0, sortIndex = 0, visitedAt = time,
        source = StopSource.MANUAL, distanceFromPreviousMeters = null, distanceSource = null,
        distanceUpdatedAt = null, createdAt = 0L, updatedAt = 0L,
    )

    private fun photo(id: String, time: Long, stopId: String? = null) = Photo(
        id = id, tripId = "t", stopId = stopId, entryId = null, fileName = id, mimeType = "image/jpeg",
        capturedAt = time, latitude = null, longitude = null, caption = "", sortIndex = 0, createdAt = 0L,
    )

    private fun item(id: String, time: Long, kind: TimelineKind, stopId: String? = null) = TimelineItem(
        id = id, time = time, kind = kind, title = "", subtitle = "", stopId = stopId, entryId = null,
        photoId = id.takeIf { kind == TimelineKind.PHOTO }, hasLocation = true,
    )

    private val florenz = stop("florenz", 0, 44.0)
    private val siena = stop("siena", 1_000, 43.0)
    private val neapel = stop("neapel", day, 41.0)
    private val palermo = stop("palermo", 3 * day, 38.0)
    private val stops = listOf(florenz, siena, neapel, palermo)
    private val both = setOf("siena>neapel", "neapel>palermo")
    private val noEntries = emptyList<Entry>()

    @Test
    fun `Strecken gehoeren zusammen und der Umstieg ist kein Ort`() {
        val photos = listOf(photo("Siena spaeter", 5_000), photo("Bahnhof", day, "neapel"))
        val run = transitRuns(stops, both, noEntries, photos).single()
        assertEquals(listOf(siena, neapel, palermo), run.stations)
        assertEquals(setOf("neapel"), run.content.stopIds)
        assertEquals(setOf("Bahnhof"), run.content.photoIds)
        assertEquals(556.0, run.kilometers, 0.1)
        assertEquals(111.2, tripKilometers(stops, run.legKeys), 0.1)
        assertEquals(
            listOf(44.0, 43.0, 38.0),
            overviewPoints(stops, noEntries, photos, listOf(run)).map { it.first },
        )
    }

    @Test
    fun `Anreise ist nie Transit`() {
        val visits = listOf(stop("heim", -5, 50.0, outer = true)) + stops
        assertTrue(transitRuns(visits, setOf("heim>florenz"), noEntries, emptyList()).isEmpty())
    }

    @Test
    fun `Rueckblick zaehlt Transit extra und Fotos normal`() {
        val trip = Trip(
            id = "t", title = "", description = "", startDate = null, endDate = null,
            coverPhotoId = null, overlayMode = OverlayMode.STANDARD,
            defaultTransportMode = TransportMode.CAR, routeMode = RouteMode.AUTO,
            createdAt = 0, updatedAt = 0,
        )
        val recap = tripRecap(
            trip, stops, noEntries, listOf(photo("Bahnhof", day, "neapel")), emptyMap(),
            ZoneOffset.UTC, both,
        )!!
        assertEquals(4, recap.days)
        assertEquals(2, recap.transitDays)
        assertEquals(3, recap.places)
        assertEquals(1, recap.photos)
        assertEquals(111.2, recap.totalKilometers, 0.1)
        assertEquals(556.0, recap.transitKilometers, 0.1)
    }

    @Test
    fun `Ticket steht vor dem Umstieg und ohne Umstieg vor dem Ziel`() {
        val items = listOf(
            item("s", 1_000, TimelineKind.STOP, "siena"), item("Siena spaeter", 5_000, TimelineKind.PHOTO),
            item("n", day, TimelineKind.STOP, "neapel"), item("p", 3 * day, TimelineKind.STOP, "palermo"),
        )
        val whole = withTransit(items, transitRuns(stops, both, noEntries, emptyList()))
        assertEquals(
            listOf("s", "Siena spaeter", "transit-siena>neapel", "n", "p"), whole.map { it.id },
        )
        assertEquals("siena>neapel", whole[3].transitId)
        assertNull(whole[1].transitId)

        val last = withTransit(items, transitRuns(stops, setOf("neapel>palermo"), noEntries, emptyList()))
        assertEquals("transit-neapel>palermo", last[3].id)
        assertEquals(3 * day, last[3].time)
    }
}
