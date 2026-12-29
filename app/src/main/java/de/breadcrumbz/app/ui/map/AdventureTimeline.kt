package de.breadcrumbz.app.ui.map

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.util.besideThreads
import de.breadcrumbz.app.domain.util.pictureCenters
import de.breadcrumbz.app.domain.util.pinCarriers
import de.breadcrumbz.app.domain.util.isParkingReturn
import de.breadcrumbz.app.domain.util.outerLegs
import de.breadcrumbz.app.domain.util.segmentKey
import de.breadcrumbz.app.domain.util.tripEnds
import de.breadcrumbz.app.domain.util.stopPositions
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.util.haversineMeters
import de.breadcrumbz.app.ui.theme.Copper
import de.breadcrumbz.app.ui.theme.DayPaper
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.NoteFrame
import de.breadcrumbz.app.ui.theme.NotePaper
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.PhotoEmpty
import de.breadcrumbz.app.ui.theme.PhotoFrame
import de.breadcrumbz.app.ui.theme.PhotoInk
import de.breadcrumbz.app.ui.theme.PhotoPaper
import de.breadcrumbz.app.ui.theme.perFont
import de.breadcrumbz.app.ui.theme.themedCorner
import de.breadcrumbz.app.domain.util.ScreenPath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.cos

// Die Linie schwingt deutlich, aber ruhig: 12 dp hoch und runter.
private const val WAVE_DP = 12f
private const val WAVE_FREQUENCY = 0.7f
/** So tief sitzt das Verkehrsmittel-Symbol unter der Linie, wenn ein Pin darüber steht. */
private const val STAMP_DUCK_DP = 13f
/** So lange nach dem letzten Wischen führt noch die zl. */
private const val USER_LEAD_MS = 600L

private fun titleStyle(size: Float, line: Int) = perFont {
    TextStyle(
        fontFamily = it.title,
        fontWeight = FontWeight.Bold,
        fontSize = (size * it.titleScale).sp,
        lineHeight = line.sp,
    )
}
private val TimelineTitle by titleStyle(20f, 22)
private val TimelineTitleSmall by titleStyle(17f, 19)
private val TimelinePhotoCaption by titleStyle(14f, 15)
private val DayTabStyle by titleStyle(16f, 18)
/** Kleine Zahlen (Datum, km): wie aller Text. */
private val TimelineSmallNumber by perFont {
    TextStyle(
        fontFamily = it.body,
        fontSize = (10f * it.bodyScale).sp,
        lineHeight = 12.sp,
    )
}

private data class TimelinePoint(
    val key: String,
    val label: String,
    val detail: String,
    val x: Float,
    val km: Double,
    val dayKey: String?,
    val item: TimelineItem?,
    val photoId: String?,
    /** Verknüpfter Eintrag – für die Markierung aller zugehörigen Elemente. */
    val entryId: String?,
    /** 0 = Tag, 1 = Station, 2 = Eintrag, 3 = Foto, 6 = Transit-Ticket. Ein Ereignis = ein Pin. */
    val kind: Int,
    /** Breite des Elements, aus seinem echten Inhalt berechnet. */
    val slot: Float = 0f,
    /** Für Einträge: Breite des Textblocks. */
    val textWidthPx: Float = 0f,
    /** Für Einträge/Fotos: Breiten der Bilder in der Reihenfolge. */
    val photoWidthsPx: List<Float> = emptyList(),
    /** Breite des sichtbaren Inhalts (ohne Reserve für das Vergrößern). */
    val cardContentPx: Float = 0f,
    /** Höhe auf der Welle: -1 = oben, 1 = unten. */
    val wave: Float = 0f,
    /** Mitten der Bilder eines Eintrags: dort hängt jedes an der Linie. */
    val photoXs: List<Float> = emptyList(),
    /** Pin über diesem Element: der eigene oder der, an dem das lose Foto hängt. */
    val pin: TimelineItem? = null,
) {
    /** Stelle des Pins auf der Linie: mittig über dem ersten Bild. */
    val hangX: Float get() = photoXs.firstOrNull() ?: x
}

/** Fertig berechnetes Stück der Linie in einer Linienart. */
private class TimelineRun(
    val path: ScreenPath,
    val style: TrackStyle,
    /** An-/Abreise und Transit: blasser. */
    val subtle: Boolean,
)

/** Klickbereich für einen Reiseabschnitt auf der gezeichneten Zeitleiste. */
private data class TimelineSegmentHit(
    val fromStopId: String,
    val toStopId: String,
    val left: Float,
    val right: Float,
) {
    val center: Float get() = (left + right) / 2f
}

/**
 * Faden, an dem ein Bild von der Linie hängt – wie die Nadel auf der Karte: von
 * [above] über dem Bild bis [into] unter seine Oberkante, genau in der Mitte.
 * Ohne Pin sitzt an der Linie ein Tintenpunkt.
 */
private fun Modifier.hangingThread(above: Dp, into: Dp, dot: Boolean) = drawWithContent {
    drawContent()
    val top = Offset(size.width / 2f, -above.toPx())
    drawLine(ink, top, Offset(size.width / 2f, into.toPx()), strokeWidth = 1.6.dp.toPx())
    if (dot) drawCircle(ink, radius = 3.5.dp.toPx(), center = top)
}

/** Drehpunkt genau auf der Linie, [above] über der Mitte der Oberkante. */
private fun GraphicsLayerScope.hangingOrigin(above: Dp) =
    TransformOrigin(0.5f, if (size.height > 0f) -above.toPx() / size.height else 0f)

private val ink: Color get() = Ink
private val paper: Color get() = PaperCard
private val signWood = Color(0xFFD9B57E)
private val signPost = Color(0xFF8A6440)
/** Wegweiser-Brett: rechts spitz wie ein Pfeil. */
private val SignShape = GenericShape { size, _ ->
    val tip = size.height * 0.45f
    moveTo(0f, 0f)
    lineTo(size.width - tip, 0f)
    lineTo(size.width, size.height / 2f)
    lineTo(size.width - tip, size.height)
    lineTo(0f, size.height)
    close()
}
private val accent: Color get() = Copper
/** Genau das Papier aus dem tbe-Detailfenster. */
private val notebookPaper: Color get() = NotePaper
// zl A: Lesezeichen in Pergament statt Mint – passt zur alten Karte.
private val dayMarker: Color get() = DayPaper

/** Fortlaufende Reiseposition für Karte, Zeitleiste und Schieberegler. */
data class ScrollSync(
    /** 0 = Anfang, 1 = Ende der Reise. */
    val fraction: Float,
    /** "timeline": Die Zeitleiste führt gerade selbst. "style": Ihre Ansicht wurde gewechselt. */
    val origin: String,
    val seq: Long,
)

/** Das Element, das [x] am nächsten liegt (Liste nach x sortiert). */
private fun <T> List<T>.nearestTo(x: Float, xOf: (T) -> Float): T? {
    if (isEmpty()) return null
    val found = binarySearchBy(x) { xOf(it) }
    if (found >= 0) return this[found]
    val next = -found - 1
    val before = getOrNull(next - 1) ?: return this[next]
    val after = getOrNull(next) ?: return before
    return if (x - xOf(before) <= xOf(after) - x) before else after
}

/** Rahmen hinter den Kindern: ein Rechteck pro Tag bzw. pro Eintrag. */
@Composable
private fun TimelineFrame(
    rect: Rect,
    fill: Color,
    highlight: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .offset(
                x = with(density) { rect.left.toDp() },
                y = with(density) { rect.top.toDp() },
            )
            .size(
                width = with(density) { rect.width.toDp() },
                height = with(density) { rect.height.toDp() },
            )
            .clip(RoundedCornerShape(14.dp.themedCorner))
            .background(fill)
            .border(
                if (highlight) 3.dp else 1.dp,
                if (highlight) accent else ink.copy(alpha = 0.45f),
                RoundedCornerShape(14.dp.themedCorner),
            )
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
    )
}

/** Tagesrahmen und Lesezeichen als eine Fläche mit nur einer Außenlinie. */
@Composable
private fun DayFrameWithTab(label: String, rect: Rect) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val extraTopPx = with(density) { 20.dp.toPx() }
    val widthPx = rect.width
    val heightPx = rect.height + extraTopPx
    val radius = with(density) { 14.dp.themedCorner.toPx() }
    // Das Lesezeichen ist so breit wie seine Beschriftung plus 10 dp je Seite.
    val labelWidthPx = remember(label, density, DayTabStyle) {
        textMeasurer.measure(label, DayTabStyle, maxLines = 1).size.width.toFloat()
    }
    val tabWidth = maxOf(labelWidthPx + with(density) { 20.dp.toPx() }, with(density) { 44.dp.toPx() })
    val tabRadius = with(density) { 9.dp.themedCorner.coerceAtMost(9.dp).toPx() }
    val edgeGap = with(density) { 4.dp.toPx() }
    val minTabLeft = radius + edgeGap
    val maxTabLeft = (widthPx - tabWidth - edgeGap).coerceAtLeast(minTabLeft)
    val tabLeft = with(density) { 18.dp.toPx() }.coerceIn(minTabLeft, maxTabLeft)
    val strokeWidth = with(density) { 1.dp.toPx() }
    val tabTextX = with(density) { (tabLeft + (tabWidth - labelWidthPx) / 2f).toDp() }

    Box(
        modifier = Modifier
            .offset(
                x = with(density) { rect.left.toDp() },
                y = with(density) { (rect.top - extraTopPx).toDp() },
            )
            .size(
                width = with(density) { widthPx.toDp() },
                height = with(density) { heightPx.toDp() },
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val top = extraTopPx
            val bottom = heightPx
            val right = widthPx
            val path = Path().apply {
                moveTo(radius, top)
                lineTo(tabLeft, top)
                lineTo(tabLeft, tabRadius)
                quadraticBezierTo(tabLeft, 0f, tabLeft + tabRadius, 0f)
                lineTo(tabLeft + tabWidth - tabRadius, 0f)
                quadraticBezierTo(tabLeft + tabWidth, 0f, tabLeft + tabWidth, tabRadius)
                lineTo(tabLeft + tabWidth, top)
                lineTo(right - radius, top)
                quadraticBezierTo(right, top, right, top + radius)
                lineTo(right, bottom - radius)
                quadraticBezierTo(right, bottom, right - radius, bottom)
                lineTo(radius, bottom)
                quadraticBezierTo(0f, bottom, 0f, bottom - radius)
                lineTo(0f, top + radius)
                quadraticBezierTo(0f, top, radius, top)
                close()
            }
            drawPath(path, dayMarker)
            drawPath(path, ink.copy(alpha = 0.45f), style = Stroke(width = strokeWidth))
        }
        Text(
            text = label,
            color = ink,
            style = DayTabStyle,
            maxLines = 1,
            modifier = Modifier.offset(x = tabTextX, y = 1.dp),
        )
    }
}

