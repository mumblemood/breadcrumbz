package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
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
    fun `ohne Pins zaehlt die erste nahe Stelle`() {
        val aligned = thereAndBack().align(listOf(RouteSpot(50.0, 0.02), RouteSpot(50.0, 0.07)))
        assertArrayEquals(intArrayOf(2, 7), aligned)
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

    @Test
    fun `Anteil folgt der Strecke`() {
        val path = thereAndBack()
        assertEquals(0.05, path.between(0, 10, 0.5f)!!.longitude, 1e-6)
        assertEquals(0.0, path.between(0, 10, 0f)!!.longitude, 1e-9)
        assertEquals(0.10, path.between(0, 10, 1f)!!.longitude, 1e-9)
        assertNull(path.between(10, 5, 0.5f))
    }
}
