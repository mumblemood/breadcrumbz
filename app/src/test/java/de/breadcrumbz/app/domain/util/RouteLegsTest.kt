package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteLegsTest {
    @Test
    fun bekanntePinsBleibenWoSieSind() {
        assertEquals(listOf(10f, 50f, 90f), stopPositions(listOf(10f, 50f, 90f), 0f, 100f))
    }

    @Test
    fun anUndAbreiseLiegenAmRand() {
        assertEquals(listOf(0f, 50f, 100f), stopPositions(listOf(null, 50f, null), 0f, 100f))
    }

    @Test
    fun ausgeblendetePinsTeilenDieLueckeGleichmaessig() {
        assertEquals(
            listOf(10f, 40f, 70f, 100f),
            stopPositions(listOf(10f, null, null, 100f), 0f, 100f),
        )
    }

    @Test
    fun dieLinieLaeuftNieRueckwaerts() {
        assertEquals(listOf(60f, 60f, 80f), stopPositions(listOf(60f, 40f, 80f), 0f, 100f))
        assertEquals(emptyList<Float>(), stopPositions(emptyList(), 0f, 100f))
    }

    @Test
    fun ohneAbschnittKeineLinienart() {
        val row = TimelineRow.Element(
            TimelineItem(
                id = "photo-p", time = 0L, kind = TimelineKind.PHOTO, title = "",
                subtitle = "", stopId = null, entryId = null, photoId = "p",
                hasLocation = false,
            ),
        )
        assertEquals(
            listOf(RowLegs(null, null, startsLeg = false)),
            rowLegs(listOf(row), emptyList()),
        )
    }

    private fun stop(id: String, entryId: String? = null) = Stop(
        id = id, tripId = "t", entryId = entryId, title = "", latitude = 0.0,
        longitude = 0.0, sortIndex = 0, visitedAt = null,
        source = StopSource.values().first(), distanceFromPreviousMeters = null,
        distanceSource = null, distanceUpdatedAt = null, createdAt = 0L, updatedAt = 0L,
    )

    private fun row(id: String, stopId: String? = null, entryId: String? = null) =
        TimelineRow.Element(
            TimelineItem(
                id = id, time = 0L, kind = TimelineKind.ENTRY, title = "", subtitle = "",
                stopId = stopId, entryId = entryId, photoId = null, hasLocation = false,
            ),
        )

    @Test
    fun jedeZeileKenntIhreAbschnitte() {
        // Anreise-Pin a und ausgeblendeter Pin c haben keine eigene Zeile.
        val stops = listOf(stop("a"), stop("b"), stop("c"), stop("d", entryId = "e"))
        val rows = listOf(
            row("foto1"), row("b", stopId = "b"), row("foto2"), row("d", entryId = "e"),
        )
        assertEquals(
            listOf(
                RowLegs(0, 0, startsLeg = false),
                RowLegs(0, 1, startsLeg = true),
                RowLegs(1, 1, startsLeg = false),
                RowLegs(2, 2, startsLeg = false),
            ),
            rowLegs(rows, stops),
        )
    }

    @Test
    fun eingeklapptePinsZaehlenZurZeileIhresEintrags() {
        // b hängt am Eintrag und ist eingeklappt: danach gilt der Abschnitt b → c.
        val stops = listOf(stop("a", entryId = "e"), stop("b"), stop("c"))
        val rows = listOf(row("e", stopId = "a", entryId = "e"), row("c", stopId = "c"))
        assertEquals(
            listOf(RowLegs(0, 1, startsLeg = true), RowLegs(1, 1, startsLeg = false)),
            rowLegs(rows, stops, hosts = mapOf("b" to "e")),
        )
        // Ausgeklappt hat b seine eigene Zeile, auch wenn er dem Eintrag zugeordnet ist.
        val linked = listOf(stop("a", entryId = "e"), stop("b", entryId = "e"), stop("c"))
        val open = listOf(rows[0], row("b", stopId = "b"), rows[1])
        assertEquals(
            listOf(
                RowLegs(0, 0, startsLeg = true),
                RowLegs(0, 1, startsLeg = true),
                RowLegs(1, 1, startsLeg = false),
            ),
            rowLegs(open, linked, hosts = mapOf("b" to "e")),
        )
    }
}
