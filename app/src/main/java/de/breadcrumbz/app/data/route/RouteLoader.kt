package de.breadcrumbz.app.data.route

import org.osmdroid.util.GeoPoint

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
 * dieser Abschnitt auf die lokale Linie zurück.
 *
 * @param publish bekommt nach jedem Schritt alle Routen je Abschnitt.
 */
suspend fun loadRoutes(
    requests: List<RouteRequest>,
    shown: Map<String, OnlineRoute>,
    stored: suspend (RouteRequest) -> StoredRoute?,
    fetch: suspend (RouteRequest) -> OnlineRoute?,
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
    requests.forEach { request ->
        val saved = known[request.segmentKey]
        if (saved?.complete == true) return@forEach
        val route = fetch(request) ?: saved?.route
        val next = if (route != null) {
            routes + (request.segmentKey to route)
        } else {
            routes - request.segmentKey
        }
        if (next != routes) {
            routes = next
            publish(routes)
        }
    }
}
