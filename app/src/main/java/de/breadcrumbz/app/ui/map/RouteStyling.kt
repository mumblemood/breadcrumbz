package de.breadcrumbz.app.ui.map

import android.graphics.Canvas
import android.graphics.DashPathEffect
import de.breadcrumbz.app.data.route.OnlineRoute
import de.breadcrumbz.app.domain.model.RouteChoice
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.haversineMeters
import de.breadcrumbz.app.domain.util.segmentKey
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.Projection
import org.osmdroid.views.overlay.Polyline
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Die Linie auf der Karte sieht genauso aus wie in der zl und in der Liste:
 * Das Verkehrsmittel bestimmt die Linienart ([trackStyle]) und wie die Punkte
 * geführt werden. Gestrichelte Linien haben einen weißen Unterzug; ihre
 * schwarzen Striche sind etwa einen halben Pin lang.
 *
 * Ein Tippen auf die Linie öffnet die Verkehrsmittel-Auswahl des Abschnitts.
 */
object RouteStyling {

    // Dieselben Werte benutzt auch die Zeitleiste – Karte und Timeline sehen
    // dadurch identisch aus: weißer Unterzug, schwarze gestrichelte Linie.
    val LINE_COLOR = 0xFF3B2B20.toInt()
    val UNDER_COLOR = 0xFFFFFFFF.toInt()
    const val LINE_WIDTH = 14f
    const val UNDER_WIDTH = 26f
    /** Etwa die Hälfte eines Pins – in dp, damit es auf allen Geräten passt. */
    const val DASH_DP = 18f
    const val GAP_DP = 10f

    /** Linienart zum Verkehrsmittel – gilt für Karte, zl und Liste. */
    fun trackStyle(mode: TransportMode, routeMode: RouteMode): TrackStyle = when {
        routeMode == RouteMode.DIRECT -> TrackStyle.DASHED
        mode == TransportMode.WALK -> TrackStyle.FOOTPRINTS
        mode == TransportMode.CAR || mode == TransportMode.CAMPER -> TrackStyle.ROAD
        else -> TrackStyle.DASHED
    }

