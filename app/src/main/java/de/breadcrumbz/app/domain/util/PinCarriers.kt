package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind

/**
 * Pins, unter denen in der Zeitleiste direkt ein Bild oder Eintrag hängt:
 * ID des Pin-Elements → ID des Elements, das ihn trägt. Beim Import bekommt
 * jede Foto-Gruppe einen eigenen Pin; ohne diese Zuordnung stünde er allein
 * und das Bild erst dahinter.
 *
 * Es zählt das nächste zugehörige Element danach, sonst das davor. Dazwischen
 * dürfen nur Fotos liegen: Sonst tauschten Pins ihre Reihenfolge auf der Route.
 * [items] ist nach Zeit sortiert.
 */
fun pinCarriers(items: List<TimelineItem>): Map<String, String> {
    fun carrier(stopId: String, steps: IntProgression): TimelineItem? {
        for (index in steps) {
            val item = items[index]
            if (item.kind == TimelineKind.STOP || item.kind == TimelineKind.TRANSIT) return null
            if (item.stopId == stopId) return item
            if (item.kind == TimelineKind.ENTRY) return null
        }
        return null
    }
    return buildMap {
        items.forEachIndexed { index, item ->
            val stopId = item.stopId
            if (item.kind != TimelineKind.STOP || stopId == null) return@forEachIndexed
            val found = carrier(stopId, index + 1..items.lastIndex)
                ?: carrier(stopId, index - 1 downTo 0)
            if (found != null) put(item.id, found.id)
        }
    }
}
