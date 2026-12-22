package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import de.breadcrumbz.app.domain.model.TransportMode
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.atan2
import kotlin.math.hypot

/** Ein Abschnitt, auf dem das Symbol seines Verkehrsmittels sitzt. */
data class StampPath(val points: List<GeoPoint>, val mode: TransportMode)

/**
 * Verkehrsmittel-Stempel auf der Linie, gleich groß wie in zl und Liste
 * ([ModeStamp]): immer in der Mitte des Stücks, das gerade auf dem Bildschirm
 * zu sehen ist. Die Nase des Flugzeugs zeigt in Flugrichtung, alle anderen
 * Symbole bleiben aufrecht.
 */
class ModeStampOverlay(
    private val paths: List<StampPath>,
    private val iconOf: (TransportMode) -> Drawable?,
) : Overlay() {

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FBF4E4")
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B2B20")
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

        val drawn = mutableListOf<Pair<Float, Float>>()
        paths.forEach { stamp ->
            val path = stamp.points
            if (path.size < 2) return@forEach
            val icon = iconOf(stamp.mode) ?: return@forEach
            val pixels = path.map { projection.toPixels(it, null) }
            val lengths = FloatArray(pixels.size - 1) { index ->
                hypot(
                    (pixels[index + 1].x - pixels[index].x).toFloat(),
                    (pixels[index + 1].y - pixels[index].y).toFloat(),
                )
            }
            val total = lengths.sum()
            if (total < 1f) return@forEach

            // Die Linie gleichmäßig abtasten und das längste sichtbare Stück suchen.
            val samples = 240
            val xs = FloatArray(samples + 1)
            val ys = FloatArray(samples + 1)
            var segment = 0
            var walked = 0f
            for (index in 0..samples) {
                val target = total * index / samples
                while (segment < lengths.size - 1 && walked + lengths[segment] < target) {
                    walked += lengths[segment]
                    segment++
                }
                val part = if (lengths[segment] > 0f) {
                    ((target - walked) / lengths[segment]).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val start = pixels[segment]
                val end = pixels[segment + 1]
                xs[index] = start.x + (end.x - start.x) * part
                ys[index] = start.y + (end.y - start.y) * part
            }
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