    fun build(
        mapView: MapView,
        stops: List<Stop>,
        defaultMode: TransportMode,
        routeMode: RouteMode,
        /** Verkehrsmittel pro Abschnitt (Start>Ziel als Schlüssel). */
        segmentModes: Map<String, TransportMode> = emptyMap(),
        /** Fertige Online-Routen pro Abschnitt (Start>Ziel als Schlüssel). */
        overridePoints: Map<String, OnlineRoute> = emptyMap(),
        /**
         * Geltende Routenführung pro Abschnitt (Häkchen oder automatisch).
         * Fehlt ein Abschnitt, wird die Linie wie bisher lokal gezeichnet.
         */
        segmentRouting: Map<String, RouteChoice> = emptyMap(),
        /**
         * Hier landen sichtbare Luftlinien-Stücke von Fuß-/Autoabschnitten
         * (Pin im Gelände, keine Straßenverbindung). Sie liegen gestrichelt
         * zwischen den Spuren. Null = sie werden Teil der Spur.
         */
        offroadLines: MutableList<Polyline>? = null,
        /** Selbst gesetzte Punkte pro Abschnitt – auch offline sichtbar. */
        waypoints: Map<String, List<GeoPoint>> = emptyMap(),
        onLineClick: (GeoPoint) -> Unit = {},
        /** Hier landen die Punkte jedes Abschnitts (für die Symbole auf der Linie). */
        legPaths: MutableMap<String, List<GeoPoint>>? = null,
        /**
         * Hier landen Fuß- und Autoabschnitte: sie bekommen statt der
         * gestrichelten Linie Fußspuren bzw. eine Reifenspur ([TrackOverlay]).
         * Ist die Liste null, bleibt es bei der gestrichelten Linie.
         */
        trackPaths: MutableList<TrackPath>? = null,
    ): List<Polyline> {
        // Die Reihenfolge kommt chronologisch aus der Reise (Foto-Zeitstempel).
        // Der Aufruf sortiert die Stops vor; hier darf nichts mehr umsortiert werden.
        val ordered = stops
        if (ordered.size < 2) return emptyList()

        if (routeMode == RouteMode.DIRECT) {
            val via = mutableListOf<GeoPoint>()
            val stopAt = mutableListOf<Int>()
            ordered.forEachIndexed { index, stop ->
                if (index > 0) waypoints[stop.id].orEmpty().forEach { via.add(it) }
                stopAt.add(via.size)
                via.add(GeoPoint(stop.latitude, stop.longitude))
            }
            val points = smooth(via)
            // smooth() macht aus jedem Teilstück gleich viele Punkte.
            val perStep = (points.size - 1) / (via.size - 1)
            for (index in 1 until ordered.size) {
                legPaths?.put(
                    segmentKey(ordered[index - 1].id, ordered[index].id),
                    points.subList(stopAt[index - 1] * perStep, stopAt[index] * perStep + 1),
                )
            }
            return listOf(
                underLine(mapView, points),
                topLine(mapView, points) { _, _, point ->
                    onLineClick(point ?: points.last())
                    true
                },
            )
        }

        return buildList {
            for (index in 1 until ordered.size) {
                val from = ordered[index - 1]
                val to = ordered[index]
                // Der Schlüssel enthält beide Endpunkte. Zieht sich ein Pin
                // durch eine Zeitänderung nach vorn, darf die alte Straßenroute
                // nicht am neuen Abschnitt hängen bleiben.
                val key = segmentKey(from.id, to.id)
                val mode = segmentModes[key] ?: defaultMode
                // Veraltete Straßendaten dürfen niemals in einen anderen Modus
                // hineinwirken – sonst bleibt CAR sichtbar, obwohl WALK gewählt ist.
                // Flüge bleiben immer Bögen – Häkchen gelten nur am Boden/Wasser.
                val choice = segmentRouting[key]?.takeIf { mode != TransportMode.PLANE }
                val online = overridePoints[key]?.takeIf {
                    choice == RouteChoice.ROADS || choice == RouteChoice.ALL_PATHS
                }
                // Online-Stücke: Straßen werden alle km gesampelt und als Spline
                // gezeichnet; Wege genau so, wie sie liegen (Serpentinen!);
                // Luftlinien-Stücke bleiben gerade.
                val pieces = online?.pieces?.map { piece ->
                    when {
                        piece.offroad -> piece.copy(points = listOf(piece.points.first(), piece.points.last()))
                        choice == RouteChoice.ROADS -> piece.copy(
                            points = piece.sketch
                                ?: sketchLine(piece.points).also { piece.sketch = it },
                        )
                        else -> piece
                    }
                }
                val points = when {
                    pieces != null -> OnlineRoute(pieces).points
                    choice == RouteChoice.DIRECT -> buildList {
                        // Luftlinie: gerade von Punkt zu Punkt, auch offline.
                        add(GeoPoint(from.latitude, from.longitude))
                        addAll(waypoints[to.id].orEmpty())
                        add(GeoPoint(to.latitude, to.longitude))
                    }
                    // Auch offline laufen die Punkte durch einen Spline,
                    // damit die Linie überall gleich weich aussieht.
                    else -> smooth(
                        routeVia(
                            from = GeoPoint(from.latitude, from.longitude),
                            to = GeoPoint(to.latitude, to.longitude),
                            via = waypoints[to.id].orEmpty(),
                            mode = mode,
                        ),
                    )
                }
                legPaths?.put(key, points)
                // An- und Abreise sind nur Rahmen der Reise: dünner und blasser.
                val subtle = (index == 1 && from.isArrivalDeparture) ||
                    (index == ordered.lastIndex && to.isArrivalDeparture)
                val track = trackStyle(mode, routeMode)
                if (track != TrackStyle.DASHED && trackPaths != null) {
                    if (pieces != null && pieces.any { it.offroad } && offroadLines != null) {
                        // Straße – Luftlinie – Straße: Spur nur, wo es Weg gibt,
                        // dazwischen die normale gestrichelte Linie.
                        pieces.forEach { piece ->
                            if (piece.offroad) {
                                offroadLines.add(underLine(mapView, piece.points, subtle))
                                offroadLines.add(
                                    topLine(mapView, piece.points, subtle) { _, _, point ->
                                        onLineClick(point ?: GeoPoint(to.latitude, to.longitude))
                                        true
                                    },
                                )
                            } else {
                                trackPaths.add(TrackPath(piece.points, track, subtle))
                            }
                        }
                    } else {
                        trackPaths.add(TrackPath(points, track, subtle))
                    }
                    // Nur zum Antippen, die Spur selbst zeichnet TrackOverlay.
                    add(
                        TapLine(mapView).apply {
                            setPoints(points)
                            width = if (subtle) SUBTLE_LINE_WIDTH else LINE_WIDTH
                            infoWindow = null
                            setOnClickListener { _, _, point ->
                                onLineClick(point ?: GeoPoint(to.latitude, to.longitude))
                                true
                            }
                        },
                    )
                    continue
                }
                add(underLine(mapView, points, subtle))
                add(topLine(mapView, points, subtle) { _, _, point ->
                    onLineClick(point ?: GeoPoint(to.latitude, to.longitude))
                    true
                })
            }
        }
    }

