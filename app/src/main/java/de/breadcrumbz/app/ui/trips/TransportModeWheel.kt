package de.breadcrumbz.app.ui.trips

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.Parchment
import de.breadcrumbz.app.ui.theme.ParchmentEdge
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.Sepia
import de.breadcrumbz.app.ui.theme.TransportIcon
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private val SlotWidth = 62.dp
private val WheelHeight = 78.dp

/** So lange muss das Rad stehen, bis die Wahl gilt (kurze Pausen zählen nicht). */
private const val SETTLE_MILLIS = 300L

/**
 * Verkehrsmittel als waagerechtes Rad: Symbole nebeneinander, das mittlere ist
 * gewählt und trägt als einziges seine Beschriftung. Jedes Symbol, das durch
 * die Mitte läuft, tickt kurz; am Ende rastet das Rad auf einem Symbol ein.
 *
 * [initial]: steht beim Öffnen in der Mitte. [tripDefault]: Standard der Reise,
 * mit rotem Ring und Stern markiert. [onCentered]: sofort bei jedem Rasten.
 * [onSettled]: erst, wenn das Rad steht – nie ohne eine Bewegung davor.
 */
@Composable
fun TransportModeWheel(
    initial: TransportMode,
    tripDefault: TransportMode,
    onCentered: (TransportMode) -> Unit,
    modifier: Modifier = Modifier,
    onSettled: () -> Unit = {},
) {
    val modes = TransportMode.entries
    val startIndex = remember { modes.indexOf(initial) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val centered by remember(listState) {
        derivedStateOf { listState.centeredIndex() ?: startIndex }
    }
    val currentOnCentered by rememberUpdatedState(onCentered)
    val currentOnSettled by rememberUpdatedState(onSettled)
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(listState) {
        snapshotFlow { centered }.drop(1).collect { index ->
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            currentOnCentered(modes[index])
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .drop(1)
            .collectLatest { scrolling ->
                if (!scrolling) {
                    delay(SETTLE_MILLIS)
                    currentOnSettled()
                }
            }
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(WheelHeight)
                .clip(RoundedCornerShape(16.dp))
                .background(Parchment)
                .border(1.5.dp, ParchmentEdge, RoundedCornerShape(16.dp)),
        ) {
            // Platz links und rechts, damit auch das erste und letzte Symbol
            // bis in die Mitte kommt.
            val side = ((maxWidth - SlotWidth) / 2).coerceAtLeast(0.dp)
            LazyRow(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Center),
                contentPadding = PaddingValues(horizontal = side),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            ) {
                itemsIndexed(modes) { index, mode ->
                    ModeSlot(
                        mode = mode,
                        selected = index == centered,
                        isDefault = mode == tripDefault,
                        distance = { listState.distanceFromCenter(index) },
                        onClick = { scope.launch { listState.animateScrollToItem(index) } },
                    )
                }
            }
        }
        val shown = modes[centered]
        Text(
            shown.label,
            style = MaterialTheme.typography.titleLarge,
            color = Ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        // Die Zeile bleibt immer stehen, sonst springt das Pop-up beim Scrollen.
        Text(
            if (shown == tripDefault) "(Standard für diese Reise)" else " ",
            style = MaterialTheme.typography.bodySmall,
            color = Sepia,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ModeSlot(
    mode: TransportMode,
    selected: Boolean,
    isDefault: Boolean,
    distance: () -> Float,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(SlotWidth)
            .fillMaxHeight()
            .semantics { this.selected = selected }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            // Nur gezeichnet, nicht neu aufgebaut: bleibt beim Scrollen flüssig.
            .graphicsLayer {
                val away = distance().coerceIn(0f, 1f)
                val scale = 1f - 0.3f * away
                scaleX = scale
                scaleY = scale
                alpha = 1f - 0.35f * away
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(56.dp)
                .background(PaperCard, CircleShape)
                .border(
                    if (selected) 2.5.dp else 1.5.dp,
                    if (isDefault) SealRed else Ink,
                    CircleShape,
                ),
        ) {
            TransportIcon(mode, size = 36.dp)
        }
        if (isDefault) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(start = 40.dp, bottom = 40.dp)
                    .size(20.dp)
                    .background(SealRed, CircleShape),
            ) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = "Standard für diese Reise",
                    tint = PaperCard,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** Mitte des sichtbaren Bereichs, in denselben Koordinaten wie die Einträge. */
private fun LazyListState.viewportCenter(): Float =
    (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2f

private fun LazyListState.centeredIndex(): Int? {
    val center = viewportCenter()
    return layoutInfo.visibleItemsInfo
        .minByOrNull { abs(it.offset + it.size / 2f - center) }
        ?.index
}

/** Abstand eines Symbols von der Mitte, gemessen in Symbolbreiten. */
private fun LazyListState.distanceFromCenter(index: Int): Float {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return 1f
    return abs(item.offset + item.size / 2f - viewportCenter()) / item.size
}
