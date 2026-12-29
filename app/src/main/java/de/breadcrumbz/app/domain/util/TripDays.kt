package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Stop
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Ein Reisetag: seine Strecke und der Pin, an dem er endete. */
data class TripDay(val number: Int, val kilometers: Double, val end: Stop)

/**
 * Kilometer je Reisetag (Luftlinie, ohne An- und Abreise). Zusammen ergeben sie
 * dieselbe Strecke wie im Rückblick. Ein Abschnitt zählt zu dem Tag, an dem man
 * ankommt. Tage ohne Pin fehlen.
 *
 * [visits]: Route aus [routeVisits]. [times]: Zeiten aus [stopTimes]. Tag 1 ist
 * der Tag von [start].
 */
fun tripDays(
    visits: List<Stop>,
    times: Map<String, Long>,
    start: Long,
    end: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<TripDay> {
    fun date(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    val first = date(start)
    val length = ChronoUnit.DAYS.between(first, date(end)).toInt().coerceAtLeast(0) + 1

    val days = mutableListOf<TripDay>()
    var previous: Stop? = null
    visits.filterNot { it.isArrivalDeparture }.forEach { stop ->
        val current = days.lastOrNull()
        val known = times[stop.id]?.let { ChronoUnit.DAYS.between(first, date(it)).toInt() + 1 }
        // Pins ohne echte Zeit (sie zeigen nur, wann sie angelegt wurden) und die
        // Rückkehr zum Parkplatz gehören zum Tag davor. Rückwärts geht es nie.
        val number = maxOf(known?.takeIf { it in 1..length } ?: 1, current?.number ?: 1)
        val way = previous?.let {
            haversineMeters(it.latitude, it.longitude, stop.latitude, stop.longitude) / 1_000.0
        } ?: 0.0
        if (current?.number == number) {
            days[days.lastIndex] = current.copy(kilometers = current.kilometers + way, end = stop)
        } else {
            days.add(TripDay(number, way, stop))
        }
        previous = stop
    }
    return days
}