    /** Reagiert auf Tippen, zeichnet aber nichts – das spart bei jedem Bild Arbeit. */
    private class TapLine(mapView: MapView) : Polyline(mapView) {
        override fun draw(canvas: Canvas, projection: Projection) = Unit
    }

    /** Blasse, dünne Variante für An- und Abreise. */
    val SUBTLE_LINE_COLOR = 0x803B2B20.toInt()
    val SUBTLE_UNDER_COLOR = 0x99FFFFFF.toInt()
    const val SUBTLE_LINE_WIDTH = 6f
    const val SUBTLE_UNDER_WIDTH = 12f

    private fun underLine(
        mapView: MapView,
        points: List<GeoPoint>,
        subtle: Boolean = false,
    ): Polyline = line(
        mapView, points,
        if (subtle) SUBTLE_UNDER_COLOR else UNDER_COLOR,
        if (subtle) SUBTLE_UNDER_WIDTH else UNDER_WIDTH,
        dashed = false,
    ).apply {
        infoWindow = null
    }

    private fun topLine(
        mapView: MapView,
        points: List<GeoPoint>,
        subtle: Boolean = false,
        onClick: Polyline.OnClickListener,
    ): Polyline = line(
        mapView, points,
        if (subtle) SUBTLE_LINE_COLOR else LINE_COLOR,
        if (subtle) SUBTLE_LINE_WIDTH else LINE_WIDTH,
        dashed = true,
        dashScale = if (subtle) 0.5f else 1f,
    ).apply {
        // Keine Sprechblase: ein Tippen öffnet die Verkehrsmittel-Auswahl.
        infoWindow = null
        setOnClickListener(onClick)
    }

    private fun line(
        mapView: MapView,
        points: List<GeoPoint>,
        color: Int,
        width: Float,
        dashed: Boolean,
        dashScale: Float = 1f,
    ): Polyline = Polyline(mapView).apply {
        setPoints(points)
        this.color = color
        this.width = width
        val density = mapView.resources.displayMetrics.density
        paint.pathEffect = if (dashed) {
            DashPathEffect(
                floatArrayOf(DASH_DP * density * dashScale, GAP_DP * density * dashScale),
                0f,
            )
        } else {
            null
        }
    }

