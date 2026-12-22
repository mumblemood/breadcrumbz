package de.breadcrumbz.app.ui.map

import de.breadcrumbz.app.domain.util.ScreenPath
import de.breadcrumbz.app.domain.util.ScreenRun
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

/** Rechnet die Weltkarten-Lage der Punkte einmal aus. */
internal fun screenPathOf(points: List<GeoPoint>): ScreenPath {
    val tiles = MapView.getTileSystem()
    return ScreenPath(
        DoubleArray(points.size) { tiles.getX01FromLongitude(points[it].longitude) },
        DoubleArray(points.size) { tiles.getY01FromLatitude(points[it].latitude) },
    )
}

/** Der Kartenausschnitt eines Bildes: Maßstab, Verschiebung und sichtbarer Bereich. */
internal class MapFrame(mapView: MapView, margin: Float) {
    private val projection = mapView.projection
    private val screen = projection.intrinsicScreenRect
    private val left = (screen.left - margin).toDouble()
    private val top = (screen.top - margin).toDouble()
    private val right = (screen.right + margin).toDouble()
    private val bottom = (screen.bottom + margin).toDouble()
    private val centerX = (left + right) / 2.0
    val world: Double = projection.worldMapSize
    private val originX: Double
    private val originY: Double

    init {
        val tiles = MapView.getTileSystem()
        val center = mapView.mapCenter
        val pixel = projection.toPixels(center, null)
        originX = pixel.x - tiles.getX01FromLongitude(center.longitude) * world
        originY = pixel.y - tiles.getY01FromLatitude(center.latitude) * world
    }

    fun runs(path: ScreenPath): List<ScreenRun> = path.visibleRuns(
        path.shiftedOriginX(originX, world, centerX), originY, world, left, top, right, bottom,
    )

    fun isVisible(path: ScreenPath): Boolean = path.intersects(
        path.shiftedOriginX(originX, world, centerX), originY, world, left, top, right, bottom,
    )

    fun sample(path: ScreenPath, outX: FloatArray, outY: FloatArray) =
        path.sample(path.shiftedOriginX(originX, world, centerX), originY, world, outX, outY)
}
