package de.breadcrumbz.app.domain.util

import kotlin.math.cos
import kotlin.math.hypot

/** Ort eines zl-Elements; [stationIndex] = Pin der Route, an dem es hängt (sonst null). */
data class RouteSpot(
    val latitude: Double,
    val longitude: Double,
    val stationIndex: Int? = null,
)

/** Ein Ort auf der Route. */
data class RoutePosition(val latitude: Double, val longitude: Double)

/**
 * Die gezeichnete Route als eine durchgehende Punktfolge. Damit fährt die Karte
 * beim Wischen durch die zl an der Linie entlang.
 *
 * [stationStart]: Nummer des Punkts, an dem jeder Pin der Route liegt.
 */
class RoutePath(
    private val latitudes: DoubleArray,
    private val longitudes: DoubleArray,
    private val stationStart: IntArray,
) {
    private val size = latitudes.size

    /** Strecke vom Anfang bis zu jedem Punkt in Metern. */
    private val lengths = DoubleArray(size).also { sums ->
        for (index in 1 until size) {
            sums[index] = sums[index - 1] + haversineMeters(
                latitudes[index - 1], longitudes[index - 1],
                latitudes[index], longitudes[index],
            )
        }
    }

    /**
     * Ordnet jedem Element seinen Punkt auf der Linie zu, in Reisereihenfolge
     * und nie rückwärts. Elemente ohne Pin (Fotos) werden nur zwischen den
     * beiden benachbarten Pins gesucht: Auf einer Strecke, die hin und zurück
     * führt, landet ein Foto vom Hinweg sonst auf dem Rückweg, und die Karte
     * springt. -1 = kein Ort oder zu weit weg von der Linie.
     */
    fun align(spots: List<RouteSpot?>): IntArray {
        val result = IntArray(spots.size) { -1 }
        if (size < 2) return result
        // Pins zuerst: Ihre Lage auf der Linie ist genau bekannt.
        var last = 0
        spots.forEachIndexed { index, spot ->
            val at = spot?.stationIndex?.let { stationStart.getOrNull(it) } ?: return@forEachIndexed
            result[index] = at
            if (at >= last) last = at
        }
        val upper = IntArray(spots.size)
        var next = size - 1
        for (index in spots.indices.reversed()) {
            if (result[index] >= 0) next = minOf(next, result[index])
            upper[index] = next
        }
        var from = 0
        spots.forEachIndexed { index, spot ->
            if (spot == null) return@forEachIndexed
            if (result[index] < 0) {
                result[index] = nearest(spot, from, maxOf(from, upper[index]))
            }
            from = maxOf(from, result[index])
        }
        return result
    }

    /** Die erste Stelle zwischen [from] und [to], an der die Linie nah vorbeiführt. */
    private fun nearest(spot: RouteSpot, from: Int, to: Int): Int {
        val lonScale = cos(Math.toRadians(spot.latitude)) * METERS_PER_DEGREE
        fun distance(index: Int) = hypot(
            (latitudes[index] - spot.latitude) * METERS_PER_DEGREE,
            (longitudes[index] - spot.longitude) * lonScale,
        )
        var best = Double.MAX_VALUE
        for (index in from..to) best = minOf(best, distance(index))
        if (best > MAX_OFF_ROUTE_METERS) return -1
        val near = best * 1.5 + 50.0
        var found = -1
        var foundDistance = Double.MAX_VALUE
        for (index in from..to) {
            val distance = distance(index)
            if (distance <= near) {
                if (distance < foundDistance) {
                    foundDistance = distance
                    found = index
                }
            } else if (found >= 0) {
                break
            }
        }
        return found
    }

    /** Ort nach dem Anteil [part] (0..1) der Strecke zwischen zwei Punkten der Linie. */
    fun between(from: Int, to: Int, part: Float): RoutePosition? {
        if (from < 0 || to <= from || to >= size) return null
        val target = lengths[from] + (lengths[to] - lengths[from]) * part.coerceIn(0f, 1f)
        var low = from
        var high = to
        while (high - low > 1) {
            val middle = (low + high) / 2
            if (lengths[middle] <= target) low = middle else high = middle
        }
        val span = lengths[high] - lengths[low]
        val t = if (span > 0.0) ((target - lengths[low]) / span).coerceIn(0.0, 1.0) else 0.0
        return RoutePosition(
            latitudes[low] + (latitudes[high] - latitudes[low]) * t,
            longitudes[low] + (longitudes[high] - longitudes[low]) * t,
        )
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_320.0
        /** Weiter weg folgt die Karte der Linie nicht. */
        const val MAX_OFF_ROUTE_METERS = 3_000.0
    }
}
