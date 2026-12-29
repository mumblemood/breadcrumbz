package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.util.TimelineStation
import de.breadcrumbz.app.domain.util.legAt
import de.breadcrumbz.app.domain.util.nearestIndex
import de.breadcrumbz.app.domain.util.stationPositions
import de.breadcrumbz.app.ui.theme.Copper
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.NotePaper
import de.breadcrumbz.app.ui.theme.Parchment
import de.breadcrumbz.app.ui.theme.PhotoEmpty
import de.breadcrumbz.app.ui.theme.PhotoInk
import de.breadcrumbz.app.ui.theme.PolaroidWhite
import de.breadcrumbz.app.ui.theme.Sepia
import de.breadcrumbz.app.ui.trips.kilometerText
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.launch

private val BeadRow = 50.dp
private val InfoRow = 26.dp
private val BeadSize = 42.dp
/** Abstand der Mitte zu ihren direkten Nachbarn. */
private val FirstGap = 48.dp
private val CardGap = 14.dp
private const val SHRINK = 0.8f
/** Mehr Perlen je Seite lägen übereinander am Rand. */
private const val BEADS = 9

/**
 * Lage einer Perle, [d] Plätze neben der Mitte: nahe Perlen weit auseinander,
 * ferne rücken zusammen, sodass alle vor [reach] Platz finden.
 */
private fun beadOffset(d: Float, first: Float, reach: Float): Float {
    val a = abs(d)
    if (a <= 1f) return d * first
    return sign(d) * (first + (reach - first).coerceAtLeast(0f) * (1f - SHRINK.pow(a - 1f)))
}

/** In der Mitte ([centerFree]) verschwindet die Perle, dort sitzt das Verkehrsmittel. */
private fun beadScale(d: Float, centerFree: Boolean): Float {
    val a = abs(d)
    return if (a < 1f) {
        if (centerFree) 0.94f * a else 1f - 0.06f * a
    } else {
        (0.94f * SHRINK.pow(a - 1f)).coerceAtLeast(0.36f)
    }
}

/**
 * Zeitleiste als Lupe: Ein Erlebnis steht groß in der Mitte, alle anderen
 * liegen als Perlen auf der Reiselinie darüber.
 */
