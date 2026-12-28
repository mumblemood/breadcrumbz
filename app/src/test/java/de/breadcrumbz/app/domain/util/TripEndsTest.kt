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

    /** „a* b c*“ = Pins in Reihenfolge, Stern = markiert. */
    private fun route(text: String) = text.split(" ").mapIndexed { index, word ->
        stop(word.removeSuffix("*"), (index + 1) * hour, outer = word.endsWith("*"))
    }

    private fun List<Stop>.ids() = joinToString("") { it.id }

    @Test
    fun mehrereStreckenGehoerenZurAnUndAbreise() {
        val ends = tripEnds(route("a* b* c d* e f* g*"))
        assertEquals("ab", ends.arrival.ids())
        assertEquals("fg", ends.departure.ids())
        assertEquals("d", ends.stray.ids())
        assertEquals("a", ends.outermost(TripEnd.ARRIVAL)?.id)
        assertEquals("g", ends.outermost(TripEnd.DEPARTURE)?.id)
        assertEquals(setOf(0, 1, 4, 5), outerLegs(route("a* b* c d* e f* g*")))
    }

    @Test
    fun nurMarkiertePins() {
        assertEquals("a", tripEnds(route("a*")).arrival.ids())
        assertTrue(tripEnds(route("a*")).departure.isEmpty())
        assertEquals("a", tripEnds(route("a* b*")).arrival.ids())
        assertEquals("b", tripEnds(route("a* b*")).departure.ids())
        assertEquals(setOf(0), outerLegs(route("a* b*")))
        assertTrue(outerLegs(route("a*")).isEmpty())
    }

    @Test
    fun naechsteStreckeNurWennReiseUebrigBleibt() {
        assertEquals("a", tripEndCandidate(TripEnd.ARRIVAL, route("a b"))?.id)
        assertEquals("b", tripEndCandidate(TripEnd.DEPARTURE, route("a b"))?.id)
        assertEquals("b", tripEndCandidate(TripEnd.ARRIVAL, route("a* b c"))?.id)
        assertEquals("c", tripEndCandidate(TripEnd.DEPARTURE, route("a b c d*"))?.id)
        assertNull(tripEndCandidate(TripEnd.ARRIVAL, route("a* b")))
    }

    @Test
    fun haekchenNurAnAnschliessendenStrecken() {
        val stops = route("a* b c d e*")
        assertEquals(true, legCountsTo(TripEnd.ARRIVAL, "a", "b", stops))
        assertEquals(false, legCountsTo(TripEnd.ARRIVAL, "b", "c", stops))
        assertNull(legCountsTo(TripEnd.ARRIVAL, "c", "d", stops))
        assertEquals(true, legCountsTo(TripEnd.DEPARTURE, "d", "e", stops))
        assertEquals(false, legCountsTo(TripEnd.DEPARTURE, "c", "d", stops))
        assertNull(legCountsTo(TripEnd.DEPARTURE, "b", "c", stops))
        // Rückweg zum Parkplatz ist keine eigene Strecke.
        assertNull(legCountsTo(TripEnd.DEPARTURE, "e", "a#zurueck", stops))
        // Zwei Pins: dieselbe Strecke darf beides sein.
        assertEquals(false, legCountsTo(TripEnd.DEPARTURE, "a", "b", route("a* b")))
    }

    @Test
    fun haekchenSetzenUndEntfernen() {
        val stops = route("a* b c d e*")
        assertEquals(setOf("a", "b", "e"), withLegCounting(TripEnd.ARRIVAL, "b", "c", true, stops))
        assertEquals(setOf("a", "d", "e"), withLegCounting(TripEnd.DEPARTURE, "c", "d", true, stops))
        assertEquals(setOf("e"), withLegCounting(TripEnd.ARRIVAL, "a", "b", false, stops))
        // Vorne weg: die Strecken dahinter können nicht allein übrig bleiben.
        assertEquals(
            emptySet<String>(),
            withLegCounting(TripEnd.ARRIVAL, "a", "b", false, route("a* b* c d")),
        )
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
    fun zwischenstoppBleibtInDerAnOderAbreise() {
        fun at(id: String, latitude: Double, outer: Boolean) =
            stop(id, (latitude * 10).toLong(), outer).copy(latitude = latitude)
        val stops = listOf(
            at("a", 40.0, true), at("b", 44.0, true), at("c", 48.0, false), at("d", 52.0, true),
        )
        assertEquals(1, stopoverPosition(TripEnd.ARRIVAL, 42.0, 8.0, stops))
        assertEquals(2, stopoverPosition(TripEnd.ARRIVAL, 46.0, 8.0, stops))
        // Auch weit weg nie vor den Startort oder in die Reise hinein.
        assertEquals(2, stopoverPosition(TripEnd.ARRIVAL, 60.0, 8.0, stops))
        assertEquals(3, stopoverPosition(TripEnd.DEPARTURE, 41.0, 8.0, stops))
        assertNull(stopoverPosition(TripEnd.DEPARTURE, 41.0, 8.0, stops.dropLast(1)))
        assertNull(stopoverPosition(TripEnd.ARRIVAL, 41.0, 8.0, route("a* b*")))
    }

    @Test
    fun neuerReisePinLandetNieInDerAnreise() {
        val stops = route("a* b* c d* e*")
        val time = fittingTimeForNewStop(47.0, 8.0, stops, emptyList(), emptyList())
        assertTrue(time > 2 * hour && time < 4 * hour)
    }

    @Test
    fun zeitMussAusserhalbDerReiseBleiben() {
        val stops = route("a* b* c d e*")
        val times = stops.associate { it.id to it.visitedAt!! }
        // Innerhalb der Anreise darf getauscht werden.
        assertTrue(fitsTripEnd(TripEnd.ARRIVAL, "a", 2 * hour + 1, stops, times))
        assertFalse(fitsTripEnd(TripEnd.ARRIVAL, "a", 3 * hour, stops, times))
        assertTrue(fitsTripEnd(TripEnd.DEPARTURE, "e", 4 * hour + 1, stops, times))
        assertFalse(fitsTripEnd(TripEnd.DEPARTURE, "e", 4 * hour, stops, times))
    }

    @Test
    fun umsortierenNimmtRollenMit() {
        fun after(old: String, new: String) =
            outerStopsAfterReorder(route(old), new.map { it.toString() })
        // Ein anderer Pin wird der erste: Er übernimmt die Anreise.
        assertEquals(setOf("b", "c"), after("a* b c*", "bac"))
        // Nur Abreise: Rückt sie nach vorn, wird der neue letzte Pin zur Abreise.
        assertEquals(setOf("b"), after("a b c*", "cab"))
        // Tausch innerhalb der Anreise ändert nichts.
        assertEquals(setOf("a", "b"), after("a* b* c d", "bacd"))
        // Ein Teil der Anreise rückt in die Reise und zählt dann zu ihr.
        assertEquals(setOf("b"), after("a* b* c d", "bcad"))
        // Ein markierter Pin aus der Mitte schließt sich der Anreise an.
        assertEquals(setOf("a", "c", "e"), after("a* b c* d e*", "cabde"))
        assertEquals(setOf("a", "b"), after("a* b*", "ba"))
    }
}
