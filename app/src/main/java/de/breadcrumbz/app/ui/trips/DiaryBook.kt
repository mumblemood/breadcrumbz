package de.breadcrumbz.app.ui.trips

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.state.TripMapViewModel
import de.breadcrumbz.app.ui.map.PlacePinIcon
import de.breadcrumbz.app.ui.map.PolaroidFormat
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.HandFont
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.PolaroidWhite
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------------------------------------------------------------------------
// Das Tagebuch: aufgeschlagenes Lederbuch mit linierter Seite. Die Seite folgt
// beim Blättern dem Finger und biegt sich dabei um (Eselsohr-Faltung).
// Feste Farben – unabhängig vom hellen oder dunklen Systemthema.
// ---------------------------------------------------------------------------

private val bookPaper = Color(0xFFF6EEDB)
private val bookPaperBack = Color(0xFFEDE2C8)
private val bookLeftPage = Color(0xFFEDE3CC)
private val bookPageEdge = Color(0xFFD9C9A8)
private val bookRule = Color(0xFFDCCDB0)
private val bookInk = Color(0xFF3A2A1E)
private val bookBrown = Color(0xFF6E5642)
private val bookLeather = Color(0xFF5B3F2C)
private val bookLeatherDark = Color(0xFF3B281B)
private val bookLeatherLight = Color(0xFF75543C)
private val bookGreen = Color(0xFF2F5E49)
private val bookGreenDark = Color(0xFF1F4433)
private val bookGreenLight = Color(0xFF3F7560)
private val bookThread = Color(0xFFCDBB98)

/** Breite der linken Buchseite, die neben dem Falz hervorschaut. */
private val LEFT_PAGE = 30.dp
/** Rand zwischen Seite und Ledereinband rechts und unten. */
private val PAGE_END = 18.dp
private val PAGE_BOTTOM = 16.dp
private val PAGE_TOP = 6.dp

private fun diaryDate(time: Long): String =
    SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY).format(Date(time))

/** Richtung, in die gerade geblättert wird. */
private enum class FlipMode { Forward, Backward }

/** Ein Blättervorgang gehört immer zu der Seite, auf der er begann. */
private data class Flip(val baseId: String, val mode: FlipMode)

/**
 * Das ganze Buch. Nach links wischen blättert vor: die Seite hebt sich unter
 * dem Finger und gibt den nächsten Eintrag frei. Nach rechts wischen holt die
 * vorige Seite von links zurück über die aktuelle.
 */
