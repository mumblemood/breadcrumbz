package de.breadcrumbz.app.domain.util

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/** Ein geschlossener Umriss; Koordinaten in Tausendstel Grad. */
class CountryRing(val longitudes: IntArray, val latitudes: IntArray) {
    val west = longitudes.min()
    val east = longitudes.max()
    val south = latitudes.min()
    val north = latitudes.max()
}

/** Eine zusammenhängende Fläche: Umriss und ausgesparte Löcher. */
class CountryArea(val rings: List<CountryRing>) {
    val outline: CountryRing get() = rings.first()

    /** Grobe Größe, nur zum Vergleichen. */
    val extent: Long
        get() = (outline.east - outline.west).toLong() * (outline.north - outline.south)
}

class Country(val code: String, val name: String, val areas: List<CountryArea>)

/** Liest die Dateien aus assets/world. Aufbau: siehe tools/worldmap/build_countries.py. */
fun readCountries(bytes: ByteArray): List<Country> {
    var position = 0
    fun unsigned(): Int {
        var result = 0
        var shift = 0
        while (true) {
            val part = bytes[position++].toInt()
            result = result or ((part and 127) shl shift)
            if (part >= 0) return result
            shift += 7
        }
    }
    fun signed(): Int = unsigned().let { (it ushr 1) xor -(it and 1) }
    fun text(): String {
        val length = unsigned()
        return String(bytes, position, length, Charsets.UTF_8).also { position += length }
    }
    fun ring(): CountryRing {
        val size = unsigned()
        val longitudes = IntArray(size)
        val latitudes = IntArray(size)
        var longitude = 0
        var latitude = 0
        for (index in 0 until size) {
            longitude += signed()
            latitude += signed()
            longitudes[index] = longitude
            latitudes[index] = latitude
        }
        return CountryRing(longitudes, latitudes)
    }
    return List(unsigned()) {
        Country(
            code = text(),
            name = text(),
            areas = List(unsigned()) { CountryArea(List(unsigned()) { ring() }) },
        )
    }
}

/** Findet zu einer Koordinate das Land – ganz ohne Internet. */
class CountryFinder(countries: List<Country>) {
    // Kleine Länder zuerst: Der Vatikan liegt auch im Umriss von Italien.
    private val bySize = countries.sortedBy { country -> country.areas.maxOf { it.extent } }
    private val byName = countries.associateBy { it.name.lowercase() }

    /**
     * [placeName]: Ortsname wie „Konstanz, Deutschland“. Nahe der Grenze ist er
     * genauer als die vereinfachten Umrisse; passt er nicht zur Lage, zählt er nicht.
     */
    fun find(
        latitude: Double,
        longitude: Double,
        placeName: String? = null,
        nearMeters: Double = COAST_METERS,
    ): Country? {
        placeName?.substringAfterLast(',')?.trim()?.lowercase()
            ?.let { byName[it] }
            ?.takeIf { distance(it, latitude, longitude, NAMED_METERS) <= NAMED_METERS }
            ?.let { return it }
        bySize.firstOrNull { contains(it, latitude, longitude) }?.let { return it }
        // Häfen, Strände und kleine Inseln liegen oft knapp neben dem Umriss.
        return bySize.map { it to distance(it, latitude, longitude, nearMeters) }
            .minByOrNull { it.second }
            ?.takeIf { it.second <= nearMeters }?.first
    }

    private fun contains(country: Country, latitude: Double, longitude: Double): Boolean {
        val x = longitude * 1_000
        val y = latitude * 1_000
        return country.areas.any { area ->
            val outline = area.outline
            x >= outline.west && x <= outline.east && y >= outline.south && y <= outline.north &&
                // Ungerade Zahl von Umrissen darum herum = innen und in keinem Loch.
                area.rings.count { inRing(it, x, y) } % 2 == 1
        }
    }

    private fun inRing(ring: CountryRing, x: Double, y: Double): Boolean {
        var inside = false
        var previous = ring.latitudes.lastIndex
        for (index in ring.latitudes.indices) {
            val y1 = ring.latitudes[index]
            val y2 = ring.latitudes[previous]
            if ((y1 > y) != (y2 > y)) {
                val x1 = ring.longitudes[index]
                val x2 = ring.longitudes[previous]
                if (x < (x2 - x1).toDouble() * (y - y1) / (y2 - y1) + x1) inside = !inside
            }
            previous = index
        }
        return inside
    }

    /** Meter bis zum Land, 0 innerhalb. Was weiter als [limit] weg ist: unendlich. */
    private fun distance(country: Country, latitude: Double, longitude: Double, limit: Double): Double {
        if (contains(country, latitude, longitude)) return 0.0
        val metersY = METERS_PER_DEGREE / 1_000
        val metersX = metersY * cos(latitude * PI / 180).coerceAtLeast(0.01)
        val x = longitude * 1_000
        val y = latitude * 1_000
        val reachX = limit / metersX
        val reachY = limit / metersY
        var best = Double.POSITIVE_INFINITY
        country.areas.forEach { area ->
            val ring = area.outline
            if (x < ring.west - reachX || x > ring.east + reachX ||
                y < ring.south - reachY || y > ring.north + reachY
            ) {
                return@forEach
            }
            var previous = ring.latitudes.lastIndex
            for (index in ring.latitudes.indices) {
                best = minOf(
                    best,
                    distanceToLine(
                        (ring.longitudes[previous] - x) * metersX,
                        (ring.latitudes[previous] - y) * metersY,
                        (ring.longitudes[index] - x) * metersX,
                        (ring.latitudes[index] - y) * metersY,
                    ),
                )
                previous = index
            }
        }
        return best
    }

    /** Abstand des Nullpunkts zur Strecke zwischen zwei Punkten. */
    private fun distanceToLine(x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val dx = x2 - x1
        val dy = y2 - y1
        val length = dx * dx + dy * dy
        val along = if (length == 0.0) 0.0 else (-(x1 * dx + y1 * dy) / length).coerceIn(0.0, 1.0)
        return hypot(x1 + along * dx, y1 + along * dy)
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
        const val COAST_METERS = 10_000.0
        const val NAMED_METERS = 60_000.0
    }
}
