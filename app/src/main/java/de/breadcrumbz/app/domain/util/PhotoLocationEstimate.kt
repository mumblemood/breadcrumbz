package de.breadcrumbz.app.domain.util

import kotlin.math.abs

/** Ein bekannter Ort der Reise zu einer bekannten Zeit (Pin, Eintrag oder Foto mit GPS). */
data class TimedPlace(
    val time: Long,
    val latitude: Double,
    val longitude: Double,
    /** Pin, an den ein geschätztes Foto gehängt werden kann. */
    val stopId: String?,
)

/** Weiter als so weit weg (zeitlich) wird kein Ort mehr geschätzt. */
const val ESTIMATE_MAX_GAP_MS = 3 * 60 * 60 * 1_000L

/**
 * Schätzt, wo ein Foto ohne GPS aufgenommen wurde: am zeitlich nächsten
 * bekannten Ort der Reise. Liegt der mehr als [maxGapMs] entfernt, gibt es
 * bewusst keine Schätzung – dann setzt man den Ort lieber selbst.
 */
fun estimatePlace(
    capturedAt: Long?,
    known: List<TimedPlace>,
    maxGapMs: Long = ESTIMATE_MAX_GAP_MS,
): TimedPlace? {
    if (capturedAt == null || known.isEmpty()) return null
    val nearest = known.minByOrNull { abs(it.time - capturedAt) } ?: return null
    return nearest.takeIf { abs(it.time - capturedAt) <= maxGapMs }
}
