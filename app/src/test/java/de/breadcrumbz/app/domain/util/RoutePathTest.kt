package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutePathTest {

    /** Zehn Schritte nach Osten und auf fast demselben Weg wieder zurück. */
    private fun thereAndBack(): RoutePath {
        val east = (0..10).map { it * 0.01 }
        val lon = east + east.reversed().drop(1)
        val lat = List(11) { 50.0 } + List(10) { 50.0001 }
        return RoutePath(lat.toDoubleArray(), lon.toDoubleArray(), intArrayOf(0, 10, 20))
    }

    @Test
    fun `Foto vom Hinweg bleibt auf dem Hinweg`() {
        // Das Foto liegt näher an der Rückweg-Linie, gehört aber vor den Umkehrpunkt.
        val aligned = thereAndBack().align(
            listOf(
                RouteSpot(50.0, 0.0, 0),
                RouteSpot(50.0001, 0.05),
                RouteSpot(50.0, 0.10, 1),
                RouteSpot(50.0001, 0.05),
                RouteSpot(50.0001, 0.0, 2),
            ),
        )
        assertArrayEquals(intArrayOf(0, 5, 10, 15, 20), aligned)
    }

    @Test
    fun `weit weg oder ohne Ort gibt es keine Stelle`() {
        val aligned = thereAndBack().align(listOf(RouteSpot(51.0, 0.02), null))
        assertArrayEquals(intArrayOf(-1, -1), aligned)
    }

    @Test
    fun `leere Route stuerzt nicht ab`() {
        val path = RoutePath(DoubleArray(0), DoubleArray(0), intArrayOf(0))
        assertArrayEquals(intArrayOf(-1), path.align(listOf(RouteSpot(50.0, 0.0, 0))))
        assertNull(path.between(-1, -1, 0.5f))
    }
}