@Composable
internal fun DiaryBook(
    entryId: String,
    orderedEntries: List<Entry>,
    stops: List<Stop>,
    photos: List<Photo>,
    photoBitmap: (String) -> ImageBitmap?,
    viewModel: TripMapViewModel,
    readOnly: Boolean,
    onOpenElement: (String) -> Unit,
    onAddPhotos: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val index = orderedEntries.indexOfFirst { it.id == entryId }
    val entry = orderedEntries.getOrNull(index)
    val next = if (index >= 0) orderedEntries.getOrNull(index + 1) else null
    val previous = if (index > 0) orderedEntries[index - 1] else null

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    // 0 = Seite liegt flach, 1 = Seite ist ganz nach links umgeblättert.
    var curl by remember { mutableFloatStateOf(0f) }
    // -1 … 1: wo der Finger senkrecht greift; kippt die Faltlinie.
    var tilt by remember { mutableFloatStateOf(0.5f) }
    var flip by remember { mutableStateOf<Flip?>(null) }
    var animating by remember { mutableStateOf(false) }

    val currentId by rememberUpdatedState(entryId)
    val nextId by rememberUpdatedState(next?.id)
    val previousId by rememberUpdatedState(previous?.id)

    // Ein Blättern, das zu einer anderen Seite gehört, ist vorbei.
    val activeFlip = flip?.takeIf { it.baseId == entryId }

    // Welche Seite liegt oben (und biegt sich), welche darunter?
    val overEntry: Entry?
    val underEntry: Entry?
    val showUnder: Boolean
    when (activeFlip?.mode) {
        FlipMode.Forward -> {
            overEntry = entry
            underEntry = next
            showUnder = true
        }
        FlipMode.Backward -> {
            overEntry = previous
            underEntry = entry
            showUnder = true
        }
        null -> {
            overEntry = entry
            underEntry = null
            showUnder = false
        }
    }

    Box(
        modifier = modifier
            .drawBehind { drawBookCover() }
            .drawWithContent {
                drawContent()
                drawTopRibbon()
            }
            // Tippen aufs Buch schließt es nicht (nur daneben).
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var drag = 0f
                var mode: FlipMode? = null
                // Ohne Nachbarseite nur ein kleines Anheben, das zurückfedert.
                var hasTarget = false
                val pageWidth = { (size.width - (LEFT_PAGE + PAGE_END).toPx()).coerceAtLeast(1f) }
                val pageHeight = { (size.height - (PAGE_TOP + PAGE_BOTTOM).toPx()).coerceAtLeast(1f) }
                // So weit wandert der Finger für eine ganze Seite.
                val swipe = { pageWidth() * 1.25f }

                fun settle(velocity: Float) {
                    val m = mode ?: return
                    val base = currentId
                    val target = when (m) {
                        FlipMode.Forward -> nextId
                        FlipMode.Backward -> previousId
                    }
                    val complete = target != null && hasTarget && when (m) {
                        FlipMode.Forward -> (curl > 0.22f || velocity < -900f) && velocity < 700f
                        FlipMode.Backward -> (curl < 0.78f || velocity > 900f) && velocity > -700f
                    }
                    val end = when (m) {
                        FlipMode.Forward -> if (complete) 1f else 0f
                        FlipMode.Backward -> if (complete) 0f else 1f
                    }
                    animating = true
                    scope.launch {
                        val distance = abs(end - curl)
                        animate(
                            initialValue = curl,
                            targetValue = end,
                            animationSpec = if (complete) {
                                tween((180 + 320 * distance).roundToInt(), easing = FastOutSlowInEasing)
                            } else {
                                spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                            },
                        ) { value, _ -> curl = value }
                        if (complete && target != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenElement("entry-$target")
                        }
                        if (flip?.baseId == base) flip = null
                        curl = 0f
                        animating = false
                    }
                    mode = null
                }

                detectHorizontalDragGestures(
                    onDragStart = { _ ->
                        drag = 0f
                        mode = null
                        tracker.resetTracking()
                    },
                    onDragEnd = { settle(tracker.calculateVelocity().x) },
                    onDragCancel = { settle(0f) },
                ) { change, amount ->
                    if (animating) return@detectHorizontalDragGestures
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    drag += amount
                    if (mode == null) {
                        // Die erste Bewegung entscheidet die Richtung.
                        val forward = drag < 0f
                        mode = if (forward) FlipMode.Forward else FlipMode.Backward
                        hasTarget = if (forward) nextId != null else previousId != null
                        if (!hasTarget && !forward) {
                            // Vor der ersten Seite gibt es nichts zurückzuholen.
                            mode = null
                            drag = 0f
                            return@detectHorizontalDragGestures
                        }
                        flip = Flip(currentId, mode!!)
                    }
                    val y = change.position.y - PAGE_TOP.toPx()
                    tilt = ((y / pageHeight()) * 2f - 1f).coerceIn(-1f, 1f)
                    val raw = when (mode!!) {
                        FlipMode.Forward -> -drag / swipe()
                        FlipMode.Backward -> 1f - drag / swipe()
                    }
                    curl = if (hasTarget) {
                        raw.coerceIn(0f, 1f)
                    } else {
                        // Letzte Seite: nur leicht anheben, mit Widerstand.
                        (0.07f * (1f - 1f / (1f + raw.coerceAtLeast(0f) * 4f)))
                    }
                }
            }
            .padding(start = LEFT_PAGE, end = PAGE_END, bottom = PAGE_BOTTOM, top = PAGE_TOP),
    ) {
        // Untere Seite zuerst, die blätternde darüber. Mit key wandert die
        // Seite samt Zustand zwischen „unten“ und „oben“, ohne neu zu entstehen.
        val pages = buildList {
            if (showUnder) add(underEntry to false)
            add(overEntry to true)
        }
        pages.forEach { (pageEntry, isOver) ->
            key(pageEntry?.id ?: "leer-${if (isOver) "oben" else "unten"}") {
                DiaryPage(
                    entry = pageEntry,
                    stops = stops,
                    photos = photos,
                    photoBitmap = photoBitmap,
                    viewModel = viewModel,
                    readOnly = readOnly,
                    interactive = isOver && activeFlip == null,
                    onOpenElement = onOpenElement,
                    onAddPhotos = onAddPhotos,
                    onClose = onClose,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (isOver && activeFlip != null) {
                                Modifier.pageCurl(progress = { curl }, tilt = { tilt })
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Einband, linke Seite, Seitenschnitt und Lesebändchen
// ---------------------------------------------------------------------------

private fun DrawScope.drawBookCover() {
    val left = LEFT_PAGE.toPx()
    val pageRight = size.width - PAGE_END.toPx()
    val pageTop = PAGE_TOP.toPx()
    val pageBottom = size.height - PAGE_BOTTOM.toPx()

    // Unteres Ende des Lesebändchens schaut unten aus dem Buch heraus.
    drawRibbon(
        x = left + 64.dp.toPx(),
        top = pageBottom - 10.dp.toPx(),
        bottom = size.height + 16.dp.toPx(),
    )

    // Ledereinband: reicht links über den Bildschirmrand hinaus.
    val coverTopLeft = Offset(-12.dp.toPx(), 0f)
    val coverSize = Size(size.width - 4.dp.toPx() + 12.dp.toPx(), size.height - 2.dp.toPx())
    val corner = CornerRadius(11.dp.toPx())
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = coverTopLeft + Offset(0f, 3.dp.toPx()),
        size = coverSize,
        cornerRadius = corner,
    )
    drawRoundRect(
        brush = Brush.linearGradient(
            colors = listOf(bookLeatherLight, bookLeather, bookLeatherDark),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
        ),
        topLeft = coverTopLeft,
        size = coverSize,
        cornerRadius = corner,
    )
    // Feine Ziernaht rundum im Leder.
    val seamInset = 5.dp.toPx()
    drawRoundRect(
        color = Color(0xFFB79A78).copy(alpha = 0.45f),
        topLeft = coverTopLeft + Offset(seamInset, seamInset),
        size = Size(coverSize.width - 2 * seamInset, coverSize.height - 2 * seamInset),
        cornerRadius = CornerRadius(8.dp.toPx()),
        style = Stroke(
            width = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())),
        ),
    )

    // Seitenschnitt rechts und unten: drei Blätter unter der Seite.
    for (layer in 3 downTo 1) {
        val dx = layer * 2.6.dp.toPx()
        val dy = layer * 2.2.dp.toPx()
        val topLeft = Offset(left, pageTop + layer * 0.8.dp.toPx())
        val pageSize = Size(pageRight - left + dx, pageBottom - pageTop + dy - layer * 0.8.dp.toPx())
        drawRoundRect(
            color = if (layer % 2 == 0) bookLeftPage else bookPageEdge,
            topLeft = topLeft,
            size = pageSize,
            cornerRadius = CornerRadius(7.dp.toPx()),
        )
        drawRoundRect(
            color = bookInk.copy(alpha = 0.16f),
            topLeft = topLeft,
            size = pageSize,
            cornerRadius = CornerRadius(7.dp.toPx()),
            style = Stroke(width = 0.8.dp.toPx()),
        )
    }

    // Linke Seite: schmaler Streifen, zum Falz hin dunkler.
    val leftStart = 6.dp.toPx()
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(bookLeftPage, bookLeftPage, Color(0xFFD8C8A8)),
            startX = leftStart,
            endX = left,
        ),
        topLeft = Offset(leftStart, pageTop),
        size = Size(left - leftStart, pageBottom - pageTop),
    )
    // Blattkanten der linken Seite.
    for (i in 0..2) {
        val x = leftStart + i * 1.6.dp.toPx()
        drawLine(
            color = bookInk.copy(alpha = 0.10f),
            start = Offset(x, pageTop),
            end = Offset(x, pageBottom),
            strokeWidth = 0.8.dp.toPx(),
        )
    }
    // Fadenheftung im Falz.
    val threadX = left - 4.dp.toPx()
    var y = pageTop + 22.dp.toPx()
    while (y < pageBottom - 22.dp.toPx()) {
        drawLine(
            color = bookThread,
            start = Offset(threadX, y),
            end = Offset(threadX, y + 11.dp.toPx()),
            strokeWidth = 1.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = bookInk.copy(alpha = 0.18f),
            radius = 1.2.dp.toPx(),
            center = Offset(threadX, y - 1.5.dp.toPx()),
        )
        y += 48.dp.toPx()
    }
}

