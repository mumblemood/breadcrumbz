package de.breadcrumbz.app.data.route

import org.osmdroid.util.GeoPoint

/**
 * Ein Stück einer Online-Route. [offroad] = keine Straße/kein Weg gefunden,
 * dieses Stück ist eine Luftlinie (z. B. vom Pin im Gelände bis zur Straße).
 */
data class RoutePiece(
    val points: List<GeoPoint>,
    val offroad: Boolean,
) {
    /** Einmal berechnete Zeichenlinie – andere Abschnitte ändern daran nichts. */
    var sketch: List<GeoPoint>? = null
}

/** Fertige Online-Route eines Abschnitts: Straße – Luftlinie – Straße … */
data class OnlineRoute(val pieces: List<RoutePiece>) {
    /** Alle Punkte am Stück, ohne doppelte Nahtstellen. */
    val points: List<GeoPoint> = buildList {
        pieces.forEach { piece ->
            piece.points.forEach { point ->
                val last = lastOrNull()
                if (last == null || last.latitude != point.latitude ||
                    last.longitude != point.longitude
                ) {
                    add(point)
                }
            }
        }
    }

    val hasOffroad: Boolean get() = pieces.any { it.offroad }
}
