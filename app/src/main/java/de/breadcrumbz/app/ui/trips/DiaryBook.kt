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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.breadcrumbz.app.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.data.weather.weatherQueryFor
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.state.TripMapViewModel
import de.breadcrumbz.app.ui.map.PlacePinIcon
import de.breadcrumbz.app.ui.map.PolaroidFormat
import de.breadcrumbz.app.ui.theme.ActiveFonts
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.PaperMenuItem
import de.breadcrumbz.app.ui.theme.PaperMenuSection
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.TitleScriptFont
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
// Das Tagebuch nach Markus' Vorlage. Alle Bildteile (Einband mit linker
// umgeblätterter Seite und Seitenschnitt, leere Seite, Lesebändchen, Etikett,
// Symbole) sind aus der Vorlage geschnitten (res/drawable-nodpi/diary_*.png,
// erzeugt mit tools/diary-sprite/build_sprites.py). Alle Maße unten sind
// Pixel der Vorlage (800 × 1265) und werden auf die Bildschirmbreite skaliert.
// Höhe: oberer und unterer Teil bleiben unverzerrt, die Mitte dehnt sich.
// ---------------------------------------------------------------------------

internal const val SRC_W = 800f
internal const val SRC_H = 1265f
/** Ab hier bzw. bis hier dehnt sich das Buch in der Höhe (Vorlagen-Pixel). */
internal const val STRETCH_TOP = 300f
internal const val STRETCH_BOTTOM = 1000f
/** Lage der rechten (blätternden) Seite in der Vorlage. */
private const val PAGE_X0 = 82f
internal const val PAGE_Y0 = 27f
private const val PAGE_X1 = 749f
internal const val PAGE_Y1 = 1209f
internal const val PAGE_H = PAGE_Y1 - PAGE_Y0

// Seiteninhalt, gemessen in der Vorlage, relativ zur Seite (oben links).
internal const val TEXT_X = 38f            // linker Textrand
internal const val TEXT_RIGHT = 623f       // Ende der Linien
internal const val LABEL_X = 26f
internal const val LABEL_Y = 13f
// Wetter rechts neben dem Etikett, vor dem Lesebändchen.
internal const val WEATHER_RIGHT = 562f
internal const val WEATHER_CENTER = 46f
internal const val WEATHER_SIZE = 28f
internal const val WEATHER_ICON = 40f
internal const val TITLE_BASELINE = 133f
internal const val TITLE_SIZE = 56f
internal const val META_CENTER = 175f
internal const val META_SIZE = 24f
internal const val FIRST_RULE = 189.5f     // Linie unter der Zeitzeile
internal const val BODY_BASELINE = 240f    // Grundlinie der ersten Textzeile
internal const val BODY_SIZE = 33f
internal const val RULE_STEP = 54.55f      // Linienabstand = Zeilenhöhe
internal const val RULE_BELOW_BASELINE = 4f
internal const val LAST_RULE_FROM_BOTTOM = 66.4f
internal const val PHOTOS_BOTTOM_FROM_BOTTOM = 94f
internal const val PHOTOS_HEIGHT = 330f
internal const val PHOTOS_WIDTH = 470f
private const val ADD_X = 471f
private const val ADD_TOP_FROM_BOTTOM = 109f
private const val TRASH_X = 572f
private const val TRASH_TOP_FROM_BOTTOM = 95f
private const val DECORATE_X = 388f
private const val DECORATE_TOP_FROM_BOTTOM = 92f
private const val DECORATE_SIZE = 62f
private const val RIBBON_X = 660f         // im Buch, nicht auf der Seite
private const val RIBBON_Y = 4f

private val bookPaperBack = Color(0xFFEDE1C9)
private val bookPageEdge = Color(0xFFD9C9A8)
private val bookRule = Color(0xFFE0D1B8)
internal val bookInk = Color(0xFF2E241C)
internal val bookMeta = Color(0xFF5E5246)
private val polaroidPaper = Color(0xFFF8F5EE)

private fun diaryDate(time: Long): String =
    SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY).format(Date(time))

