package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.util.TimelineStation
import de.breadcrumbz.app.domain.util.legAt
import de.breadcrumbz.app.domain.util.stationPositions
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.NotePaper
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.trips.kilometerText
import kotlin.math.roundToInt

// Film ist in jedem Theme dunkel, wie Fotos immer einen hellen Rand haben.
private val FilmBase = Color(0xFF2B201A)
private val FilmHole = Color(0xFFF4E9D2)
private val FilmText = Color(0xFFF4E9D2)
private val FilmAmber = Color(0xFFF0B860)

private val HoleZone = 14.dp
private val EdgeZone = 28.dp
/** Papierstreifen unter dem Film mit der Reiselinie. */
private val LineZone = 44.dp

private enum class FilmKind { TEXT, PHOTO, PIN, TICKET }

private class FilmPiece(
    val station: Int,
    val kind: FilmKind,
    val photoId: String?,
    val left: Float,
    val width: Float,
) {
    val center: Float get() = left + width / 2f
    val right: Float get() = left + width
}

/**
 * Zeitleiste als Filmstreifen: Bilder groß und fast ohne Lücken, Einträge als
 * Texttafeln vor ihren Bildern. Tag, Uhrzeit und Ort stehen am Filmrand, die
 * Reiselinie läuft darunter auf Papier.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FilmTimeline(
    content: TimelineContent,
    actions: TimelineActions,
    link: TimelineLink,
    /** Linie lang gedrückt: Nachbarn, Lage dazwischen (0..1), Zeit des Tages. */
    onCreatePin: (TimelineItem?, TimelineItem?, Float, Long?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stations = content.stations
    if (stations.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxWidth().clipToBounds()) {
        val density = LocalDensity.current
        val viewport = with(density) { maxWidth.toPx() }
        val frameHeight = (maxHeight - LineZone - HoleZone * 2 - EdgeZone).coerceAtLeast(76.dp)
        // Sobald ein Bild geladen ist, bekommt sein Feld das echte Seitenverhältnis.
        val aspects = stations.flatMap { it.photoIds }.associateWith { aspectOf(content.photoBitmap(it)) }
        val pieces = remember(content, aspects, viewport, frameHeight, density) {
            with(density) {
                filmPieces(content, aspects, viewport, frameHeight.toPx()) { it.toPx() }
            }
        }
        val anchors = remember(pieces) {
            pieces.groupBy { it.station }.toSortedMap().flatMap { (at, group) ->
                val station = stations[at]
                group.mapIndexed { index, piece ->
                    // Die Bilder eines Eintrags teilen sich dessen Platz in der Reihe.
                    val spread = if (group.size > 1) 0.6f * index / (group.size - 1) - 0.3f else 0f
                    TimelineAnchor(
                        key = station.item.id,
                        x = piece.center - viewport / 2f,
                        position = station.index + spread,
                        photoIds = listOfNotNull(piece.photoId),
                        pinKey = station.pin?.id,
                    )
                }
            }
        }
        val scroll = rememberTimelineScroll(anchors, link)

        val stops = content.stops
        val firstOf = remember(pieces) { pieces.groupBy { it.station }.mapValues { it.value.first() } }
        val contentEnd = pieces.last().center + viewport / 2f
        val stopXs = remember(content, pieces, contentEnd) {
            stationPositions(
                stops = stops,
                stations = stations,
                pinHosts = content.pinHosts,
                // An- und Abreise laufen bis an den Rand hinaus.
                start = if (stops.firstOrNull()?.isArrivalDeparture == true) 0f else pieces.first().center,
                end = if (stops.lastOrNull()?.isArrivalDeparture == true) contentEnd else pieces.last().center,
            ) { firstOf.getValue(it).center }
        }
        val runs = remember(content, stopXs) { content.lineRuns(stopXs) }
        val painter = remember { LegPainter() }

        // Gebaut wird nur der Bildschirm und je eine Breite daneben.
        val window by remember(viewport) {
            derivedStateOf { (scroll.value / (viewport / 2f)).toInt() }
        }
        val from = window * viewport / 2f - viewport
        val to = (window + 1) * viewport / 2f + 2f * viewport
        fun shown(left: Float, right: Float) = right >= from && left <= to
        /** Rückt eine Fläche an ihren Platz; liest den Scrollstand erst beim Anordnen. */
        fun Modifier.at(left: Float, top: Dp) = offset {
            IntOffset((left - scroll.value).roundToInt(), top.roundToPx())
        }

        Box(Modifier.fillMaxSize().timelineScroll(scroll)) {
            val filmHeight = HoleZone * 2 + EdgeZone + frameHeight
            Box(
                Modifier.fillMaxWidth().height(filmHeight).background(FilmBase).drawBehind {
                    val pitch = 20.dp.toPx()
                    val hole = Size(10.dp.toPx(), 7.dp.toPx())
                    val round = CornerRadius(2.dp.toPx())
                    val edge = (HoleZone.toPx() - hole.height) / 2f
                    var x = -(scroll.value % pitch)
                    while (x < size.width) {
                        drawRoundRect(FilmHole, Offset(x, edge), hole, round)
                        drawRoundRect(FilmHole, Offset(x, size.height - edge - hole.height), hole, round)
                        x += pitch
                    }
                },
            )

            val top = HoleZone + EdgeZone
            pieces.forEachIndexed { index, piece ->
                val station = stations[piece.station]
                val first = pieces.getOrNull(index - 1)?.station != piece.station
                if (first && station.startsDay && index > 0) {
                    // Klebestelle zwischen zwei Tagen.
                    val gap = (pieces[index - 1].right + piece.left) / 2f
                    if (shown(gap, gap)) key("cut-${station.item.id}") {
                        Box(
                            Modifier.at(gap, 0.dp).width(2.dp).height(filmHeight).drawBehind {
                                drawLine(
                                    FilmHole, Offset(0f, 0f), Offset(0f, size.height),
                                    strokeWidth = 2.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                                    ),
                                )
                            },
                        )
                    }
                }
                if (first) {
                    val right = pieces.last { it.station == piece.station }.right
                    if (shown(piece.left, right)) key("edge-${station.item.id}") {
                        FilmEdge(
                            station = station,
                            place = content.placeOf(station),
                            onPinClick = actions.onPinClick,
                            // Bleibt am linken Rand stehen, solange das Erlebnis zu sehen ist.
                            modifier = Modifier.layout { measurable, _ ->
                                val label = measurable.measure(
                                    Constraints(
                                        maxWidth = minOf(right - piece.left, viewport).toInt(),
                                        minHeight = EdgeZone.roundToPx(),
                                        maxHeight = EdgeZone.roundToPx(),
                                    ),
                                )
                                layout(label.width, label.height) {
                                    val x = piece.left - scroll.value
                                    val last = right - scroll.value - label.width
                                    label.place(
                                        maxOf(x, minOf(8.dp.toPx(), last)).roundToInt(),
                                        HoleZone.roundToPx(),
                                    )
                                }
                            },
                        )
                    }
                }
                if (!shown(piece.left, piece.right)) return@forEachIndexed
                key(station.item.id, piece.kind, piece.photoId) {
                    val place = Modifier
                        .at(piece.left, top)
                        .width(with(density) { piece.width.toDp() })
                        .height(frameHeight)
                    when (piece.kind) {
                        FilmKind.TEXT -> FilmText(station, content, actions, place)
                        FilmKind.PIN -> FilmPin(station.item, actions, place)
                        FilmKind.TICKET -> Box(place, contentAlignment = Alignment.Center) {
                            TransitTicket(
                                item = station.item,
                                open = content.isOpen(station.item),
                                onClick = { actions.onTransitClick(station.item) },
                                modifier = Modifier.width(TransitTicketWidth),
                            )
                        }
                        FilmKind.PHOTO -> piece.photoId?.let { id ->
                            val loose = station.item.kind == TimelineKind.PHOTO
                            Box(
                                place
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF4A3B30))
                                    .combinedClickable(
                                        onLongClick = if (loose) {
                                            { actions.onPhotoLongPress(id) }
                                        } else {
                                            null
                                        },
                                        onClick = { actions.onPhotoClick(id) },
                                    ),
                            ) {
                                SharpPhoto(id, 900, content.photoBitmap, content.photoPath, waitMs = 150L)
                                if (loose && !station.item.hasLocation) {
                                    MissingPlaceLabel(Modifier.align(Alignment.TopEnd))
                                }
                                if (loose && station.item.title.isNotBlank()) {
                                    Text(
                                        text = station.item.title,
                                        color = FilmText,
                                        style = PieceCaption,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .background(FilmBase.copy(alpha = 0.7f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Hinter dem letzten Bild: die Gesamtstrecke.
            val endX = pieces.last().right
            if (content.totalKm > 0.0 && shown(endX, endX)) {
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .at(endX + with(density) { 12.dp.toPx() }, top)
                        .width(84.dp)
                        .height(frameHeight),
                ) {
                    Text("Gesamt", color = FilmAmber, style = PieceSmall)
                    Text(kilometerText(content.totalKm), color = FilmText, style = PieceCaption)
                    if (content.transitKm > 0.0) {
                        Text(
                            "+ ${kilometerText(content.transitKm)} Transit",
                            color = FilmText,
                            style = PieceSmall,
                        )
                    }
                }
            }

            // Reiselinie auf Papier: antippen öffnet den Abschnitt, lang drücken
            // setzt dort einen Pin.
            val liveCreate = rememberUpdatedState(onCreatePin)
            val liveSegment = rememberUpdatedState(actions.onSegmentClick)
            val pinXs = remember(stopXs) { stopXs.distinct() }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(LineZone)
                    .background(PaperCard)
                    .pointerInput(pieces, stopXs) {
                        detectTapGestures(
                            onLongPress = { offset ->
                                val x = offset.x + scroll.value
                                val next = pieces.indexOfFirst { it.center > x }
                                    .let { if (it < 0) pieces.size else it }
                                val a = pieces.getOrNull(next - 1)
                                val b = pieces.getOrNull(next)
                                val before = a?.let { stations[it.station] }
                                // Zwischen zwei Bildern eines Eintrags: hinter ihm einordnen.
                                val after = when {
                                    b == null -> null
                                    b.station != a?.station -> stations[b.station]
                                    else -> stations.getOrNull(b.station + 1)
                                }
                                val part = if (a != null && b != null && a.station != b.station) {
                                    (x - a.center) / (b.center - a.center).coerceAtLeast(1f)
                                } else {
                                    0.5f
                                }
                                liveCreate.value(
                                    before?.item, after?.item, part.coerceIn(0f, 1f),
                                    (before ?: after)?.item?.time,
                                )
                            },
                            onTap = { offset ->
                                val leg = legAt(stopXs, offset.x + scroll.value, 0f)
                                val start = stops.getOrNull(leg)
                                val goal = stops.getOrNull(leg + 1)
                                if (start != null && goal != null) liveSegment.value(start.id, goal.id)
                            },
                        )
                    }
                    .drawBehind {
                        val y = size.height / 2f
                        val reach = 40.dp.toPx()
                        val left = scroll.value - reach
                        val right = scroll.value + size.width + reach
                        drawIntoCanvas { canvas ->
                            runs.forEach { run ->
                                val a = maxOf(run.left, left)
                                val b = minOf(run.right, right)
                                if (b > a) {
                                    painter.draw(
                                        canvas.nativeCanvas,
                                        floatArrayOf(a - scroll.value, b - scroll.value),
                                        floatArrayOf(y, y),
                                        run.style, run.subtle, this.density,
                                        startLength = (a - run.left).toDouble(),
                                    )
                                }
                            }
                        }
                        pinXs.forEach { x ->
                            if (x < left || x > right) return@forEach
                            val at = Offset(x - scroll.value, y)
                            drawCircle(Ink, 6.dp.toPx(), at)
                            drawCircle(PaperCard, 3.5.dp.toPx(), at)
                        }
                    },
            )
            if (stops.size > 1) {
                val leg by remember(stopXs, viewport) {
                    derivedStateOf {
                        legAt(stopXs, scroll.value + viewport / 2f, with(density) { 8.dp.toPx() })
                    }
                }
                content.modeOf(leg)?.let { mode ->
                    CenterStamp(
                        mode = mode,
                        onClick = {
                            val start = stops.getOrNull(leg)
                            val goal = stops.getOrNull(leg + 1)
                            if (start != null && goal != null) actions.onSegmentClick(start.id, goal.id)
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

/** Reiht alle Bilder und Tafeln auf. Das erste Stück steht am Anfang in der Bildmitte. */
private fun filmPieces(
    content: TimelineContent,
    aspects: Map<String, Float>,
    viewport: Float,
    frameHeight: Float,
    px: (Dp) -> Float,
): List<FilmPiece> {
    val gap = px(7.dp)
    val dayGap = px(30.dp)
    val result = mutableListOf<FilmPiece>()
    var cursor = 0f
    fun add(station: Int, kind: FilmKind, width: Float, photoId: String? = null) {
        if (result.isEmpty()) cursor = (viewport - width) / 2f
        result.add(FilmPiece(station, kind, photoId, cursor, width))
        cursor += width + gap
    }
    content.stations.forEachIndexed { at, station ->
        if (station.startsDay && at > 0) cursor += dayGap - gap
        when (station.item.kind) {
            TimelineKind.STOP -> add(at, FilmKind.PIN, px(150.dp))
            TimelineKind.TRANSIT -> add(at, FilmKind.TICKET, px(TransitTicketWidth + 8.dp))
            TimelineKind.ENTRY, TimelineKind.PHOTO -> {
                val pins = content.pinCounts[station.item.entryId] ?: 0
                val isEntry = station.item.kind == TimelineKind.ENTRY
                val body = content.entryBodies[station.item.entryId].orEmpty()
                val hasText = station.item.title.isNotBlank() || body.isNotBlank()
                // Ein Eintrag ohne Text zeigt nur seine Bilder.
                if (isEntry && (hasText || pins > 0 || station.photoIds.isEmpty())) {
                    val text = if (body.isNotBlank()) 184.dp else 140.dp
                    val toggle = if (pins > 0) PinToggleWidth + 6.dp else 0.dp
                    add(at, FilmKind.TEXT, minOf(px(text + toggle), viewport * 0.8f))
                }
                station.photoIds.forEach { id ->
                    val aspect = aspects[id] ?: PolaroidFormat.DEFAULT_ASPECT
                    add(at, FilmKind.PHOTO, minOf(frameHeight * aspect, viewport * 0.9f), id)
                }
            }
        }
    }
    return result
}

/** Beschriftung am Filmrand: Tag oder Uhrzeit, dahinter der Ort. */
@Composable
private fun FilmEdge(
    station: TimelineStation,
    place: String,
    onPinClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stopId = station.pin?.stopId
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .then(
                if (stopId != null) {
                    Modifier.clickable(onClickLabel = "Pin öffnen") { onPinClick(stopId) }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 2.dp),
    ) {
        Text(
            text = if (station.startsDay) dayText(station) else clockText(station.item.time),
            color = FilmAmber,
            style = PieceSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        if (stopId != null) PlacePinIcon(tint = Color.Unspecified, size = 16.dp)
        if (place.isNotBlank()) {
            Text(
                text = place,
                color = FilmText,
                style = PieceSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Texttafel eines Eintrags, wie die Zwischentitel im Stummfilm. */
@Composable
private fun FilmText(
    station: TimelineStation,
    content: TimelineContent,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
) {
    val item = station.item
    val entryId = item.entryId
    val body = content.entryBodies[entryId].orEmpty()
    val pins = content.pinCounts[entryId] ?: 0
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(NotePaper)
            .clickable { actions.onItemClick(item) }
            .padding(6.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp),
        ) {
            if (item.title.isNotBlank()) {
                Text(
                    text = item.title,
                    color = Ink,
                    style = PieceTitle,
                    textAlign = TextAlign.Center,
                    maxLines = if (body.isBlank()) 5 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (body.isNotBlank()) {
                Text(
                    text = body,
                    color = Ink,
                    style = PieceBody,
                    textAlign = TextAlign.Center,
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

/** Ein Pin ohne Bild und Eintrag. */
@Composable
private fun FilmPin(item: TimelineItem, actions: TimelineActions, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(NotePaper)
            .clickable { actions.onItemClick(item) }
            .padding(8.dp),
    ) {
        PlacePinIcon(tint = Color.Unspecified, size = 44.dp)
        Text(
            text = item.title.ifBlank { "Pin" },
            color = Ink,
            style = PieceCaption,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
