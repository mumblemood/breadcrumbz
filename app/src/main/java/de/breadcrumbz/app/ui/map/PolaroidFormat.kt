package de.breadcrumbz.app.ui.map

/**
 * Ein Foto hat in jedem Polaroid dasselbe Format – auf der Karte, im Stapel,
 * in der zl, im Notizbuch und in der Detailansicht. Es gilt das echte
 * Seitenverhältnis; nur extreme Panoramen und sehr schmale Hochformate werden
 * mittig auf 16:9 bzw. 9:16 zugeschnitten, überall gleich.
 */
object PolaroidFormat {
    const val MIN_ASPECT = 9f / 16f
    const val MAX_ASPECT = 16f / 9f
    /** Solange ein Bild noch lädt: übliches Kameraformat. */
    const val DEFAULT_ASPECT = 4f / 3f

    /**
     * Hochkant-Fotos liegen in einem gedrehten Polaroid: der dicke Rand mit
     * der Beschriftung sitzt rechts statt unten (Markus, 2026-12-14).
     */
    fun isSideways(width: Int, height: Int): Boolean = aspect(width, height) < 1f

    /** Breite durch Höhe des Bildausschnitts im Polaroid. */
    fun aspect(width: Int, height: Int): Float =
        if (width <= 0 || height <= 0) {
            DEFAULT_ASPECT
        } else {
            (width.toFloat() / height.toFloat()).coerceIn(MIN_ASPECT, MAX_ASPECT)
        }

    /**
     * Ausschnitt des Bildes (links, oben, rechts, unten in Bildpixeln), der
     * genau [aspect] entspricht – mittig, wie ContentScale.Crop.
     */
    fun cropRect(width: Int, height: Int): IntArray {
        val target = aspect(width, height)
        val actual = width.toFloat() / height.coerceAtLeast(1)
        return if (actual > target) {
            val w = (height * target).toInt()
            val left = (width - w) / 2
            intArrayOf(left, 0, left + w, height)
        } else {
            val h = (width / target).toInt()
            val top = (height - h) / 2
            intArrayOf(0, top, width, top + h)
        }
    }
}
