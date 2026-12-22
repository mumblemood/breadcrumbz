package de.breadcrumbz.app.ui.trips

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.WorldBox
import de.breadcrumbz.app.domain.util.fitPreview
import de.breadcrumbz.app.ui.map.RouteStyling
import de.breadcrumbz.app.ui.map.TrackOverlay
import de.breadcrumbz.app.ui.map.TrackPath
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.TileSystem
import org.osmdroid.views.MapView
import kotlin.math.log2

/**
 * Echte Karte für die Reise-Vorschau auf der Hauptseite: alte Papierkarte
 * mit derselben Linie wie im Kartenbildschirm, ohne Pins.
 * Sie lässt sich nicht bewegen; Tippen öffnet die Reise (das übernimmt die Karte darüber).
 */
@Composable
fun TripMiniMap(
    stops: List<Stop>,
    segmentModes: Map<String, TransportMode>,
    defaultMode: TransportMode,
    routeMode: RouteMode,
    /** Links liegt das Titelbild: dann rückt die Route nach rechts. */
    leaveRoomLeft: Boolean,
    /** So hoch ist der Teil über dem Etikett; dort liegt die Route. */
    routeHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val freeHeight = with(LocalDensity.current) { routeHeight.roundToPx() }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            MapView(context).apply {
                setTileSource(standardTiles())
                overlayManager.tilesOverlay.setColorFilter(paperTileFilter())
                setMultiTouchControls(false)
                isClickable = false
                isFocusable = false
                zoomController.setVisibility(
                    org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER,
                )
                // Gesten gehen an die Karte darüber (öffnen/bearbeiten).
                setOnTouchListener { _, _ -> true }
                minZoomLevel = 1.0
                maxZoomLevel = 16.0
                controller.setZoom(4.0)
                controller.setCenter(GeoPoint(51.0, 10.0))
            }
        },
        onRelease = { it.onDetach() },
        update = { view ->
            val key = listOf(stops, segmentModes, defaultMode, routeMode, leaveRoomLeft, freeHeight)
            if (view.tag == key) return@AndroidView
            view.tag = key
            view.overlays.clear()
            val tracks = mutableListOf<TrackPath>()
            view.overlays.addAll(
                RouteStyling.build(
                    mapView = view,
                    stops = stops,
                    defaultMode = defaultMode,
                    routeMode = routeMode,
                    segmentModes = segmentModes,
                    trackPaths = tracks,
                ),
            )
            view.overlays.add(TrackOverlay(tracks))
            // Die Kachel wächst mit ihrem Text: dann den Ausschnitt neu einpassen.
            (view.getTag(R.id.preview_fit) as? View.OnLayoutChangeListener)
                ?.let(view::removeOnLayoutChangeListener)
            val refit = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                    fit(view, stops, leaveRoomLeft, freeHeight)
                }
            }
            view.setTag(R.id.preview_fit, refit)
            view.addOnLayoutChangeListener(refit)
            fit(view, stops, leaveRoomLeft, freeHeight)
            view.invalidate()
        },
    )
}

private fun fit(view: MapView, allStops: List<Stop>, leaveRoomLeft: Boolean, freeHeight: Int) {
    if (allStops.isEmpty() || view.width <= 0 || view.height <= 0) return
    // An- und Abreise zählen nicht zum Ausschnitt; ihre Linien laufen
    // einfach aus dem Bild heraus.
    val stops = allStops.filterNot { it.isArrivalDeparture }.ifEmpty { allStops }
    val points = stops.map { GeoPoint(it.latitude, it.longitude) }
    val onePlace = points.all { it.distanceToAsDouble(points.first()) < 200.0 }
    val tiles = MapView.getTileSystem()
    val shown = if (onePlace) points.take(1) else points
    val xs = shown.map { tiles.getX01FromLongitude(it.longitude) }
    val ys = shown.map { tiles.getY01FromLatitude(it.latitude) }
    val box = if (onePlace) {
        WorldBox(xs[0], ys[0], xs[0], ys[0])
    } else {
        val width = (xs.max() - xs.min()).coerceAtLeast(MIN_SPAN)
        val height = (ys.max() - ys.min()).coerceAtLeast(MIN_SPAN)
        // Rand rundherum, links zusätzlich Platz für das Polaroid.
        WorldBox(
            left = (xs.min() - width * (if (leaveRoomLeft) 1.0 else 0.18)).coerceAtLeast(0.0),
            top = ys.min() - height * 0.22,
            right = (xs.max() + width * 0.18).coerceAtMost(1.0),
            bottom = ys.max() + height * 0.22,
        )
    }
    val fit = fitPreview(
        box = box,
        viewWidth = view.width.toDouble(),
        viewHeight = view.height.toDouble(),
        freeHeight = freeHeight.toDouble(),
        minWorld = TileSystem.MapSize(view.minZoomLevel),
        maxWorld = TileSystem.MapSize(if (onePlace) 12.0 else view.maxZoomLevel),
    )
    view.controller.setZoom(log2(fit.worldSize / TileSystem.getTileSize()))
    view.controller.setCenter(
        GeoPoint(
            tiles.getLatitudeFromY01(fit.centerY, true),
            tiles.getLongitudeFromX01(fit.centerX, true),
        ),
    )
}

/** Kleinste Ausdehnung des Ausschnitts (etwa 0,002 Grad) als Anteil der Weltkarte. */
private const val MIN_SPAN = 0.002 / 360.0