/** Grünes Lesebändchen oben rechts, liegt über der Seite. */
private fun DrawScope.drawTopRibbon() {
    val pageRight = size.width - PAGE_END.toPx()
    drawRibbon(
        x = pageRight - 46.dp.toPx(),
        top = -6.dp.toPx(),
        bottom = PAGE_TOP.toPx() + 78.dp.toPx(),
    )
}

/** Stoffband mit Schwalbenschwanz-Ende und feiner Naht. */
private fun DrawScope.drawRibbon(x: Float, top: Float, bottom: Float) {
    val width = 15.dp.toPx()
    val notch = 6.dp.toPx()
    val path = Path().apply {
        moveTo(x, top)
        lineTo(x + width, top)
        lineTo(x + width, bottom)
        lineTo(x + width / 2f, bottom - notch)
        lineTo(x, bottom)
        close()
    }
    translate(left = 1.5.dp.toPx(), top = 2.dp.toPx()) {
        drawPath(path, Color.Black.copy(alpha = 0.22f))
    }
    drawPath(
        path,
        Brush.horizontalGradient(
            colors = listOf(bookGreenDark, bookGreenLight, bookGreen, bookGreenDark),
            startX = x,
            endX = x + width,
        ),
    )
    val stitch = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
    listOf(x + 2.5.dp.toPx(), x + width - 2.5.dp.toPx()).forEach { sx ->
        drawLine(
            color = Color.White.copy(alpha = 0.35f),
            start = Offset(sx, top),
            end = Offset(sx, bottom - notch - 2.dp.toPx()),
            strokeWidth = 0.8.dp.toPx(),
            pathEffect = stitch,
        )
    }
}

// ---------------------------------------------------------------------------
// Die gebogene Seite
// ---------------------------------------------------------------------------

