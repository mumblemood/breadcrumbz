package de.breadcrumbz.app.data.route

import kotlinx.coroutines.delay
import org.osmdroid.util.GeoPoint

/** Pausen vor jeder Runde: Der kostenlose Gleis- und Wegedienst ist oft kurz überlastet. */
private val ROUNDS_AFTER_MS = listOf(0L, 5_000L, 15_000L, 30_000L)

/** Ein Abschnitt, für den eine Online-Route gebraucht wird. */
data class RouteRequest(
    val segmentKey: String,
    val points: List<GeoPoint>,
    val profile: RoutingService.Profile,
)

/**
 * Lädt nur, was fehlt, und lässt die Linie dabei stehen: Gespeicherte Routen
 * gelten sofort. Für geänderte Abschnitte bleibt die bisherige Linie aus
 * [shown] sichtbar, bis die neue da ist. Klappt das Laden nicht, fällt nur
 * dieser Abschnitt auf die lokale Linie zurück. Wenn alle anderen fertig sind,
 * wird er noch ein paar Mal angefragt.
 *
 * @param publish bekommt nach jedem Schritt alle Routen je Abschnitt.
 */
suspend fun loadRoutes(
    requests: List<RouteRequest>,
    shown: Map<String, OnlineRoute>,
    stored: suspend (RouteRequest) -> StoredRoute?,
    fetch: suspend (RouteRequest) -> OnlineRoute?,
    pause: suspend (Long) -> Unit = { delay(it) },
    publish: (Map<String, OnlineRoute>) -> Unit,
) {
    val known = requests.associate { it.segmentKey to stored(it) }
    var routes = buildMap {
        requests.forEach { request ->
            val route = known[request.segmentKey]?.route ?: shown[request.segmentKey]
            if (route != null) put(request.segmentKey, route)
        }
    }
    publish(routes)
    var missing = requests.filter { known[it.segmentKey]?.complete != true }
    for (wait in ROUNDS_AFTER_MS) {
        if (missing.isEmpty()) return
        if (wait > 0) pause(wait)
        missing = missing.filter { request ->
            val loaded = fetch(request)
            val route = loaded ?: known[request.segmentKey]?.route
            val next = if (route != null) {
                routes + (request.segmentKey to route)
            } else {
                routes - request.segmentKey
            }
            if (next != routes) {
                routes = next
                publish(routes)
            }
            loaded == null
        }
    }
}
