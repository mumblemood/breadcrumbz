package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenPathTest {

    private val line = ScreenPath(
        DoubleArray(101) { it * 10.0 },
        DoubleArray(101) { 5.0 },
    )

    @Test
    fun `nur das sichtbare Stueck kommt zurueck`() {
        val run = line.visibleRuns(0.0, 0.0, 1.0, 205.0, 0.0, 395.0, 10.0).single()
        assertEquals(200f, run.xs.first(), 0.01f)
        assertEquals(400f, run.xs.last(), 0.01f)
        assertEquals(200.0, run.startLength, 0.01)
    }

    @Test
    fun `ausserhalb wird nichts gezeichnet`() {
        assertTrue(line.visibleRuns(0.0, 0.0, 1.0, 0.0, 50.0, 100.0, 90.0).isEmpty())
    }

    @Test
    fun `wer das Bild verlaesst und zurueckkommt ergibt zwei Stuecke`() {
        val path = ScreenPath(doubleArrayOf(0.0, 10.0, 10.0, 0.0), doubleArrayOf(0.0, 0.0, 100.0, 100.0))
        assertEquals(2, path.visibleRuns(0.0, 0.0, 1.0, -5.0, -5.0, 5.0, 105.0).size)
    }

    @Test
    fun `eng liegende Punkte werden zusammengefasst`() {
        val dense = ScreenPath(DoubleArray(1001) { it * 0.1 }, DoubleArray(1001))
        val run = dense.visibleRuns(0.0, 0.0, 1.0, -10.0, -10.0, 200.0, 10.0).single()
        assertTrue(run.xs.size < 120)
        assertEquals(100f, run.xs.last(), 0.01f)
    }

    @Test
    fun `sehr lange gerade Linie wird auf das Bild gekuerzt`() {
        val long = ScreenPath(doubleArrayOf(0.0, 1_000_000.0), doubleArrayOf(5.0, 5.0))
        val run = long.visibleRuns(0.0, 0.0, 1.0, 5_000.0, 0.0, 5_100.0, 10.0).single()
        assertEquals(5_000f, run.xs.first(), 0.1f)
        assertEquals(5_100f, run.xs.last(), 0.1f)
        assertEquals(5_000.0, run.startLength, 0.1)
    }

    @Test
    fun `Abtasten trifft Anfang Mitte und Ende`() {
        val xs = FloatArray(3)
        val ys = FloatArray(3)
        line.sample(100.0, 0.0, 2.0, xs, ys)
        assertEquals(100f, xs[0], 0.01f)
        assertEquals(1100f, xs[1], 0.01f)
        assertEquals(2100f, xs[2], 0.01f)
        assertEquals(10f, ys[1], 0.01f)
    }

    @Test
    fun `Fahrt haengt nicht von der Bildrate ab`() {
        val whole = easeShare(32f, 70f)
        val half = easeShare(16f, 70f)
        assertEquals(whole, half + (1f - half) * half, 1e-5f)
    }
}
