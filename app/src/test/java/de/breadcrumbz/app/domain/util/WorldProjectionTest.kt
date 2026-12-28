package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test

class WorldProjectionTest {
    @Test
    fun `Linie laeuft ueber die Datumsgrenze weiter`() {
        val xs = unwrapped(listOf(0.9, 0.05, 0.1))
        assertEquals(listOf(0.9, 1.05, 1.1), xs.map { Math.round(it * 100) / 100.0 })
    }
}