@Composable
internal fun LensTimeline(
    content: TimelineContent,
    actions: TimelineActions,
    link: TimelineLink,
    modifier: Modifier = Modifier,
) {
    val stations = content.stations
    if (stations.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth().clipToBounds()) {
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        val viewport = with(density) { maxWidth.toPx() }
        val cardWidth = minOf(maxWidth * 0.78f, 340.dp)
        val cardHeight = (maxHeight - BeadRow - InfoRow - 8.dp).coerceAtLeast(76.dp)
        val step = with(density) { (cardWidth + CardGap).toPx() }
        val firstGap = with(density) { FirstGap.toPx() }
        val reach = viewport / 2f + with(density) { 24.dp.toPx() }

        val anchors = remember(content, step) {
            stations.mapIndexed { at, station ->
                TimelineAnchor(
                    key = station.item.id,
                    x = at * step,
                    position = station.index.toFloat(),
                    photoIds = station.photoIds,
                    pinKey = station.pin?.id,
                )
            }
        }
        val scroll = rememberTimelineScroll(anchors, link)
        val center by remember(anchors) {
            derivedStateOf { nearestIndex(anchors.map { it.x }, scroll.value) }
        }

        val stops = content.stops
        val stopXs = remember(content, step) {
            stationPositions(
                stops = stops,
                stations = stations,
                pinHosts = content.pinHosts,
                // An- und Abreise laufen bis an den Rand hinaus.
                start = if (stops.firstOrNull()?.isArrivalDeparture == true) -BEADS * step else 0f,
                end = stations.lastIndex * step +
                    if (stops.lastOrNull()?.isArrivalDeparture == true) BEADS * step else 0f,
            ) { it * step }
        }
        val runs = remember(content, stopXs) { content.lineRuns(stopXs) }
        val painter = remember { LegPainter() }
        val leg by remember(stopXs, step) {
            derivedStateOf { legAt(stopXs, scroll.value, step * 0.05f) }
        }
        val mode = content.modeOf(leg)

        Box(Modifier.fillMaxSize().timelineScroll(scroll)) {
            Box(
                Modifier.fillMaxWidth().height(BeadRow).drawBehind {
                    val middle = size.width / 2f
                    val y = size.height / 2f
                    fun xOf(x: Float) = middle + beadOffset((x - scroll.value) / step, firstGap, reach)
                    drawIntoCanvas { canvas ->
                        runs.forEach { run ->
                            val a = xOf(run.left)
                            val b = xOf(run.right)
                            if (b - a > 1f && b > 0f && a < size.width) {
                                painter.draw(
                                    canvas.nativeCanvas, floatArrayOf(a, b), floatArrayOf(y, y),
                                    run.style, run.subtle, this.density,
                                )
                            }
                        }
                    }
                    // Kerbe, wo ein neuer Tag beginnt.
                    stations.forEachIndexed { at, station ->
                        val d = at - 0.5f - scroll.value / step
                        if (at == 0 || !station.startsDay || abs(d) > 4f) return@forEachIndexed
                        val x = xOf((at - 0.5f) * step)
                        drawLine(
                            Copper, Offset(x, y - 11.dp.toPx()), Offset(x, y + 11.dp.toPx()),
                            strokeWidth = 2.dp.toPx(),
                        )
                    }
                },
            )

            // Die nahen Perlen liegen über den fernen.
            val near = (center - BEADS..center + BEADS).filter { it in stations.indices }
                .sortedByDescending { abs(it - center) }
            near.forEach { at ->
                val station = stations[at]
                key("bead-${station.item.id}") {
                    Bead(
                        station = station,
                        content = content,
                        modifier = Modifier
                            .offset {
                                val x = beadOffset(at - scroll.value / step, firstGap, reach)
                                IntOffset(
                                    (viewport / 2f + x - BeadSize.toPx() / 2f).roundToInt(),
                                    ((BeadRow - BeadSize) / 2).roundToPx(),
                                )
                            }
                            .graphicsLayer {
                                val scale = beadScale(at - scroll.value / step, mode != null)
                                scaleX = scale
                                scaleY = scale
                            }
                            .size(BeadSize)
                            .clickable(onClickLabel = station.item.title.ifBlank { "Anzeigen" }) {
                                scope.launch {
                                    scroll.startOwnMove(420L)
                                    scroll.glideTo(at * step)
                                    link.onSettleKey(station.item.id)
                                }
                            },
                    )
                }
            }
            if (mode != null) {
                CenterStamp(
                    mode = mode,
                    onClick = {
                        val start = stops.getOrNull(leg)
                        val goal = stops.getOrNull(leg + 1)
                        if (start != null && goal != null) actions.onSegmentClick(start.id, goal.id)
                    },
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = (BeadRow - 44.dp) / 2),
                )
            }

            stations.getOrNull(center)?.let { station ->
                InfoLine(
                    station = station,
                    place = content.placeOf(station),
                    onPinClick = actions.onPinClick,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = BeadRow)
                        .height(InfoRow),
                )
            }

            val left = (viewport - with(density) { cardWidth.toPx() }) / 2f
            for (at in center - 2..center + 2) {
                val station = stations.getOrNull(at) ?: continue
                key("card-${station.item.id}") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (left + at * step - scroll.value).roundToInt(),
                                    (BeadRow + InfoRow).roundToPx(),
                                )
                            }
                            .graphicsLayer {
                                val away = abs(at - scroll.value / step).coerceAtMost(1f)
                                scaleX = 1f - 0.1f * away
                                scaleY = 1f - 0.1f * away
                                alpha = 1f - 0.35f * away
                            }
                            .width(cardWidth)
                            .height(cardHeight),
                    ) {
                        LensCard(station, content, actions)
                    }
                }
            }

            // Hinter der letzten Karte: die Gesamtstrecke.
            if (content.totalKm > 0.0 && center >= stations.lastIndex - 1) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .offset {
                            val x = left + stations.lastIndex * step + cardWidth.toPx() + 4.dp.toPx()
                            IntOffset((x - scroll.value).roundToInt(), (BeadRow + InfoRow).roundToPx())
                        }
                        // So breit wie der freie Rand neben der letzten Karte.
                        .width(with(density) { left.toDp() } - 6.dp)
                        .height(cardHeight),
                ) {
                    Text("Ges.", color = Sepia, style = PieceSmall, maxLines = 1)
                    Text(kilometerText(content.totalKm), color = Ink, style = PieceSmall)
                    if (content.transitKm > 0.0) {
                        Text("+ ${kilometerText(content.transitKm)} Transit", color = Sepia, style = PieceSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Bead(station: TimelineStation, content: TimelineContent, modifier: Modifier = Modifier) {
    val kind = station.item.kind
    if (kind == TimelineKind.STOP) {
        Box(modifier, contentAlignment = Alignment.Center) {
            PlacePinIcon(tint = Color.Unspecified, size = 34.dp)
        }
        return
    }
    val shape = if (kind == TimelineKind.PHOTO) CircleShape else RoundedCornerShape(9.dp)
    val bitmap = station.photoIds.firstOrNull()?.let(content.photoBitmap)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .shadow(2.dp, shape)
            .background(NotePaper, shape)
            .border(2.dp, if (kind == TimelineKind.PHOTO) PolaroidWhite else Copper, shape)
            .clip(shape),
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().padding(2.dp).clip(shape),
            )
            kind == TimelineKind.TRANSIT -> Text("km", color = Ink, style = PieceSmall)
            else -> Text(
                text = station.item.title.trim().take(1).ifEmpty { "…" }.uppercase(),
                color = Ink,
                style = PieceTitle,
            )
        }
    }
}

