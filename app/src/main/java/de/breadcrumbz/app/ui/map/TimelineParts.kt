package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.TimelineStation
import de.breadcrumbz.app.domain.util.outerLegs
import de.breadcrumbz.app.domain.util.segmentKey
import de.breadcrumbz.app.ui.theme.perFont
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Was Filmstreifen und Lupe zeigen – dieselben Daten wie die klassische zl. */
internal class TimelineContent(
    val stations: List<TimelineStation>,
    /** Pins in Routenreihenfolge. */
    val stops: List<Stop>,
    val stopTitles: Map<String, String>,
    val entryBodies: Map<String, String>,
    val photoBitmap: (String) -> ImageBitmap?,
    val photoPath: (String) -> String?,
    val segmentModes: Map<String, TransportMode>,
    val segmentStyles: Map<String, TrackStyle>,
    val defaultStyle: TrackStyle,
    val transitLegs: Set<String>,
    /** Zwischenstationen je Pin: Pin-ID → Eintrag-ID. */
    val pinHosts: Map<String, String>,
    val openPinEntries: List<String>,
    val totalKm: Double,
    val transitKm: Double,
) {
    val pinCounts: Map<String, Int> = pinHosts.values.groupingBy { it }.eachCount()

    fun placeOf(station: TimelineStation): String =
        station.pin?.stopId?.let { stopTitles[it] }.orEmpty()

    fun modeOf(leg: Int): TransportMode? {
        val from = stops.getOrNull(leg) ?: return null
        val to = stops.getOrNull(leg + 1) ?: return null
        return segmentModes[segmentKey(from.id, to.id)]
    }

    fun isOpen(ticket: TimelineItem): Boolean =
        stations.any { it.item.id != ticket.id && it.item.transitId == ticket.transitId }
}

internal class TimelineActions(
    val onItemClick: (TimelineItem) -> Unit,
    val onPhotoClick: (String) -> Unit,
    /** Loses Foto lang gedrückt. */
    val onPhotoLongPress: (String) -> Unit,
    val onPinClick: (String) -> Unit,
    /** Linie oder Verkehrsmittel-Symbol angetippt (Start, Ziel). */
    val onSegmentClick: (String, String) -> Unit,
    val onTogglePins: (String) -> Unit,
    val onTransitClick: (TimelineItem) -> Unit,
)

/** Stück der Linie in einer Linienart. */
internal class LineRun(val left: Float, val right: Float, val style: TrackStyle, val subtle: Boolean)

/** Abschnitte als Stücke der Linie; gleiche Nachbarn ohne Naht zusammengefasst. */
internal fun TimelineContent.lineRuns(stopXs: List<Float>): List<LineRun> {
    val outer = outerLegs(stops)
    val runs = mutableListOf<LineRun>()
    stops.zipWithNext().forEachIndexed { index, (from, to) ->
        val key = segmentKey(from.id, to.id)
        val style = segmentStyles[key] ?: defaultStyle
        val subtle = index in outer || key in transitLegs
        val right = stopXs[index + 1]
        if (right <= stopXs[index]) return@forEachIndexed
        val last = runs.lastOrNull()
        if (last != null && last.style == style && last.subtle == subtle) {
            runs[runs.lastIndex] = LineRun(last.left, right, style, subtle)
        } else {
            runs.add(LineRun(stopXs[index], right, style, subtle))
        }
    }
    return runs
}

internal val PieceTitle by perFont {
    TextStyle(
        fontFamily = it.title,
        fontWeight = FontWeight.Bold,
        fontSize = (23f * it.titleScale).sp,
        lineHeight = 24.sp,
    )
}
internal val PieceCaption by perFont {
    TextStyle(
        fontFamily = it.title,
        fontWeight = FontWeight.Bold,
        fontSize = (17f * it.titleScale).sp,
        lineHeight = 19.sp,
    )
}
internal val PieceBody by perFont {
    TextStyle(fontFamily = it.body, fontSize = (13.5f * it.bodyScale).sp, lineHeight = 18.sp)
}
internal val PieceSmall by perFont {
    TextStyle(fontFamily = it.body, fontSize = (13f * it.bodyScale).sp, lineHeight = 16.sp)
}

internal fun clockText(time: Long): String =
    SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(time))

internal fun dayText(station: TimelineStation): String =
    "Tag ${station.day}, " + SimpleDateFormat("dd.MM.", Locale.GERMANY).format(Date(station.item.time))

/** Das Verkehrsmittel in der Bildschirmmitte; Tippen öffnet seinen Abschnitt. */
@Composable
internal fun CenterStamp(mode: TransportMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Abschnitt öffnen", role = Role.Button, onClick = onClick),
    ) {
        ModeStamp(mode = mode, heading = 0f)
    }
}

/** Etikett auf einem losen Foto, dem noch der Ort fehlt. */
@Composable
internal fun MissingPlaceLabel(modifier: Modifier = Modifier) {
    Text(
        text = "Ort?",
        color = Color.White,
        fontSize = 11.sp,
        modifier = modifier
            .padding(4.dp)
            .background(Color(0xCC9E2B25), RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
