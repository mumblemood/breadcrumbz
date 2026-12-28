package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.toArgb
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.domain.model.TransportMode
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.atan2
import kotlin.math.hypot

/** Ein Abschnitt, auf dem das Symbol seines Verkehrsmittels sitzt. */
class StampPath(val key: String, points: List<GeoPoint>, val mode: TransportMode) {
    internal val screenPath = screenPathOf(points)
}

/**
 * Verkehrsmittel-Stempel auf der Linie, gleich groß wie in zl und Liste
 * ([ModeStamp]): immer in der Mitte des Stücks, das gerade auf dem Bildschirm
 * zu sehen ist. Die Nase des Flugzeugs zeigt in Flugrichtung, alle anderen
 * Symbole bleiben aufrecht.
 */
class ModeStampOverlay(
    private val paths: List<StampPath>,
    private val cityRoutes: CityRoutes,
    private val iconOf: (TransportMode) -> Drawable?,
) : Overlay() {

    private val samples = 240
    private val xs = FloatArray(samples + 1)
    private val ys = FloatArray(samples + 1)

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PaperCard.toArgb()
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ink.toArgb()
        style = Paint.Style.STROKE
    }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow || paths.isEmpty()) return
        val density = mapView.resources.displayMetrics.density
        val projection = mapView.projection
        val iconSize = (ModeStampSize.ICON * density).toInt()
        val stampSize = ModeStampSize.CIRCLE * density
        ringPaint.strokeWidth = ModeStampSize.RING * density
        // Der Rahmen liegt wie in zl und Liste innen am Papierkreis.
        val ringRadius = (stampSize - ringPaint.strokeWidth) / 2f

        val screen = projection.intrinsicScreenRect
        val margin = stampSize

        val frame = MapFrame(mapView, margin = 0f)
        val drawn = mutableListOf<Pair<Float, Float>>()
        paths.forEach { stamp ->
            val path = stamp.screenPath
            if (path.size < 2 || !frame.isVisible(path)) return@forEach
            if (cityRoutes.isHidden(stamp.key, mapView)) return@forEach
            val icon = iconOf(stamp.mode) ?: return@forEach
            val total = (path.length * frame.world).toFloat()
            if (total < 1f) return@forEach

            // Die Linie gleichmäßig abtasten und das längste sichtbare Stück suchen.
            frame.sample(path, xs, ys)
            var bestStart = -1
            var bestLength = 0
            var runStart = -1
            for (index in 0..samples) {
                val visible = xs[index] >= screen.left + margin &&
                    xs[index] <= screen.right - margin &&
                    ys[index] >= screen.top + margin &&
                    ys[index] <= screen.bottom - margin
                if (visible) {
                    if (runStart < 0) runStart = index
                    val length = index - runStart + 1
                    if (length > bestLength) {
                        bestLength = length
                        bestStart = runStart
                    }
                } else {
                    runStart = -1
                }
            }
            if (bestStart < 0) return@forEach
            // Weit herausgezoomt ist der sichtbare Bogen nur ein Strich: dann
            // blendet das Symbol weich aus, statt über Pins zu zappeln.
            val visibleLength = total * bestLength / samples
            val fade = ((visibleLength - stampSize * 2.5f) / (stampSize * 1.5f)).coerceIn(0f, 1f)
            if (fade <= 0f) return@forEach
            val middle = (bestStart + bestLength / 2).coerceIn(1, samples - 1)
            val x = xs[middle]
            val y = ys[middle]
            // Liegen zwei Abschnitte übereinander, reicht ein Symbol.
            if (drawn.any { hypot(it.first - x, it.second - y) < stampSize * 1.3f }) return@forEach
            drawn.add(x to y)
            val alpha = (fade * 255).toInt()
            haloPaint.alpha = alpha
            ringPaint.alpha = alpha
            icon.alpha = alpha
            val heading = Math.toDegrees(
                atan2(
                    (ys[middle + 1] - ys[middle - 1]).toDouble(),
                    (xs[middle + 1] - xs[middle - 1]).toDouble(),
                ),
            ).toFloat()
            val angle = if (stamp.mode == TransportMode.PLANE) heading + 90f else 0f

            canvas.drawCircle(x, y, stampSize / 2f, haloPaint)
            canvas.drawCircle(x, y, ringRadius, ringPaint)
            canvas.save()
            canvas.rotate(angle, x, y)
            icon.setBounds(
                (x - iconSize / 2f).toInt(), (y - iconSize / 2f).toInt(),
                (x + iconSize / 2f).toInt(), (y + iconSize / 2f).toInt(),
            )
            icon.draw(canvas)
            canvas.restore()
        }
    }
}