/** Schneidet ein Vieleck an einer Geraden ab und behält, wo [side] ≥ 0 ist. */
private fun clipPolygon(polygon: List<Offset>, side: (Offset) -> Float): List<Offset> {
    val out = ArrayList<Offset>(polygon.size + 2)
    for (i in polygon.indices) {
        val a = polygon[i]
        val b = polygon[(i + 1) % polygon.size]
        val sa = side(a)
        val sb = side(b)
        if (sa >= 0f) out += a
        if ((sa >= 0f) != (sb >= 0f)) {
            val t = sa / (sa - sb)
            out += a + (b - a) * t
        }
    }
    return out
}

private fun pathOf(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    close()
}

/**
 * Biegt die Seite um eine Faltlinie: Rechts der Linie hebt sich das Blatt,
 * klappt über und zeigt seine Rückseite (mit leicht durchscheinender Schrift).
 * Darunter fällt ein weicher Schatten auf die nächste Seite.
 */
private fun Modifier.pageCurl(progress: () -> Float, tilt: () -> Float): Modifier =
    drawWithContent {
        val p = progress().coerceIn(0f, 1f)
        if (p <= 0.0005f) {
            drawContent()
            return@drawWithContent
        }
        val w = size.width
        val h = size.height
        // Faltlinie: wandert von rechts nach links und kippt mit der Fingerhöhe.
        val fold = w * (1f - p)
        val lean = w * 0.16f * sin(PI.toFloat() * p) * tilt()
        val top = Offset(fold + lean, 0f)
        val bottom = Offset(fold - lean, h)
        val along = (bottom - top) / (bottom - top).getDistance()
        // Normale zeigt zur umgeschlagenen Seite (nach rechts).
        val normal = Offset(along.y, -along.x)
        fun side(point: Offset): Float = (point - top).x * normal.x + (point - top).y * normal.y
        fun reflect(point: Offset): Offset = point - normal * (2f * side(point))

        val pageRect = listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w, h), Offset(0f, h))
        // Großzügig: was über den Seitenrand ragt (Fotostapel), bleibt sichtbar.
        val wideRect = listOf(Offset(-w, -h), Offset(2f * w, -h), Offset(2f * w, 2f * h), Offset(-w, 2f * h))
        val flat = clipPolygon(wideRect) { -side(it) }
        val lifted = clipPolygon(pageRect) { side(it) }
        val back = lifted.map { reflect(it) }
        val backWidth = lifted.maxOfOrNull { side(it) } ?: 0f
        val strength = (p * 8f).coerceAtMost(1f) * ((1f - p) * 8f).coerceAtMost(1f)

        // 1) Liegender Teil der Seite, zum Knick hin leicht abgeschattet.
        val flatPath = pathOf(flat)
        clipPath(flatPath) {
            this@drawWithContent.drawContent()
            val bend = 34.dp.toPx() * (0.4f + 0.6f * strength)
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, bookInk.copy(alpha = 0.13f * strength)),
                    start = top - normal * bend,
                    end = top,
                ),
                topLeft = Offset(-w, -h),
                size = Size(3f * w, 3f * h),
            )
        }

        if (lifted.size < 3) return@drawWithContent

        // 2) Schatten des gehobenen Blatts auf der Seite darunter.
        clipPath(pathOf(lifted)) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.32f * strength), Color.Transparent),
                    start = top,
                    end = top + normal * (28.dp.toPx() + backWidth * 0.35f),
                ),
                topLeft = Offset(-w, -h),
                size = Size(3f * w, 3f * h),
            )
        }

        // 3) Rückseite des Blatts: Papier, gespiegelt durchscheinende Schrift,
        //    Glanz in der Wölbung und Schatten am Knick.
        val backPath = pathOf(back)
        // Schlagschatten der Rückseite auf die liegende Seite.
        translate(left = -normal.x * 4.dp.toPx(), top = 3.dp.toPx()) {
            drawPath(backPath, Color.Black.copy(alpha = 0.16f * strength))
        }
        clipPath(backPath) {
            drawPath(backPath, bookPaperBack)
            val mirror = Matrix().apply {
                val a = 2f * along.x * along.x - 1f
                val b = 2f * along.x * along.y
                val c = 2f * along.y * along.y - 1f
                values[Matrix.ScaleX] = a
                values[Matrix.SkewY] = b
                values[Matrix.SkewX] = b
                values[Matrix.ScaleY] = c
                values[Matrix.TranslateX] = top.x - (a * top.x + b * top.y)
                values[Matrix.TranslateY] = top.y - (b * top.x + c * top.y)
            }
            drawIntoCanvas { canvas ->
                canvas.saveLayer(
                    Rect(-w, -h, 2f * w, 2f * h),
                    Paint().apply { alpha = 0.10f },
                )
            }
            withTransform({ transform(mirror) }) {
                this@drawWithContent.drawContent()
            }
            drawIntoCanvas { it.restore() }
            drawRect(
                brush = Brush.linearGradient(
                    0f to bookInk.copy(alpha = 0.22f),
                    0.12f to bookInk.copy(alpha = 0.06f),
                    0.38f to Color.White.copy(alpha = 0.28f),
                    0.75f to Color.Transparent,
                    1f to bookInk.copy(alpha = 0.10f),
                    start = top,
                    end = top - normal * backWidth.coerceAtLeast(1f),
                ),
                topLeft = Offset(-w, -h),
                size = Size(3f * w, 3f * h),
            )
        }
        drawPath(backPath, bookInk.copy(alpha = 0.16f), style = Stroke(width = 0.8.dp.toPx()))
    }

