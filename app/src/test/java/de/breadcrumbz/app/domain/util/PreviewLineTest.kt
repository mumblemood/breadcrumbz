package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewLineTest {
    private fun p(x: Int, y: Int) = LinePoint(x.toFloat(), y.toFloat())

    @Test
    fun dichtePinsFallenWegStartUndZielBleiben() {
        assertEquals(
            listOf(p(0, 0), p(20, 0), p(43, 0)),
            thinLine(listOf(p(0, 0), p(3, 0), p(20, 0), p(22, 0), p(40, 0), p(43, 0)), 10f),
        )
        assertEquals(listOf(p(0, 0), p(4, 0)), thinLine(listOf(p(0, 0), p(2, 0), p(4, 0)), 10f))
    }

    @Test
    fun gleicherOrtErgibtKeineLinie() {
        assertEquals(1, thinLine(listOf(p(5, 5), p(5, 5), p(5, 5)), 10f).size)
    }

    @Test
    fun rundreiseBehaeltDenUmkehrpunkt() {
        assertEquals(
            listOf(p(0, 0), p(50, 0), p(0, 0)),
            thinLine(listOf(p(0, 0), p(50, 0), p(0, 0)), 10f),
        )
    }

    @Test
    fun geradeBleibtGerade() {
        curvesThrough(listOf(p(0, 0), p(10, 0), p(100, 0))).forEach {
            assertEquals(0f, it.control1.y, 0.001f)
            assertEquals(0f, it.control2.y, 0.001f)
            assertTrue(it.control1.x in 0f..100f && it.control2.x in 0f..100f)
        }
    }

    @Test
    fun kurzerVorLangemAbschnittSchlaegtNichtAus() {
        val curves = curvesThrough(listOf(p(0, 0), p(10, 0), p(10, 400)))
        // Im kurzen Stück darf der lange Nachbar die Linie nicht wegziehen.
        assertTrue(curves[0].control2.y > -10f)
        assertEquals(p(10, 0), curves[0].end)
        assertEquals(p(10, 400), curves[1].end)
    }
}