/** Tag, Uhrzeit und Ort des Erlebnisses in der Mitte. */
@Composable
private fun InfoLine(
    station: TimelineStation,
    place: String,
    onPinClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stopId = station.pin?.stopId
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .then(
                if (stopId != null) {
                    Modifier.clickable(onClickLabel = "Pin öffnen") { onPinClick(stopId) }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 12.dp),
    ) {
        Text(dayText(station), color = Ink, style = PieceSmall, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(clockText(station.item.time), color = Sepia, style = PieceSmall, maxLines = 1)
        if (place.isNotBlank()) {
            PlacePinIcon(tint = Color.Unspecified, size = 16.dp)
            Text(place, color = Ink, style = PieceSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LensCard(station: TimelineStation, content: TimelineContent, actions: TimelineActions) {
    when (station.item.kind) {
        TimelineKind.ENTRY -> EntryCard(station, content, actions)
        TimelineKind.PHOTO -> PhotoCard(station, content, actions)
        TimelineKind.STOP -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            modifier = Modifier
                .fillMaxSize()
                .paperCard()
                .clickable { actions.onItemClick(station.item) }
                .padding(12.dp),
        ) {
            PlacePinIcon(tint = Color.Unspecified, size = 48.dp)
            Text(
                text = station.item.title.ifBlank { "Pin" },
                color = Ink,
                style = PieceTitle,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TimelineKind.TRANSIT -> TransitTicket(
            item = station.item,
            open = content.isOpen(station.item),
            onClick = { actions.onTransitClick(station.item) },
            modifier = Modifier.width(TransitTicketWidth),
        )
    }
}

private fun Modifier.paperCard(): Modifier {
    val shape = RoundedCornerShape(10.dp)
    return shadow(4.dp, shape).background(NotePaper, shape).border(1.dp, Parchment, shape).clip(shape)
}

@Composable
private fun EntryCard(station: TimelineStation, content: TimelineContent, actions: TimelineActions) {
    val item = station.item
    val entryId = item.entryId
    val body = content.entryBodies[entryId].orEmpty()
    val pins = content.pinCounts[entryId] ?: 0
    val photos = station.photoIds
    val hasText = item.title.isNotBlank() || body.isNotBlank()
    Row(
        modifier = Modifier
            .fillMaxSize()
            .paperCard()
            .clickable { actions.onItemClick(item) }
            .padding(8.dp),
    ) {
        if (photos.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                CardPhoto(photos[0], 900, content, actions, Modifier.weight(1f).fillMaxWidth())
                if (photos.size > 1) {
                    val more = photos.drop(1).take(3)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth().height(38.dp),
                    ) {
                        more.forEachIndexed { index, id ->
                            val hidden = photos.size - 1 - more.size
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                CardPhoto(id, 300, content, actions, Modifier.fillMaxSize())
                                if (index == more.lastIndex && hidden > 0) {
                                    Text(
                                        text = "+$hidden",
                                        color = Color.White,
                                        style = PieceSmall,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .background(Color(0xB3000000), RoundedCornerShape(3.dp))
                                            .padding(horizontal = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (hasText || photos.isEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 10.dp, vertical = 2.dp),
            ) {
                if (item.title.isNotBlank()) {
                    Text(
                        text = item.title,
                        color = Ink,
                        style = PieceTitle,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = body,
                    color = Ink,
                    style = PieceBody,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
        if (entryId != null && pins > 0) {
            Spacer(Modifier.width(6.dp))
            EntryPinToggle(
                open = entryId in content.openPinEntries,
                count = pins,
                onToggle = { actions.onTogglePins(entryId) },
                modifier = Modifier.width(PinToggleWidth).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun CardPhoto(
    id: String,
    maxSide: Int,
    content: TimelineContent,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(5.dp))
            .background(PhotoEmpty)
            .clickable { actions.onPhotoClick(id) },
    ) {
        SharpPhoto(id, maxSide, content.photoBitmap, content.photoPath, waitMs = 120L)
    }
}

/** Loses Foto als Polaroid, im selben Format wie überall in der App. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCard(station: TimelineStation, content: TimelineContent, actions: TimelineActions) {
    val item = station.item
    val id = item.photoId ?: return
    val aspect = aspectOf(content.photoBitmap(id))
    val sideways = aspect < 1f
    val border = 6.dp
    val caption = 28.dp
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        // So groß, wie das Polaroid samt Rand in die Fläche passt.
        val roomHigh = maxHeight - border * 2 - if (sideways) 0.dp else caption - border
        val roomWide = maxWidth - border * 2 - if (sideways) caption - border else 0.dp
        val imageHeight = minOf(roomHigh, roomWide / aspect)
        PolaroidCard(
            sideways = sideways,
            captionSize = caption,
            border = border,
            modifier = Modifier
                .shadow(4.dp, RoundedCornerShape(4.dp))
                .background(PolaroidWhite, RoundedCornerShape(4.dp))
                .combinedClickable(
                    onLongClick = { actions.onPhotoLongPress(id) },
                    onClick = { actions.onPhotoClick(id) },
                ),
            image = {
                Box(Modifier.height(imageHeight).aspectRatio(aspect).background(PhotoEmpty)) {
                    SharpPhoto(id, 900, content.photoBitmap, content.photoPath, waitMs = 120L)
                    if (!item.hasLocation) MissingPlaceLabel(Modifier.align(Alignment.TopEnd))
                }
            },
            caption = {
                if (item.title.isNotBlank()) {
                    Text(
                        text = item.title,
                        color = PhotoInk,
                        style = PieceCaption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
    }
}
