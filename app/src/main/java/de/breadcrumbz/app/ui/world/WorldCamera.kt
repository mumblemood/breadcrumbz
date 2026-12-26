package de.breadcrumbz.app.ui.world

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import de.breadcrumbz.app.domain.util.WorldProjection
import kotlin.math.pow

/**
 * Ausschnitt der Weltkarte. Wird nur beim Zeichnen gelesen, damit Schieben und
 * Zoomen den Bildschirm nicht jedes Mal neu aufbauen.
 */
internal class WorldCamera {
    /** Kartenmitte auf der Welt mit Breite [WORLD]. */
    var center by mutableStateOf(Offset(WORLD / 2, WORLD * 0.4f))
        private set

    /** Pixel je Einheit der Welt; 0 = Größe der Ansicht noch unbekannt. */
    var zoom by mutableFloatStateOf(0f)
        private set

    private var view = Size.Zero
    private val minZoom get() = view.width / WORLD

    fun resize(size: Size) {
        view = size
        if (zoom > 0f) set(center, zoom)
    }

    fun toWorld(screen: Offset): Offset =
        center + (screen - Offset(view.width / 2, view.height / 2)) / zoom

    /** Verschieben und Zoomen mit den Fingern; der Punkt unter [focus] bleibt dort. */
    fun drag(focus: Offset, pan: Offset, factor: Float) {
        if (zoom <= 0f) return
        val anchor = toWorld(focus)
        val next = limit(zoom * factor)
        val middle = Offset(view.width / 2, view.height / 2)
        set(anchor - (focus + pan - middle) / next, next)
    }

    fun show(area: Rect) {
        val (middle, target) = fit(area)
        set(middle, target)
    }

    suspend fun flyTo(area: Rect) {
        if (zoom <= 0f) return show(area)
        val (middle, target) = fit(area)
        flyTo(middle, target)
    }

    suspend fun zoomIn(focus: Offset) {
        if (zoom <= 0f) return
        val target = limit(zoom * 2.5f)
        val anchor = toWorld(focus)
        flyTo(anchor + (center - anchor) * (zoom / target), target)
    }

    private suspend fun flyTo(middle: Offset, target: Float) {
        val from = center
        val start = zoom
        animate(0f, 1f, animationSpec = tween(450, easing = FastOutSlowInEasing)) { t, _ ->
            val now = start * (target / start).pow(t)
            // Die Mitte wandert passend zum Zoom, sonst schwenkt die Karte weit weg.
            val moved = if (target / start in 0.99f..1.01f) {
                t
            } else {
                (1 / start - 1 / now) / (1 / start - 1 / target)
            }
            set(from + (middle - from) * moved, now)
        }
    }

    private fun fit(area: Rect): Pair<Offset, Float> {
        val width = (area.width * 1.35f).coerceAtLeast(MIN_SPAN)
        val height = (area.height * 1.35f).coerceAtLeast(MIN_SPAN)
        return area.center to limit(minOf(view.width / width, view.height / height))
    }

    private fun limit(value: Float) = value.coerceIn(minZoom, maxOf(MAX_ZOOM, minZoom))

    private fun set(middle: Offset, target: Float) {
        zoom = limit(target)
        center = Offset(
            inside(middle.x, 0f, WORLD, view.width / 2 / zoom),
            inside(
                middle.y,
                (WorldProjection.TOP * WORLD).toFloat(),
                (WorldProjection.BOTTOM * WORLD).toFloat(),
                view.height / 2 / zoom,
            ),
        )
    }

    /** Nie über den Rand hinaus; passt alles hinein, steht die Welt in der Mitte. */
    private fun inside(value: Float, low: Float, high: Float, half: Float): Float =
        if (high - low <= half * 2) (low + high) / 2 else value.coerceIn(low + half, high - half)

    private companion object {
        /** Rund 250 Pixel je Längengrad – mehr geben die Umrisse nicht her. */
        const val MAX_ZOOM = 90f

        /** Kleinster Ausschnitt beim Einpassen: etwa fünf Längengrade. */
        const val MIN_SPAN = 14f
    }
}