// ---------------------------------------------------------------------------
// Eine Tagebuchseite
// ---------------------------------------------------------------------------

/**
 * Eine Seite mit Etikett, Titel in Handschrift, Zeit und Ort, liniertem Text,
 * Fotostapel mit Büroklammer und den beiden Tasten unten rechts.
 * [entry] = null zeichnet ein leeres Blatt (hinter der letzten Seite).
 */
@Composable
private fun DiaryPage(
    entry: Entry?,
    stops: List<Stop>,
    photos: List<Photo>,
    photoBitmap: (String) -> ImageBitmap?,
    viewModel: TripMapViewModel,
    readOnly: Boolean,
    interactive: Boolean,
    onOpenElement: (String) -> Unit,
    onAddPhotos: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val bodyStyle = TextStyle(
        color = bookInk,
        fontFamily = BodyFont,
        fontSize = 18.sp,
        lineHeight = 29.sp,
    )
    val bodyScroll = rememberScrollState()
    var pageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var bodyTop by remember { mutableFloatStateOf(-1f) }
    val lineHeightPx = with(density) { bodyStyle.lineHeight.toPx() }

    Box(
        modifier = modifier
            .onGloballyPositioned { pageCoords = it }
            .background(bookPaper, RoundedCornerShape(topEnd = 7.dp, bottomEnd = 7.dp))
            .drawBehind { drawRuledPaper(bodyTop, lineHeightPx, bodyScroll) },
    ) {
        if (entry != null) CompositionLocalProvider(LocalContentColor provides bookInk) {
            DiaryPageContent(
                entry = entry,
                stops = stops,
                photos = photos,
                photoBitmap = photoBitmap,
                viewModel = viewModel,
                readOnly = readOnly,
                interactive = interactive,
                bodyStyle = bodyStyle,
                bodyScroll = bodyScroll,
                onBodyPlaced = { coords ->
                    val page = pageCoords
                    if (page != null && page.isAttached && coords.isAttached) {
                        bodyTop = page.localPositionOf(coords, Offset.Zero).y
                    }
                },
                onOpenElement = onOpenElement,
                onAddPhotos = onAddPhotos,
                onClose = onClose,
            )
        }
    }
}

/** Liniertes Papier: Schatten am Falz und Linien genau unter den Textzeilen. */
private fun DrawScope.drawRuledPaper(bodyTop: Float, lineHeight: Float, scroll: ScrollState) {
    // Schatten im Falz.
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(bookInk.copy(alpha = 0.24f), bookInk.copy(alpha = 0.06f), Color.Transparent),
            startX = 0f,
            endX = 26.dp.toPx(),
        ),
        size = Size(26.dp.toPx(), size.height),
    )
    // Linien: bis knapp unter den Titel, dann bis zum unteren Rand.
    val firstText = if (bodyTop > 0f) bodyTop else 96.dp.toPx()
    val baseline = lineHeight * 0.82f
    val upper = firstText - lineHeight * 0.25f
    val shift = scroll.value % lineHeight
    var y = firstText + baseline - lineHeight - shift
    while (y < upper) y += lineHeight
    val startX = 18.dp.toPx()
    val endX = size.width - 16.dp.toPx()
    while (y < size.height - 14.dp.toPx()) {
        drawLine(
            color = bookRule,
            start = Offset(startX, y),
            end = Offset(endX, y),
            strokeWidth = 1.dp.toPx(),
        )
        y += lineHeight
    }
    // Zarte Papierkante.
    drawRoundRect(
        color = bookInk.copy(alpha = 0.14f),
        size = size,
        cornerRadius = CornerRadius(7.dp.toPx()),
        style = Stroke(width = 0.8.dp.toPx()),
    )
}

