package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** Ein Abschnitt, der als Spur statt als gestrichelte Linie gezeichnet wird. */
data class TrackPath(
    val points: List<GeoPoint>,
    val style: TrackStyle,
    /** An-/Abreise: blasser. */
    val subtle: Boolean,
)

/** Zeichnet Fußspuren und Landstraßen auf die Karte, mit demselben Stift wie die zl. */
class TrackOverlay(private val paths: List<TrackPath>) : Overlay() {

    private val painter = LegPainter()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || paths.isEmpty()) return
        val density = mapView.resources.displayMetrics.density
        val projection = mapView.projection
        val screen = projection.intrinsicScreenRect

        paths.forEach { path ->
            if (path.points.size < 2) return@forEach
            val xs = FloatArray(path.points.size)
            val ys = FloatArray(path.points.size)
            path.points.forEachIndexed { index, point ->
                val pixel = projection.toPixels(point, null)
                xs[index] = pixel.x.toFloat()
                ys[index] = pixel.y.toFloat()
            }
            painter.draw(canvas, xs, ys, path.style, path.subtle, density, screen)
        }
    }
}
