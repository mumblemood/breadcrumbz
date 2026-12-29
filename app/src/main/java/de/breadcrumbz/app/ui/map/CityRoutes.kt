package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import android.view.MotionEvent
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.LoopStation
import de.breadcrumbz.app.domain.util.cityLoops
import de.breadcrumbz.app.domain.util.outerLegs
import de.breadcrumbz.app.domain.util.segmentKey
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.log2

/**
 * Verworrene Stadtwege. Solange die ganze Stadt ins Bild passt, steht ein
 * einziger Bogen durch alle Pins für sie ([CityLoopOverlay]); näher
 * herangezoomt erscheinen die echten Wege. Alle Ebenen der Karte fragen hier
 * nach, damit unsichtbare Wege auch kein Symbol tragen und keinen Tipp fangen.
 */
class CityRoutes private constructor(internal val cities: List<City>) {

    internal class City(
        val keys: Set<String>,
        val points: List<GeoPoint>,
        val style: TrackStyle,
        places: Int,
    ) {
        val path = screenPathOf(points)

        /** Wenige Pins sind schon auf kleinerem Raum übersichtlich. */
        private val share = (places * 0.1).coerceAtMost(0.8)

        fun isGathered(mapView: MapView): Boolean =
            mapView.zoomLevelDouble < ALWAYS_REAL_ZOOM &&
                isSmall(mapView.projection.worldMapSize, mapView.width)

        /** Passt die Stadt bei dieser Größe der Weltkarte gut ins Bild? */
        fun isSmall(world: Double, screenWidth: Int): Boolean = path.extent * world <= screenWidth * share

        /** Kleinster Zoom, der die echten Wege zeigt, plus etwas Luft. */
        fun openZoom(mapView: MapView): Double {
            val now = path.extent * mapView.projection.worldMapSize
            val needed = log2(mapView.width * share / now.coerceAtLeast(1e-6))
            return (mapView.zoomLevelDouble + needed + 0.3).coerceAtMost(ALWAYS_REAL_ZOOM)
        }
    }

    fun isHidden(key: String, mapView: MapView): Boolean =
        cities.any { key in it.keys && it.isGathered(mapView) }

    companion object {
        private const val ALWAYS_REAL_ZOOM = 18.0

        fun of(
            stations: List<Stop>,
            segmentModes: Map<String, TransportMode>,
            defaultMode: TransportMode,
            routeMode: RouteMode,
            /** Ausgeblendetes und Transit gehören nicht in den Bogen. */
            hidden: Set<String> = emptySet(),
        ): CityRoutes {
            val outer = outerLegs(stations)
            fun key(leg: Int) = segmentKey(stations[leg].id, stations[leg + 1].id)
            fun mode(leg: Int) = segmentModes[key(leg)] ?: defaultMode
            val loops = cityLoops(stations.map { LoopStation(it.latitude, it.longitude) }) { leg ->
                leg !in outer && key(leg) !in hidden && mode(leg) != TransportMode.PLANE
            }
            return CityRoutes(
                loops.map { loop ->
                    City(
                        keys = loop.legs.map(::key).toSet(),
                        points = loop.line.map { GeoPoint(it.latitude, it.longitude) },
                        // Die Linienart, die in dieser Stadt am häufigsten vorkommt.
                        style = loop.legs.groupingBy { RouteStyling.trackStyle(mode(it), routeMode) }
                            .eachCount().maxBy { it.value }.key,
                        places = loop.places,
                    )
                },
            )
        }
    }
}

/** Zeichnet die Bögen; ein Tipp darauf zoomt zu den echten Wegen. */
class CityLoopOverlay(
    private val routes: CityRoutes,
    private val onOpen: (GeoPoint, Double) -> Unit,
) : Overlay() {

    private val painter = LegPainter()

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || routes.cities.isEmpty()) return
        val density = mapView.resources.displayMetrics.density
        val frame = MapFrame(mapView, margin = 40f * density)
        routes.cities.filter { it.isGathered(mapView) }.forEach { city ->
            frame.runs(city.path).forEach { run ->
                painter.draw(
                    canvas, run.xs, run.ys, city.style, false, density,
                    mapView.projection.intrinsicScreenRect, run.startLength,
                )
            }
        }
    }

    override fun onSingleTapConfirmed(event: MotionEvent, mapView: MapView): Boolean {
        val reach = 14.0 * mapView.resources.displayMetrics.density
        val frame = MapFrame(mapView, margin = 0f)
        val city = routes.cities.firstOrNull { city ->
            city.isGathered(mapView) && frame.runs(city.path).any { it.passes(event.x, event.y, reach) }
        } ?: return false
        val touched = mapView.projection.fromPixels(event.x.toInt(), event.y.toInt())
        onOpen(GeoPoint(touched.latitude, touched.longitude), city.openZoom(mapView))
        return true
    }
}
