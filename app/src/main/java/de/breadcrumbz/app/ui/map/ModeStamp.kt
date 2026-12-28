package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.TransportIcon

/** Maße des Verkehrsmittel-Stempels in dp – für Karte, zl und Liste. */
object ModeStampSize {
    const val CIRCLE = 28f
    const val ICON = 19f
    const val RING = 1.5f
}

/**
 * Papierkreis mit dem Verkehrsmittel, sitzt auf der Linie. [heading]: Richtung
 * der Linie in Grad (0 = nach rechts, 90 = nach unten). Nur das Flugzeug dreht
 * sich mit, alle anderen Symbole bleiben aufrecht – wie auf der Karte.
 */
@Composable
fun ModeStamp(mode: TransportMode, heading: Float, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(ModeStampSize.CIRCLE.dp)
            .background(PaperCard, CircleShape)
            .border(ModeStampSize.RING.dp, Ink, CircleShape),
    ) {
        TransportIcon(
            mode = mode,
            size = ModeStampSize.ICON.dp,
            // Die Nase des Flugzeugs zeigt im Symbol nach oben.
            modifier = Modifier.rotate(if (mode == TransportMode.PLANE) heading + 90f else 0f),
        )
    }
}

/** Kleines Auge auf einem ausgeblendeten Abschnitt, nur in zl und Liste. */
@Composable
fun HiddenStamp(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(ModeStampSize.CIRCLE.dp)
            .background(PaperCard, CircleShape)
            .border(ModeStampSize.RING.dp, Ink.copy(alpha = 0.45f), CircleShape),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_eye_off),
            contentDescription = "Ausgeblendeter Abschnitt",
            tint = Ink.copy(alpha = 0.65f),
            modifier = Modifier.size(ModeStampSize.ICON.dp),
        )
    }
}
