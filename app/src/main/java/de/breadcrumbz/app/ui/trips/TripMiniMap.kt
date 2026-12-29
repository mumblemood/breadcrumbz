package de.breadcrumbz.app.ui.trips

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.util.LinePoint
import de.breadcrumbz.app.domain.util.LoopStation
import de.breadcrumbz.app.domain.util.calmLines
import de.breadcrumbz.app.domain.util.WorldBox
import de.breadcrumbz.app.domain.util.curvesThrough
import de.breadcrumbz.app.domain.util.fitPreview
import de.breadcrumbz.app.ui.theme.ActiveLook
import de.breadcrumbz.app.domain.util.thinLine
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.TileSystem
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.log2

/**
 * Echte Karte für die Reise-Vorschau auf der Hauptseite: alte Papierkarte
 * mit einer einfachen durchgezogenen Linie, ohne Pins und ohne An-/Abreise.
 * Sie lässt sich nicht bewegen; Tippen öffnet die Reise (das übernimmt die Karte darüber).
 */
@Composable
fun TripMiniMap(
    stops: List<Stop>,
    /** Zusammenhängende Stücke der Linie, ohne ausgeblendete Abschnitte. */
    runs: List<List<Stop>>,
    /** Links liegt das Titelbild: dann rückt die Route nach rechts. */
    leaveRoomLeft: Boolean,
    /** So hoch ist der Teil über dem Etikett; dort liegt die Route. */
    routeHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val theme = ActiveLook.current.theme
    val freeHeight = with(LocalDensity.current) { routeHeight.roundToPx() }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            MapView(context).apply {
                setTileSource(standardTiles())
                overlayManager.tilesOverlay.setColorFilter(tileFilter(theme))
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
            if (view.getTag(R.id.preview_theme) != theme) {
                view.setTag(R.id.preview_theme, theme)
                view.overlayManager.tilesOverlay.setColorFilter(tileFilter(theme))
                view.invalidate()
            }
            val key = listOf(stops, runs, leaveRoomLeft, freeHeight)
            if (view.tag == key) return@AndroidView
            view.tag = key
            view.overlays.clear()
            runs.forEach { view.overlays.add(PreviewLine(it)) }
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
    // An- und Abreise zählen nicht zum Ausschnitt.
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

/**
 * Eine ruhige, durchgezogene Linie durch die Pins eines Stücks, egal mit
 * welchem Verkehrsmittel. Verworrene Städte sind wie auf der Karte ein einziger Bogen.
 */
private class PreviewLine(stops: List<Stop>) : Overlay() {
    private val lines = calmLines(stops.map { LoopStation(it.latitude, it.longitude) })
        .map { line -> line.map { GeoPoint(it.latitude, it.longitude) } }
    private val under = linePaint(Color.WHITE)
    private val ink = linePaint(Color.parseColor("#111111"))

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val density = mapView.resources.displayMetrics.density
        val path = Path()
        lines.forEach { points ->
            path.addCalmLine(
                points.map { point ->
                    mapView.projection.toPixels(point, null).let { LinePoint(it.x.toFloat(), it.y.toFloat()) }
                },
                minGap = 7f * density,
            )
        }
        under.strokeWidth = 5.5f * density
        ink.strokeWidth = 2.5f * density
        canvas.drawPath(path, under)
        canvas.drawPath(path, ink)
    }

    private fun linePaint(lineColor: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
}

/** Hängt eine weiche Linie durch die Punkte an; zu dichte Punkte fallen weg. */
internal fun Path.addCalmLine(points: List<LinePoint>, minGap: Float) {
    val line = thinLine(points, minGap)
    if (line.size < 2) return
    moveTo(line.first().x, line.first().y)
    curvesThrough(line).forEach { (control1, control2, end) ->
        cubicTo(control1.x, control1.y, control2.x, control2.y, end.x, end.y)
    }
}
