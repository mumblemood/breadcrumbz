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
    val onPickPlace: (TripEnd) -> Unit,
    /** Neuer Pin am Ort der anderen Seite (Rundreise von zu Hause aus). */
    val onSamePlace: (TripEnd, Stop) -> Unit,
    /** Vorhandenen Pin zur An-/Abreise machen. */
    val onUseStop: (TripEnd, Stop) -> Unit,
    val onChangeTime: (TripEnd, Stop) -> Unit,
    val onChangePlace: (Stop) -> Unit,
    val onChangeMode: (TripEnd) -> Unit,
    val onOpenPin: (Stop) -> Unit,
    val onUnmark: (Stop) -> Unit,
)

/** Menü hinter dem Haus-Knopf: An- und Abreise anlegen und ändern. */
@Composable
fun TripEndsDialog(
    /** Alle Pins in der Reihenfolge der Route. */
    orderedStops: List<Stop>,
    stopTimes: Map<String, Long>,
    /** Verkehrsmittel des ersten bzw. letzten Abschnitts; null = kein Abschnitt. */
    modeAt: (TripEnd) -> TransportMode?,
    actions: TripEndActions,
    onDismiss: () -> Unit,
) {
    val ends = tripEnds(orderedStops)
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
                        TripEnd.entries.filter { ends.at(it) == null }.forEach { end ->
                            ActionRow(
                                if (end == TripEnd.ARRIVAL) {
                                    "Als Anreise an den Anfang"
                                } else {
                                    "Als Abreise ans Ende"
                                },
                            ) { actions.onUseStop(end, stop) }
                        }
                        ActionRow("Markierung entfernen") { actions.onUnmark(stop) }
                    }
                }
                TripEnd.entries.forEach { end ->
                    Section(end.title) {
                        val stop = ends.at(end)
                        if (stop != null) {
                            SetEnd(end, stop, stopTimes[stop.id], modeAt(end), actions)
                        } else {
                            MissingEnd(end, orderedStops, actions)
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
        ActionRow(mode.label, "Verkehrsmittel") { actions.onChangeMode(end) }
    }
    ActionRow("Pin öffnen") { actions.onOpenPin(stop) }
    ActionRow("Zählt doch zur Reise") { actions.onUnmark(stop) }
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
    ) { actions.onPickPlace(end) }
    val ends = tripEnds(orderedStops)
    val other = if (end == TripEnd.ARRIVAL) ends.departure else ends.arrival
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
            if (end == TripEnd.ARRIVAL) {
                "Erster Pin ist die Anreise: ${stop.label}"
            } else {
                "Letzter Pin ist die Abreise: ${stop.label}"
            },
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
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.labelSmall, color = MutedInk)
        }
    }
}

private val Stop.label: String get() = title.ifBlank { "Pin" }

private fun formatEndTime(time: Long): String =
    SimpleDateFormat("EE, dd.MM.yyyy HH:mm", Locale.GERMANY).format(Date(time))
