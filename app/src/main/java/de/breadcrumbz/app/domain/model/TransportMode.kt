package de.breadcrumbz.app.domain.model

/** Verkehrsmittel für die Kilometer- und Linien-Darstellung. */
enum class TransportMode(val label: String) {
    WALK("Zu Fuß"),
    BIKE("Fahrrad"),
    /**
     * Boot. Der interne Name bleibt KAYAK, damit gespeicherte Reisen,
     * Backups und verschickte Reisen ohne Umbau weiter passen.
     */
    KAYAK("Boot"),
    CAR("Auto"),
    TRAIN("Bahn"),
    PLANE("Flugzeug"),
    CAMPER("Campingbus"),
}

/** Symbol für Menüs und Pop-ups – überall dasselbe Bild zum Verkehrsmittel. */
fun TransportMode.symbol(): String = when (this) {
    TransportMode.WALK -> "🚶"
    TransportMode.BIKE -> "🚲"
    TransportMode.KAYAK -> "⛵"
    TransportMode.CAR -> "🚗"
    TransportMode.TRAIN -> "🚆"
    TransportMode.PLANE -> "✈️"
    TransportMode.CAMPER -> "🚐"
}

/**
 * Routenführung eines Abschnitts, per Häkchen im Abschnitts-Pop-up gewählt.
 * Nicht gesetzt (null) = automatisch passend zum Verkehrsmittel:
 * Auto/Campingbus → Straßen, zu Fuß → alle Wege, Bahn → Gleise,
 * sonst gezeichnete Linie.
 */
enum class RouteChoice(val label: String) {
    /** Gibt es nur bei der Bahn und dort automatisch; wird nie gespeichert. */
    RAILS("Auf Gleisen"),
    ROADS("Nur Straßen"),
    ALL_PATHS("Alle Wege"),
    DIRECT("Luftlinie"),
}

/** Was ohne eigenes Häkchen gilt. Null = lokal gezeichnete Linie wie bisher. */
fun TransportMode.defaultRouteChoice(): RouteChoice? = when (this) {
    TransportMode.CAR, TransportMode.CAMPER -> RouteChoice.ROADS
    TransportMode.WALK -> RouteChoice.ALL_PATHS
    TransportMode.TRAIN -> RouteChoice.RAILS
    else -> null
}

/** AUTO = Linie passend zum Verkehrsmittel, DIREKT = glatter Spline. */
enum class RouteMode { AUTO, DIRECT }
