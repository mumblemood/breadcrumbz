package de.breadcrumbz.app.data.route

import de.breadcrumbz.app.BuildConfig
import de.breadcrumbz.app.domain.util.haversineMeters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Holt Routenlinien aus dem Internet. Nur Koordinaten werden gesendet; es gibt
 * kein Konto, keinen Schlüssel und keinen Nutzer-Namen.
 *
 * - Nur Straßen ([Profile.DRIVING]): OSRM (router.project-osrm.org).
 * - Alle Wege ([Profile.WALKING]): BRouter (brouter.de) mit dem Profil
 *   „hiking-mountain“. Es nimmt alle begehbaren Wege inkl. kleiner Wanderpfade
 *   (bis SAC T3) und zieht markierte Wanderwege vor. Fällt BRouter aus, hilft
 *   der Fuß-Router der FOSSGIS (routing.openstreetmap.de) aus.
 * - Bahn ([Profile.RAIL]): BRouter mit dem Profil „rail“. Es fährt nur auf
 *   Gleisen (Bahn, Schmalspur, Straßenbahn, U-Bahn).
 *
 * Gemischte Strecken: Liegt ein Pin abseits von Straße/Weg, wird das Stück bis
 * zur Straße als Luftlinie angehängt. Gibt es zwischen zwei Punkten gar keine
 * Verbindung, wird dieses Stück zur Luftlinie (Straße – Luftlinie – Straße).
 *
 * Geladene Routen bleiben im [RouteStore] auf dem Handy und werden nicht noch
 * einmal angefragt.
 *
 * Fällt der Dienst ganz aus, gibt es null: die lokale Linie bleibt sichtbar.
 */
