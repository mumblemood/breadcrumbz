package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test

class WorldProjectionTest {
    @Test
    fun `hin und zurueck ergibt dieselbe Koordinate`() {
        assertEquals(47.8, WorldProjection.latitude(WorldProjection.y(47.8)), 1e-9)
        assertEquals(-13.0, WorldProjection.longitude(WorldProjection.x(-13.0)), 1e-9)
    }

    @Test
    fun `Linie laeuft ueber die Datumsgrenze weiter`() {
        val xs = unwrapped(listOf(0.9, 0.05, 0.1))
        assertEquals(listOf(0.9, 1.05, 1.1), xs.map { Math.round(it * 100) / 100.0 })
    }
}