/** Die Bildteile des Tagebuchs, einmal geladen. */
private class DiarySprites(
    val cover: ImageBitmap,
    val page: ImageBitmap,
    val ribbon: ImageBitmap,
    val label: ImageBitmap,
    val addPhoto: ImageBitmap,
    val trash: ImageBitmap,
)

@Composable
private fun rememberDiarySprites(): DiarySprites {
    val cover = ImageBitmap.imageResource(R.drawable.diary_cover)
    val page = ImageBitmap.imageResource(R.drawable.diary_page)
    val ribbon = ImageBitmap.imageResource(R.drawable.diary_ribbon)
    val label = ImageBitmap.imageResource(R.drawable.diary_label)
    val addPhoto = ImageBitmap.imageResource(R.drawable.diary_add_photo)
    val trash = ImageBitmap.imageResource(R.drawable.diary_trash)
    return remember(cover, page, ribbon, label, addPhoto, trash) {
        DiarySprites(cover, page, ribbon, label, addPhoto, trash)
    }
}

/**
 * Zeichnet ein Bild in voller Breite und dehnt nur den mittleren Streifen
 * ([cutTop] … [cutBottom], in Bildpixeln) auf die gewünschte Höhe.
 */
private fun DrawScope.drawStretched(
    image: ImageBitmap,
    cutTop: Float,
    cutBottom: Float,
    width: Float = size.width,
    height: Float = size.height,
    origin: Offset = Offset.Zero,
) {
    val s = width / image.width
    val w = width.roundToInt()
    val x = origin.x.roundToInt()
    val y0 = origin.y.roundToInt()
    val topH = (cutTop * s).roundToInt()
    val bottomH = ((image.height - cutBottom) * s).roundToInt()
    val y2 = (origin.y + height).roundToInt() - bottomH
    val parts = listOf(
        Triple(0f, cutTop, y0 to y0 + topH),
        Triple(cutTop, cutBottom, y0 + topH to y2),
        Triple(cutBottom, image.height.toFloat(), y2 to y2 + bottomH),
    )
    parts.forEach { (from, to, dst) ->
        val dstH = dst.second - dst.first
        if (dstH <= 0) return@forEach
        drawImage(
            image = image,
            srcOffset = IntOffset(0, from.roundToInt()),
            srcSize = IntSize(image.width, (to - from).roundToInt()),
            dstOffset = IntOffset(x, dst.first),
            dstSize = IntSize(w, dstH),
            filterQuality = FilterQuality.High,
        )
    }
}

/** Kleines Bildteil an Vorlagen-Position, auf Wunsch mit weichem Schatten. */
private fun DrawScope.drawSprite(image: ImageBitmap, x: Float, y: Float, s: Float, shadow: Boolean) {
    val size = IntSize((image.width * s).roundToInt(), (image.height * s).roundToInt())
    if (shadow) {
        drawImage(
            image = image,
            dstOffset = IntOffset((x * s + 1.5f * s).roundToInt(), (y * s + 3f * s).roundToInt()),
            dstSize = size,
            colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.22f)),
            filterQuality = FilterQuality.High,
        )
    }
    drawImage(
        image = image,
        dstOffset = IntOffset((x * s).roundToInt(), (y * s).roundToInt()),
        dstSize = size,
        filterQuality = FilterQuality.High,
    )
}

private fun DrawScope.drawBookCover(sprites: DiarySprites) {
    drawStretched(sprites.cover, STRETCH_TOP, STRETCH_BOTTOM)
}

/** Grünes Lesebändchen oben rechts, liegt über der Seite. */
private fun DrawScope.drawTopRibbon(sprites: DiarySprites) {
    drawSprite(sprites.ribbon, RIBBON_X, RIBBON_Y, size.width / SRC_W, shadow = true)
}