@Composable
private fun DiaryPageContent(
    entry: Entry,
    stops: List<Stop>,
    photos: List<Photo>,
    photoBitmap: (String) -> ImageBitmap?,
    viewModel: TripMapViewModel,
    readOnly: Boolean,
    interactive: Boolean,
    bodyStyle: TextStyle,
    bodyScroll: ScrollState,
    onBodyPlaced: (LayoutCoordinates) -> Unit,
    onOpenElement: (String) -> Unit,
    onAddPhotos: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val editable = interactive && !readOnly
    var titleDraft by remember(entry.id) { mutableStateOf(entry.title) }
    var bodyDraft by remember(entry.id) { mutableStateOf(entry.body) }
    // Beim Schließen oder Weiterblättern wird der Text sofort gespeichert.
    DisposableEffect(entry.id) {
        onDispose { viewModel.flushPendingTexts() }
    }
    var placePickerOpen by remember(entry.id) { mutableStateOf(false) }
    val stopTitle = entry.stopId?.let { target -> stops.firstOrNull { it.id == target }?.title }
    val timeIsAuto = entry.timeFromPhoto && entry.entryAt != null
    val placeIsAuto = entry.placeFromPhoto && entry.stopId != null
    val titleStyle = TextStyle(
        color = bookInk,
        fontFamily = HandFont,
        fontWeight = FontWeight.Medium,
        fontSize = 34.sp,
        lineHeight = 38.sp,
    )
    val metaStyle = TextStyle(
        fontFamily = BodyFont,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontStyle = FontStyle.Italic,
    )
    val metaInk = bookInk.copy(alpha = 0.72f)
    val faintInk = bookInk.copy(alpha = 0.42f)

    fun pickDateTime() {
        val start = Calendar.getInstance().apply {
            timeInMillis = entry.entryAt ?: System.currentTimeMillis()
        }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val withDate = Calendar.getInstance().apply {
                    timeInMillis = entry.entryAt ?: System.currentTimeMillis()
                    set(year, month, day)
                }
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        val chosen = Calendar.getInstance().apply {
                            timeInMillis = withDate.timeInMillis
                            set(Calendar.HOUR_OF_DAY, hour)
                            set(Calendar.MINUTE, minute)
                        }.timeInMillis
                        viewModel.setEntryTime(entry.id, chosen)
                    },
                    withDate.get(Calendar.HOUR_OF_DAY),
                    withDate.get(Calendar.MINUTE),
                    true,
                ).show()
            },
            start.get(Calendar.YEAR),
            start.get(Calendar.MONTH),
            start.get(Calendar.DAY_OF_MONTH),
        ).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 22.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
    ) {
        DiaryLabel()
        Spacer(Modifier.height(8.dp))
        // Rechts bleibt Platz für das Lesebändchen.
        BasicTextField(
            value = titleDraft,
            onValueChange = {
                titleDraft = it
                viewModel.updateEntryText(entry.id, it, bodyDraft)
            },
            readOnly = !editable,
            enabled = interactive,
            singleLine = true,
            textStyle = titleStyle,
            modifier = Modifier.fillMaxWidth().padding(end = 44.dp),
            decorationBox = { inner ->
                if (titleDraft.isEmpty()) {
                    Text("Titel", style = titleStyle.copy(color = faintInk))
                }
                inner()
            },
        )
        Spacer(Modifier.height(2.dp))
        // Uhrzeit und Ort in einer Zeile, klein und kursiv.
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clickable(enabled = editable) { pickDateTime() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_clock),
                    contentDescription = "Uhrzeit",
                    tint = metaInk,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = entry.entryAt?.let { diaryDate(it) } ?: "...",
                    color = if (entry.entryAt == null) faintInk else metaInk,
                    style = metaStyle.copy(
                        fontStyle = if (entry.entryAt == null || timeIsAuto) FontStyle.Italic else FontStyle.Normal,
                    ),
                )
            }
            Row(
                modifier = Modifier.clickable(enabled = editable) { placePickerOpen = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlacePinIcon(tint = metaInk, size = 15.dp)
                Spacer(Modifier.width(4.dp))
                Text(
                    text = stopTitle ?: "...",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (stopTitle == null) faintInk else metaInk,
                    style = metaStyle.copy(
                        fontStyle = if (stopTitle == null || placeIsAuto) FontStyle.Italic else FontStyle.Normal,
                    ),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        BasicTextField(
            value = bodyDraft,
            onValueChange = {
                bodyDraft = it
                viewModel.updateEntryText(entry.id, titleDraft, it)
            },
            readOnly = !editable,
            enabled = interactive,
            textStyle = bodyStyle,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onGloballyPositioned(onBodyPlaced)
                .verticalScroll(bodyScroll),
            decorationBox = { inner ->
                if (bodyDraft.isEmpty()) {
                    Text(
                        "Was ist heute passiert?",
                        style = bodyStyle.copy(color = faintInk, fontStyle = FontStyle.Italic),
                    )
                }
                inner()
            },
        )

        // Fotos des Eintrags als Stapel mit Büroklammer – ohne Zähler.
        val entryPhotos = photos.filter { it.entryId == entry.id }
        if (entryPhotos.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            DiaryPhotoStack(
                photos = entryPhotos,
                photoBitmap = photoBitmap,
                interactive = interactive,
                onOpen = { id -> onOpenElement("photo-$id") },
            )
        }

        if (!readOnly) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clickable(enabled = interactive) { onAddPhotos(entry.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    AddPhotoGlyph()
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clickable(enabled = interactive) {
                            viewModel.deleteEntry(entry.id)
                            onClose()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Delete,
                        contentDescription = "Eintrag löschen",
                        tint = bookBrown,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
    }

    if (placePickerOpen) {
        PaperAlertDialog(
            onDismissRequest = { placePickerOpen = false },
            title = { Text("Pin auswählen") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    stops.forEach { stop ->
                        TextButton(onClick = {
                            viewModel.assignEntryToStop(entry.id, stop.id)
                            placePickerOpen = false
                        }) {
                            Text(stop.title.ifBlank { "Pin" })
                        }
                    }
                    TextButton(onClick = {
                        viewModel.beginEntryPlacement(entry.id)
                        placePickerOpen = false
                        onClose()
                    }) {
                        Text("Neuen Pin auf der Karte setzen")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { placePickerOpen = false }) { Text("Abbrechen") }
            },
        )
    }
}

/** Grünes Stoffetikett „TAGEBUCH“ mit Naht und eingekerbtem Ende. */
@Composable
private fun DiaryLabel() {
    Box(
        modifier = Modifier
            .drawBehind {
                val notch = 7.dp.toPx()
                val shape = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width - notch, size.height / 2f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                translate(left = 1.dp.toPx(), top = 1.5.dp.toPx()) {
                    drawPath(shape, Color.Black.copy(alpha = 0.20f))
                }
                drawPath(
                    shape,
                    Brush.verticalGradient(listOf(bookGreenLight, bookGreen, bookGreenDark)),
                )
                val inset = 2.5.dp.toPx()
                val seam = Path().apply {
                    moveTo(inset, inset)
                    lineTo(size.width - inset * 1.4f, inset)
                    lineTo(size.width - notch - inset * 0.6f, size.height / 2f)
                    lineTo(size.width - inset * 1.4f, size.height - inset)
                    lineTo(inset, size.height - inset)
                    close()
                }
                drawPath(
                    seam,
                    Color(0xFFF2E8D2).copy(alpha = 0.6f),
                    style = Stroke(
                        width = 0.8.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5.dp.toPx(), 2.dp.toPx())),
                    ),
                )
            }
            .padding(start = 10.dp, end = 18.dp, top = 5.dp, bottom = 5.dp),
    ) {
        Text(
            text = "TAGEBUCH",
            color = Color(0xFFF2E8D2),
            style = TextStyle(
                fontFamily = BodyFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 1.4.sp,
            ),
        )
    }
}

/** Bildsymbol mit rundem Plus – „Foto hinzufügen“. */
@Composable
private fun AddPhotoGlyph() {
    Canvas(modifier = Modifier.size(34.dp)) {
        val u = size.width / 34f
        val frameRect = Rect(3f * u, 9f * u, 25f * u, 30f * u)
        // Leicht gedrehtes Foto wie im Vorbild.
        withTransform({ rotate(-6f, frameRect.center) }) {
            drawRoundRect(
                color = bookPaper,
                topLeft = frameRect.topLeft,
                size = frameRect.size,
                cornerRadius = CornerRadius(2.5f * u),
            )
            drawRoundRect(
                color = bookBrown,
                topLeft = frameRect.topLeft,
                size = frameRect.size,
                cornerRadius = CornerRadius(2.5f * u),
                style = Stroke(width = 2f * u),
            )
            val hills = Path().apply {
                moveTo(5.5f * u, 27.5f * u)
                lineTo(11f * u, 19f * u)
                lineTo(15f * u, 24f * u)
                lineTo(18f * u, 21f * u)
                lineTo(22.5f * u, 27.5f * u)
                close()
            }
            drawPath(hills, bookBrown)
            drawCircle(bookBrown, radius = 2f * u, center = Offset(19f * u, 14.5f * u))
        }
        drawCircle(bookBrown, radius = 7.5f * u, center = Offset(25f * u, 8.5f * u))
        drawCircle(bookPaper, radius = 7.5f * u, center = Offset(25f * u, 8.5f * u), style = Stroke(1.2f * u))
        val plus = 3.8f * u
        drawLine(bookPaper, Offset(25f * u - plus, 8.5f * u), Offset(25f * u + plus, 8.5f * u), 2f * u, StrokeCap.Round)
        drawLine(bookPaper, Offset(25f * u, 8.5f * u - plus), Offset(25f * u, 8.5f * u + plus), 2f * u, StrokeCap.Round)
    }
}

/** Silberne Büroklammer, die oben über den Fotorand greift. */
@Composable
private fun Paperclip(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 13.dp, height = 40.dp)) {
        val u = size.width / 13f
        val clip = Path().apply {
            moveTo(4.6f * u, 27f * u)
            lineTo(4.6f * u, 8.5f * u)
            arcTo(Rect(4.6f * u, 6.2f * u, 9.2f * u, 10.8f * u), 180f, 180f, false)
            lineTo(9.2f * u, 32f * u)
            arcTo(Rect(1.6f * u, 28.2f * u, 9.2f * u, 35.8f * u), 0f, 180f, false)
            lineTo(1.6f * u, 5.4f * u)
            arcTo(Rect(1.6f * u, 0.8f * u, 11.4f * u, 10.6f * u), 180f, 180f, false)
            lineTo(11.4f * u, 24f * u)
        }
        translate(left = 1f * u, top = 1.6f * u) {
            drawPath(clip, Color.Black.copy(alpha = 0.25f), style = Stroke(1.8f * u, cap = StrokeCap.Round))
        }
        drawPath(clip, Color(0xFF8D8F94), style = Stroke(1.8f * u, cap = StrokeCap.Round))
        translate(left = -0.35f * u, top = -0.35f * u) {
            drawPath(clip, Color(0xFFE3E4E8), style = Stroke(0.7f * u, cap = StrokeCap.Round))
        }
    }
}

