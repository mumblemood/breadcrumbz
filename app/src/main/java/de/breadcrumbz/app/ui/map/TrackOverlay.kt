package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** Ein Stück der Route und seine Linienart. */
data class TrackPath(
    val points: List<GeoPoint>,
    val style: TrackStyle,
    /** An-/Abreise und Transit: blasser. */
    val subtle: Boolean,
    /** Abschnitt (Start>Ziel), zu dem das Stück gehört. */
    val key: String,
)

/**
 * Zeichnet alle Reiselinien auf die Karte, mit demselben Stift wie die zl. Auch
 * die gestrichelten: osmdroid beginnt bei jedem Teilstück einer Linie einen neuen
 * Strich. Weit herausgezoomt sind die Teilstücke kürzer als ein Strich, und die
 * Lücken verschwinden.
 */
class TrackOverlay(
    tracks: List<TrackPath>,
    private val cityRoutes: CityRoutes,
) : Overlay() {

    // Gestrichelte Stücke liegen unter Straßen und Fußspuren.
    private val paths = tracks.sortedBy { it.style != TrackStyle.DASHED }

    private val painter = LegPainter()
    private val screenPaths = paths.map { screenPathOf(it.points) }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || paths.isEmpty()) return
        val density = mapView.resources.displayMetrics.density
        val frame = MapFrame(mapView, margin = 40f * density)
        paths.forEachIndexed { index, path ->
            if (cityRoutes.isHidden(path.key, mapView)) return@forEachIndexed
            frame.runs(screenPaths[index]).forEach { run ->
                painter.draw(
                    canvas, run.xs, run.ys, path.style, path.subtle, density,
                    mapView.projection.intrinsicScreenRect, run.startLength,
                )
            }
        }
    }
}
