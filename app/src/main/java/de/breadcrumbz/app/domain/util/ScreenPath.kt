package de.breadcrumbz.app.domain.util

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Sichtbares Stück einer Linie in Bildschirmpunkten. [startLength]: so viele
 * Pixel Linie liegen davor – damit Striche und Fußspuren beim Verschieben an
 * ihrem Platz bleiben.
 */
class ScreenRun(val xs: FloatArray, val ys: FloatArray, val startLength: Double) {
    /** Führt das Stück höchstens [reach] Pixel an diesem Punkt vorbei? */
    fun passes(x: Float, y: Float, reach: Double): Boolean = (1 until xs.size).any { index ->
        val dx = xs[index] - xs[index - 1]
        val dy = ys[index] - ys[index - 1]
        val square = dx * dx + dy * dy
        val t = if (square > 0f) {
            (((x - xs[index - 1]) * dx + (y - ys[index - 1]) * dy) / square).coerceIn(0f, 1f)
        } else {
            0f
        }
        hypot(xs[index - 1] + dx * t - x, ys[index - 1] + dy * t - y) <= reach
    }
}

/**
 * Eine Linie, deren Punkte nur ein einziges Mal umgerechnet werden ([xs]/[ys]:
 * Lage auf der Weltkarte, 0..1). Bei jedem Bild bleiben nur einfache
 * Multiplikationen übrig, und gezeichnet wird nur, was zu sehen ist. Vorher
 * wurden bei jedem Bild alle Punkte der ganzen Reise neu berechnet.
 */
class ScreenPath(private val xs: DoubleArray, private val ys: DoubleArray) {
    val size: Int get() = xs.size

    /** Länge der Linie bis zu jedem Punkt, in Weltkarten-Breiten. */
    private val lengths = DoubleArray(xs.size).also { sums ->
        for (index in 1 until xs.size) {
            sums[index] = sums[index - 1] + hypot(xs[index] - xs[index - 1], ys[index] - ys[index - 1])
        }
    }
    val length: Double get() = lengths.lastOrNull() ?: 0.0

    private val minX = xs.minOrNull() ?: 0.0
    private val maxX = xs.maxOrNull() ?: 0.0
    private val minY = ys.minOrNull() ?: 0.0
    private val maxY = ys.maxOrNull() ?: 0.0

    /** Größere Seite des Rechtecks um die Linie, in Weltkarten-Breiten. */
    val extent: Double get() = maxOf(maxX - minX, maxY - minY)

    /** Verschiebt die Linie auf die Kopie der Weltkarte, die gerade im Bild ist. */
    fun shiftedOriginX(originX: Double, world: Double, screenCenterX: Double): Double {
        val middle = (minX + maxX) / 2.0 * world + originX
        return originX + ((screenCenterX - middle) / world).roundToInt() * world
    }

    fun intersects(
        originX: Double, originY: Double, world: Double,
        left: Double, top: Double, right: Double, bottom: Double,
    ): Boolean = xs.size >= 2 &&
        maxX * world + originX >= left && minX * world + originX <= right &&
        maxY * world + originY >= top && minY * world + originY <= bottom

    /** Alle Stücke, die das Rechteck berühren. Punkte, die aufeinander fallen, entfallen. */
    fun visibleRuns(
        originX: Double, originY: Double, world: Double,
        left: Double, top: Double, right: Double, bottom: Double,
    ): List<ScreenRun> {
        if (!intersects(originX, originY, world, left, top, right, bottom)) return emptyList()
        val runs = mutableListOf<ScreenRun>()
        var runX = FloatArray(64)
        var runY = FloatArray(64)
        var count = 0
        var runStart = 0.0
        fun put(x: Double, y: Double) {
            if (count == runX.size) {
                runX = runX.copyOf(count * 2)
                runY = runY.copyOf(count * 2)
            }
            runX[count] = x.toFloat()
            runY[count] = y.toFloat()
            count++
        }
        fun close() {
            if (count >= 2) runs.add(ScreenRun(runX.copyOf(count), runY.copyOf(count), runStart))
            count = 0
        }
        var x0 = xs[0] * world + originX
        var y0 = ys[0] * world + originY
        for (index in 1 until xs.size) {
            val x1 = xs[index] * world + originX
            val y1 = ys[index] * world + originY
            val seen = maxOf(x0, x1) >= left && minOf(x0, x1) <= right &&
                maxOf(y0, y1) >= top && minOf(y0, y1) <= bottom
            // Weniger als ein Pixel weiter: Punkt überspringen, aber den letzten behalten.
            val tiny = index < xs.size - 1 && abs(x1 - x0) < 1.0 && abs(y1 - y0) < 1.0
            if (seen && tiny && count > 0) continue
            val long = hypot(x1 - x0, y1 - y0) > 2.0 * (right - left + bottom - top)
            if (seen && long) {
                // Nah herangezoomt ist eine Luftlinie Millionen Pixel lang.
                // Nur das Stück im Bild zählt, sonst entstehen tausende Striche.
                close()
                insidePart(x0, y0, x1, y1, left, top, right, bottom)?.let { (from, to) ->
                    runStart = lengths[index - 1] * world + from * hypot(x1 - x0, y1 - y0)
                    put(x0 + (x1 - x0) * from, y0 + (y1 - y0) * from)
                    put(x0 + (x1 - x0) * to, y0 + (y1 - y0) * to)
                    if (to < 1.0) close()
                }
            } else if (seen) {
                if (count == 0) {
                    runStart = lengths[index - 1] * world
                    put(x0, y0)
                }
                put(x1, y1)
            } else {
                close()
            }
            x0 = x1
            y0 = y1
        }
        close()
        return runs
    }

    /** Anteil einer Strecke (von, bis), der im Rechteck liegt; null = nichts. */
    private fun insidePart(
        x0: Double, y0: Double, x1: Double, y1: Double,
        left: Double, top: Double, right: Double, bottom: Double,
    ): Pair<Double, Double>? {
        var from = 0.0
        var to = 1.0
        fun limit(start: Double, delta: Double, low: Double, high: Double): Boolean {
            if (delta == 0.0) return start in low..high
            val a = (low - start) / delta
            val b = (high - start) / delta
            from = maxOf(from, minOf(a, b))
            to = minOf(to, maxOf(a, b))
            return from < to
        }
        val inside = limit(x0, x1 - x0, left, right) && limit(y0, y1 - y0, top, bottom)
        return if (inside) from to to else null
    }

    /** Tastet die ganze Linie in gleichen Abständen ab ([outX]/[outY] gleich groß). */
    fun sample(originX: Double, originY: Double, world: Double, outX: FloatArray, outY: FloatArray) {
        val last = outX.size - 1
        var segment = 1
        for (index in 0..last) {
            val target = length * index / last
            while (segment < xs.size - 1 && lengths[segment] < target) segment++
            val span = lengths[segment] - lengths[segment - 1]
            val part = if (span > 0.0) ((target - lengths[segment - 1]) / span).coerceIn(0.0, 1.0) else 0.0
            outX[index] = ((xs[segment - 1] + (xs[segment] - xs[segment - 1]) * part) * world + originX).toFloat()
            outY[index] = ((ys[segment - 1] + (ys[segment] - ys[segment - 1]) * part) * world + originY).toFloat()
        }
    }
}