class RoutingService(
    private val store: RouteStore,
    /** Adresse und Zeitlimit in ms → HTTP-Status und Text, null = keine Verbindung. */
    private val fetch: (String, Int) -> Pair<Int, String>? = ::download,
) {
    enum class Profile { DRIVING, WALKING, RAIL }

    private sealed interface Outcome {
        /** [substitute] = nur vom Ersatzdienst, nicht vom eigentlichen Wanderweg-Router. */
        data class Found(val line: List<GeoPoint>, val substitute: Boolean = false) : Outcome
        /** Dienst antwortet, findet aber keine Verbindung. */
        data class NoRoute(val substitute: Boolean = false) : Outcome
        /** Offline, Zeitüberschreitung, Serverfehler. */
        data object Failed : Outcome
    }

    private val cache = object : LinkedHashMap<String, StoredRoute>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, StoredRoute>?,
        ): Boolean = size > 64
    }

    /**
     * @param points Pins und selbst gesetzte Zwischenpunkte in Fahrtrichtung.
     * @return Route in Stücken oder null, wenn keine Verbindung zum Dienst da ist.
     */
    suspend fun route(
        points: List<GeoPoint>,
        profile: Profile = Profile.DRIVING,
    ): OnlineRoute? = withContext(Dispatchers.IO) {
        if (points.size < 2) return@withContext null
        val key = keyFor(points, profile)
        // Was in dieser Sitzung schon geladen wurde, wird nicht noch einmal geholt.
        synchronized(cache) { cache[key] }?.let { return@withContext it.route }
        store.load(key)?.takeIf { it.complete }?.let { saved ->
            synchronized(cache) { cache[key] = saved }
            return@withContext saved.route
        }

        val ask: (List<GeoPoint>) -> Outcome = when (profile) {
            Profile.DRIVING -> { legPoints -> osrm(OSRM_DRIVING, legPoints) }
            Profile.WALKING -> { legPoints ->
                brouter("hiking-mountain", legPoints, timeoutMs = 12_000).takeIf { it is Outcome.Found }
                    ?: when (val other = osrm(OSRM_FOOT, legPoints)) {
                        is Outcome.Found -> other.copy(substitute = true)
                        is Outcome.NoRoute -> other.copy(substitute = true)
                        Outcome.Failed -> other
                    }
            }
            Profile.RAIL -> ::railway
        }
        val result = assemble(points, ask) ?: return@withContext null
        synchronized(cache) { cache[key] = result }
        store.save(key, result)
        result.route
    }

    /** Schon geladene Route, ohne ins Internet zu gehen. */
    suspend fun stored(points: List<GeoPoint>, profile: Profile): StoredRoute? =
        withContext(Dispatchers.IO) {
            val key = keyFor(points, profile)
            // Aus dieser Sitzung: gilt als fertig, auch wenn der Ersatzdienst half.
            synchronized(cache) { cache[key] }?.let { return@withContext it.copy(complete = true) }
            store.load(key)?.also { saved ->
                if (saved.complete) synchronized(cache) { cache[key] = saved }
            }
        }

    private fun keyFor(points: List<GeoPoint>, profile: Profile): String =
        profile.name + ":" + points.joinToString(";") { coordinate(it) }

    private fun assemble(
        points: List<GeoPoint>,
        ask: (List<GeoPoint>) -> Outcome,
    ): StoredRoute? {
        var complete = true
        val whole = ask(points)
        when (whole) {
            is Outcome.Found -> return StoredRoute(
                OnlineRoute(withConnectors(points, whole.line)),
                complete = !whole.substitute,
            )
            Outcome.Failed -> return null
            is Outcome.NoRoute -> if (whole.substitute) complete = false
        }
        // Keine durchgehende Verbindung: jedes Teilstück einzeln versuchen.
        // Wo es keinen Weg gibt, wird genau dieses Stück zur Luftlinie.
        val pieces = mutableListOf<RoutePiece>()
        for (index in 1 until points.size) {
            val leg = listOf(points[index - 1], points[index])
            val outcome = if (points.size == 2) whole else ask(leg)
            when (outcome) {
                is Outcome.Found -> {
                    pieces += withConnectors(leg, outcome.line)
                    if (outcome.substitute) complete = false
                }
                is Outcome.NoRoute -> {
                    pieces += RoutePiece(leg, offroad = true)
                    if (outcome.substitute) complete = false
                }
                Outcome.Failed -> return null
            }
        }
        return StoredRoute(OnlineRoute(pieces), complete)
    }

    /** Pin abseits der Straße: Luftlinie bis zum ersten bzw. ab dem letzten Straßenpunkt. */
    private fun withConnectors(points: List<GeoPoint>, line: List<GeoPoint>): List<RoutePiece> {
        val start = points.first()
        val end = points.last()
        return buildList {
            if (distance(start, line.first()) > CONNECTOR_METERS) {
                add(RoutePiece(listOf(start, line.first()), offroad = true))
            }
            add(RoutePiece(line, offroad = false))
            if (distance(line.last(), end) > CONNECTOR_METERS) {
                add(RoutePiece(listOf(line.last(), end), offroad = true))
            }
        }
    }

    private fun osrm(base: String, points: List<GeoPoint>): Outcome {
        val address = base +
            URLEncoder.encode(points.joinToString(";") { coordinate(it) }, "UTF-8") +
            "?overview=full&geometries=geojson&alternatives=false&steps=false"
        val (_, body) = fetch(address, 8_000) ?: return Outcome.Failed
        return try {
            val json = JSONObject(body)
            when (json.optString("code")) {
                "Ok" -> {
                    val coordinates = json.optJSONArray("routes")
                        ?.optJSONObject(0)
                        ?.optJSONObject("geometry")
                        ?.optJSONArray("coordinates")
                    toPoints(coordinates)?.let { Outcome.Found(it) } ?: Outcome.NoRoute()
                }
                "NoRoute", "NoSegment" -> Outcome.NoRoute()
                else -> Outcome.Failed
            }
        } catch (_: Exception) {
            // Keine Antwort des Routers, z. B. die Anmeldeseite eines Hotel-WLANs.
            // Das darf nicht als „kein Weg“ gespeichert werden.
            Outcome.Failed
        }
    }

    /**
     * BRouter sucht das nächste Gleis notfalls kilometerweit entfernt. Ist der Weg
     * dorthin länger als die Strecke selbst, fährt hier keine Bahn.
     */
    private fun railway(points: List<GeoPoint>): Outcome {
        // Lange Bahnfahrten rechnet der Dienst deutlich länger als Wanderungen.
        // Die beiden Werte lassen ihn zielgerichtet suchen statt in alle Richtungen
        // (gleiche Strecke, viel schneller); sonst bricht er ab etwa 500 km ab.
        val outcome = brouter(
            "rail&profile:pass1coefficient=1&profile:pass2coefficient=-1",
            points,
            timeoutMs = 40_000,
        )
        if (outcome !is Outcome.Found) return outcome
        val toRails = distance(points.first(), outcome.line.first()) +
            distance(outcome.line.last(), points.last())
        return if (toRails > distance(points.first(), points.last())) Outcome.NoRoute() else outcome
    }

    private fun brouter(profile: String, points: List<GeoPoint>, timeoutMs: Int): Outcome {
        val address = "https://brouter.de/brouter?lonlats=" +
            URLEncoder.encode(points.joinToString("|") { coordinate(it) }, "UTF-8") +
            "&profile=$profile&alternativeidx=0&format=geojson"
        val (status, body) = fetch(address, timeoutMs) ?: return Outcome.Failed
        // Klare Absage statt Störung: Hier gibt es keine passende Verbindung.
        if (status == 400 && NO_CONNECTION.any { it in body }) return Outcome.NoRoute()
        if (status !in 200..299) return Outcome.Failed
        return try {
            val coordinates = JSONObject(body).optJSONArray("features")
                ?.optJSONObject(0)
                ?.optJSONObject("geometry")
                ?.optJSONArray("coordinates")
            toPoints(coordinates)?.let { Outcome.Found(it) } ?: Outcome.Failed
        } catch (_: Exception) {
            Outcome.Failed
        }
    }

    /** GeoJSON-Koordinaten [lon, lat, (Höhe)] in GeoPoints, ohne Doppelpunkte. */
    private fun toPoints(coordinates: JSONArray?): List<GeoPoint>? {
        if (coordinates == null) return null
        val result = mutableListOf<GeoPoint>()
        for (index in 0 until coordinates.length()) {
            val pair = coordinates.optJSONArray(index) ?: continue
            if (pair.length() < 2) continue
            val point = GeoPoint(pair.optDouble(1), pair.optDouble(0))
            if (point.latitude.isNaN() || point.longitude.isNaN()) continue
            val last = result.lastOrNull()
            if (last != null && last.latitude == point.latitude &&
                last.longitude == point.longitude
            ) continue
            result.add(point)
        }
        return result.takeIf { it.size >= 2 }
    }

    private fun coordinate(point: GeoPoint): String =
        String.format(Locale.US, "%.5f,%.5f", point.longitude, point.latitude)

    private fun distance(a: GeoPoint, b: GeoPoint): Double =
        haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)

    private companion object {
        const val OSRM_DRIVING = "https://router.project-osrm.org/route/v1/driving/"
        const val OSRM_FOOT = "https://routing.openstreetmap.de/routed-foot/route/v1/driving/"
        /** Ab diesem Abstand zwischen Pin und Straße gibt es ein Luftlinien-Stück. */
        const val CONNECTOR_METERS = 25.0
        /** So meldet BRouter, dass es keinen Weg gibt (Status 400, reiner Text). */
        val NO_CONNECTION = listOf("not mapped in existing datafile", "no track found", "island detected")
    }
}

/** HTTP-Status und Text – auch bei Fehlern (OSRM meldet „NoRoute“ mit 400). */
private fun download(address: String, timeoutMs: Int): Pair<Int, String>? {
    var connection: HttpURLConnection? = null
    return try {
        connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = timeoutMs
        connection.readTimeout = timeoutMs
        connection.requestMethod = "GET"
        connection.setRequestProperty(
            "User-Agent",
            "Breadcrumbz/${BuildConfig.VERSION_NAME} (+https://github.com/mumblemood/breadcrumbz)",
        )
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        status to body
    } catch (_: Exception) {
        // Offline oder Dienst nicht erreichbar: alte Zeichnung bleibt.
        null
    } finally {
        connection?.disconnect()
    }
}
