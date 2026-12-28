package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import android.graphics.drawable.Drawable
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.roundToInt

/**
 * Vorschau eines neuen Pins nach langem Halten. Er ist noch nicht gespeichert;
 * erst „Hier setzen“ legt ihn wirklich an. Größe wie ein ausgewählter Pin.
 */
class DraftPinOverlay(
    private val point: GeoPoint,
    private val icon: Drawable,
) : Overlay() {

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val tip = mapView.projection.toPixels(point, null)
        val width = (icon.intrinsicWidth * SCALE).roundToInt()
        val height = (icon.intrinsicHeight * SCALE).roundToInt()
        val left = tip.x - width / 2
        icon.setBounds(left, tip.y - height, left + width, tip.y)
        icon.draw(canvas)
    }

    private companion object {
        const val SCALE = 1.5f
    }
}
