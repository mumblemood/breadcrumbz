package de.breadcrumbz.app.domain.util

import kotlin.math.cos
import kotlin.math.hypot

/** Ein Pin der Route für [cityLoops]. */
data class LoopStation(val latitude: Double, val longitude: Double)

/**
 * Ein Stadtbesuch, dessen Wege kreuz und quer laufen, als ein einziger Bogen.
 *
 * [legs]: Nummern der Abschnitte (Pin n → Pin n+1), die der Bogen ersetzt.
 * [line]: der fertige Bogen durch alle Pins, vom ersten bis zum letzten Besuch.
 */
class CityLoop(val legs: List<Int>, val line: List<RoutePosition>, val places: Int)

/** Längere Abschnitte sind Fahrten und keine Wege in der Stadt. */
private const val MAX_LEG_METERS = 6_000.0
/** Pins aus verschiedenen Tagen gehören so nah beieinander zur selben Stadt. */
private const val SAME_AREA_METERS = 700.0
/** So nah beieinander zählen Pins als ein Ort. */
private const val SAME_PLACE_METERS = 40.0
private const val MAX_CITY_METERS = 15_000.0
private const val MIN_PLACES = 4
/** Eine Wanderung der Reihe nach liegt bei 1; erst darüber ist es ein Durcheinander. */
private const val MESSY = 1.3
private const val STEPS_PER_CURVE = 12

private class Place(val x: Double, val y: Double) {
    fun to(other: Place): Double = hypot(x - other.x, y - other.y)
}

/**
 * Sucht Städtebesuche mit verworrenen Wegen. Die gespeicherte Route bleibt, wie
 * sie ist; das hier ist nur eine ruhigere Zeichnung für den Blick von weiter weg.
 * Abschnitte ohne [eligible] (Flüge, An-/Abreise) bleiben immer eigene Linien.
 */
fun cityLoops(stations: List<LoopStation>, eligible: (Int) -> Boolean): List<CityLoop> {
    val legs = (0 until stations.size - 1).filter(eligible)
    val short = legs.filter { meters(stations[it], stations[it + 1]) <= MAX_LEG_METERS }
    if (short.size < MIN_PLACES - 1) return emptyList()

    // Zusammenhängende kurze Wege und nahe Pins bilden eine Stadt.
    val parent = IntArray(stations.size) { it }
    fun root(index: Int): Int {
        var at = index
        while (parent[at] != at) {
            parent[at] = parent[parent[at]]
            at = parent[at]
        }
        return at
    }
    short.forEach { parent[root(it + 1)] = root(it) }
    val inCity = short.flatMap { listOf(it, it + 1) }.distinct()
    inCity.forEachIndexed { index, a ->
        for (other in index + 1 until inCity.size) {
            val b = inCity[other]
            if (root(a) != root(b) && meters(stations[a], stations[b]) <= SAME_AREA_METERS) {
                parent[root(b)] = root(a)
            }
        }
    }
    return inCity.groupBy(::root).values.mapNotNull { members ->
        val inside = members.toSet()
        cityLoop(stations, members.sorted(), legs.filter { it in inside && it + 1 in inside })
    }
}

