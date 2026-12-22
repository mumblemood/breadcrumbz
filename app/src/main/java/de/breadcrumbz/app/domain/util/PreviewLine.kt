package de.breadcrumbz.app.domain.util

import kotlin.math.hypot
import kotlin.math.sqrt

data class LinePoint(val x: Float, val y: Float)

/** Ein Bogen der Linie: zwei Griffe und der Endpunkt (kubische Bézierkurve). */
data class LineCurve(val control1: LinePoint, val control2: LinePoint, val end: LinePoint)

/**
 * Lässt Punkte weg, die näher als [minGap] am letzten behaltenen liegen. Dichte
 * Pin-Haufen machen die Linie sonst zittrig. Start und Ziel bleiben.
 */
fun thinLine(points: List<LinePoint>, minGap: Float): List<LinePoint> {
    if (points.size < 2) return points
    val result = mutableListOf(points.first())
    for (index in 1 until points.lastIndex) {
        if (distance(result.last(), points[index]) >= minGap) result.add(points[index])
    }
    val end = points.last()
    // Der letzte Zwischenpunkt weicht dem Ziel, wenn er zu dicht davor liegt.
    if (result.size > 1 && distance(result.last(), end) < minGap) result.removeAt(result.lastIndex)
    if (distance(result.last(), end) > 0f) result.add(end)
    return result
}

/**
 * Weiche Bögen durch alle Punkte (zentripetale Catmull-Rom-Kurve). Anders als
 * die einfache Form macht sie keine Schlaufen, wenn auf dichte Pins ein langer
 * Abschnitt folgt. Zwei gleiche Punkte hintereinander sind nicht erlaubt.
 */
fun curvesThrough(points: List<LinePoint>): List<LineCurve> = (1 until points.size).map { index ->
    val from = points[index - 1]
    val to = points[index]
    val step = distance(from, to)
    LineCurve(
        control1 = points.getOrNull(index - 2)?.let { handle(it, from, to, step) } ?: from,
        control2 = points.getOrNull(index + 1)?.let { handle(it, to, from, step) } ?: to,
        end = to,
    )
}

/** Griff an [at] in Richtung [toward]; [other] ist der Nachbar auf der anderen Seite. */
private fun handle(other: LinePoint, at: LinePoint, toward: LinePoint, step: Float): LinePoint {
    val back = distance(other, at)
    val a = sqrt(back)
    val b = sqrt(step)
    val weight = 2 * back + 3 * a * b + step
    val divisor = 3 * a * (a + b)
    return LinePoint(
        (back * toward.x - step * other.x + weight * at.x) / divisor,
        (back * toward.y - step * other.y + weight * at.y) / divisor,
    )
}

private fun distance(a: LinePoint, b: LinePoint): Float = hypot(a.x - b.x, a.y - b.y)
