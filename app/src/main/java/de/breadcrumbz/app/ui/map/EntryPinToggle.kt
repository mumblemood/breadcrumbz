package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.Parchment

/** Breite des Schalters in der waagerechten zl. */
val PinToggleWidth = 40.dp

/**
 * Schalter am Eintrag: blendet seine Zwischenstationen (Pins) ein und aus.
 * Der Eintrag und seine Bilder bleiben dabei gleich groß. Der Pfeil zeigt,
 * wohin die Pins kommen: in der zl nach rechts, in der Liste ([vertical]) nach unten.
 */
@Composable
fun EntryPinToggle(
    open: Boolean,
    count: Int,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    val shape = RoundedCornerShape(8.dp)
    val frame = modifier
        .clip(shape)
        .background(Parchment)
        .border(1.dp, Ink.copy(alpha = 0.45f), shape)
        .clickable(
            onClickLabel = if (open) "Pins einklappen" else "Pins ausklappen",
            role = Role.Button,
            onClick = onToggle,
        )
    if (vertical) {
        val pins = if (count == 1) "1 Pin" else "$count Pins"
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = frame,
        ) {
            PlacePinIcon(tint = Color.Unspecified, size = 22.dp)
            ToggleText(if (open) "$pins ausblenden" else "$pins einblenden")
            Chevron(degrees = if (open) 180f else 0f)
        }
    } else {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            modifier = frame,
        ) {
            PlacePinIcon(tint = Color.Unspecified, size = 24.dp)
            ToggleText("$count")
            Chevron(degrees = if (open) 90f else -90f)
        }
    }
}

@Composable
private fun ToggleText(text: String) {
    Text(
        text = text,
        color = Ink,
        fontFamily = BodyFont,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        lineHeight = 15.sp,
        maxLines = 1,
    )
}

/** Derselbe Pfeil wie an der Lasche der zl; 0° zeigt nach unten. */
@Composable
internal fun Chevron(degrees: Float) {
    Canvas(modifier = Modifier.size(14.dp).rotate(degrees)) {
        val halfWidth = 5.dp.toPx()
        val halfHeight = 3.dp.toPx()
        val arrow = Path().apply {
            moveTo(center.x - halfWidth, center.y - halfHeight)
            lineTo(center.x, center.y + halfHeight)
            lineTo(center.x + halfWidth, center.y - halfHeight)
        }
        drawPath(
            arrow, Ink,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