    /** Führt die Linie über alle gesetzten Zwischenpunkte des Abschnitts. */
    private fun routeVia(
        from: GeoPoint,
        to: GeoPoint,
        via: List<GeoPoint>,
        mode: TransportMode,
    ): List<GeoPoint> {
        val nodes = buildList {
            add(from)
            addAll(via)
            add(to)
        }
        return buildList {
            for (index in 1 until nodes.size) {
                val start = nodes[index - 1]
                val end = nodes[index]
                val segment = when (mode) {
                    TransportMode.PLANE -> flightArc(start, end)
                    TransportMode.KAYAK -> arc(start, end, wave = true)
                    TransportMode.CAR, TransportMode.CAMPER -> handDrawnRoad(start, end)
                    else -> listOf(start, end)
                }
                if (index == 1) addAll(segment) else addAll(segment.drop(1))
            }
        }
    }

    /**
     * Online-Punkte nur alle 1000 m entlang der gefahrenen Strecke sampeln.
     * Start und Ende bleiben exakt; danach ein einziger Catmull-Rom-Spline
     * durch alle Samples. Keine seitliche Sinus-Welle.
     */
    private fun sketchLine(source: List<GeoPoint>): List<GeoPoint> {
        if (source.size < 2) return source

        val sampled = mutableListOf(source.first())
        var travelled = 0.0
        var nextSample = 1_000.0

        for (index in 1 until source.size) {
            val from = source[index - 1]
            val to = source[index]
            val leg = haversineMeters(
                from.latitude, from.longitude,
                to.latitude, to.longitude,
            )
            if (leg <= 0.0 || leg.isNaN()) continue

            while (nextSample < travelled + leg - 1e-6) {
                val t = (nextSample - travelled) / leg
                sampled.add(
                    GeoPoint(
                        from.latitude + (to.latitude - from.latitude) * t,
                        from.longitude + (to.longitude - from.longitude) * t,
                    ),
                )
                nextSample += 1_000.0
            }
            travelled += leg
        }

        // Letzter Punkt exakt, aber kein Doppelpunkt bei exaktem km-Rand.
        if (sampled.last() != source.last()) sampled.add(source.last())
        return smooth(sampled)
    }

    /**
     * Ungefähre Straßenführung, ganz offline: als würde man die Route mit einem
     * Stift auf der Karte nachziehen. Ein Zwischenpunkt pro Kilometer reicht;
     * kleine, deterministische Seitenschwünge lassen sie wie eine Straße wirken.
     */
    private fun handDrawnRoad(from: GeoPoint, to: GeoPoint): List<GeoPoint> {
        val meters = haversineMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        val steps = maxOf(1, ceil(meters / 1_000.0).toInt())
        if (steps == 1) return listOf(from, to)

        val meanLat = Math.toRadians((from.latitude + to.latitude) / 2.0)
        val cosLat = cos(meanLat).coerceAtLeast(0.01)
        val dLat = to.latitude - from.latitude
        val dLonScaled = (to.longitude - from.longitude) * cosLat
        val length = hypot(dLat, dLonScaled)
        if (length == 0.0) return listOf(from, to)
        val perpLat = -dLonScaled / length
        val perpLon = dLat / length
        // Aus den Koordinaten abgeleitet: gleiche Strecke sieht immer gleich aus.
        val phase = ((from.latitude * 1_000.0).toLong() xor
            (to.longitude * 1_000.0).toLong()).toDouble() / 1_000.0

        return (0..steps).map { index ->
            val t = index.toDouble() / steps
            val envelope = sin(t * Math.PI)
            val wobbleMeters = (
                sin(t * Math.PI * 4.0 + phase) * 0.7 +
                    sin(t * Math.PI * 9.0 + phase * 0.5) * 0.3
                ) * 90.0 * envelope
            GeoPoint(
                from.latitude + dLat * t + perpLat * wobbleMeters / 111_320.0,
                from.longitude + (to.longitude - from.longitude) * t +
                    perpLon * wobbleMeters / (111_320.0 * cosLat),
            )
        }
    }

