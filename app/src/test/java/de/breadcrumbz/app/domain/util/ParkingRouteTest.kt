package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.TransportMode.CAR
import de.breadcrumbz.app.domain.model.TransportMode.WALK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkingRouteTest {
    private fun stop(id: String, latitude: Double, parking: Boolean = false, outer: Boolean = false) =
        Stop(
            id = id, tripId = "t", entryId = "e-$id", title = id, latitude = latitude,
            longitude = 8.0, sortIndex = 0, visitedAt = null, source = StopSource.MANUAL,
            distanceFromPreviousMeters = null, distanceSource = null, distanceUpdatedAt = null,
            createdAt = 0L, updatedAt = 0L, isParking = parking, isArrivalDeparture = outer,
        )

    private val start = stop("start", 47.0)
    private val park = stop("park", 47.5, parking = true)
    private val see = stop("see", 47.51)
    private val gipfel = stop("gipfel", 47.52)
    private val hotel = stop("hotel", 48.0)
    private val reise = listOf(start, park, see, gipfel, hotel)
    private val wanderung = mapOf("park>see" to WALK, "see>gipfel" to WALK)

    private fun ids(
        stops: List<Stop>,
        stored: Map<String, TransportMode>,
        default: TransportMode = CAR,
    ) = routeVisits(stops, stored, default).map { it.id }

    @Test
    fun nachMehrerenFussabschnittenZurueckZumParkplatz() {
        val visits = routeVisits(reise, wanderung, CAR)
        assertEquals(
            listOf("start", "park", "see", "gipfel", "park#zurueck", "hotel"),
            visits.map { it.id },
        )
        val back = visits[4]
        assertTrue(back.isParkingReturn)
        assertEquals(park.latitude, back.latitude, 0.0)
        assertEquals(null, back.entryId)
        assertEquals(
            listOf(CAR, WALK, WALK, WALK, CAR),
            legModes(routeLegs(visits), wanderung, CAR).values.toList(),
        )
    }

    @Test
    fun ohneMarkierungBleibtAllesWieBisher() {
        val plain = reise.map { it.copy(isParking = false) }
        assertEquals(plain, routeVisits(plain, wanderung, CAR))
    }

    @Test
    fun nurNachFahrtUndNurVorEinerWanderung() {
        assertEquals(reise.map { it.id }, ids(reise, emptyMap()))
        assertEquals(
            reise.map { it.id },
            ids(reise, wanderung + mapOf("start>park" to WALK)),
        )
        // Erster Pin der Reise: angekommen ist man irgendwie mit dem Fahrzeug.
        assertEquals(
            listOf("park", "see", "gipfel", "park#zurueck", "hotel"),
            ids(reise.drop(1), wanderung),
        )
    }

    @Test
    fun amEndeDerReiseAuchZurueck() {
        assertEquals("park#zurueck", ids(reise.dropLast(1), wanderung).last())
        val abreise = listOf(start, park, stop("bahnhof", 47.6, outer = true))
        assertEquals(abreise.map { it.id }, ids(abreise, mapOf("park>bahnhof" to WALK)))
    }

    @Test
    fun schonAmParkplatzKeinRueckweg() {
        val stops = listOf(start, park, see, stop("park2", 47.5001), hotel)
        assertEquals(
            stops.map { it.id },
            ids(stops, mapOf("park>see" to WALK, "see>park2" to WALK)),
        )
    }

    @Test
    fun zweiParkplaetzeNacheinander() {
        val stops = listOf(start, park, see, stop("p2", 47.7, parking = true), hotel, stop("ende", 49.0))
        assertEquals(
            listOf("start", "park", "see", "park#zurueck", "p2", "hotel", "p2#zurueck", "ende"),
            ids(stops, mapOf("park>see" to WALK, "p2>hotel" to WALK)),
        )
    }

    @Test
    fun wahlWirdUnterEchtenPinsGespeichert() {
        val stored = wanderung + mapOf("gipfel>hotel" to TransportMode.CAMPER)
        val legs = routeLegs(routeVisits(reise, stored, CAR))
        assertEquals("gipfel>park", legs[3].storedKey)
        assertEquals("gipfel>hotel", legs[4].storedKey)
        assertEquals(TransportMode.CAMPER, legModes(legs, stored, CAR)[legs[4].key])
        // Weiterfahrt auf „Zu Fuß“ gestellt: Rückweg verschwindet wieder dort.
        assertEquals("park#zurueck", ids(reise, stored + mapOf("gipfel>hotel" to WALK)).last())
    }

    @Test
    fun umbenennenBehaeltDieRueckkehr() {
        assertEquals("r-park#zurueck", mapStopId("park#zurueck") { "r-$it" })
        assertEquals("r-park", mapStopId("park") { "r-$it" })
        assertEquals(null, mapStopId("weg#zurueck") { null })
    }

    @Test
    fun zuFussInDieAbreiseMitMehrerenStreckenOhneRueckweg() {
        val stops = listOf(
            start, park, see,
            stop("bahnhof", 47.6, outer = true), stop("zuhause", 49.0, outer = true),
        )
        val modes = mapOf("park>see" to WALK, "see>bahnhof" to WALK)
        assertEquals(listOf("start", "park", "see", "bahnhof", "zuhause"), ids(stops, modes))
    }

    @Test
    fun wanderungInnerhalbDerAnreiseBleibtAnreise() {
        val stops = listOf(
            stop("park", 47.5, parking = true, outer = true), stop("see", 47.51, outer = true), hotel,
        )
        val visits = routeVisits(stops, mapOf("park>see" to WALK), CAR)
        assertEquals(listOf(true, true, true, false), visits.map { it.isArrivalDeparture })
    }
}
