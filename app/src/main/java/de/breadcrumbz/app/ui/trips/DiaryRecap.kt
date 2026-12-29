package de.breadcrumbz.app.ui.trips

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.theme.ActiveFonts
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.TitleScriptFont
import de.breadcrumbz.app.ui.theme.TransportIcon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Kennung der Rückblick-Seite; echte Einträge haben eine UUID. */
internal const val RECAP_PAGE_ID = "rueckblick"

/** Nur zum Blättern: Die Seite steht wie ein Eintrag im Buch, wird aber nie gespeichert. */
internal val recapPage = Entry(
    id = RECAP_PAGE_ID,
    tripId = "",
    stopId = null,
    entryAt = null,
    title = "",
    body = "",
    sortIndex = 0,
    createdAt = 0L,
    updatedAt = 0L,
)

/** So weit rutscht der Text nach unten, damit er wie im Eintrag auf der Linie steht. */
private const val TEXT_DROP = 7.6f

internal class RecapRow(
    val label: String,
    val value: String,
    val mode: TransportMode? = null,
)

/** „1.240 km“; kurze Strecken mit einer Nachkommastelle. */
internal fun kilometerText(kilometers: Double): String =
    String.format(Locale.GERMANY, if (kilometers < 9.95) "%.1f km" else "%,.0f km", kilometers)

internal fun recapDates(recap: TripRecap): String {
    val format = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
    return listOfNotNull(recap.startDate, recap.endDate)
        .map { format.format(Date(it)) }.distinct().joinToString(" – ")
}

internal fun recapRows(recap: TripRecap): List<RecapRow> = buildList {
    recap.days?.let { add(RecapRow(if (it == 1) "Tag" else "Tage", "$it")) }
    if (recap.transitDays > 0) {
        add(RecapRow("davon nur Transit", if (recap.transitDays == 1) "1 Tag" else "${recap.transitDays} Tage"))
    }
    add(RecapRow(if (recap.places == 1) "Ort" else "Orte", "${recap.places}"))
    add(RecapRow(if (recap.photos == 1) "Foto" else "Fotos", "${recap.photos}"))
    add(RecapRow(if (recap.entries == 1) "Tagebucheintrag" else "Tagebucheinträge", "${recap.entries}"))
    if (recap.hasDistance) {
        add(RecapRow("Strecke", kilometerText(recap.totalKilometers)))
        recap.kilometers.forEach { (mode, kilometers) ->
            add(RecapRow(mode.label, kilometerText(kilometers), mode))
        }
        if (recap.transitKilometers > 0.0) {
            add(RecapRow("Transit, extra gezählt", kilometerText(recap.transitKilometers)))
        }
    }
}

/** Letzte Seite im Tagebuch: die Reise in Zahlen, jede Zeile auf einer Linie. */
@Composable
internal fun DiaryRecapContent(
    recap: TripRecap,
    s: Float,
    pageHeight: Float,
    scroll: ScrollState,
) {
    val density = LocalDensity.current
    fun dp(px: Float): Dp = with(density) { px.toDp() }
    fun at(x: Float, y: Float) = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
    fun style(size: Float, bold: Boolean = false, italic: Boolean = false) = with(density) {
        TextStyle(
            color = if (italic) bookMeta else bookInk,
            fontFamily = BodyFont,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            fontSize = (size * s * ActiveFonts.bodyScale).toSp(),
        )
    }

    Box(Modifier.fillMaxSize()) {
        Text(
            text = "Reise-Rückblick",
            style = with(density) {
                TextStyle(
                    color = bookInk,
                    fontFamily = TitleScriptFont,
                    fontSize = (TITLE_SIZE * s * ActiveFonts.diaryTitleScale).toSp(),
                )
            },
            maxLines = 1,
            modifier = at(TEXT_X * s, (TITLE_BASELINE - ActiveFonts.diaryTitleAscent * ActiveFonts.diaryTitleScale * TITLE_SIZE) * s),
        )
        val metaHeight = META_SIZE * 1.6f * s
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = at(TEXT_X * s, META_CENTER * s - metaHeight / 2f).height(dp(metaHeight)),
        ) {
            Text(recapDates(recap), style = style(META_SIZE, italic = true), maxLines = 1)
        }

        // Beginnt an der ersten Linie; jede Zeile ist genau einen Linienabstand hoch.
        Column(
            modifier = at(TEXT_X * s, FIRST_RULE * s)
                .width(dp((TEXT_RIGHT - TEXT_X) * s))
                .height(dp((pageHeight - (LAST_RULE_FROM_BOTTOM + FIRST_RULE) * s).coerceAtLeast(0f)))
                .verticalScroll(scroll),
        ) {
            recapRows(recap).forEach { row ->
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.fillMaxWidth().height(dp(RULE_STEP * s)),
                ) {
                    row.mode?.let { mode ->
                        Spacer(Modifier.width(dp(18f * s)))
                        TransportIcon(
                            mode = mode,
                            tint = bookMeta,
                            size = dp(34f * s),
                            modifier = Modifier.offset(y = dp(-5f * s)),
                        )
                        Spacer(Modifier.width(dp(14f * s)))
                    }
                    Text(
                        text = row.label,
                        style = style(BODY_SIZE),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).offset(y = dp(TEXT_DROP * s)),
                    )
                    Text(
                        text = row.value,
                        style = style(BODY_SIZE, bold = row.mode == null),
                        maxLines = 1,
                        modifier = Modifier.offset(y = dp(TEXT_DROP * s)),
                    )
                }
            }
            if (recap.hasDistance) {
                Box(
                    contentAlignment = Alignment.BottomStart,
                    modifier = Modifier.fillMaxWidth().height(dp(RULE_STEP * s)),
                ) {
                    Text(
                        text = "Luftlinie von Pin zu Pin, ohne An- und Abreise",
                        style = style(META_SIZE, italic = true),
                        maxLines = 1,
                        modifier = Modifier.offset(y = dp(4f * s)),
                    )
                }
            }
        }
    }
}
