package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.ui.theme.ActiveFonts
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.Sepia
import de.breadcrumbz.app.ui.theme.perFont
import de.breadcrumbz.app.ui.trips.kilometerText

/** Breite des Tickets in der waagerechten zl. */
val TransitTicketWidth = 132.dp

private val TicketTitle by perFont {
    TextStyle(
        fontFamily = it.title,
        fontWeight = FontWeight.Bold,
        fontSize = (20f * it.titleScale).sp,
        lineHeight = 22.sp,
    )
}

/** Fahrkarte: links und rechts in der Mitte gelocht. */
private val TicketShape = GenericShape { size, _ ->
    val hole = size.height * 0.11f
    val middle = size.height / 2f
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, middle - hole)
    arcTo(Rect(size.width - hole, middle - hole, size.width + hole, middle + hole), 270f, -180f, false)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    lineTo(0f, middle + hole)
    arcTo(Rect(-hole, middle - hole, hole, middle + hole), 90f, -180f, false)
    close()
}

/**
 * Ticket einer Transit-Fahrt für zl und Liste. Mit Umstiegen klappt ein Tippen
 * sie ein und aus, sonst öffnet es den Abschnitt.
 */
@Composable
fun TransitTicket(
    item: TimelineItem,
    open: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** In der Liste zeigt der Pfeil nach unten, in der zl nach rechts. */
    vertical: Boolean = false,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(TicketShape)
            .background(PaperCard)
            .border(1.5.dp, Ink, TicketShape)
            .clickable(
                onClickLabel = when {
                    item.pinCount == 0 -> "Abschnitt öffnen"
                    open -> "Transit einklappen"
                    else -> "Transit ausklappen"
                },
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = item.title,
            color = Ink,
            style = TicketTitle,
            maxLines = 1,
        )
        TicketText(kilometerText(item.kilometers), bold = true)
        if (item.pinCount > 0) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TicketText(if (item.pinCount == 1) "1 Umstieg" else "${item.pinCount} Umstiege")
                Chevron(
                    degrees = when {
                        vertical -> if (open) 180f else 0f
                        else -> if (open) 90f else -90f
                    },
                )
            }
        }
    }
}

@Composable
private fun TicketText(text: String, bold: Boolean = false) {
    Text(
        text = text,
        color = if (bold) Ink else Sepia,
        fontFamily = BodyFont,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        fontSize = (12f * ActiveFonts.bodyScale).sp,
        lineHeight = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