    /** Catmull-Rom-Spline durch alle Punkte; Start und Ende bleiben exakt. */
    private fun smooth(source: List<GeoPoint>): List<GeoPoint> {
        if (source.size < 3) return source
        val result = mutableListOf<GeoPoint>()
        for (index in 0 until source.size - 1) {
            val p0 = source[(index - 1).coerceAtLeast(0)]
            val p1 = source[index]
            val p2 = source[index + 1]
            // Klammer wichtig: erst index+2 berechnen, dann begrenzen.
            // Sonst greift die letzte Runde über das Listenende hinaus.
            val p3 = source[(index + 2).coerceAtMost(source.lastIndex)]
            for (step in 0 until 12) {
                val t = step / 12f
                val t2 = t * t
                val t3 = t2 * t
                result.add(
                    GeoPoint(
                        0.5 * (
                            2 * p1.latitude +
                                (-p0.latitude + p2.latitude) * t +
                                (2 * p0.latitude - 5 * p1.latitude + 4 * p2.latitude - p3.latitude) * t2 +
                                (-p0.latitude + 3 * p1.latitude - 3 * p2.latitude + p3.latitude) * t3
                            ),
                        0.5 * (
                            2 * p1.longitude +
                                (-p0.longitude + p2.longitude) * t +
                                (2 * p0.longitude - 5 * p1.longitude + 4 * p2.longitude - p3.longitude) * t2 +
                                (-p0.longitude + 3 * p1.longitude - 3 * p2.longitude + p3.longitude) * t3
                            ),
                    ),
                )
            }
        }
        result.add(source.last())
        return result
    }

    /**
     * Flugbogen: seitlich ausgebeult wie eine Flugroute auf alten Karten.
     * Die Ausbeulung beträgt ein Fünftel der Strecke, egal wie weit der Flug ist.
     */
    private fun flightArc(from: GeoPoint, to: GeoPoint): List<GeoPoint> {
        val steps = 40
        val cosLat = cos(Math.toRadians((from.latitude + to.latitude) / 2.0)).coerceAtLeast(0.05)
        val dLat = to.latitude - from.latitude
        val dLonScaled = (to.longitude - from.longitude) * cosLat
        val length = hypot(dLat, dLonScaled)
        if (length == 0.0) return listOf(from, to)
        // Senkrechte nach links, nach Norden gedreht, damit Bögen nach oben gehen.
        var perpLat = dLonScaled / length
        var perpLon = -dLat / length
        if (perpLat < 0) {
            perpLat = -perpLat
            perpLon = -perpLon
        }
        val lift = length * 0.2
        return (0..steps).map { index ->
            val t = index.toDouble() / steps
            val arch = 4.0 * t * (1.0 - t)
            GeoPoint(
                from.latitude + dLat * t + perpLat * lift * arch,
                from.longitude + (to.longitude - from.longitude) * t +
                    perpLon * lift * arch / cosLat,
            )
        }
    }

    /** Bogen für das Boot; wave = true erzeugt eine Welle. */
    private fun arc(from: GeoPoint, to: GeoPoint, wave: Boolean): List<GeoPoint> {
        val steps = 24
        val midLat = (from.latitude + to.latitude) / 2.0
        val midLon = (from.longitude + to.longitude) / 2.0
        val distance = haversineMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        val lift = minOf(distance / 4_000_000.0, 4.0)
        val bend = if (wave) 1.2 else 0.0
        val result = mutableListOf<GeoPoint>()
        for (index in 0..steps) {
            val t = index.toDouble() / steps
            val arch = sin(t * Math.PI)
            val side = sin(t * Math.PI * 2) * bend
            result.add(
                GeoPoint(
                    midLat + (from.latitude - to.latitude) * (0.5 - t) + arch * lift,
                    midLon + (from.longitude - to.longitude) * (0.5 - t) + side * lift,
                ),
            )
        }
        return result
    }
}
