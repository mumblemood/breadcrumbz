package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/**
 * Polaroid-Rahmen für Compose: gleicher schmaler Rand an drei Seiten, ein
 * dicker Rand mit der Beschriftung an der vierten. Querformat: dicker Rand
 * unten. Hochkant ([sideways]): das Polaroid liegt um 90° gedreht, der dicke
 * Rand sitzt rechts und die Beschriftung läuft von unten nach oben.
 * Das Bild selbst bleibt immer aufrecht.
 */
@Composable
fun PolaroidCard(
    sideways: Boolean,
    captionSize: Dp,
    border: Dp,
    modifier: Modifier = Modifier,
    image: @Composable () -> Unit,
    caption: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.layoutId("image")) { image() }
            Box(Modifier.layoutId("caption")) { caption() }
        },
    ) { measurables, constraints ->
        val b = border.roundToPx()
        val c = captionSize.roundToPx()
        val img = measurables.first { it.layoutId == "image" }.measure(
            Constraints(
                maxWidth = if (constraints.hasBoundedWidth) {
                    (constraints.maxWidth - 2 * b - if (sideways) c else 0).coerceAtLeast(0)
                } else {
                    Constraints.Infinity
                },
            ),
        )
        val captionMeasurable = measurables.first { it.layoutId == "caption" }
        if (!sideways) {
            val cap = captionMeasurable.measure(Constraints(maxWidth = img.width, maxHeight = c))
            val width = img.width + 2 * b
            val height = b + img.height + c
            layout(width, height) {
                img.place(b, b)
                cap.place(b + (img.width - cap.width) / 2, b + img.height + (c - cap.height) / 2)
            }
        } else {
            // Beschriftung so lang wie das Bild hoch ist, danach um -90° gedreht.
            val cap = captionMeasurable.measure(Constraints(maxWidth = img.height, maxHeight = c))
            val width = b + img.width + c
            val height = img.height + 2 * b
            layout(width, height) {
                img.place(b, b)
                val centerX = b + img.width + c / 2f
                val centerY = height / 2f
                cap.placeWithLayer(
                    (centerX - cap.width / 2f).roundToInt(),
                    (centerY - cap.height / 2f).roundToInt(),
                ) { rotationZ = -90f }
            }
        }
    }
}
