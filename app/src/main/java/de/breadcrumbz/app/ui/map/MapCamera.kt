package de.breadcrumbz.app.ui.map

import androidx.compose.runtime.withFrameNanos
import de.breadcrumbz.app.domain.util.easeShare
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Fährt die Karte weich zu ihrem Ziel. Das Ziel darf sich bei jedem Bild
 * ändern: Beim Wischen durch die zl zieht der Finger das Ziel an der Route
 * entlang, und die Karte gleitet hinterher. Wischen und Einrasten benutzen
 * dieselbe Fahrt, deshalb gibt es dazwischen keinen Ruck und keine Pause.
 */
class MapCamera(
    private val mapView: MapView,
    private val scope: CoroutineScope,
    /** Läuft vor jeder Bewegung (Karte meldet sie dann nicht als Wischen zurück). */
    private val onMove: () -> Unit,
) {
    private var job: Job? = null
    private var center = GeoPoint(0.0, 0.0)
    private var zoom = 0.0
    private var easeMs = FOLLOW_MS
    private var latitude = 0.0
    private var longitude = 0.0
    private var zoomNow = 0.0

    fun glideTo(center: GeoPoint, zoom: Double, easeMs: Float) {
        this.center = center
        this.zoom = zoom
        this.easeMs = easeMs
        onMove()
        if (job?.isActive == true) return
        mapView.controller.stopAnimation(false)
        val start = mapView.mapCenter
        latitude = start.latitude
        longitude = start.longitude
        zoomNow = mapView.zoomLevelDouble
        job = scope.launch {
            var last = 0L
            while (true) {
                val now = withFrameNanos { it }
                val elapsed = if (last == 0L) 16f else (now - last) / 1_000_000f
                last = now
                if (step(elapsed)) break
            }
        }
    }

    /** Hält an, z. B. wenn der Finger die Karte anfasst. */
    fun stop() {
        job?.cancel()
        job = null
    }

    /** Ein Bild weiter; true = angekommen. */
    private fun step(elapsedMs: Float): Boolean {
        onMove()
        val share = easeShare(elapsedMs, easeMs)
        // Mit eigener Lage gerechnet: Die Karte rundet auf ganze Pixel, und
        // kleine Schritte am Ende kämen sonst nie an.
        val pixelsPerDegree = mapView.projection.worldMapSize / 360.0
        val away = hypot(center.latitude - latitude, center.longitude - longitude) * pixelsPerDegree
        val arrived = away < 1.0 && abs(zoom - zoomNow) < 0.004
        val oldZoom = zoomNow
        if (arrived) {
            latitude = center.latitude
            longitude = center.longitude
            zoomNow = zoom
        } else {
            latitude += (center.latitude - latitude) * share
            longitude += (center.longitude - longitude) * share
            zoomNow += (zoom - zoomNow) * share
        }
        if (zoomNow != oldZoom) mapView.controller.setZoom(zoomNow)
        mapView.controller.setCenter(GeoPoint(latitude, longitude))
        return arrived
    }

    companion object {
        /** Beim Wischen dicht am Finger. */
        const val FOLLOW_MS = 70f
        /** Beim Einrasten ruhiger auslaufen. */
        const val SETTLE_MS = 150f
    }
}
