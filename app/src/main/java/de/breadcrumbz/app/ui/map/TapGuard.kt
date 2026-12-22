package de.breadcrumbz.app.ui.map

import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import org.osmdroid.views.MapView
import kotlin.math.hypot

/**
 * Merkt sich, ob sich die Karte gerade bewegt (Wischen, Schwung, Zoom oder
 * Mitfahren mit der zl). Die Foto-Ebene meldet jedes gezeichnete Bild.
 */
object MapMotion {
    private var lastLat = Double.NaN
    private var lastLon = Double.NaN
    private var lastZoom = Double.NaN
    private var movedAt = 0L

    fun noteFrame(mapView: MapView) {
        val center = mapView.mapCenter
        val zoom = mapView.zoomLevelDouble
        if (center.latitude != lastLat || center.longitude != lastLon || zoom != lastZoom) {
            if (!lastLat.isNaN()) movedAt = SystemClock.uptimeMillis()
            lastLat = center.latitude
            lastLon = center.longitude
            lastZoom = zoom
        }
    }

    /** Hat sich die Karte eben noch bewegt? Dann stoppt ein Tipp sie nur. */
    fun movedWithin(millis: Long): Boolean = SystemClock.uptimeMillis() - movedAt < millis
}

/**
 * Unterscheidet sicher zwischen Antippen und Karte verschieben: Ein Tipp
 * ist kurz, bleibt innerhalb der System-Toleranz (statt fester 12 Pixel),
 * kommt mit einem Finger und trifft keine Karte, die sich noch bewegt.
 * Alles andere verschiebt nur die Karte und wählt nichts aus.
 */
class TapGuard {
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var slop = 24f
    var moved = false
        private set
    private var multiTouch = false
    private var mapWasMoving = false

    fun down(event: MotionEvent, mapView: MapView) {
        slop = ViewConfiguration.get(mapView.context).scaledTouchSlop.toFloat()
        downX = event.x
        downY = event.y
        downTime = event.eventTime
        moved = false
        multiTouch = event.pointerCount > 1
        mapWasMoving = MapMotion.movedWithin(120L)
    }

    /** true, sobald der Finger die Toleranz verlassen hat. */
    fun move(event: MotionEvent): Boolean {
        if (event.pointerCount > 1) multiTouch = true
        if (!moved && hypot(event.x - downX, event.y - downY) > slop) moved = true
        return moved
    }

    fun pointerDown() {
        multiTouch = true
    }

    fun isTap(event: MotionEvent): Boolean =
        !moved && !multiTouch && !mapWasMoving &&
            hypot(event.x - downX, event.y - downY) <= slop &&
            event.eventTime - downTime < ViewConfiguration.getLongPressTimeout()
}
