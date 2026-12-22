package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.ui.theme.Ink

/**
 * Lasche am oberen Rand des Zeitleisten-Bereichs, ragt links nach oben in die
 * Karte (Markus' Skizze). Pfeil nach unten = einklappen, nach oben = aufklappen.
 * Gehört an den unteren Rand der Karte.
 */
@Composable
fun TimelineTab(collapsed: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val fill = MaterialTheme.colorScheme.surface
    Box(modifier = modifier.fillMaxWidth().height(40.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val line = 1.5.dp.toPx()
            val bottom = size.height
            val top = bottom - 26.dp.toPx()
            val left = 8.dp.toPx()
            val right = left + 44.dp.toPx()
            val radius = 9.dp.toPx()
            val edge = bottom - line / 2f
            val tab = Path().apply {
                moveTo(left, bottom)
                lineTo(left, top + radius)
                quadraticBezierTo(left, top, left + radius, top)
                lineTo(right - radius, top)
                quadraticBezierTo(right, top, right, top + radius)
                lineTo(right, bottom)
            }
            // Unten offen: die Lasche geht ohne Strich in das Papier über.
            drawPath(tab, fill)
            drawPath(tab, Ink, style = Stroke(width = line))
            drawLine(Ink, Offset(0f, edge), Offset(left, edge), strokeWidth = line)
            drawLine(Ink, Offset(right, edge), Offset(size.width, edge), strokeWidth = line)

            val centerX = (left + right) / 2f
            val centerY = (top + bottom) / 2f
            val halfWidth = 6.dp.toPx()
            val halfHeight = (if (collapsed) -3.5f else 3.5f).dp.toPx()
            val arrow = Path().apply {
                moveTo(centerX - halfWidth, centerY - halfHeight)
                lineTo(centerX, centerY + halfHeight)
                lineTo(centerX + halfWidth, centerY - halfHeight)
            }
            drawPath(
                arrow, Ink,
                style = Stroke(
                    width = 2.5.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
        // Tippfläche größer als die gezeichnete Lasche.
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(60.dp)
                .height(40.dp)
                .clickable(
                    onClickLabel = if (collapsed) {
                        "Zeitleiste aufklappen"
                    } else {
                        "Zeitleiste einklappen"
                    },
                    role = Role.Button,
                    onClick = onToggle,
                ),
        )
    }
}
