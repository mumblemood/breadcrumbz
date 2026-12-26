package de.breadcrumbz.app.domain.util

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

/** Mercator wie auf der Reisekarte; die ganze Welt ist 1 × 1, oben links ist 0/0. */
object WorldProjection {
    /** Weiter nördlich und südlich zeigt die Weltkarte nichts mehr. */
    val TOP = y(83.7)
    val BOTTOM = y(-58.0)

    fun x(longitude: Double): Double = longitude / 360.0 + 0.5

    fun y(latitude: Double): Double {
        val angle = latitude.coerceIn(-85.0, 85.0) * PI / 180
        return 0.5 - ln(tan(PI / 4 + angle / 2)) / (2 * PI)
    }

    fun longitude(x: Double): Double = (x - 0.5) * 360.0

    fun latitude(y: Double): Double = atan(sinh((0.5 - y) * 2 * PI)) * 180 / PI
}

/**
 * Setzt eine Linie über die Datumsgrenze fort, statt einmal um die Welt zu
 * springen: Von Japan nach Alaska läuft sie dann rechts über 1 hinaus.
 */
fun unwrapped(xs: List<Double>): List<Double> {
    val result = ArrayList<Double>(xs.size)
    xs.forEach { x ->
        val last = result.lastOrNull()
        result.add(if (last == null) x else x + (last - x).roundToInt())
    }
    return result
}
