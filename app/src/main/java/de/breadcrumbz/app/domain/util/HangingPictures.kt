package de.breadcrumbz.app.domain.util

import kotlin.math.abs

/**
 * Mitte jedes Bildes in einer Reihe: Dort hängt es an der Linie der
 * Zeitleiste. [left] ist die linke Kante des ersten Bildes, [gap] der Abstand
 * zwischen zwei Bildern.
 */
fun pictureCenters(left: Float, widths: List<Float>, gap: Float): List<Float> {
    var edge = left
    return widths.map { width ->
        val center = edge + width / 2f
        edge += width + gap
        center
    }
}

/**
 * Rückt ein Symbol auf der Linie von einem Bilderfaden weg, damit der Faden
 * nicht quer durch das Symbol läuft. Es weicht zur näheren Seite aus.
 */
fun besideThreads(x: Float, threads: List<Float>, distance: Float): Float {
    val near = threads.minByOrNull { abs(it - x) } ?: return x
    if (abs(near - x) >= distance) return x
    return if (x < near) near - distance else near + distance
}
