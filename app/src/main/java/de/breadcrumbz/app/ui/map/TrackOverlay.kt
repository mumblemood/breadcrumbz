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
    private val screenPaths = paths.map { screenPathOf(it.points) }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || paths.isEmpty()) return
        val density = mapView.resources.displayMetrics.density
        val frame = MapFrame(mapView, margin = 40f * density)
        paths.forEachIndexed { index, path ->
            frame.runs(screenPaths[index]).forEach { run ->
                painter.draw(
                    canvas, run.xs, run.ys, path.style, path.subtle, density,
                    mapView.projection.intrinsicScreenRect, run.startLength,
                )
            }
        }
    }
}
