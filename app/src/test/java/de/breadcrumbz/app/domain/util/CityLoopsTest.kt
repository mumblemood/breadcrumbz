package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nur echtes Durcheinander in einer Stadt darf die gezeichneten Wege ersetzen. */
class CityLoopsTest {

    private val berlin = listOf(
        52.5251 to 13.3694, 52.5163 to 13.3777, 52.5219 to 13.4132, 52.5075 to 13.3903,
        52.5186 to 13.3762, 52.5169 to 13.4019, 52.5096 to 13.3759, 52.5238 to 13.4023,
    ).map { (latitude, longitude) -> LoopStation(latitude, longitude) }
    private val hamburg = LoopStation(53.55, 10.0)

    @Test
    fun `Bogen trifft jeden Pin, Fahrten zur Stadt bleiben eigene Linien`() {
        val stations = listOf(hamburg) + berlin + hamburg
        val loop = cityLoops(stations) { true }.single()

        assertEquals((1..7).toList(), loop.legs)
        berlin.forEach { pin ->
            assertTrue(
                loop.line.any {
                    haversineMeters(it.latitude, it.longitude, pin.latitude, pin.longitude) < 5.0
                },
            )
        }
    }

    @Test
    fun `Wanderung der Reihe nach und Rundreise bleiben unverändert`() {
        val hike = (0..9).map { LoopStation(47.0 + it * 0.01, 11.0 + (it % 2) * 0.004) }
        val roundTrip = (0..9).map { LoopStation(47.0 + (it * 7 % 10) * 0.5, 11.0 + (it * 3 % 10) * 0.5) }

        assertTrue(cityLoops(hike) { true }.isEmpty())
        assertTrue(cityLoops(roundTrip) { true }.isEmpty())
    }
}
