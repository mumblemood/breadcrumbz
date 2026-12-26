package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Prüft die echten Länderdaten aus der App. */
class CountriesTest {
    private val fine = read("countries_fine.bin")
    private val finder = CountryFinder(fine)

    private fun read(name: String): List<Country> =
        readCountries(File("src/main/assets/world/$name").readBytes())

    private fun name(latitude: Double, longitude: Double, place: String? = null) =
        finder.find(latitude, longitude, place)?.name

    @Test
    fun `beide Dateien sind lesbar und passen zusammen`() {
        val codes = fine.map { it.code }.toSet()
        assertTrue(fine.size > 200)
        assertTrue(read("countries_coarse.bin").all { it.code in codes && it.areas.isNotEmpty() })
    }

    @Test
    fun `Orte landen im richtigen Land`() {
        assertEquals("Österreich", name(47.80, 13.045))
        assertEquals("Norwegen", name(68.15, 13.6))
        assertEquals("Monaco", name(43.738, 7.42))
        assertEquals("Neuseeland", name(-36.85, 174.76))
        assertEquals("Lesotho", name(-29.6, 28.2))
    }

    @Test
    fun `an der Grenze entscheidet der Ortsname`() {
        assertEquals("Deutschland", name(47.66, 9.175, "Konstanz, Deutschland"))
        assertEquals("Schweiz", name(47.645, 9.17, "Kreuzlingen, Schweiz"))
    }

    @Test
    fun `ein unpassender Name zaehlt nicht`() {
        assertEquals("Deutschland", name(52.52, 13.40, "Restaurant, Mexiko"))
    }

    @Test
    fun `mitten im Meer liegt kein Land`() {
        assertNull(name(45.0, -35.0))
    }

    @Test
    fun `jede Reise steht einmal bei ihrem Land`() {
        val berlin = VisitedPlace(52.52, 13.40)
        val wien = VisitedPlace(48.21, 16.37)
        val visited = visitedCountries(
            listOf("Eins" to listOf(berlin, wien, berlin), "Zwei" to listOf(wien)), finder,
        )
        assertEquals(listOf("Deutschland", "Österreich"), visited.map { it.country.name })
        assertEquals(listOf("Eins", "Zwei"), visited[1].tripTitles)
    }
}