/**
 * Fotos eines Eintrags als Stapel. Mit einem Finger nach rechts wischen
 * blättert durch: Das obere Foto gleitet nach rechts auf einen Stapel, der
 * halb über den Seitenrand ragt. Zurückwischen holt es wieder. Tippen öffnet
 * das Foto. Die Büroklammer wandert mit auf das jeweils oberste Foto.
 */
@Composable
private fun DiaryPhotoStack(
    photos: List<Photo>,
    photoBitmap: (String) -> ImageBitmap?,
    interactive: Boolean,
    onOpen: (String) -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val ids = photos.map { it.id }
    // 0 = alle links; 1 = das erste liegt rechts; Zwischenwerte = mitten in der Bewegung.
    val position = remember(ids) { Animatable(0f) }
    val last = (photos.size - 1).coerceAtLeast(0).toFloat()
    val photoHeight = 168.dp
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp)
            .then(
                if (interactive && photos.size > 1) {
                    Modifier.pointerInput(ids) {
                        val step = 150.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    position.animateTo(
                                        position.value.roundToInt().toFloat().coerceIn(0f, last),
                                        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                                    )
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    position.animateTo(position.value.roundToInt().toFloat().coerceIn(0f, last))
                                }
                            },
                        ) { change, amount ->
                            change.consume()
                            scope.launch {
                                position.snapTo((position.value + amount / step).coerceIn(-0.12f, last + 0.12f))
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        val areaWidth = maxWidth
        val maxPhotoWidth = areaWidth * 0.74f
        val pileShift = with(density) { (areaWidth * 0.62f).toPx() }
        photos.forEachIndexed { index, photo ->
            val bitmap = photoBitmap(photo.id)
            val ratio = bitmap?.let { PolaroidFormat.aspect(it.width, it.height) }
                ?: PolaroidFormat.DEFAULT_ASPECT
            val imageWidth = minOf(photoHeight * ratio, maxPhotoWidth)
            val imageHeight = imageWidth / ratio
            // Hochkant: gedrehtes Polaroid, dicker Rand rechts statt unten.
            val sideways = bitmap != null && PolaroidFormat.isSideways(bitmap.width, bitmap.height)
            val progress = (position.value - index).coerceIn(0f, 1f)
            val restTilt = listOf(-2f, 1.5f, -1f, 2.5f, -1.8f)[index % 5]
            val pileTilt = listOf(6f, 9f, 4f, 11f, 7f)[index % 5]
            val lift = sin(PI.toFloat() * progress)
            // Die Klammer sitzt auf dem vorderen Foto und wandert weich weiter.
            val clipAlpha = (1f - abs(position.value - index)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .zIndex(
                        when {
                            progress > 0f && progress < 1f -> 10_000f
                            progress >= 1f -> index.toFloat()
                            else -> 5_000f - index
                        },
                    )
                    .padding(top = 12.dp, start = (index.coerceAtMost(3) * 4).dp)
                    .graphicsLayer {
                        translationX = pileShift * progress
                        translationY = -10.dp.toPx() * lift
                        rotationZ = restTilt + (pileTilt - restTilt) * progress
                        val scale = 1f + 0.05f * lift - 0.08f * progress
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = (3f + 10f * lift) * this.density
                    }
                    .background(PolaroidWhite)
                    .border(0.8.dp, bookPageEdge)
                    .clickable(enabled = interactive) { onOpen(photo.id) },
            ) {
                Box(
                    modifier = Modifier
                        .padding(
                            start = 8.dp,
                            end = if (sideways) 26.dp else 8.dp,
                            top = 8.dp,
                            bottom = if (sideways) 8.dp else 26.dp,
                        )
                        .size(width = imageWidth, height = imageHeight)
                        .background(bookPageEdge),
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = photo.caption.ifBlank { "Foto" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                if (clipAlpha > 0.01f) {
                    Paperclip(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = (-18).dp, y = (-14).dp)
                            .graphicsLayer { alpha = clipAlpha },
                    )
                }
            }
        }
    }
}
