package de.breadcrumbz.app.domain.util

/**
 * Bereich auf der Weltkarte (Mercator). 0..1 geht von West nach Ost und von
 * Nord nach Süd.
 */
data class WorldBox(val left: Double, val top: Double, val right: Double, val bottom: Double)

/** Kartenausschnitt: Mitte der Ansicht und Breite der ganzen Weltkarte in Pixeln. */
data class PreviewFit(val centerX: Double, val centerY: Double, val worldSize: Double)

/**
 * Passt [box] in den oberen, [freeHeight] hohen Teil einer Ansicht ein. Der
 * Rest darunter (das Etikett) zeigt die Karte weiter. Die Welt ist immer
 * mindestens so hoch wie die Ansicht, damit kein Rand leer bleibt.
 */
fun fitPreview(
    box: WorldBox,
    viewWidth: Double,
    viewHeight: Double,
    freeHeight: Double,
    minWorld: Double,
    maxWorld: Double,
): PreviewFit {
    val free = freeHeight.coerceIn(1.0, viewHeight)
    val lowest = maxOf(minWorld, viewHeight)
    val world = minOf(viewWidth / (box.right - box.left), free / (box.bottom - box.top))
        .coerceIn(lowest, maxOf(lowest, maxWorld))
    val half = (viewHeight / 2.0 / world).coerceAtMost(0.5)
    val centerY = (box.top + box.bottom) / 2.0 + (viewHeight - free) / 2.0 / world
    return PreviewFit(
        centerX = (box.left + box.right) / 2.0,
        centerY = centerY.coerceIn(half, 1.0 - half),
        worldSize = world,
    )
}