/** Legt den Inhalt genau auf die rechte Seite des Buchs. */
private fun Modifier.diaryPageArea(): Modifier = layout { measurable, constraints ->
    val w = constraints.maxWidth
    val h = constraints.maxHeight
    val s = w / SRC_W
    val left = (PAGE_X0 * s).roundToInt()
    val top = (PAGE_Y0 * s).roundToInt()
    val right = (PAGE_X1 * s).roundToInt()
    val bottom = h - ((SRC_H - PAGE_Y1) * s).roundToInt()
    val placeable = measurable.measure(
        Constraints.fixed((right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1)),
    )
    layout(w, h) { placeable.place(left, top) }
}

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
    /** Zahlen für die Rückblick-Seite ([RECAP_PAGE_ID]). */
    recap: TripRecap?,
    modifier: Modifier = Modifier,
    /** Läuft gerade „Seite gestalten“ für [entryId]? */
    decorSession: DecorSession? = null,
    onDecorate: () -> Unit = {},
) {
    val sprites = rememberDiarySprites()
    val appContext = LocalContext.current.applicationContext
    val decorPainter = remember(appContext) { PageDecorPainter(appContext) }
    val decorating by rememberUpdatedState(decorSession?.active == true)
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
            .drawBehind { drawBookCover(sprites) }
            .drawWithContent {
                drawContent()
                drawTopRibbon(sprites)
            }
            // Tippen aufs Buch schließt es nicht (nur daneben).
            .pointerInput(Unit) { detectTapGestures { } }
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var drag = 0f
                var mode: FlipMode? = null
                // Ohne Nachbarseite nur ein kleines Anheben, das zurückfedert.
                var hasTarget = false
                val pageWidth = { (PAGE_X1 - PAGE_X0) * size.width / SRC_W }
                val pageHeight = {
                    (size.height - (PAGE_Y0 + SRC_H - PAGE_Y1) * size.width / SRC_W).coerceAtLeast(1f)
                }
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
                    // Beim Gestalten bleibt die Seite liegen.
                    if (animating || decorating) return@detectHorizontalDragGestures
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
                    val y = change.position.y - PAGE_Y0 * size.width / SRC_W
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
            .diaryPageArea(),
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
                    sprites = sprites,
                    viewModel = viewModel,
                    readOnly = readOnly,
                    interactive = isOver && activeFlip == null && !decorating,
                    decorSession = decorSession?.takeIf { it.entryId == pageEntry?.id },
                    decorPainter = decorPainter,
                    onDecorate = onDecorate,
                    onOpenElement = onOpenElement,
                    onAddPhotos = onAddPhotos,
                    onClose = onClose,
                    recap = recap,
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
 * Eine Seite: Papier aus der Vorlage, Etikett, Titel in Handschrift, Zeit und
 * Ort, liniertes Textfeld, Fotostapel mit Büroklammer und die beiden Symbole.
 * [entry] = null zeichnet ein leeres, liniertes Blatt (hinter der letzten Seite).
 */
@Composable
private fun DiaryPage(
    entry: Entry?,
    stops: List<Stop>,
    photos: List<Photo>,
    photoBitmap: (String) -> ImageBitmap?,
    sprites: DiarySprites,
    viewModel: TripMapViewModel,
    readOnly: Boolean,
    interactive: Boolean,
    decorSession: DecorSession?,
    decorPainter: PageDecorPainter,
    onDecorate: () -> Unit,
    onOpenElement: (String) -> Unit,
    onAddPhotos: (String) -> Unit,
    onClose: () -> Unit,
    recap: TripRecap?,
    modifier: Modifier = Modifier,
) {
    val bodyScroll = rememberScrollState()
    BoxWithConstraints(
        modifier = modifier.drawBehind {
            val s = size.width / sprites.page.width
            drawStretched(sprites.page, STRETCH_TOP - PAGE_Y0, STRETCH_BOTTOM - PAGE_Y0)
            drawRules(s, bodyScroll)
            if (entry != null) drawSprite(sprites.label, LABEL_X, LABEL_Y, s, shadow = true)
        },
    ) {
        if (entry?.id == RECAP_PAGE_ID) {
            if (recap != null) {
                DiaryRecapContent(
                    recap = recap,
                    s = constraints.maxWidth / sprites.page.width.toFloat(),
                    pageHeight = constraints.maxHeight.toFloat(),
                    scroll = bodyScroll,
                )
            }
        } else if (entry != null) {
            CompositionLocalProvider(LocalContentColor provides bookInk) {
                DiaryPageContent(
                    entry = entry,
                    s = constraints.maxWidth / sprites.page.width.toFloat(),
                    pageHeight = constraints.maxHeight.toFloat(),
                    stops = stops,
                    photos = photos,
                    photoBitmap = photoBitmap,
                    sprites = sprites,
                    viewModel = viewModel,
                    readOnly = readOnly,
                    interactive = interactive,
                    bodyScroll = bodyScroll,
                    // Beim Gestalten sind die Symbole der Seite ausgeblendet.
                    showTools = !readOnly && decorSession?.active != true,
                    onDecorate = onDecorate,
                    onOpenElement = onOpenElement,
                    onAddPhotos = onAddPhotos,
                    onClose = onClose,
                )
            }
            PageDecorOverlay(entry.pageDecor, decorSession, decorPainter)
        }
    }
}

/** Linien wie in der Vorlage: eine unter der Zeitzeile, dann unter jeder Textzeile. */
private fun DrawScope.drawRules(s: Float, scroll: ScrollState) {
    val stroke = (2f * s).coerceAtLeast(1f)
    val startX = TEXT_X * s
    val endX = TEXT_RIGHT * s
    fun rule(y: Float) = drawLine(bookRule, Offset(startX, y), Offset(endX, y), stroke)
    val first = FIRST_RULE * s
    rule(first)
    val step = RULE_STEP * s
    val last = size.height - LAST_RULE_FROM_BOTTOM * s + 1f
    var y = (BODY_BASELINE + RULE_BELOW_BASELINE) * s - scroll.value
    while (y < first + step * 0.5f) y += step
    while (y <= last) {
        rule(y)
        y += step
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiaryPageContent(
    entry: Entry,
    s: Float,
    pageHeight: Float,
    stops: List<Stop>,
    photos: List<Photo>,
    photoBitmap: (String) -> ImageBitmap?,
    sprites: DiarySprites,
    viewModel: TripMapViewModel,
    readOnly: Boolean,
    interactive: Boolean,
    bodyScroll: ScrollState,
    showTools: Boolean,
    onDecorate: () -> Unit,
    onOpenElement: (String) -> Unit,
    onAddPhotos: (String) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    fun dp(px: Float): Dp = with(density) { px.toDp() }
    fun at(x: Float, y: Float) = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
    val editable = interactive && !readOnly

    var titleDraft by remember(entry.id) { mutableStateOf(entry.title) }
    var bodyDraft by remember(entry.id) { mutableStateOf(entry.body) }
    // Beim Schließen oder Weiterblättern wird der Text sofort gespeichert.
    DisposableEffect(entry.id) {
        onDispose { viewModel.flushPendingTexts() }
    }
    var placePickerOpen by remember(entry.id) { mutableStateOf(false) }
    var confirmDelete by remember(entry.id) { mutableStateOf(false) }
    val stopTitle = entry.stopId?.let { target -> stops.firstOrNull { it.id == target }?.title }
    val faintInk = bookInk.copy(alpha = 0.40f)
    val weatherEnabled by viewModel.weatherEnabled.collectAsStateWithLifecycle()
    val weatherQuery = remember(entry, stops, photos, weatherEnabled) {
        if (weatherEnabled) {
            weatherQueryFor(entry, stops, photos, System.currentTimeMillis())
        } else {
            null
        }
    }
    // Neuer Ort oder neue Zeit = neues Wetter. Beim Blättern kommt es aus dem
    // Speicher, geladen wird erst, wenn die Seite flach liegt.
    val weather by produceState<Weather?>(null, weatherQuery, interactive) {
        val query = weatherQuery
        value = when {
            query == null -> null
            interactive -> viewModel.weatherService.load(query)
            else -> viewModel.weatherService.stored(query)
        }
    }
    var weatherOpen by remember(entry.id) { mutableStateOf(false) }

    // Schriftgrößen aus der Vorlage, auf die Seitenbreite umgerechnet.
    val titleStyle = with(density) {
        TextStyle(
            color = bookInk,
            fontFamily = TitleScriptFont,
            fontSize = (TITLE_SIZE * s * ActiveFonts.diaryTitleScale).toSp(),
        )
    }
    val bodyStyle = with(density) {
        TextStyle(
            color = bookInk,
            fontFamily = BodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = (BODY_SIZE * s * ActiveFonts.bodyScale).toSp(),
            lineHeight = (RULE_STEP * s).toSp(),
        )
    }
    val metaStyle = with(density) {
        TextStyle(
            color = bookMeta,
            fontFamily = BodyFont,
            fontWeight = FontWeight.Medium,
            fontStyle = FontStyle.Italic,
            fontSize = (META_SIZE * s * ActiveFonts.bodyScale).toSp(),
        )
    }
    // Abstand Feldoberkante → erste Grundlinie; nach dem ersten Messen exakt.
    var bodyFirstBaseline by remember { mutableFloatStateOf(38.1f * s) }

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

    val entryPhotos = photos.filter { it.entryId == entry.id }
    val photosTop = pageHeight - (PHOTOS_BOTTOM_FROM_BOTTOM + PHOTOS_HEIGHT) * s
    val iconsTop = pageHeight - ADD_TOP_FROM_BOTTOM * s
    val bodyTop = BODY_BASELINE * s - bodyFirstBaseline
    val bodyBottom = if (entryPhotos.isNotEmpty()) photosTop else iconsTop - 6f * s

    Box(Modifier.fillMaxSize()) {
        // Titel in Handschrift; rechts bleibt das Lesebändchen frei.
        val titleAscent = ActiveFonts.diaryTitleAscent * ActiveFonts.diaryTitleScale * TITLE_SIZE * s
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
            modifier = at(TEXT_X * s, TITLE_BASELINE * s - titleAscent)
                .width(dp((555f - TEXT_X) * s)),
            decorationBox = { inner ->
                if (titleDraft.isEmpty()) Text("Titel", style = titleStyle.copy(color = faintInk))
                inner()
            },
        )

        // Wetter in der freien Ecke zwischen Etikett und Lesebändchen.
        weather?.let { current ->
            val tapHeight = 62f * s
            Row(
                modifier = at(LABEL_X * s, WEATHER_CENTER * s - tapHeight / 2f)
                    .width(dp((WEATHER_RIGHT - LABEL_X) * s))
                    .height(dp(tapHeight)),
                horizontalArrangement = Arrangement.End,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clickable(
                            enabled = interactive,
                            onClickLabel = "Wetter anzeigen",
                        ) { weatherOpen = true }
                        .padding(horizontal = dp(8f * s)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(weatherIcon(current)),
                        contentDescription = current.description,
                        tint = bookMeta,
                        modifier = Modifier.size(dp(WEATHER_ICON * s)),
                    )
                    Spacer(Modifier.width(dp(8f * s)))
                    Text(
                        text = current.temperatureText,
                        style = metaStyle.copy(
                            fontSize = with(density) { (WEATHER_SIZE * s).toSp() },
                        ),
                        maxLines = 1,
                    )
                }
            }
            if (weatherOpen) WeatherDialog(current, onDismiss = { weatherOpen = false })
        }

        // Zeit (Uhr) und Ort (Pin), klein und kursiv.
        val metaHeight = META_SIZE * 1.6f * s
        Row(
            modifier = at(TEXT_X * s, META_CENTER * s - metaHeight / 2f).height(dp(metaHeight)),
            horizontalArrangement = Arrangement.spacedBy(dp(26f * s)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.clickable(enabled = editable) { pickDateTime() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_clock),
                    contentDescription = "Uhrzeit",
                    tint = bookMeta,
                    modifier = Modifier.size(dp(22f * s)),
                )
                Spacer(Modifier.width(dp(8f * s)))
                Text(
                    text = entry.entryAt?.let { diaryDate(it) } ?: "...",
                    style = metaStyle,
                    color = if (entry.entryAt == null) faintInk else bookMeta,
                )
            }
            Row(
                // Tippen: direkt die Ortsauswahl (Vollbild-Karte mit Suche).
                // Lange drücken: vorhandenen Pin aus der Liste wählen.
                modifier = if (editable) {
                    // Als echter Knopf, damit auch die Vorlesefunktion ihn findet.
                    Modifier.combinedClickable(
                        onClickLabel = "Ort auf der Karte wählen",
                        onLongClickLabel = "Vorhandenen Pin wählen",
                        onLongClick = { placePickerOpen = true },
                        onClick = {
                            viewModel.beginEntryPlacement(entry.id)
                            onClose()
                        },
                    )
                } else {
                    Modifier
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlacePinIcon(tint = bookMeta, size = dp(22f * s))
                Spacer(Modifier.width(dp(6f * s)))
                Text(
                    text = stopTitle ?: "...",
                    style = metaStyle,
                    color = if (stopTitle == null) faintInk else bookMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Der Text liegt genau auf den Linien (Zeilenhöhe = Linienabstand).
        BasicTextField(
            value = bodyDraft,
            onValueChange = {
                bodyDraft = it
                viewModel.updateEntryText(entry.id, titleDraft, it)
            },
            readOnly = !editable,
            enabled = interactive,
            textStyle = bodyStyle,
            onTextLayout = { layout ->
                if (layout.lineCount > 0) bodyFirstBaseline = layout.firstBaseline
            },
            modifier = at(TEXT_X * s, bodyTop)
                .width(dp((TEXT_RIGHT - TEXT_X) * s))
                .height(dp((bodyBottom - bodyTop).coerceAtLeast(RULE_STEP * s)))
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

        // Fotos des Eintrags als Polaroid-Stapel mit Büroklammer – ohne Zähler.
        if (entryPhotos.isNotEmpty()) {
            Box(
                modifier = at(TEXT_X * s, photosTop)
                    .width(dp((TEXT_RIGHT - TEXT_X) * s))
                    .height(dp(PHOTOS_HEIGHT * s)),
            ) {
                DiaryPhotoStack(
                    photos = entryPhotos,
                    photoBitmap = photoBitmap,
                    s = s,
                    interactive = interactive,
                    onOpen = { id -> onOpenElement("photo-$id") },
                )
            }
        }

        if (showTools) {
            // Symbole aus der Vorlage; die Tippfläche ist etwas größer als das Bild.
            val pad = 12f * s
            Box(
                modifier = at(DECORATE_X * s - pad, pageHeight - DECORATE_TOP_FROM_BOTTOM * s - pad)
                    .clickable(enabled = interactive) { onDecorate() }
                    .padding(dp(pad)),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_diary_decorate),
                    contentDescription = "Seite gestalten: Sticker und Text",
                    modifier = Modifier.size(dp(DECORATE_SIZE * s)),
                )
            }
            Box(
                modifier = at(ADD_X * s - pad, iconsTop - pad)
                    .clickable(enabled = interactive) { onAddPhotos(entry.id) }
                    .padding(dp(pad)),
            ) {
                Image(
                    bitmap = sprites.addPhoto,
                    contentDescription = "Fotos hinzufügen",
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.size(dp(sprites.addPhoto.width * s), dp(sprites.addPhoto.height * s)),
                )
            }
            Box(
                modifier = at(TRASH_X * s - pad, pageHeight - TRASH_TOP_FROM_BOTTOM * s - pad)
                    .clickable(enabled = interactive) { confirmDelete = true }
                    .padding(dp(pad)),
            ) {
                Image(
                    bitmap = sprites.trash,
                    contentDescription = "Eintrag löschen",
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.size(dp(sprites.trash.width * s), dp(sprites.trash.height * s)),
                )
            }
        }
    }

    if (confirmDelete) {
        PaperAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eintrag löschen?") },
            text = {
                Text(
                    "Titel und Text werden endgültig gelöscht." +
                        if (entryPhotos.isEmpty()) {
                            ""
                        } else {
                            " Die Fotos bleiben in der Reise und stehen danach einzeln " +
                                "in der Zeitleiste."
                        },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteEntry(entry.id)
                    onClose()
                }) { Text("Löschen", color = SealRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") }
            },
        )
    }

    if (placePickerOpen) {
        PaperAlertDialog(
            onDismissRequest = { placePickerOpen = false },
            title = { Text("Ort des Eintrags") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PaperMenuSection {
                        PaperMenuItem(
                            icon = R.drawable.ic_map,
                            label = if (entry.stopId != null) {
                                "Ort auf der Karte ändern"
                            } else {
                                "Ort auf der Karte setzen"
                            },
                            hint = "Verschieben oder nach einer Adresse suchen",
                            onClick = {
                                viewModel.beginEntryPlacement(entry.id)
                                placePickerOpen = false
                                onClose()
                            },
                        )
                    }
                    if (stops.isNotEmpty()) PaperMenuSection("Vorhandener Pin") {
                        stops.forEach { stop ->
                            PaperMenuItem(
                                icon = R.drawable.ic_menu_pin,
                                label = stop.title.ifBlank { "Pin" },
                                value = if (stop.id == entry.stopId) "gewählt" else null,
                                onClick = {
                                    viewModel.assignEntryToStop(entry.id, stop.id)
                                    placePickerOpen = false
                                },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { placePickerOpen = false }) { Text("Abbrechen") }
            },
        )
    }
}

/** Silberne Büroklammer, die oben über den Fotorand greift. */
@Composable
private fun Paperclip(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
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
    s: Float,
    interactive: Boolean,
    onOpen: (String) -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val ids = photos.map { it.id }
    // 0 = alle links; 1 = das erste liegt rechts; Zwischenwerte = mitten in der Bewegung.
    val position = remember(ids) { Animatable(0f) }
    val last = (photos.size - 1).coerceAtLeast(0).toFloat()
    fun dp(px: Float): Dp = with(density) { px.toDp() }
    // Maße der Polaroids aus der Vorlage.
    val photoHeight = dp(260f * s)
    val side = dp(15f * s)
    val thick = dp(35f * s)
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(dp(PHOTOS_HEIGHT * s))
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
        val maxPhotoWidth = dp((PHOTOS_WIDTH - 30f) * s)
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
            if (photos.size == 1) {
                // Wie in der Vorlage: ein zweites, leeres Polaroid schaut darunter hervor.
                Box(
                    modifier = Modifier
                        .zIndex(-1f)
                        .padding(top = dp(18f * s))
                        .graphicsLayer {
                            translationX = 6f * s
                            translationY = 5f * s
                            rotationZ = restTilt + 1.6f
                            shadowElevation = 2f * this.density
                        }
                        .background(polaroidPaper)
                        .border(0.8.dp, bookPageEdge)
                        .padding(
                            start = side,
                            end = if (sideways) thick else side,
                            top = side,
                            bottom = if (sideways) side else thick,
                        )
                        .size(width = imageWidth, height = imageHeight),
                )
            }
            Box(
                modifier = Modifier
                    .zIndex(
                        when {
                            progress > 0f && progress < 1f -> 10_000f
                            progress >= 1f -> index.toFloat()
                            else -> 5_000f - index
                        },
                    )
                    .padding(top = dp(18f * s), start = dp(index.coerceAtMost(3) * 6f * s))
                    .graphicsLayer {
                        translationX = pileShift * progress
                        translationY = -10.dp.toPx() * lift
                        rotationZ = restTilt + (pileTilt - restTilt) * progress
                        val scale = 1f + 0.05f * lift - 0.08f * progress
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = (3f + 10f * lift) * this.density
                    }
                    .background(polaroidPaper)
                    .border(0.8.dp, bookPageEdge)
                    .clickable(enabled = interactive) { onOpen(photo.id) },
            ) {
                Box(
                    modifier = Modifier
                        .padding(
                            start = side,
                            end = if (sideways) thick else side,
                            top = side,
                            bottom = if (sideways) side else thick,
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
                            .size(dp(26f * s), dp(80f * s))
                            .align(Alignment.TopEnd)
                            .offset(x = dp(-22f * s), y = dp(-18f * s))
                            .graphicsLayer { alpha = clipAlpha },
                    )
                }
            }
        }
    }
}