/**
 * Zeitstrom: schwarze gestrichelte Linie mit weißem Rand. Pins und Elemente
 * hängen auf der Linie. Wischen scrollt; erst langes Halten startet das Ziehen.
 */
@Composable
fun AdventureTimeline(
    items: List<TimelineItem>,
    stops: List<Stop>,
    photosByEntry: Map<String, List<String>>,
    onItemClick: (TimelineItem) -> Unit,
    onPhotoClick: (String) -> Unit,
    /** Tippen auf die Linie öffnet denselben Abschnitts-Dialog wie auf der Karte. */
    onSegmentClick: (String, String) -> Unit = { _, _ -> },
    /** Das Pin-Symbol öffnet die Pin-Detailansicht – auch bei Einträgen mit Ort. */
    onPinClick: (String) -> Unit = {},
    photoBitmap: (String) -> ImageBitmap?,
    photoTimes: Map<String, Long> = emptyMap(),
    entryBodies: Map<String, String> = emptyMap(),
    externalKey: String? = null,
    /** Neuer Wert erzwingt das Scrollen, auch wenn der Schlüssel gleich bleibt. */
    externalSeq: Long = 0L,
    /** "timeline" bedeutet: Ziel kam aus dem Wischen – nicht zurückscrollen. */
    externalOrigin: String? = null,
    /**
     * Fortlaufende Position für Karte und Schieberegler. Als Funktion, damit
     * ihre vielen Änderungen beim Wischen nicht die ganze zl neu aufbauen.
     */
    externalScroll: () -> ScrollSync? = { null },
    /** Foto, das von Karte oder Zeitleiste markiert wurde (roter Rahmen). */
    highlightPhotoId: String? = null,
    onScrollFraction: (Float, Boolean) -> Unit = { _, _ -> },
    onDropElement: (String, String?) -> Unit = { _, _ -> },
    /** Loses Foto lang gedrückt und ohne Ziehen losgelassen. */
    onPhotoLongPress: (String) -> Unit = {},
    /**
     * Freie Stelle oder Linie lang gedrückt: neuer Pin zwischen den beiden
     * Nachbarn, Lage dazwischen (0..1) und eine Zeit des angetippten Tages.
     */
    onCreatePin: (TimelineItem?, TimelineItem?, Float, Long?) -> Unit = { _, _, _, _ -> },
    onDropEntry: (String, Float, Float) -> Unit = { _, _, _ -> },
    /** Loses Foto auf die Karte gezogen (Bildschirmposition). true = erledigt. */
    onDropPhoto: (String, Float, Float) -> Boolean = { _, _, _ -> false },
    onCenterKeyChange: (String?) -> Unit = {},
    /** Nur vom Nutzer gestartetes Wischen soll die Karte mitziehen. */
    onUserCenterKey: (String?) -> Unit = {},
    /** Beim Wischen: zwischen welchen beiden Elementen liegt die Mitte, und wie weit (0..1)? */
    onCenterBetween: (String, String, Float) -> Unit = { _, _, _ -> },
    /** Die zl ist auf einem Element eingerastet. */
    onSettleKey: (String) -> Unit = {},
    /** Verkehrsmittel jedes Abschnitts (Start>Ziel) für das Symbol in der Bildschirmmitte. */
    segmentModes: Map<String, TransportMode> = emptyMap(),
    /** Linienart je Abschnitt (Start>Ziel) – dieselbe wie auf der Karte. */
    segmentStyles: Map<String, TrackStyle> = emptyMap(),
    /** Linienart, solange es noch keinen Abschnitt gibt. */
    defaultStyle: TrackStyle = TrackStyle.DASHED,
    /** Alle Elemente samt eingeklappter Pins: hält die Tagesnummern fest. */
    allItems: List<TimelineItem> = items,
    /** Zwischenstationen je Pin: Pin-ID → Eintrag-ID. */
    pinHosts: Map<String, String> = emptyMap(),
    /** Einträge, deren Pins gerade ausgeklappt sind. */
    openPinEntries: List<String> = emptyList(),
    /** Transit-Abschnitte (Start>Ziel): blasser, zählen nicht zur Gesamtstrecke. */
    transitLegs: Set<String> = emptySet(),
    /** Tippen auf das Ticket einer Transit-Fahrt. */
    onTransitClick: (TimelineItem) -> Unit = {},
    onTogglePins: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scrollScope = rememberCoroutineScope()
    val textMeasurer = rememberTextMeasurer()
    val typography = MaterialTheme.typography
    val scrollState = rememberScrollState()
    // Fasst der Finger die zl an oder wischt sie gerade, führt die zl:
    // Karte und Regler folgen, aber nichts zieht die zl zurück.
    var userTouching by remember { mutableStateOf(false) }
    var lastUserScrollAt by remember { mutableStateOf(0L) }
    // Dieses Scrollen hat ein Finger begonnen (auch das Ausrollen danach).
    var fingerScroll by remember { mutableStateOf(false) }
    // Seit dem letzten Einrasten gewischt?
    var hadUserScroll by remember { mutableStateOf(false) }
    fun userLeads(): Boolean =
        userTouching || System.currentTimeMillis() - lastUserScrollAt < USER_LEAD_MS
    var timelineBounds by remember { mutableStateOf(Rect.Zero) }
    val availableHeightPx = if (timelineBounds.height > 0f) {
        timelineBounds.height
    } else {
        with(density) { 320.dp.toPx() }
    }
    // Feste Ebenen von oben nach unten: Lasche (ab 4 dp), Tagesrahmen (ab 24 dp),
    // geschwungene Linie mit Pins und km-Steinen (35–59 dp), Eintragsrahmen
    // (ab 70 dp), Karten (ab 78 dp).
    // Alle Karten beginnen auf derselben Höhe – sie folgen nicht mehr der
    // Welle der Linie, sonst ragen sie unten aus ihrem Rahmen.
    val cardTopDp = 78.dp
    val entryTopPx = with(density) { 70.dp.toPx() }
    // Unter der Karte: 4 dp Kartenpolsterung, 8 dp bis zum Eintragsrahmen,
    // 10 dp bis zum Tagesrahmen, 10 dp bis zum unteren Rand.
    val photoHeightPx = (availableHeightPx - with(density) { (78 + 8 + 8 + 10 + 10).dp.toPx() })
        .coerceAtLeast(with(density) { 76.dp.toPx() })
    val photoCaptionHeightPx = with(density) { 20.dp.toPx() }

    /**
     * Gemessene Textbreite mit exakt dem Schriftbild, das auch gezeichnet wird.
     * Schätzwerte wie „6.2 dp pro Zeichen“ waren die Ursache für überlagerte
     * Textfelder und Rahmen.
     */
    val widthCache = remember(density, typography, textMeasurer) {
        HashMap<Triple<String, TextStyle, Int>, Float>()
    }
    fun measuredWidth(
        text: String,
        style: TextStyle,
        maxLines: Int,
        minDp: Float,
        maxDp: Float,
    ): Float {
        if (text.isBlank()) return 0f
        val maxPx = with(density) { maxDp.dp.toPx() }
        // Jeden Text nur einmal messen, nicht bei jeder neuen Anordnung.
        val measured = widthCache.getOrPut(Triple(text, style, maxLines)) {
            textMeasurer.measure(
                text = text,
                style = style,
                constraints = Constraints(maxWidth = maxPx.roundToInt()),
                maxLines = maxLines,
            ).size.width.toFloat()
        }
        return measured.coerceIn(with(density) { minDp.dp.toPx() }, maxPx)
    }

    /**
     * Breite eines Fotos bei gegebener Höhe – im echten Seitenverhältnis des
     * Fotos. Früher wurde nur die Breite mit dem Kartenzoom gestreckt, die
     * Höhe aber nicht: Das Bild wirkte dann zu breit oder zu schmal.
     */
    fun photoWidthPx(photoId: String, heightPx: Float = photoHeightPx): Float {
        val bitmap = photoBitmap(photoId)
        // Gleiches Format wie auf der Karte und im Notizbuch (PolaroidFormat).
        val ratio = if (bitmap != null) {
            PolaroidFormat.aspect(bitmap.width, bitmap.height)
        } else {
            PolaroidFormat.DEFAULT_ASPECT
        }
        return (heightPx * ratio)
            .coerceIn(with(density) { 40.dp.toPx() }, with(density) { 420.dp.toPx() })
    }
    // Beim Ziehen wird der Eintrag hervorgehoben, auf den man zusteuert.
    var dragTargetEntryId by remember { mutableStateOf<String?>(null) }
    // Ein gerade gezogenes Eintragsfoto darf nicht zusätzlich die Eintragskarte ziehen.
    var photoDragActive by remember { mutableStateOf(false) }
    // Eintrag, aus dem gerade ein Foto gezogen wird: liegt beim Ziehen obenauf.
    var draggingPhotoEntryId by remember { mutableStateOf<String?>(null) }
    // Karte (Eintrag, loses Foto), die gerade gezogen wird.
    var draggingKey by remember { mutableStateOf<String?>(null) }
    // Schon beim Antippen blockieren, damit die Karte keinen Drag startet.
    var photoPressed by remember { mutableStateOf(false) }
    // Nur echte Fingerbewegungen dürfen die Karte mitziehen. Ein Scroll, den
    // die Karte ausgelöst hat, wird kurz als solcher markiert.
    var programmaticScrollUntil by remember { mutableStateOf(0L) }
    var lastUserCenterAt by remember { mutableStateOf(0L) }
    val startPx = with(density) { 34.dp.toPx() }
    // Knapp unter dem oberen Rand: Unter den Pins ist Platz für das Symbol.
    val baseY = with(density) { 47.dp.toPx() }
    // Groß genug, dass die Rahmen der Nachbarn sich nicht berühren, selbst
    // wenn beide 10 dp Innenabstand zum Kartenrand haben.
    val itemGapPx = with(density) { 30.dp.toPx() }
    val entryPadPx = with(density) { 10.dp.toPx() }
    // Hängende, leicht schräge Polaroids (4°) ragen seitlich über ihre Karte.
    val photoVisualExtraPx = with(density) { 16.dp.toPx() } + photoHeightPx * 0.15f

    // Die Pins kommen bereits in Reisezeit-Reihenfolge vom Kartenbildschirm.
    val orderedStops = stops
    val stopKm = remember(orderedStops, transitLegs) {
        val result = mutableMapOf<String, Double>()
        var total = 0.0
        // An-/Abreise-Pins liegen außerhalb der Gesamtstrecke: weder die
        // Anfahrt zu ihnen noch die Abfahrt von ihnen wird gezählt.
        var previousKept: Stop? = null
        orderedStops.forEach { stop ->
            if (!stop.isArrivalDeparture) {
                previousKept?.takeIf { segmentKey(it.id, stop.id) !in transitLegs }?.let { previous ->
                    total += haversineMeters(
                        previous.latitude, previous.longitude,
                        stop.latitude, stop.longitude,
                    ) / 1_000.0
                }
                previousKept = stop
            }
            result[stop.id] = total
        }
        result
    }
    val totalKm = stopKm.values.maxOrNull() ?: 0.0
    val transitKm = remember(allItems) { allItems.sumOf { it.kilometers } }

    // Die Tage werden fortlaufend nummeriert – oben links im Tagesrahmen.
    val dayLabels = remember(allItems) {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
        allItems.map { format.format(Date(it.time)) }.distinct().sorted()
            .mapIndexed { index, key -> key to "Tag ${index + 1}" }
            .toMap()
    }

    val pinCounts = remember(pinHosts) { pinHosts.values.groupingBy { it }.eachCount() }
    // Gerade ein-/ausgeklappt: dieser Eintrag bleibt dabei auf der Stelle stehen.
    var toggledKey by remember { mutableStateOf<String?>(null) }

    // Jede weitere Strecke der An- und Abreise braucht am Rand eigenen Platz,
    // sonst liegen ihre Symbole übereinander und sind nicht zu treffen.
    val ends = remember(stops) { tripEnds(stops) }
    val extraLegPx = with(density) { 44.dp.toPx() }
    val leadPx = (ends.arrival.size - 1).coerceAtLeast(0) * extraLegPx
    val trailPx = (ends.departure.size - 1).coerceAtLeast(0) * extraLegPx
    val points = remember(
        items, pinCounts, dayLabels, photosByEntry, entryBodies, photoBitmap, stopKm,
        photoHeightPx, photoCaptionHeightPx, startPx, leadPx,
        typography, textMeasurer, itemGapPx, photoVisualExtraPx,
    ) {
        val result = mutableListOf<TimelinePoint>()
        // Im Transit kommt kein Reisekilometer dazu: Das Ticket steht beim Stand davor.
        val kmOf = { item: TimelineItem ->
            if (item.kind == TimelineKind.TRANSIT) {
                result.lastOrNull()?.km ?: 0.0
            } else {
                item.stopId?.let { stopKm[it] } ?: 0.0
            }
        }
        val gapPx = itemGapPx
        // Innerhalb eines Eintrags: genau der Abstand, der auch gezeichnet wird.
        val innerGapPx = with(density) { 8.dp.toPx() }
        val padPx = with(density) { 16.dp.toPx() }
        val iconPx = with(density) { 22.dp.toPx() }
        val daySlotPx = with(density) { 22.dp.toPx() }
        val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)

        val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.GERMANY)
        items.groupBy { dayFormat.format(Date(it.time)) }.toSortedMap().forEach { (key, dayItems) ->
            val first = dayItems.first()
            result.add(
                TimelinePoint(
                    key = "day-$key",
                    label = dayLabels[key].orEmpty(),
                    detail = dateFormat.format(Date(first.time)),
                    x = 0f,
                    km = kmOf(first),
                    dayKey = key,
                    item = null,
                    photoId = null,
                    entryId = null,
                    kind = 0,
                    slot = daySlotPx,
                ),
            )
            // Ein Pin mit eigenem Bild steht nicht allein davor: Das Bild hängt
            // direkt darunter. Ein Eintrag an diesem Ort zeigt ihn selbst.
            val carriers = pinCarriers(dayItems)
            val pinsByCarrier = dayItems.filter { it.id in carriers }.associateBy { carriers[it.id] }
            dayItems.filter { it.id !in carriers }.forEach { item ->
                val kind = when (item.kind) {
                    TimelineKind.STOP -> 1
                    TimelineKind.ENTRY -> 2
                    TimelineKind.PHOTO -> 3
                    TimelineKind.TRANSIT -> 6
                }
                // Ein leerer Titel wird nirgends als Ersatztext angezeigt.
                val label = item.title
                val photoIds = when (item.kind) {
                    TimelineKind.ENTRY -> photosByEntry[item.entryId].orEmpty()
                    TimelineKind.PHOTO -> listOfNotNull(item.photoId)
                    else -> emptyList()
                }
                // Hochkant-Foto: Polaroid liegt gedreht, der dicke Rand mit
                // der Unterschrift sitzt rechts statt unten.
                val sideways = item.kind == TimelineKind.PHOTO &&
                    item.photoId?.let(photoBitmap)
                        ?.let { PolaroidFormat.isSideways(it.width, it.height) } == true
                val imageHeight = if (sideways) {
                    photoHeightPx - with(density) { 8.dp.toPx() }
                } else if (item.kind == TimelineKind.PHOTO) {
                    photoHeightPx - photoCaptionHeightPx
                } else {
                    photoHeightPx
                }
                val photoWidths = photoIds.map { photoWidthPx(it, imageHeight) }
                val body = if (item.kind == TimelineKind.ENTRY) {
                    entryBodies[item.entryId].orEmpty()
                } else {
                    ""
                }
                val textWidth = when (item.kind) {
                    // Ein Pin ohne Eintrag ist nur ein unbeschrifteter Pin auf der Linie.
                    TimelineKind.STOP -> 0f
                    TimelineKind.ENTRY -> maxOf(
                        measuredWidth(label, TimelineTitle, 2, 56f, 150f),
                        measuredWidth(body, typography.bodySmall, 3, 56f, 150f),
                    )
                    TimelineKind.PHOTO -> measuredWidth(
                        label,
                        TimelinePhotoCaption,
                        1, 44f, 120f,
                    )
                    else -> 0f
                }
                val stripWidth = if (photoWidths.isEmpty()) {
                    0f
                } else {
                    photoWidths.sum() + innerGapPx * (photoWidths.size - 1)
                }
                val rawSlot = when (item.kind) {
                    TimelineKind.STOP -> iconPx + padPx
                    TimelineKind.TRANSIT -> with(density) { TransitTicketWidth.toPx() }
                    TimelineKind.ENTRY -> textWidth +
                        (if (stripWidth > 0f && textWidth > 0f) innerGapPx else 0f) +
                        stripWidth + padPx +
                        // Immer gleich breit, ob die Pins ein- oder ausgeklappt sind.
                        (if (item.entryId in pinCounts) {
                            innerGapPx + with(density) { PinToggleWidth.toPx() }
                        } else {
                            0f
                        })
                    // Polaroid: Bild plus 4 dp Rand links und rechts. Die
                    // Bildunterschrift steht darunter und macht es nicht breiter.
                    TimelineKind.PHOTO -> (photoWidths.firstOrNull()
                        ?: with(density) { 88.dp.toPx() }) + if (sideways) {
                        with(density) { 4.dp.toPx() } + photoCaptionHeightPx
                    } else {
                        with(density) { 8.dp.toPx() }
                    }
                    else -> daySlotPx
                }
                // 5 % Reserve für den 1.03-fachen Fokus-Scale; einzelne Fotos
                // brauchen zusätzlich Platz für Drehung und Schatten.
                val slot = (
                    rawSlot * 1.05f +
                        (if (item.kind == TimelineKind.PHOTO) photoVisualExtraPx else 0f)
                    ).coerceAtLeast(with(density) { 44.dp.toPx() })
                result.add(
                    TimelinePoint(
                        key = item.id,
                        label = label,
                        detail = "",
                        x = 0f,
                        km = kmOf(item),
                        dayKey = key,
                        item = item,
                        photoId = item.photoId,
                        entryId = item.entryId,
                        kind = kind,
                        slot = slot,
                        textWidthPx = textWidth,
                        photoWidthsPx = photoWidths,
                        cardContentPx = rawSlot,
                        pin = when (kind) {
                            3 -> pinsByCarrier[item.id]
                            6 -> null
                            else -> item
                        },
                    ),
                )
            }
        }
        var cursor = startPx + leadPx
        // Der erste Eintrag eines Tages rückt nah an das senkrechte Datum.
        val dayGapPx = with(density) { 6.dp.toPx() }
        // Zwischen zwei Tagen etwas mehr Luft, damit Eintrags- und Tagesrahmen
        // überall gleich gepolstert sein können.
        val dayBreakPx = with(density) { 20.dp.toPx() }
        var dayIndex = 0
        result.forEachIndexed { index, point ->
            if (point.kind == 0) dayIndex = 0
            // Jeder Tag beginnt im Tal der Welle: so kommen die ersten Pins
            // nie dem Lesezeichen „Tag N“ in die Quere.
            val wave = cos(dayIndex * WAVE_FREQUENCY)
            dayIndex++
            val x = cursor + point.slot / 2f
            // Dieselbe Aufteilung wie in der Karte: Rand, Text, Abstand, Bilder.
            val stripLeft = x - point.cardContentPx / 2f + padPx / 2f +
                if (point.textWidthPx > 0f) point.textWidthPx + innerGapPx else 0f
            result[index] = point.copy(
                x = x,
                wave = wave,
                photoXs = if (point.kind == 2) {
                    pictureCenters(stripLeft, point.photoWidthsPx, innerGapPx)
                } else {
                    emptyList()
                },
            )
            val nextIsDay = result.getOrNull(index + 1)?.kind == 0
            cursor += point.slot + when {
                point.kind == 0 -> dayGapPx
                nextIsDay -> gapPx + dayBreakPx
                else -> gapPx
            }
        }
        result
    }

    // Rechts bleibt Platz für das Schild mit der Gesamtstrecke.
    val contentWidthPx = (points.lastOrNull()?.let { it.x + it.slot / 2f } ?: startPx) +
        with(density) { (if (points.isNotEmpty()) 130.dp else 56.dp).toPx() } + trailPx +
        // Mit Transit ist das Schild breiter.
        (if (transitKm > 0.0) with(density) { 30.dp.toPx() } else 0f)
    val contentWidth = with(density) { contentWidthPx.toDp() }

    val waveAmpPx = with(density) { WAVE_DP.dp.toPx() }
    /** Höhe der Linie genau am Punkt [index]. */
    fun pointY(index: Int): Float =
        baseY + (points.getOrNull(index)?.wave ?: 0f) * waveAmpPx

    // An-/Abreise-Pins haben keinen eigenen Punkt in der zl. Ihr Abschnitt
    // wird trotzdem gezeichnet: als Linie vom ersten sichtbaren Punkt nach
    // links bzw. vom letzten sichtbaren Punkt nach rechts.
    val hasAnreiseLine = stops.size > 1 && stops.first().isArrivalDeparture
    val hasAbreiseLine = stops.size > 1 && stops.last().isArrivalDeparture
    // Beide laufen bis an den Rand – als käme man von weit her bzw. führe weiter.
    val anreiseEndX = 0f
    val abreiseEndX = contentWidthPx

    // Die Abschnitte der Karte auf die gezeichnete Zeitleiste abbilden. Pins
    // ohne eigenen Punkt (An-/Abreise, ausgeblendet) bekommen eine Lage
    // dazwischen, damit auch ihr Abschnitt Linie, Symbol und Klickfläche hat.
    val lineStartX = if (hasAnreiseLine) anreiseEndX else points.firstOrNull()?.x ?: startPx
    // Endet die Reise mit dem Rückweg zum Parkplatz, läuft er ebenso hinaus.
    val endsAtParking = stops.lastOrNull()?.isParkingReturn == true
    val lineEndX = if (hasAbreiseLine || endsAtParking) abreiseEndX else {
        // Auch das letzte Bild des letzten Eintrags braucht Linie über sich.
        points.lastOrNull()?.let { it.photoXs.lastOrNull() ?: it.x } ?: startPx
    }
    // Eingeklappte Pins liegen am Eintrag: Davor und danach läuft die Linie so
    // weiter, wie man beim ersten Pin ankommt und vom letzten wegfährt.
    val stopXs = remember(stops, points, pinHosts, lineStartX, lineEndX) {
        stopPositions(
            known = stops.map { stop ->
                val entryId = pinHosts[stop.id] ?: stop.entryId
                val point = points.firstOrNull { it.pin?.stopId == stop.id }
                    ?: points.firstOrNull { it.item?.stopId == stop.id }
                    ?: entryId?.let { id -> points.firstOrNull { it.entryId == id } }
                point?.hangX
            },
            start = lineStartX,
            end = lineEndX,
        )
    }
    val parkingIds = remember(stops) { stops.filter { it.isParking }.map { it.id }.toSet() }
    val segmentHits = remember(stops, stopXs) {
        val minWidth = with(density) { 8.dp.toPx() }
        stops.zipWithNext().mapIndexedNotNull { index, (from, to) ->
            TimelineSegmentHit(from.id, to.id, stopXs[index], stopXs[index + 1])
                .takeIf { it.right - it.left >= minWidth }
        }
    }

    // Die ganze Linie als feine Punktfolge: weiche S-Kurven von Punkt zu Punkt,
    // außen die An- und Abreise bis zum Rand.
    val linePoints = remember(points, lineStartX, lineEndX, baseY, waveAmpPx) {
        val nodes = buildList {
            if (points.isNotEmpty() && lineStartX < points.first().x) add(Offset(lineStartX, baseY))
            points.forEachIndexed { index, point -> add(Offset(point.hangX, pointY(index))) }
            if (points.isNotEmpty() && lineEndX > points.last().hangX) add(Offset(lineEndX, baseY))
        }
        buildList {
            nodes.firstOrNull()?.let(::add)
            nodes.zipWithNext().forEach { (from, to) ->
                val steps = 32
                for (step in 1..steps) {
                    val t = step / steps.toFloat()
                    val u = 1f - t
                    val mid = (from.x + to.x) / 2f
                    // Waagerecht aus dem einen Punkt heraus und in den nächsten hinein.
                    add(
                        Offset(
                            u * u * u * from.x + 3f * u * t * mid + t * t * t * to.x,
                            from.y * (u * u * u + 3f * u * u * t) +
                                to.y * (3f * u * t * t + t * t * t),
                        ),
                    )
                }
            }
        }
    }
    /** Höhe der gezeichneten Linie an der Stelle [x], auch auf An- und Abreise. */
    fun lineYAt(x: Float): Float {
        if (linePoints.isEmpty()) return baseY
        val found = linePoints.binarySearchBy(x) { it.x }
        if (found >= 0) return linePoints[found].y
        val next = -found - 1
        if (next == 0) return linePoints.first().y
        if (next > linePoints.lastIndex) return linePoints.last().y
        val a = linePoints[next - 1]
        val b = linePoints[next]
        return a.y + (b.y - a.y) * ((x - a.x) / (b.x - a.x).coerceAtLeast(0.001f))
    }

    // Jeder Abschnitt in seiner Linienart. Gleiche Nachbarn werden zu einem
    // Stück, damit am Pin keine Naht entsteht. Vor dem ersten und nach dem
    // letzten Pin läuft die Linienart des Nachbarn weiter.
    val runs = remember(linePoints, stops, stopXs, segmentStyles, defaultStyle, transitLegs) {
        data class Span(val right: Float, val style: TrackStyle, val subtle: Boolean)
        val spans = mutableListOf<Span>()
        fun addSpan(right: Float, style: TrackStyle, subtle: Boolean) {
            val last = spans.lastOrNull()
            if (right <= (last?.right ?: lineStartX)) return
            if (last != null && last.style == style && last.subtle == subtle) {
                spans[spans.lastIndex] = last.copy(right = right)
            } else {
                spans.add(Span(right, style, subtle))
            }
        }
        val outer = outerLegs(stops)
        val styles = stops.zipWithNext().map { (from, to) ->
            segmentStyles[segmentKey(from.id, to.id)] ?: defaultStyle
        }
        stopXs.firstOrNull()?.let { addSpan(it, styles.firstOrNull() ?: defaultStyle, false) }
        styles.forEachIndexed { index, style ->
            val transit = segmentKey(stops[index].id, stops[index + 1].id) in transitLegs
            addSpan(stopXs[index + 1], style, index in outer || transit)
        }
        addSpan(lineEndX, styles.lastOrNull() ?: defaultStyle, false)

        var left = lineStartX
        spans.map { span ->
            val inside = linePoints.filter { it.x > left && it.x < span.right }
            val all = listOf(Offset(left, lineYAt(left))) + inside +
                Offset(span.right, lineYAt(span.right))
            left = span.right
            TimelineRun(
                path = ScreenPath(
                    DoubleArray(all.size) { all[it].x.toDouble() },
                    DoubleArray(all.size) { all[it].y.toDouble() },
                ),
                style = span.style,
                subtle = span.subtle,
            )
        }
    }
    val legPainter = remember { LegPainter() }
    val viewportPx = if (timelineBounds.width > 0f) {
        timelineBounds.width
    } else {
        with(density) { 320.dp.toPx() }
    }

    // Ändert sich die Anordnung (z. B. Bildgröße nach dem Kartenzoom), bleibt
    // das Element in der Mitte genau dort stehen – nichts springt weg.
    var anchorLayout by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    LaunchedEffect(points) {
        val old = anchorLayout
        val fresh = points.associate { it.key to it.x }
        anchorLayout = fresh
        val toggled = toggledKey
        toggledKey = null
        if (old.isEmpty() || userTouching) return@LaunchedEffect
        // Ganz am Anfang bleibt die zl am Anfang, auch wenn Bilder nachladen.
        if (scrollState.value == 0) return@LaunchedEffect
        val center = scrollState.value + viewportPx / 2f
        val anchorKey = toggled?.takeIf { it in fresh && it in old } ?: old.entries
            .filter { it.key in fresh }
            .minByOrNull { abs(it.value - center) }?.key ?: return@LaunchedEffect
        val delta = (fresh[anchorKey] ?: return@LaunchedEffect) - (old[anchorKey] ?: return@LaunchedEffect)
        if (abs(delta) < 1f) return@LaunchedEffect
        // Erst nach dem nächsten Bild ist die neue Breite gemessen.
        withFrameNanos { }
        programmaticScrollUntil = System.currentTimeMillis() + 150L
        fingerScroll = false
        scrollState.dispatchRawDelta(delta)
    }

    // Elemente mit Ort, ohne Tagesköpfe: Die haben keine Geo-Position und
    // dürfen die Karte nicht ziehen.
    val stationPoints = remember(points) { points.filter { it.kind != 0 } }
    // Jede Scrollbewegung wird fortlaufend gemeldet. Nur echte Fingerwische
    // (nicht das Nachscrollen durch die Karte) dürfen die Karte mitziehen.
    // Wichtig: Die Scrollposition nie direkt im Aufbau lesen – sonst wird bei
    // jedem Bild die ganze zl neu aufgebaut, und das Wischen ruckelt.
    val reportFraction = rememberUpdatedState(onScrollFraction)
    val reportBetween = rememberUpdatedState(onCenterBetween)
    LaunchedEffect(stationPoints, viewportPx) {
        snapshotFlow { scrollState.value to scrollState.maxValue }.collect { (value, max) ->
            // Nur wer mit dem Finger wischt, zieht die Karte mit – nicht das
            // Hinscrollen zu einem Foto und nicht das Ziehen einer Karte.
            val dragging = draggingKey != null || photoDragActive
            if (userTouching && scrollState.isScrollInProgress && !dragging) fingerScroll = true
            val fromUser = fingerScroll && scrollState.isScrollInProgress && !dragging
            if (fromUser) {
                lastUserScrollAt = System.currentTimeMillis()
                hadUserScroll = true
            }
            val fraction = if (max > 0) (value.toFloat() / max.toFloat()).coerceIn(0f, 1f) else 0f
            reportFraction.value(fraction, fromUser)
            if (!fromUser || stationPoints.isEmpty()) return@collect
            // Genaue Lage der Mitte zwischen zwei Elementen – damit die Karte
            // der Route folgt statt von Punkt zu Punkt zu springen.
            val center = value + viewportPx / 2f
            val found = stationPoints.binarySearchBy(center) { it.x }
            val nextIndex = if (found >= 0) found else -found - 1
            val previous = stationPoints.getOrNull(nextIndex - 1)
            val next = stationPoints.getOrNull(nextIndex)
            if (previous == null || next == null) {
                val only = previous ?: next ?: return@collect
                reportBetween.value(only.key, only.key, 0f)
            } else {
                val span = (next.x - previous.x).coerceAtLeast(1f)
                reportBetween.value(
                    previous.key, next.key,
                    ((center - previous.x) / span).coerceIn(0f, 1f),
                )
            }
        }
    }
    val liveExternalScroll = rememberUpdatedState(externalScroll)
    LaunchedEffect(contentWidthPx, viewportPx) {
        snapshotFlow { liveExternalScroll.value() }.collectLatest { sync ->
            if (sync == null || sync.origin == "timeline" || sync.origin == "focus") {
                return@collectLatest
            }
            // Die Karte bewegt sich, weil die zl sie zieht: nicht zurückschieben.
            if (sync.origin == "map" && userLeads()) return@collectLatest
            val maxScroll = (contentWidthPx - viewportPx).coerceAtLeast(0f)
            val target = (sync.fraction * maxScroll).roundToInt()
            if (sync.origin == "bar") {
                // Schieberegler: die zl hängt direkt am Finger, ohne Verzögerung.
                programmaticScrollUntil = System.currentTimeMillis() + 120L
                fingerScroll = false
                scrollState.scrollTo(target)
            } else if (abs(scrollState.value - target) > 4) {
                programmaticScrollUntil = System.currentTimeMillis() + 320L
                fingerScroll = false
                scrollState.animateScrollTo(target)
            }
        }
    }
    LaunchedEffect(externalKey, externalSeq, externalOrigin, viewportPx) {
        if (externalKey == null || externalOrigin == "timeline") return@LaunchedEffect
        if (externalOrigin != "focus" && externalOrigin != "jump" && userLeads()) {
            return@LaunchedEffect
        }
        // Ein Foto im Eintrag hat keinen eigenen Punkt: wir scrollen zu seinem
        // Eintrag und markieren das einzelne Bild dort.
        val targetKey = if (externalKey.startsWith("entryphoto-")) {
            val photoId = externalKey.removePrefix("entryphoto-")
            photosByEntry.entries.firstOrNull { photoId in it.value }?.key
                ?.let { "entry-$it" }
                ?: externalKey
        } else {
            externalKey
        }
        val index = points.indexOfFirst { it.key == targetKey || it.pin?.id == targetKey }
            .takeIf { it >= 0 }
            // Pin, den sein Eintrag mit anzeigt.
            ?: points.indexOfFirst {
                it.pin?.stopId != null && "stop-${it.pin.stopId}" == targetKey
            }
        if (index >= 0) {
            val maxScroll = (contentWidthPx - viewportPx).coerceAtLeast(0f).roundToInt()
            val target = (points[index].x - viewportPx / 2f)
                .roundToInt().coerceAtLeast(0).coerceAtMost(maxScroll)
            if (externalOrigin == "jump") {
                // Rückkehr aus der Liste: die zl steht sofort dort.
                programmaticScrollUntil = System.currentTimeMillis() + 150L
                fingerScroll = false
                scrollState.scrollTo(target)
            } else if (abs(scrollState.value - target) > 24) {
                programmaticScrollUntil = System.currentTimeMillis() + 420L
                fingerScroll = false
                scrollState.animateScrollTo(target)
            }
        }
    }

    /** Kilometer-Marke liegt genau zwischen den beiden Punkten, die sie umschließen. */
    fun milestoneX(target: Double): Float {
        if (points.isEmpty()) return 0f
        if (points.first().km >= target) return points.first().hangX
        for (index in 1 until points.size) {
            val previous = points[index - 1]
            val current = points[index]
            if (current.km >= target) {
                val span = current.km - previous.km
                val fraction = if (span > 0.0) {
                    ((target - previous.km) / span).coerceIn(0.0, 1.0).toFloat()
                } else {
                    1f
                }
                return previous.hangX + (current.hangX - previous.hangX) * fraction
            }
        }
        return points.last().hangX
    }

    val kmTargets = remember(totalKm) {
        buildList {
            var value = 100.0
            while (value <= totalKm) {
                add(value)
                value += 100.0
            }
            // Die letzte Hunderter-Marke nicht direkt neben das Ziel-Schild legen.
            if (isNotEmpty() && totalKm - last() < 30.0) removeAt(lastIndex)
        }
    }

    val milestones = remember(points, linePoints, kmTargets) {
        if (points.isEmpty()) {
            emptyList()
        } else {
            kmTargets.map { target ->
                val x = milestoneX(target)
                target to Offset(x, lineYAt(x))
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // Nur mitlesen (Initial-Durchlauf, nichts verbrauchen): Liegt
                // ein Finger auf der zl?
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            userTouching = event.changes.any { it.pressed }
                        }
                    }
                }
                .horizontalScroll(scrollState)
                .onGloballyPositioned {
                    // Eingeklappt ist nichts sichtbar: letzte Maße behalten,
                    // sonst ordnet sich alles neu an und die Position springt.
                    val bounds = it.boundsInRoot()
                    if (bounds.width > 0f && bounds.height > 0f) timelineBounds = bounds
                },
        ) {
            // Achtung: maxWidth ist hier im Scrollbereich unbegrenzt. Die
            // sichtbare Breite (viewportPx) kommt deshalb von außen.
            // Ändert sich erst, wenn ein anderes Element in die Mitte kommt.
            val centerPoint by remember(stationPoints, viewportPx) {
                derivedStateOf {
                    stationPoints.nearestTo(scrollState.value + viewportPx / 2f) { it.x }
                }
            }
            // Nur dieser Bereich wird aufgebaut: der Bildschirm und links wie
            // rechts mindestens eine Bildschirmbreite. Bei großen Reisen lagen
            // sonst hunderte Fotos und Karten unsichtbar daneben.
            val windowIndex by remember(viewportPx) {
                derivedStateOf { (scrollState.value / (viewportPx / 2f)).toInt() }
            }
            val shownLeft = windowIndex * viewportPx / 2f - viewportPx
            val shownRight = (windowIndex + 1) * viewportPx / 2f + 2f * viewportPx
            fun shown(left: Float, right: Float) = right >= shownLeft && left <= shownRight
            val centerKey = centerPoint?.key
            val centerPhotoId = centerPoint?.photoId
            LaunchedEffect(centerKey) { onCenterKeyChange(centerKey) }
            // Beim Wischen: ein leichtes Ticken bei jedem neuen Element in der Mitte.
            LaunchedEffect(centerKey) {
                if (centerKey != null && scrollState.isScrollInProgress &&
                    System.currentTimeMillis() >= programmaticScrollUntil
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            // Nach dem Loslassen rastet das nächste Element weich in der Mitte
            // ein – mit kurzem Nachfedern und einem spürbaren Klick.
            val snapping = scrollState.isScrollInProgress
            LaunchedEffect(snapping) {
                if (snapping || !hadUserScroll) return@LaunchedEffect
                hadUserScroll = false
                if (photoDragActive || dragTargetEntryId != null) return@LaunchedEffect
                val nearest = points.filter { it.kind != 0 }
                    .minByOrNull { abs(it.x - (scrollState.value + viewportPx / 2f)) }
                    ?: return@LaunchedEffect
                // Die Karte fährt gleichzeitig mit dem Einrasten ans Ziel, nicht erst danach.
                onUserCenterKey(nearest.key)
                onSettleKey(nearest.key)
                val maxScroll = scrollState.maxValue
                val target = (nearest.x - viewportPx / 2f).roundToInt().coerceIn(0, maxScroll)
                if (abs(scrollState.value - target) >= 3) {
                    programmaticScrollUntil = System.currentTimeMillis() + 520L
                    fingerScroll = false
                    scrollState.animateScrollTo(
                        target,
                        spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow),
                    )
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            }
            // Während des Wischens folgt die Karte fortlaufend dem mittleren
            // Element – nicht erst beim Loslassen oder bei einer Auswahl.
            LaunchedEffect(centerKey) {
                val now = System.currentTimeMillis()
                if (now >= programmaticScrollUntil && now - lastUserCenterAt >= 90L) {
                    lastUserCenterAt = now
                    onUserCenterKey(centerKey)
                }
            }

            // Tages- und Eintragsrahmen haben rundum dieselbe Polsterung: 10 dp.
            // Verschachtelt: [Tag (Eintrag Text Bilder) (Eintrag …)].
            val dayPad = with(density) { 10.dp.toPx() }
            val entryPad = entryPadPx
            val dayTopPx = with(density) { 24.dp.toPx() }
            val timelineHeight = maxHeight
            val dayBottomPx = with(density) { (timelineHeight - 10.dp).toPx() }
            // Unten ebenfalls 10 dp zwischen Eintrags- und Tagesrahmen.
            val entryBottomPx = dayBottomPx - dayPad

            /** Linke/rechte Kante des sichtbaren Inhalts eines Punkts. */
            fun TimelinePoint.visibleHalf(): Float =
                (if (cardContentPx > 0f) cardContentPx else slot) / 2f

            // Eintragsrahmen: 10 dp um den sichtbaren Inhalt (Text + Bilder).
            val entryFrames: Map<String, Rect> = remember(points, entryPad, entryTopPx, entryBottomPx) {
                points.filter { it.kind == 2 && it.item?.entryId != null }
                    .mapNotNull { entry ->
                        val id = entry.item?.entryId ?: return@mapNotNull null
                        // Ausgeklappte Pins direkt davor und dahinter stehen mit im Rahmen.
                        val at = points.indexOf(entry)
                        fun isGuest(index: Int) =
                            points.getOrNull(index)?.item?.hostEntryId == id
                        var first = at
                        while (isGuest(first - 1)) first--
                        var last = at
                        while (isGuest(last + 1)) last++
                        val children = points.subList(first, last + 1)
                        val left = children.minOf { it.x - it.visibleHalf() } - entryPad
                        val right = children.maxOf { it.x + it.visibleHalf() } + entryPad
                        if (right <= left + 4f) return@mapNotNull null
                        id to Rect(left, entryTopPx, right, entryBottomPx)
                    }.toMap()
            }
            // Tagesrahmen: 10 dp um alles, was zum Tag gehört – Karten und
            // Eintragsrahmen. Zwischen zwei Tagen bleibt immer eine Lücke.
            // Für Gesten, die länger dauern als eine Anordnung gilt.
            val liveFrames = rememberUpdatedState(entryFrames)
            val dayFrames = remember(points, entryFrames, dayPad, dayTopPx, dayBottomPx) {
                points.filter { it.kind == 0 }
                    .mapNotNull { it.dayKey }
                    .distinct()
                    .mapNotNull { key ->
                        val children = points.filter { it.dayKey == key }
                        if (children.isEmpty()) return@mapNotNull null
                        val frames = children.mapNotNull { child ->
                            child.entryId?.let { entryFrames[it] }
                        }
                        val left = minOf(
                            children.minOf { it.x - it.slot / 2f },
                            frames.minOfOrNull { it.left } ?: Float.MAX_VALUE,
                        ) - dayPad
                        val right = maxOf(
                            children.maxOf { it.x + it.slot / 2f },
                            frames.maxOfOrNull { it.right } ?: -Float.MAX_VALUE,
                        ) + dayPad
                        key to Rect(left, dayTopPx, maxOf(right, left + 8f), dayBottomPx)
                    }.toMap()
            }

            // Lang drücken auf eine freie Stelle: dort kommt ein neuer Pin hin.
            val livePoints = rememberUpdatedState(points)
            val liveDays = rememberUpdatedState(dayFrames)
            val liveCreatePin = rememberUpdatedState(onCreatePin)
            fun createPinAt(x: Float) {
                val withItem = livePoints.value.filter { it.item != null }
                val before = withItem.lastOrNull { it.hangX <= x }
                val after = withItem.firstOrNull { it.hangX > x }
                val part = if (before != null && after != null) {
                    ((x - before.hangX) / (after.hangX - before.hangX).coerceAtLeast(1f)).coerceIn(0f, 1f)
                } else {
                    0.5f
                }
                val day = liveDays.value.entries
                    .firstOrNull { x >= it.value.left && x <= it.value.right }?.key
                val dayTime = withItem.firstOrNull { it.dayKey == day }?.item?.time
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                liveCreatePin.value(before?.item, after?.item, part, dayTime)
            }

            Box(
                modifier = Modifier
                    .width(contentWidth)
                    .fillMaxHeight(),
            ) {
                // Tag-Rahmen und Lasche sind eine gezeichnete Fläche. Die
                // Eintragsrahmen liegen darüber, aber noch hinter der Linie.
                dayFrames.forEach { (day, rect) ->
                    if (shown(rect.left, rect.right)) key(day) {
                        DayFrameWithTab(label = dayLabels[day].orEmpty(), rect = rect)
                    }
                }
                // Über den Tagen, aber unter Einträgen, Fotos und Pins.
                Box(
                    modifier = Modifier
                        .width(contentWidth)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectTapGestures(onLongPress = { createPinAt(it.x) })
                        },
                )
                entryFrames.forEach { (id, rect) ->
                    if (!shown(rect.left, rect.right)) return@forEach
                    key(id) {
                        val entryPoint = points.firstOrNull { it.entryId == id && it.item != null }
                        TimelineFrame(
                            rect = rect,
                            fill = notebookPaper,
                            highlight = id == dragTargetEntryId,
                            onClick = { entryPoint?.item?.let(onItemClick) },
                        )
                    }
                }
                dayFrames.forEach { (key, rect) ->
                    if (!shown(rect.left, rect.left)) return@forEach
                    val dayPoint = points.firstOrNull { it.kind == 0 && it.dayKey == key }
                    val detail = dayPoint?.detail.orEmpty()
                    if (detail.isNotBlank()) {
                        // Senkrechtes Datum: 5 dp vom linken Tagesrand, mittig
                        // auf der Höhe der Karten. Die gemessene Textgröße
                        // gleicht die Drehung exakt aus.
                        val size = textMeasurer.measure(detail, TimelineSmallNumber, maxLines = 1).size
                        val dateGapPx = with(density) { 5.dp.toPx() }
                        val pivotX = rect.left + dateGapPx + size.height / 2f
                        val centerY = (entryTopPx + entryBottomPx) / 2f
                        val pivotY = (centerY + size.width / 2f)
                            .coerceAtMost(entryBottomPx)
                        Text(
                            text = detail,
                            color = ink.copy(alpha = 0.85f),
                            style = TimelineSmallNumber,
                            maxLines = 1,
                            modifier = Modifier
                                .offset(
                                    x = with(density) { pivotX.toDp() },
                                    y = with(density) { (pivotY - size.height / 2f).toDp() },
                                )
                                .graphicsLayer(
                                    rotationZ = -90f,
                                    transformOrigin = TransformOrigin(0f, 0.5f),
                                ),
                        )
                    }
                }

                androidx.compose.foundation.Canvas(
                    modifier = Modifier.width(contentWidth).fillMaxHeight(),
                ) {
                    if (points.isEmpty()) return@Canvas

                    // Derselbe Stift wie auf der Karte und in der Liste. Nur das
                    // sichtbare Stück: Fußspuren über die ganze Reise sind
                    // tausende kleine Flächen in jedem Bild.
                    drawIntoCanvas { canvas ->
                        runs.forEach { run ->
                            run.path.visibleRuns(
                                0.0, 0.0, 1.0,
                                shownLeft.toDouble(), -1e6, shownRight.toDouble(), 1e6,
                            ).forEach { piece ->
                                legPainter.draw(
                                    canvas.nativeCanvas, piece.xs, piece.ys,
                                    run.style, run.subtle, this.density,
                                    startLength = piece.startLength,
                                )
                            }
                        }
                    }
                }

                // Kilometersteine sitzen direkt auf der Linie – wie Meilensteine
                // am Weg. Sie liegen unter Pins und Karten.
                milestones.forEach { (target, stone) ->
                    val stoneX = stone.x
                    if (!shown(stoneX, stoneX)) return@forEach
                    val lineY = with(density) { stone.y.toDp() }
                    val x = with(density) { stoneX.toDp() }
                    val label = "${target.toInt()} km"
                    Box(
                        modifier = Modifier
                            .offset(x = x - 40.dp, y = lineY - 10.dp)
                            .width(80.dp)
                            .height(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = ink,
                            style = TimelineSmallNumber,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .background(paper, RoundedCornerShape(50))
                                .border(1.5.dp, ink, RoundedCornerShape(50))
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                }

                // Ausgeblendete Abschnitte: das Auge mitten auf dem Abschnitt.
                // Abstand, damit kein Bilderfaden durch das Auge läuft.
                val eyeThreadGapPx = with(density) { (ModeStampSize.CIRCLE / 2f + 6f).dp.toPx() }
                val threads = remember(points) {
                    points.flatMap { if (it.kind == 3) listOf(it.x) else it.photoXs }
                }
                if (points.size > 1) segmentHits.forEach { hit ->
                    if (segmentStyles[segmentKey(hit.fromStopId, hit.toStopId)] != TrackStyle.HIDDEN) {
                        return@forEach
                    }
                    val eyeX = besideThreads(hit.center, threads, eyeThreadGapPx)
                    if (!shown(eyeX, eyeX)) return@forEach
                    val half = (ModeStampSize.CIRCLE / 2f).dp
                    HiddenStamp(
                        Modifier.offset(
                            x = with(density) { eyeX.toDp() } - half,
                            y = with(density) { lineYAt(eyeX).toDp() } - half,
                        ),
                    )
                }

                // Holzschild mit der Gesamtstrecke, rechts neben dem letzten Eintrag.
                val lastContentIndex = points.indexOfLast { it.kind != 0 }
                if (lastContentIndex >= 0 && totalKm > 0.0) {
                    val last = points[lastContentIndex]
                    val signX = with(density) { (last.x + last.slot / 2f).toDp() } + 18.dp
                    val lineY = with(density) { pointY(lastContentIndex).toDp() }
                    val boardTop = cardTopDp + 6.dp
                    // Der Pfosten endet 10 dp über dem unteren Rand – wie die Rahmen.
                    val postBottom = minOf(boardTop + 64.dp, timelineHeight - 10.dp)
                    // Pfosten: von der Linie bis unter das Schild.
                    Box(
                        modifier = Modifier
                            .offset(x = signX + 14.dp, y = lineY)
                            .width(5.dp)
                            .height((postBottom - lineY).coerceAtLeast(0.dp))
                            .background(signPost, RoundedCornerShape(2.dp))
                            .border(1.dp, PhotoInk, RoundedCornerShape(2.dp)),
                    )
                    Column(
                        modifier = Modifier
                            .offset(x = signX, y = boardTop)
                            .graphicsLayer { rotationZ = -4f }
                            .width(if (transitKm > 0.0) 128.dp else 100.dp)
                            .background(signWood, SignShape)
                            .border(1.5.dp, PhotoInk, SignShape)
                            .padding(start = 8.dp, end = 18.dp, top = 3.dp, bottom = 4.dp),
                    ) {
                        Text(
                            text = "Gesamt",
                            color = PhotoInk.copy(alpha = 0.75f),
                            fontSize = 10.sp,
                            lineHeight = 11.sp,
                            maxLines = 1,
                        )
                        Text(
                            text = "${String.format(Locale.GERMANY, "%,.0f", totalKm)} km",
                            style = TimelineTitleSmall,
                            color = ink,
                            maxLines = 1,
                        )
                        if (transitKm > 0.0) {
                            Text(
                                text = "+ ${String.format(Locale.GERMANY, "%,.0f", transitKm)} km Transit",
                                color = PhotoInk.copy(alpha = 0.75f),
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // Die Linie selbst ist klickbar, bevor Pins und Karten darüber
                // liegen. Ein Tap nahe der Spline öffnet denselben Dialog wie
                // ein Tap auf die Linie der Karte. Die Klickfläche ist nur ein
                // schmaler Streifen um die Linie: Eine Fläche über die ganze
                // Höhe würde Taps auf die Eintragsrahmen (Papierfläche)
                // verschlucken, weil in Compose nur die oberste Fläche den Tap
                // bekommt.
                val lineBandDp = 18.dp
                Box(
                    modifier = Modifier
                        .offset(y = with(density) { baseY.toDp() } - lineBandDp)
                        .width(contentWidth)
                        .height(lineBandDp * 2)
                        .pointerInput(segmentHits) {
                            val lineBand = with(density) { lineBandDp.toPx() }
                            detectTapGestures(
                                onLongPress = { createPinAt(it.x) },
                            ) { offset ->
                                val hit = segmentHits.firstOrNull { segment ->
                                    offset.x >= segment.left && offset.x <= segment.right
                                } ?: segmentHits.minByOrNull { segment ->
                                    abs(offset.x - segment.center)
                                } ?: return@detectTapGestures
                                val tolerance = maxOf(
                                    with(density) { 24.dp.toPx() },
                                    (hit.right - hit.left) / 2f,
                                )
                                if (abs(offset.x - hit.center) <= tolerance + lineBand) {
                                    onSegmentClick(hit.fromStopId, hit.toStopId)
                                }
                            }
                        },
                )

                points.forEachIndexed { index, point ->
                    // Was gerade gezogen wird, bleibt aufgebaut, sonst bricht das Ziehen ab.
                    val held = point.key == draggingKey ||
                        (point.entryId != null && point.entryId == draggingPhotoEntryId)
                    if (!held && !shown(point.x - point.slot / 2f, point.x + point.slot / 2f)) {
                        return@forEachIndexed
                    }
                    key(point.key) {
                    val item = point.item
                    // Dieselbe Welle wie die gezeichnete Linie (12 dp, nicht 12 px),
                    // damit Pins und Karten genau auf der Linie sitzen.
                    val lineY = with(density) { pointY(index).toDp() }
                    val cardY = cardTopDp
                    val highlighted = point.key == centerKey
                    val dragOffset = remember(point.key) { mutableStateOf(Offset.Zero) }
                    val livePoint = rememberUpdatedState(point)
                    val cardWidth = with(density) { point.slot.toDp() }
                    val halfCardPx = point.slot / 2f
                    // Nur minimal vergrößern, sonst schiebt die Karte in den
                    // Rahmen des Nachbarn.
                    val cardScale = if (highlighted) 1.03f else 1f
                    // Der Pin bleibt auch über der vergrößerten Karte mittig
                    // über seinem Bild.
                    val pinX = point.x + (point.hangX - point.x) * cardScale

                    // Genau ein Pin je Ereignis: Eintrag, einzelner Pin oder das
                    // erste Foto, das an einem Pin hängt.
                    point.pin?.let { pin ->
                        Icon(
                            painter = painterResource(
                                when {
                                    pin.stopId in parkingIds -> R.drawable.ic_parking_marker
                                    // Umstieg im Transit, wie auf der Karte.
                                    pin.transitId != null -> R.drawable.ic_transfer_marker
                                    else -> R.drawable.ic_stop_marker
                                },
                            ),
                            contentDescription = pin.title.ifBlank { null }
                                ?.let { "Pin: $it" } ?: "Pin",
                            tint = Color.Unspecified,
                            modifier = Modifier
                                .offset(
                                    x = with(density) { (pinX - 17.dp.toPx()).toDp() },
                                    // Der Ring eines Umstiegs sitzt mitten auf der Linie.
                                    y = lineY - if (pin.transitId != null) 26.dp else 32.dp,
                                )
                                .size(34.dp)
                                .clickable {
                                    pin.stopId?.let(onPinClick)
                                }
                                .scale(if (highlighted) 1.15f else 1f),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .offset(
                                x = with(density) {
                                    (point.x - halfCardPx).toDp() +
                                        dragOffset.value.x.toDp()
                                },
                                y = cardY + with(density) { dragOffset.value.y.toDp() },
                            )
                            .width(cardWidth)
                            // Von der Linie aus vergrößern: Dort hängt das Bild fest.
                            .graphicsLayer {
                                scaleX = cardScale
                                scaleY = cardScale
                                transformOrigin = hangingOrigin(cardY - lineY)
                            }
                            .zIndex(
                                if (dragOffset.value != Offset.Zero ||
                                    (point.entryId != null && point.entryId == draggingPhotoEntryId)
                                ) 10f else 0f,
                            )
                            .pointerInput(point.key) {
                                var dragX = 0f
                                var dragY = 0f
                                var grabX = 0f
                                var grabY = 0f
                                var edgeJob: kotlinx.coroutines.Job? = null
                                var blockedByPhoto = false
                                var startScroll = 0
                                // Immer die aktuelle Lage lesen: Die Geste läuft
                                // länger als eine Anordnung gilt.
                                fun me(): TimelinePoint = livePoint.value
                                fun cardLeftX(): Float = me().x - me().slot / 2f
                                /** Fingerposition in zl-Koordinaten. */
                                fun fingerX(): Float = cardLeftX() + grabX + dragX +
                                    (scrollState.value - startScroll)
                                // Ziel ist der Eintrag, über dessen Rahmen der Finger
                                // gerade ist – nie der eigene.
                                fun targetEntry(): String? {
                                    val x = fingerX()
                                    return liveFrames.value.entries.firstOrNull { entry ->
                                        entry.key != me().entryId &&
                                            x >= entry.value.left - 16f &&
                                            x <= entry.value.right + 16f
                                    }?.key
                                }

                                detectDragGesturesAfterLongPress(
                                    onDragStart = { start ->
                                        // Ein Ticket lässt sich nicht verschieben.
                                        if (photoDragActive || photoPressed || me().kind == 6) {
                                            blockedByPhoto = true
                                            return@detectDragGesturesAfterLongPress
                                        }
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dragX = 0f
                                        dragY = 0f
                                        grabX = start.x
                                        grabY = start.y
                                        startScroll = scrollState.value
                                        dragOffset.value = Offset.Zero
                                        draggingKey = me().key
                                    },
                                    onDrag = { change, amount ->
                                        if (blockedByPhoto) {
                                            return@detectDragGesturesAfterLongPress
                                        }
                                        change.consume()
                                        dragX += amount.x
                                        dragY += amount.y
                                        // Scrollen während des Ziehens mitnehmen,
                                        // sonst bleibt die Karte unter dem Finger zurück.
                                        val scrollDelta = scrollState.value - startScroll
                                        dragOffset.value = Offset(
                                            dragX + scrollDelta, dragY,
                                        )
                                        // Am Bildschirmrand scrollt die Zeitleiste mit.
                                        val rootX = timelineBounds.left +
                                            fingerX() - scrollState.value
                                        val edge = with(density) { 56.dp.toPx() }
                                        val edgeDelta = when {
                                            rootX < timelineBounds.left + edge -> -24f
                                            rootX > timelineBounds.right - edge -> 24f
                                            else -> 0f
                                        }
                                        if (edgeDelta != 0f) {
                                            edgeJob?.cancel()
                                            edgeJob = scrollScope.launch {
                                                scrollState.scrollTo(
                                                    scrollState.value + edgeDelta.roundToInt(),
                                                )
                                            }
                                        }
                                        // Nur Fotos und Pins können in einen Eintrag.
                                        dragTargetEntryId = if (me().kind == 2) null else targetEntry()
                                    },
                                    onDragEnd = {
                                        edgeJob?.cancel()
                                        draggingKey = null
                                        if (blockedByPhoto) {
                                            blockedByPhoto = false
                                            return@detectDragGesturesAfterLongPress
                                        }
                                        val current = me()
                                        val target = if (current.kind == 2) null else targetEntry()
                                        dragOffset.value = Offset.Zero
                                        dragTargetEntryId = null
                                        val source = when {
                                            current.kind == 3 ->
                                                current.photoId?.let { "photo-$it" }
                                            current.kind == 1 ->
                                                current.item?.stopId?.let { "stop-$it" }
                                            else -> null
                                        }
                                        val stillPx = with(density) { 12.dp.toPx() }
                                        val heldStill = abs(dragX) < stillPx && abs(dragY) < stillPx
                                        val draggedEntryId = current.item?.entryId
                                        if (current.kind == 2 && draggedEntryId != null && !heldStill) {
                                            // Eintrag auf die Karte ziehen: Fingerposition
                                            // auf dem Bildschirm.
                                            val screenX = timelineBounds.left +
                                                fingerX() - scrollState.value
                                            val screenY = timelineBounds.top +
                                                with(density) { cardY.toPx() } + grabY + dragY
                                            onDropEntry(draggedEntryId, screenX, screenY)
                                        }
                                        // Lang gedrückt, aber kaum bewegt: kein
                                        // Drag & Drop, sondern neuer tbe mit dem Foto.
                                        // Foto ohne Ziel-Eintrag losgelassen: liegt der
                                        // Finger über der Karte, bekommt es dort seinen Ort.
                                        val droppedPhotoId = current.photoId
                                        val droppedOnMap = current.kind == 3 && !heldStill &&
                                            target == null && droppedPhotoId != null &&
                                            onDropPhoto(
                                                droppedPhotoId,
                                                timelineBounds.left + fingerX() - scrollState.value,
                                                timelineBounds.top +
                                                    with(density) { cardY.toPx() } + grabY + dragY,
                                            )
                                        if (current.kind == 3 && heldStill) {
                                            current.photoId?.let(onPhotoLongPress)
                                        } else if (source != null && !heldStill && !droppedOnMap) {
                                            onDropElement(source, target)
                                        }
                                    },
                                    onDragCancel = {
                                        edgeJob?.cancel()
                                        draggingKey = null
                                        blockedByPhoto = false
                                        dragOffset.value = Offset.Zero
                                        dragTargetEntryId = null
                                    },
                                )
                            }
                            // Kein Auf-/Zuklappen mehr: Foto öffnet Detail, Pin öffnet Element.
                            .then(
                                when (point.kind) {
                                    3 -> Modifier.clickable {
                                        point.photoId?.let(onPhotoClick)
                                    }
                                    1 -> Modifier.clickable {
                                        point.item?.let(onItemClick)
                                    }
                                    else -> Modifier
                                },
                            ),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        when (point.kind) {
                            // Der Tag steht als "Tag 1", "Tag 2" … oben links im Rahmen.
                            0 -> {}

                            3, 4 -> {
                                val bitmap = point.photoId?.let(photoBitmap)
                                val imageWidth = point.photoWidthsPx.firstOrNull()
                                    ?.let { with(density) { it.toDp() } } ?: 100.dp
                                val sideways = bitmap != null &&
                                    PolaroidFormat.isSideways(bitmap.width, bitmap.height)
                                val captionSize = with(density) { photoCaptionHeightPx.toDp() }
                                val imageHeight = with(density) {
                                    if (sideways) {
                                        photoHeightPx.toDp() - 8.dp
                                    } else {
                                        (photoHeightPx - photoCaptionHeightPx).toDp()
                                    }
                                }
                                // Mitte: Tintenrand. Kein roter Rand mehr (Markus, 2026-12-22).
                                val marked = highlighted
                                PolaroidCard(
                                    sideways = sideways,
                                    captionSize = captionSize,
                                    modifier = Modifier
                                        // Hängt mittig an der Linie und pendelt um
                                        // diesen Punkt, wie auf der Karte.
                                        .graphicsLayer {
                                            rotationZ = if (point.photoId == centerPhotoId) -2f else -4f
                                            transformOrigin = hangingOrigin(cardY - lineY)
                                        }
                                        // Bis in die Mitte des oberen weißen Rands.
                                        .hangingThread(cardY - lineY, into = 2.dp, dot = point.pin == null)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(PhotoPaper)
                                        .border(
                                            if (marked) 2.dp else 1.dp,
                                            if (highlighted) ink else PhotoFrame,
                                            RoundedCornerShape(4.dp),
                                        ),
                                    border = 4.dp,
                                    image = {
                                        Box(
                                            modifier = Modifier
                                                .width(imageWidth)
                                                .height(imageHeight)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(PhotoEmpty),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (bitmap != null) {
                                                Image(
                                                    bitmap = bitmap,
                                                    contentDescription = "Foto",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                            // Loses Foto ohne Ort: kleines Etikett „Ort?“.
                                            if (point.kind == 3 && point.item?.hasLocation == false) {
                                                Text(
                                                    text = "Ort?",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(3.dp)
                                                        .background(
                                                            Color(0xCC9E2B25),
                                                            RoundedCornerShape(3.dp),
                                                        )
                                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                                )
                                            }
                                        }
                                    },
                                    caption = {
                                        // Polaroid-Unterkante immer zeigen – auch ohne
                                        // Bildtitel (z. B. frisch geteilte Fotos).
                                        if (point.label.isNotBlank()) {
                                            Text(
                                                text = point.label,
                                                color = PhotoInk,
                                                style = TimelinePhotoCaption,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    },
                                )
                            }

                            // Pin ohne Eintrag: keine Karte, nur der Pin auf der Linie.
                            1 -> {}

                            6 -> item?.let { ticket ->
                                TransitTicket(
                                    item = ticket,
                                    open = points.any {
                                        it.kind != 6 && it.item?.transitId == ticket.transitId
                                    },
                                    onClick = {
                                        toggledKey = ticket.id
                                        onTransitClick(ticket)
                                    },
                                    modifier = Modifier
                                        .width(TransitTicketWidth)
                                        .hangingThread(cardY - lineY, into = 0.dp, dot = true),
                                )
                            }

                            5 -> Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(cardWidth)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(paper)
                                    .border(
                                        if (highlighted) 2.dp else 1.dp,
                                        if (highlighted) accent else NoteFrame,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 5.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    PlacePinIcon(
                                        tint = ink,
                                        size = with(density) {
                                            MaterialTheme.typography.bodySmall.fontSize.toDp()
                                        },
                                    )
                                    if (point.label.isNotBlank()) {
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = point.label,
                                            color = ink,
                                            style = TimelineTitleSmall,
                                            maxLines = 2,
                                        )
                                    }
                                }
                            }

                            else -> {
                                // Immer offen: Titel, Text und Fotos rechts daneben.
                                val entryId = item?.entryId
                                val entryPhotos = entryId?.let { photosByEntry[it] }.orEmpty()
                                val body = entryId?.let { entryBodies[it] }.orEmpty()
                                // Genau die gemessenen Breiten verwenden, die auch
                                // für Slot und Rahmen berechnet wurden.
                                val photoWidths = entryPhotos.indices.map { index ->
                                    point.photoWidthsPx.getOrNull(index)
                                        ?: with(density) { 96.dp.toPx() }
                                }
                                Row(
                                    modifier = Modifier
                                        // Genau der gemessene Inhalt, mittig in der Karte:
                                        // links und rechts gleich viel Papier.
                                        .width(with(density) { point.cardContentPx.toDp() })
                                        .background(notebookPaper, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .clickable { item?.let(onItemClick) },
                                ) {
                                    // Text links, Fotos rechts – Breite kommt aus dem Inhalt.
                                    if (point.textWidthPx > 0f) {
                                        Column(
                                            modifier = Modifier
                                                .width(with(density) { point.textWidthPx.toDp() }),
                                        ) {
                                            if (point.label.isNotBlank()) {
                                                Text(
                                                    text = point.label,
                                                    color = ink,
                                                    style = TimelineTitle,
                                                    maxLines = 2,
                                                )
                                            }
                                            if (body.isNotBlank()) {
                                                Spacer(Modifier.height(3.dp))
                                                Text(
                                                    text = body,
                                                    color = ink,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 3,
                                                )
                                            }
                                        }
                                    }
                                    if (entryPhotos.isNotEmpty()) {
                                        if (point.textWidthPx > 0f) Spacer(Modifier.width(8.dp))
                                        // Derselbe Abstand wie bei der Breitenberechnung,
                                        // sonst ragt der Streifen über den Rahmen hinaus.
                                        val stripWidth = point.photoWidthsPx.sum() +
                                            (point.photoWidthsPx.size - 1).coerceAtLeast(0) *
                                                with(density) { 8.dp.toPx() }
                                        Row(
                                            modifier = Modifier
                                                .width(with(density) { stripWidth.toDp() }),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            entryPhotos.forEachIndexed { index, photoId ->
                                                val bitmap = photoBitmap(photoId)
                                                val widthPx = photoWidths[index]
                                                // Oberkante des Bildes: Karte plus 4 dp Rand.
                                                val threadLength = cardY + 4.dp - with(density) {
                                                    lineYAt(point.photoXs.getOrElse(index) { point.x }).toDp()
                                                }
                                                var photoDragOffset by remember(photoId) {
                                                    mutableStateOf(Offset.Zero)
                                                }
                                                var photoRootX by remember(photoId) {
                                                    mutableStateOf(point.x)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .width(with(density) { widthPx.toDp() })
                                                        .height(with(density) { photoHeightPx.toDp() })
                                                        .offset(
                                                            x = with(density) {
                                                                photoDragOffset.x.toDp()
                                                            },
                                                            y = with(density) {
                                                                photoDragOffset.y.toDp()
                                                            },
                                                        )
                                                        // Das gezogene Foto liegt über seinen Nachbarn.
                                                        .zIndex(if (photoDragOffset != Offset.Zero) 1f else 0f)
                                                        .onGloballyPositioned { coordinates ->
                                                            if (!photoPressed && !photoDragActive) {
                                                                // Linke Kante; plus Griffpunkt = Finger.
                                                                photoRootX = coordinates
                                                                    .boundsInRoot().left
                                                            }
                                                        }
                                                        .pointerInput(photoId) {
                                                            detectTapGestures(onPress = {
                                                                photoPressed = true
                                                                tryAwaitRelease()
                                                                photoPressed = false
                                                            })
                                                        }
                                                        .pointerInput(photoId) {
                                                            var dragX = 0f
                                                            var dragY = 0f
                                                            var startRootX = photoRootX
                                                            var startScroll = scrollState.value
                                                            var edgeJob: kotlinx.coroutines.Job? = null
                                                            fun targetEntry(x: Float): String? =
                                                                liveFrames.value.entries.firstOrNull { entry ->
                                                                    entry.key != entryId &&
                                                                        x >= entry.value.left - 16f &&
                                                                        x <= entry.value.right + 16f
                                                                }?.key

                                                            detectDragGesturesAfterLongPress(
                                                                onDragStart = { start ->
                                                                    haptic.performHapticFeedback(
                                                                        HapticFeedbackType.LongPress,
                                                                    )
                                                                    photoDragActive = true
                                                                    draggingPhotoEntryId = entryId
                                                                    dragX = 0f
                                                                    dragY = 0f
                                                                    startRootX = photoRootX + start.x
                                                                    startScroll = scrollState.value
                                                                    photoDragOffset = Offset.Zero
                                                                    dragTargetEntryId = null
                                                                },
                                                                onDrag = { change, amount ->
                                                                    change.consume()
                                                                    dragX += amount.x
                                                                    dragY += amount.y
                                                                    val scrollDelta =
                                                                        scrollState.value - startScroll
                                                                    photoDragOffset =
                                                                        Offset(dragX + scrollDelta, dragY)
                                                                    val rootX = startRootX + dragX
                                                                    val edge = with(density) {
                                                                        56.dp.toPx()
                                                                    }
                                                                    val edgeDelta = when {
                                                                        rootX < timelineBounds.left +
                                                                            edge -> -24f
                                                                        rootX > timelineBounds.right -
                                                                            edge -> 24f
                                                                        else -> 0f
                                                                    }
                                                                    if (edgeDelta != 0f) {
                                                                        edgeJob?.cancel()
                                                                        edgeJob = scrollScope.launch {
                                                                            scrollState.scrollTo(
                                                                                scrollState.value +
                                                                                    edgeDelta.roundToInt(),
                                                                            )
                                                                        }
                                                                    }
                                                                    val contentX = rootX -
                                                                        timelineBounds.left +
                                                                        scrollState.value
                                                                    dragTargetEntryId =
                                                                        targetEntry(contentX)
                                                                },
                                                                onDragEnd = {
                                                                    edgeJob?.cancel()
                                                                    photoDragActive = false
                                                                    draggingPhotoEntryId = null
                                                                    photoDragOffset = Offset.Zero
                                                                    val contentX = startRootX + dragX -
                                                                        timelineBounds.left +
                                                                        scrollState.value
                                                                    val target = targetEntry(contentX)
                                                                    dragTargetEntryId = null
                                                                    val stillPx = with(density) { 12.dp.toPx() }
                                                                    if (abs(dragX) < stillPx && abs(dragY) < stillPx) {
                                                                        // Lang gedrückt, nicht gezogen: Auswahl
                                                                        // „Neuer Eintrag“ mit diesem Foto.
                                                                        onPhotoLongPress(photoId)
                                                                    } else if (target != null) {
                                                                        onDropElement(
                                                                            "photo-$photoId",
                                                                            target,
                                                                        )
                                                                    }
                                                                },
                                                                onDragCancel = {
                                                                    edgeJob?.cancel()
                                                                    photoDragActive = false
                                                                    draggingPhotoEntryId = null
                                                                    photoDragOffset = Offset.Zero
                                                                    dragTargetEntryId = null
                                                                },
                                                            )
                                                        }
                                                        // Über dem ersten Bild steckt der Pin.
                                                        .hangingThread(
                                                            threadLength, into = 1.dp, dot = index > 0,
                                                        )
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(PhotoPaper)
                                                        .border(
                                                            1.dp,
                                                            PhotoFrame,
                                                            RoundedCornerShape(4.dp),
                                                        )
                                                        .clickable { onPhotoClick(photoId) },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    if (bitmap != null) {
                                                        Image(
                                                            bitmap = bitmap,
                                                            contentDescription = null,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    val pinCount = entryId?.let { pinCounts[it] } ?: 0
                                    if (entryId != null && pinCount > 0) {
                                        // Rechtsbündig, damit Text und Bilder stehen bleiben.
                                        Spacer(Modifier.weight(1f))
                                        EntryPinToggle(
                                            open = entryId in openPinEntries,
                                            count = pinCount,
                                            onToggle = {
                                                toggledKey = point.key
                                                onTogglePins(entryId)
                                            },
                                            modifier = Modifier
                                                .width(PinToggleWidth)
                                                .height(with(density) { photoHeightPx.toDp() }),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }

                // Das eine Verkehrsmittel-Symbol: steht fest in der Mitte des
                // Bildschirms, während die Reise darunter durchläuft.
                if (points.isNotEmpty() && stops.size > 1) {
                    fun centerX(): Float = (scrollState.value + viewportPx / 2f)
                        // Kurze Reisen füllen den Bildschirm nicht: auf der Linie bleiben.
                        .coerceIn(lineStartX, maxOf(lineStartX, lineEndX))
                    // An einem Pin gilt schon der Abschnitt, der dort losgeht.
                    val reachPx = with(density) { 8.dp.toPx() }
                    val centerLeg by remember(stops, stopXs, viewportPx, lineStartX, lineEndX) {
                        derivedStateOf {
                            stopXs.indexOfLast { it <= centerX() + reachPx }
                                .coerceIn(0, stops.size - 2)
                        }
                    }
                    val leg = centerLeg.coerceIn(0, stops.size - 2)
                    val pinXs = remember(points) {
                        points.filter { it.pin != null }.map { it.hangX }
                    }
                    val halfPx = with(density) { (ModeStampSize.CIRCLE / 2f).dp.toPx() }
                    val duckPx = with(density) { STAMP_DUCK_DP.dp.toPx() }
                    segmentModes[segmentKey(stops[leg].id, stops[leg + 1].id)]?.let { mode ->
                        ModeStamp(
                            mode = mode,
                            heading = 0f,
                            // Lage erst beim Anordnen lesen, sonst baut sich die
                            // zl beim Wischen in jedem Bild neu auf.
                            modifier = Modifier
                                .zIndex(5f)
                                .offset {
                                    val x = centerX()
                                    // Unter einem Pin taucht das Symbol weich ab,
                                    // damit es ihn nicht verdeckt.
                                    val gap = pinXs.nearestTo(x) { it }?.let { abs(it - x) }
                                        ?: Float.MAX_VALUE
                                    val near = (1f - gap / (2f * halfPx)).coerceIn(0f, 1f)
                                    val duck = near * near * (3f - 2f * near) * duckPx
                                    IntOffset(
                                        (x - halfPx).roundToInt(),
                                        (lineYAt(x) + duck - halfPx).roundToInt(),
                                    )
                                },
                        )
                    }
                }
            }
        }
    }
}
