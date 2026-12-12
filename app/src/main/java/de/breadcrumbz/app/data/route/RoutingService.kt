package de.breadcrumbz.app.data.route

import de.breadcrumbz.app.BuildConfig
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
 * - Auto/Campingbus: OSRM (router.project-osrm.org), Straßen.
 * - Zu Fuß: BRouter (brouter.de) mit dem Profil „hiking-mountain“. Es nimmt
 *   alle begehbaren Wege inkl. kleiner Wanderpfade (bis SAC T3) und zieht
 *   markierte Wanderwege vor. Fällt BRouter aus, hilft der Fuß-Router der
 *   FOSSGIS (routing.openstreetmap.de) aus.
 *
 * Fällt alles aus, bleibt die bisherige, lokal gezeichnete Linie sichtbar.
 */
class RoutingService {
    enum class Profile { DRIVING, WALKING }

    private val cache = object : LinkedHashMap<String, List<GeoPoint>>(64, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, List<GeoPoint>>?,
        ): Boolean = size > 64
    }

    /**
     * @param points Pins und selbst gesetzte Zwischenpunkte in Fahrtrichtung.
     * @return Wegpunkte oder null, wenn keine Verbindung da ist.
     */
    suspend fun route(
        points: List<GeoPoint>,
        profile: Profile = Profile.DRIVING,
    ): List<GeoPoint>? = withContext(Dispatchers.IO) {
        if (points.size < 2) return@withContext null
        val coords = points.map {
            String.format(Locale.US, "%.5f,%.5f", it.longitude, it.latitude)
        }
        val key = profile.name + ":" + coords.joinToString(";")
        synchronized(cache) { cache[key] }?.let { return@withContext it }

        val result = when (profile) {
            Profile.DRIVING -> osrm(OSRM_DRIVING, coords)
            Profile.WALKING -> brouterHiking(coords) ?: osrm(OSRM_FOOT, coords)
        } ?: return@withContext null
        synchronized(cache) { cache[key] = result }
        result
    }

    private fun osrm(base: String, coords: List<String>): List<GeoPoint>? {
        val address = base + URLEncoder.encode(coords.joinToString(";"), "UTF-8") +
            "?overview=full&geometries=geojson&alternatives=false&steps=false"
        val body = fetch(address) ?: return null
        return try {
            val coordinates = JSONObject(body).optJSONArray("routes")
                ?.optJSONObject(0)
                ?.optJSONObject("geometry")
                ?.optJSONArray("coordinates")
                ?: return null
            toPoints(coordinates)
        } catch (_: Exception) {
            null
        }
    }

    private fun brouterHiking(coords: List<String>): List<GeoPoint>? {
        val address = "https://brouter.de/brouter?lonlats=" +
            URLEncoder.encode(coords.joinToString("|"), "UTF-8") +
            "&profile=hiking-mountain&alternativeidx=0&format=geojson"
        val body = fetch(address, timeoutMs = 12_000) ?: return null
        return try {
            val coordinates = JSONObject(body).optJSONArray("features")
                ?.optJSONObject(0)
                ?.optJSONObject("geometry")
                ?.optJSONArray("coordinates")
                ?: return null
            toPoints(coordinates)
        } catch (_: Exception) {
            null
        }
    }

    /** GeoJSON-Koordinaten [lon, lat, (Höhe)] in GeoPoints, ohne Doppelpunkte. */
    private fun toPoints(coordinates: JSONArray): List<GeoPoint>? {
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

    private fun fetch(address: String, timeoutMs: Int = 8_000): String? {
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
            if (connection.responseCode !in 200..299) return null
            connection.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            // Offline oder Dienst nicht erreichbar: alte Zeichnung bleibt.
            null
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val OSRM_DRIVING = "https://router.project-osrm.org/route/v1/driving/"
        const val OSRM_FOOT = "https://routing.openstreetmap.de/routed-foot/route/v1/driving/"
    }
}
