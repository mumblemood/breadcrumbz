package de.breadcrumbz.app.domain.util

import java.util.Calendar

/** Abstand zum Nachbarn, wenn vor oder hinter der Stelle nichts mehr kommt. */
private const val OUTER_GAP_MS = 30 * 60 * 1_000L

/**
 * Zeit für einen Pin, der direkt in die Zeitleiste gesetzt wird.
 *
 * [before] und [after] sind die Zeiten der Nachbarn, [part] ist die Lage
 * dazwischen (0..1). [dayTime] ist irgendeine Zeit des Tages, in dessen Rahmen
 * getippt wurde: Der Pin bleibt dann in genau diesem Tag. [notBefore] und
 * [notAfter] sind An- und Abreise, die immer außen bleiben.
 * Ohne Nachbarn gibt es keine passende Zeit (null).
 */
fun timeForTimelineSpot(
    before: Long?,
    after: Long?,
    part: Float,
    dayTime: Long? = null,
    notBefore: Long? = null,
    notAfter: Long? = null,
): Long? {
    if (before == null && after == null) return null
    var low = before ?: (after!! - 2 * OUTER_GAP_MS)
    var high = after ?: (before!! + 2 * OUTER_GAP_MS)
    if (before == null && notBefore != null && notBefore < high) low = maxOf(low, notBefore)
    if (after == null && notAfter != null && notAfter > low) high = minOf(high, notAfter)
    if (dayTime != null) {
        val day = Calendar.getInstance().apply {
            timeInMillis = dayTime
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStart = day.timeInMillis
        day.add(Calendar.DAY_OF_MONTH, 1)
        val dayEnd = day.timeInMillis - 1L
        val lowInDay = maxOf(low, dayStart)
        val highInDay = minOf(high, dayEnd)
        if (lowInDay <= highInDay) {
            low = lowInDay
            high = highInDay
        }
    }
    if (high - low < 2L) return low
    val share = if (before != null && after != null) part.coerceIn(0f, 1f) else 0.5f
    return (low + ((high - low) * share.toDouble()).toLong()).coerceIn(low + 1L, high - 1L)
}
