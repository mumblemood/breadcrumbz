package de.breadcrumbz.app.ui.trips

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.TripEnd
import de.breadcrumbz.app.domain.util.tripEndCandidate
import de.breadcrumbz.app.domain.util.tripEnds
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.MutedInk
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TripEnd.title: String
    get() = if (this == TripEnd.ARRIVAL) "Anreise" else "Abreise"

/** Was man mit An- und Abreise tun kann. */
class TripEndActions(
    /** Ort auf der Karte wählen und dort einen neuen Pin anlegen. */
    val onPickPlace: (end: TripEnd, stopover: Boolean) -> Unit,
    /** Neuer Pin am Ort der anderen Seite (Rundreise von zu Hause aus). */
    val onSamePlace: (TripEnd, Stop) -> Unit,
    /** Vorhandenen Pin zur An-/Abreise dazunehmen. */
    val onUseStop: (TripEnd, Stop) -> Unit,
    val onChangeTime: (TripEnd, Stop) -> Unit,
    val onChangePlace: (Stop) -> Unit,
    val onChangeMode: (TripEnd, Stop) -> Unit,
    val onOpenPin: (Stop) -> Unit,
    val onUnmark: (Stop) -> Unit,
)

/** Pop-up aus dem Reise-Menü: An- und Abreise anlegen und ändern. */
@Composable
fun TripEndsDialog(
    /** Alle Pins in der Reihenfolge der Route. */
    orderedStops: List<Stop>,
    stopTimes: Map<String, Long>,
    /** Verkehrsmittel ab (Anreise) bzw. bis zu (Abreise) diesem Pin; null = keine Strecke. */
    modeAt: (TripEnd, Stop) -> TransportMode?,
    actions: TripEndActions,
    onDismiss: () -> Unit,
) {
    val ends = tripEnds(orderedStops)
    /** Bei mehreren Strecken ist immer nur ein Pin aufgeklappt. */
    var openStopId by remember { mutableStateOf<String?>(null) }
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("An- und Abreise") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Beide stehen auf der Karte, zählen aber nicht zu Reisedatum " +
                        "und Kilometern.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedInk,
                )
                ends.stray.forEach { stop ->
                    Section("Liegt mitten in der Reise") {
                        Text(
                            "„${stop.label}“ ist als An- oder Abreise markiert, hat aber " +
                                "eine Zeit zwischen den anderen Pins.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TripEnd.entries.forEach { end ->
                            ActionRow(
                                if (end == TripEnd.ARRIVAL) {
                                    "Zur Anreise verschieben"
                                } else {
                                    "Zur Abreise verschieben"
                                },
                            ) { actions.onUseStop(end, stop) }
                        }
                        ActionRow("Markierung entfernen") { actions.onUnmark(stop) }
                    }
                }
                TripEnd.entries.forEach { end ->
                    Section(end.title) {
                        val stops = ends.at(end)
                        stops.forEach { stop ->
                            val mode = modeAt(end, stop)
                            val time = stopTimes[stop.id]
                            val open = stops.size == 1 || stop.id == openStopId
                            if (stops.size > 1) {
                                StopHeader(stop, time, mode, open) {
                                    openStopId = stop.id.takeIf { !open }
                                }
                            }
                            if (open) SetEnd(end, stop, time, mode, actions)
                        }
                        if (stops.isEmpty()) {
                            MissingEnd(end, orderedStops, actions)
                        } else {
                            MoreLegs(end, orderedStops, actions)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
    )
}

@Composable
private fun SetEnd(
    end: TripEnd,
    stop: Stop,
    time: Long?,
    mode: TransportMode?,
    actions: TripEndActions,
) {
    ActionRow(stop.label, "Ort ändern") { actions.onChangePlace(stop) }
    ActionRow(time?.let(::formatEndTime) ?: "Ohne Zeit", "Zeit ändern") {
        actions.onChangeTime(end, stop)
    }
    if (mode != null) {
        ActionRow(mode.label, "Verkehrsmittel") { actions.onChangeMode(end, stop) }
    }
    ActionRow("Pin öffnen") { actions.onOpenPin(stop) }
}

/** Mehrere Strecken: Zwischenstopps, nächste Strecke dazunehmen oder abgeben. */
@Composable
private fun MoreLegs(end: TripEnd, orderedStops: List<Stop>, actions: TripEndActions) {
    if (orderedStops.any { !it.isArrivalDeparture }) {
        ActionRow("+  Zwischenstopp auf der Karte wählen") { actions.onPickPlace(end, true) }
    }
    tripEndCandidate(end, orderedStops)?.let { stop ->
        ActionRow("${legLabel(end, stop, orderedStops)} zählt auch dazu") {
            actions.onUseStop(end, stop)
        }
    }
    // Abgeben geht nur von innen, sonst entstünde eine Lücke.
    val stops = tripEnds(orderedStops).at(end)
    val inner = if (end == TripEnd.ARRIVAL) stops.last() else stops.first()
    ActionRow("${legLabel(end, inner, orderedStops)} zählt doch zur Reise") {
        actions.onUnmark(inner)
    }
}

/** Zusammengeklappter Pin einer An- oder Abreise mit mehreren Strecken. */
@Composable
private fun StopHeader(
    stop: Stop,
    time: Long?,
    mode: TransportMode?,
    open: Boolean,
    onClick: () -> Unit,
) {
    val details = listOfNotNull(time?.let(::formatEndTime), mode?.label).joinToString(" · ")
    ActionRow("${if (open) "▾" else "▸"}  ${stop.label}\n$details", onClick = onClick)
}

@Composable
private fun MissingEnd(end: TripEnd, orderedStops: List<Stop>, actions: TripEndActions) {
    if (end == TripEnd.DEPARTURE && orderedStops.isEmpty()) {
        Text(
            "Geht, sobald die Reise einen Pin hat.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedInk,
        )
        return
    }
    ActionRow(
        if (end == TripEnd.ARRIVAL) "Startort auf der Karte wählen" else "Zielort auf der Karte wählen",
    ) { actions.onPickPlace(end, false) }
    val ends = tripEnds(orderedStops)
    val other = ends.outermost(
        if (end == TripEnd.ARRIVAL) TripEnd.DEPARTURE else TripEnd.ARRIVAL,
    )
    if (other != null) {
        ActionRow(
            if (end == TripEnd.ARRIVAL) {
                "Start am Ort der Abreise: ${other.label}"
            } else {
                "Zurück zum Startort: ${other.label}"
            },
        ) { actions.onSamePlace(end, other) }
    }
    tripEndCandidate(end, orderedStops)?.let { stop ->
        ActionRow(
            "${legLabel(end, stop, orderedStops)} ist die ${end.title}",
        ) { actions.onUseStop(end, stop) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

/** Antippbare Zeile; [hint] sagt rechts, was sich dahinter ändern lässt. */
@Composable
private fun ActionRow(text: String, hint: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, Ink.copy(alpha = 0.5f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.labelSmall, color = MutedInk)
        }
    }
}

/** Strecke, die mit [stop] zur Anreise (ab ihm) bzw. Abreise (bis zu ihm) zählt. */
private fun legLabel(end: TripEnd, stop: Stop, ordered: List<Stop>): String {
    val index = ordered.indexOfFirst { it.id == stop.id }
    val from = if (end == TripEnd.ARRIVAL) stop else ordered.getOrNull(index - 1)
    val to = if (end == TripEnd.ARRIVAL) ordered.getOrNull(index + 1) else stop
    return "${from?.label ?: "Pin"} → ${to?.label ?: "Pin"}"
}

private val Stop.label: String get() = title.ifBlank { "Pin" }

private fun formatEndTime(time: Long): String =
    SimpleDateFormat("EE, dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(time))
