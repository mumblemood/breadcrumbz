package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Linienart eines Abschnitts. Karte, zl und Liste benutzen dieselbe:
 * FOOTPRINTS = zu Fuß, ROAD = Auto/Campingbus als Landstraße alter Karten,
 * DASHED = alles andere (schwarz gestrichelt mit weißem Unterzug),
 * HIDDEN = ausgeblendet: auf der Karte keine Linie, in zl und Liste nur feine
 * blasse Punkte, damit Pins und Bilder nicht in der Luft hängen.
 */
enum class TrackStyle { FOOTPRINTS, ROAD, DASHED, HIDDEN }

/**
 * Der eine Stift für alle Reiselinien. Er zeichnet auf Bildschirmpunkte,
 * deshalb sieht eine Linienart auf der Karte, in der zl und in der Liste
 * wirklich gleich aus. Abstände in dp.
 */
class LegPainter {

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B2B20")
        style = Paint.Style.FILL
    }
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val oval = RectF()
    private val roadEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B2B20")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val roadFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F6EFE1")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val roadPath = Path()

    private val dashUnder = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashTop = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#733B2B20")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    /**
     * [visible]: Fußabdrücke außerhalb werden übersprungen (null = alles zeichnen).
     * [startLength]: Länge der Linie vor dem ersten Punkt, wenn nur ein Stück
     * gezeichnet wird – Striche und Abdrücke bleiben so an ihrem Platz.
     */
    fun draw(
        canvas: Canvas,
        xs: FloatArray,
        ys: FloatArray,
        style: TrackStyle,
        subtle: Boolean,
        density: Float,
        visible: Rect? = null,
        startLength: Double = 0.0,
    ) {
        if (xs.size < 2) return
        ink.alpha = if (subtle) 120 else 230
        halo.alpha = if (subtle) 90 else 170
        when (style) {
            TrackStyle.ROAD -> drawRoad(canvas, xs, ys, subtle, density)
            TrackStyle.DASHED -> drawDashed(canvas, xs, ys, subtle, density, startLength)
            TrackStyle.HIDDEN -> drawDots(canvas, xs, ys, density, startLength)
            TrackStyle.FOOTPRINTS -> drawFootprints(canvas, xs, ys, density, visible, startLength)
        }
    }

    private fun drawFootprints(
        canvas: Canvas,
        xs: FloatArray,
        ys: FloatArray,
        density: Float,
        visible: Rect?,
        startLength: Double,
    ) {
        val margin = 40f * density
        val step = 11f * density
        // Der erste Abdruck, der auf oder hinter dem Anfang des Stücks liegt.
        val first = ceil((startLength - step / 2.0) / step).coerceAtLeast(0.0)
        var carry = (step / 2.0 + first * step - startLength).toFloat()
        var count = (first % 2.0).toInt()
        for (index in 1 until xs.size) {
            val x0 = xs[index - 1]
            val y0 = ys[index - 1]
            val dx = xs[index] - x0
            val dy = ys[index] - y0
            val length = hypot(dx, dy)
            if (length < 0.01f) continue
            val angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
            var along = carry
            while (along <= length) {
                val t = along / length
                val x = x0 + dx * t
                val y = y0 + dy * t
                if (visible == null ||
                    (x > visible.left - margin && x < visible.right + margin &&
                        y > visible.top - margin && y < visible.bottom + margin)
                ) {
                    footprint(canvas, x, y, angle, count % 2 == 0, density)
                }
                count++
                along += step
            }
            carry = along - length
        }
    }

    /** Ein kleiner Schuhabdruck: Sohle plus Ferse, seitlich versetzt. */
    private fun footprint(canvas: Canvas, x: Float, y: Float, angle: Float, left: Boolean, density: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angle)
        canvas.translate(0f, (if (left) -3.5f else 3.5f) * density)
        // Weißer Hauch darunter, damit die Spur auf jeder Karte lesbar bleibt.
        oval.set(-4.2f * density, -2.4f * density, 4.6f * density, 2.4f * density)
        canvas.drawOval(oval, halo)
        // Sohle (vorne) und Ferse (hinten).
        oval.set(0f, -1.7f * density, 3.6f * density, 1.7f * density)
        canvas.drawOval(oval, ink)
        oval.set(-3.4f * density, -1.3f * density, -0.6f * density, 1.3f * density)
        canvas.drawOval(oval, ink)
        canvas.restore()
    }

    /** Gestrichelt – dieselben Werte wie die Linien der Karte ([RouteStyling]). */
    private fun drawDashed(
        canvas: Canvas,
        xs: FloatArray,
        ys: FloatArray,
        subtle: Boolean,
        density: Float,
        startLength: Double,
    ) {
        tracePath(xs, ys)
        dashUnder.color = if (subtle) RouteStyling.SUBTLE_UNDER_COLOR else RouteStyling.UNDER_COLOR
        dashUnder.strokeWidth = if (subtle) RouteStyling.SUBTLE_UNDER_WIDTH else RouteStyling.UNDER_WIDTH
        canvas.drawPath(roadPath, dashUnder)
        val scale = density * if (subtle) 0.5f else 1f
        dashTop.color = if (subtle) RouteStyling.SUBTLE_LINE_COLOR else RouteStyling.LINE_COLOR
        dashTop.strokeWidth = if (subtle) RouteStyling.SUBTLE_LINE_WIDTH else RouteStyling.LINE_WIDTH
        dashTop.pathEffect = DashPathEffect(
            floatArrayOf(RouteStyling.DASH_DP * scale, RouteStyling.GAP_DP * scale),
            (startLength % ((RouteStyling.DASH_DP + RouteStyling.GAP_DP) * scale)).toFloat(),
        )
        canvas.drawPath(roadPath, dashTop)
    }

    /** Ausgeblendeter Abschnitt in zl und Liste. */
    private fun drawDots(canvas: Canvas, xs: FloatArray, ys: FloatArray, density: Float, startLength: Double) {
        tracePath(xs, ys)
        val gap = 8f * density
        dots.strokeWidth = 2.4f * density
        // Striche der Länge fast 0 mit runden Enden ergeben Punkte.
        dots.pathEffect = DashPathEffect(floatArrayOf(0.1f, gap), (startLength % (gap + 0.1f)).toFloat())
        canvas.drawPath(roadPath, dots)
    }

    private fun tracePath(xs: FloatArray, ys: FloatArray) {
        roadPath.reset()
        roadPath.moveTo(xs[0], ys[0])
        for (index in 1 until xs.size) roadPath.lineTo(xs[index], ys[index])
    }

    /** Landstraße: Tintenband, darin ein helles Band – ergibt zwei feine Ränder. */
    private fun drawRoad(canvas: Canvas, xs: FloatArray, ys: FloatArray, subtle: Boolean, density: Float) {
        tracePath(xs, ys)
        val scale = if (subtle) 0.6f else 1f
        halo.style = Paint.Style.STROKE
        halo.strokeWidth = 10f * density * scale
        halo.strokeCap = Paint.Cap.ROUND
        halo.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(roadPath, halo)
        halo.style = Paint.Style.FILL
        roadEdge.alpha = if (subtle) 120 else 235
        roadEdge.strokeWidth = 7f * density * scale
        canvas.drawPath(roadPath, roadEdge)
        roadFill.alpha = 255
        roadFill.strokeWidth = 4.4f * density * scale
        canvas.drawPath(roadPath, roadFill)
    }
}