private fun cityLoop(stations: List<LoopStation>, members: List<Int>, legs: List<Int>): CityLoop? {
    val origin = stations[members.first()]
    val lonScale = METERS_PER_DEGREE * cos(Math.toRadians(origin.latitude)).coerceAtLeast(0.01)
    fun place(index: Int) = Place(
        (stations[index].longitude - origin.longitude) * lonScale,
        (stations[index].latitude - origin.latitude) * METERS_PER_DEGREE,
    )
    val places = mutableListOf<Place>()
    members.forEach { index ->
        val here = place(index)
        if (places.none { it.to(here) <= SAME_PLACE_METERS }) places.add(here)
    }
    if (places.size < MIN_PLACES) return null
    val width = places.maxOf { it.x } - places.minOf { it.x }
    val height = places.maxOf { it.y } - places.minOf { it.y }
    if (maxOf(width, height) > MAX_CITY_METERS) return null

    val last = place(members.last())
    val end = places.minBy { it.to(last) }
    val tour = shortTour(places, end)
    val walked = legs.sumOf { place(it).to(place(it + 1)) }
    if (walked < MESSY * tour.zipWithNext { a, b -> a.to(b) }.sum()) return null

    // Rechnen in Kilometern: klein genug für die Genauigkeit der Kurve.
    val nodes = tour.map { LinePoint((it.x / 1_000).toFloat(), (it.y / 1_000).toFloat()) }
    val line = buildList {
        add(nodes.first())
        curvesThrough(nodes).forEachIndexed { index, curve ->
            for (step in 1..STEPS_PER_CURVE) add(curve.at(nodes[index], step / STEPS_PER_CURVE.toFloat()))
        }
    }.map {
        RoutePosition(
            origin.latitude + it.y * 1_000 / METERS_PER_DEGREE,
            origin.longitude + it.x * 1_000 / lonScale,
        )
    }
    return CityLoop(legs, line, places.size)
}

/**
 * Kurzer Weg durch alle Orte ohne Überkreuzungen: vom ersten Ort zu [end], oder
 * als Runde zurück, wenn der Besuch dort endet, wo er begann.
 */
private fun shortTour(places: List<Place>, end: Place): List<Place> {
    val open = places.toMutableList()
    val start = open.removeAt(0)
    open.remove(end)
    val tour = mutableListOf(start)
    while (open.isNotEmpty()) {
        val next = open.minBy { it.to(tour.last()) }
        open.remove(next)
        tour.add(next)
    }
    tour.add(end)
    // Umdrehen eines Stücks löst Kreuzungen; Versetzen holt vergessene Orte ab.
    repeat(MAX_ROUNDS) {
        var better = false
        for (i in 1 until tour.size - 2) for (j in i + 1 until tour.size - 1) {
            val now = tour[i - 1].to(tour[i]) + tour[j].to(tour[j + 1])
            if (tour[i - 1].to(tour[j]) + tour[i].to(tour[j + 1]) < now - 0.01) {
                tour.subList(i, j + 1).reverse()
                better = true
            }
        }
        for (i in 1 until tour.size - 1) {
            val moved = tour[i]
            val saved = tour[i - 1].to(moved) + moved.to(tour[i + 1]) - tour[i - 1].to(tour[i + 1])
            tour.removeAt(i)
            fun cost(at: Int) = tour[at - 1].to(moved) + moved.to(tour[at]) - tour[at - 1].to(tour[at])
            val best = (1 until tour.size).minBy(::cost)
            if (cost(best) < saved - 0.01) {
                tour.add(best, moved)
                better = true
            } else {
                tour.add(i, moved)
            }
        }
        if (!better) return tour
    }
    return tour
}

private fun LineCurve.at(from: LinePoint, t: Float): LinePoint {
    val s = 1 - t
    fun mix(a: Float, b: Float, c: Float, d: Float) =
        s * s * s * a + 3 * s * s * t * b + 3 * s * t * t * c + t * t * t * d
    return LinePoint(
        mix(from.x, control1.x, control2.x, end.x),
        mix(from.y, control1.y, control2.y, end.y),
    )
}

private fun meters(a: LoopStation, b: LoopStation): Double =
    haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)

private const val METERS_PER_DEGREE = 111_320.0
private const val MAX_ROUNDS = 40

/**
 * Die ganze Reise als ruhige Linien für kleine Vorschaukarten: verworrene
 * Städte als Bogen, alles dazwischen von Pin zu Pin.
 */
fun calmLines(stations: List<LoopStation>): List<List<LoopStation>> {
    val loops = cityLoops(stations) { true }
    val inCity = loops.flatMap { it.legs }.toSet()
    val lines = loops.map { loop -> loop.line.map { LoopStation(it.latitude, it.longitude) } }.toMutableList()
    var from = 0
    while (from < stations.size - 1) {
        if (from in inCity) {
            from++
            continue
        }
        var to = from + 1
        while (to < stations.size - 1 && to !in inCity) to++
        lines.add(stations.subList(from, to + 1))
        from = to
    }
    return lines
}
