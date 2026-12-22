package de.breadcrumbz.app.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.ui.graphics.toArgb
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.ui.theme.SealRed
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lage einer Polaroid-Karte relativ zum eigenen Aufnahmeort (Pixel).
 * [x]/[y]: wo die Nadelspitze der Karte sitzt, [ox]/[oy]: wo die Nadel in
 * der Karte steckt (Stapelmitte oder eigener Ort).
 */
internal data class CardPose(
    val x: Float,
    val y: Float,
    val ox: Float,
    val oy: Float,
    val rotation: Float,
    val alpha: Float,
    val needle: Float,
)

/**
 * Bewegungs-Gedächtnis der Foto-Ebene. Die Ebene selbst wird bei jeder
 * Zustandsänderung neu gebaut – dieses Objekt überlebt das und weiß deshalb,
 * wo jede Karte gerade liegt. So können Fotos weich an ihren neuen Platz
 * fliegen, statt zu springen. Außerdem hält es die Bilder vor (im Hintergrund
 * geladen), damit beim Auffächern nichts ruckelt.
 */
class PolaroidMotion {
    internal class Card(var key: String, var current: CardPose) {
        var from: CardPose = current
        var start = 0L
        var delay = 0L
        var duration = 0L
        /** 0 = umsortieren, 1 = auffächern (federt nach), 2 = zusammenlegen. */
        var kind = 0
    }

    internal val cards = HashMap<String, Card>()

    private companion object {
        /** Ein gemeinsamer Hintergrund-Lader für alle Karten-Ansichten. */
        val LOADER = Executors.newSingleThreadExecutor()
    }
    /** Stapel des letzten Bildes: wer zusammen lag, bleibt etwas länger zusammen. */
    internal var bucketOf = HashMap<String, String>()
    internal var expandedIds: Set<String> = emptySet()
    internal var collapseRequestedFor: Set<String>? = null

    // Weiches Ein-/Ausblenden des Schleiers und des „zusammenlegen“-Zettels.
    internal var fanOpen = false
    internal var fanFrom = 0f
    internal var fanStart = 0L

    internal fun fanProgress(now: Long): Float {
        val t = ((now - fanStart) / 260f).coerceIn(0f, 1f)
        val eased = 1f - (1f - t) * (1f - t)
        val target = if (fanOpen) 1f else 0f
        return fanFrom + (target - fanFrom) * eased
    }

    internal fun setFanOpen(open: Boolean, now: Long) {
        if (open == fanOpen) return
        fanFrom = fanProgress(now)
        fanOpen = open
        fanStart = now
    }

    /**
     * Bilder für die Karte. Groß genug für die größte Karte, und so viele,
     * dass auch eine Reise mit sehr vielen Fotos nicht ständig nachladen muss –
     * ständiges Verdrängen und Nachladen ließ die Polaroids flackern.
     */
    internal val bitmaps = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 5).toInt().coerceIn(32 * 1024, 160 * 1024),
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    /** Winzige Vorschau je Foto: wird ein großes Bild verdrängt, bleibt nie ein leerer Rahmen. */
    private val thumbs = object : LruCache<String, Bitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val loading = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())
    internal var mapRef: WeakReference<MapView>? = null

    internal fun bitmap(fileName: String, path: () -> String): Bitmap? {
        bitmaps.get(fileName)?.let { return it }
        if (loading.add(fileName)) {
            val filePath = path()
            LOADER.execute {
                // Karten sind höchstens knapp 500 Pixel breit – mehr braucht es nicht.
                val bitmap = runCatching { PhotoImporter.decode(filePath, maxSide = 512) }.getOrNull()
                val thumb = bitmap?.let { full ->
                    runCatching {
                        val factor = 96f / maxOf(full.width, full.height)
                        Bitmap.createScaledBitmap(
                            full,
                            (full.width * factor).toInt().coerceAtLeast(1),
                            (full.height * factor).toInt().coerceAtLeast(1),
                            true,
                        )
                    }.getOrNull()
                }
                main.post {
                    loading.remove(fileName)
                    if (bitmap != null) bitmaps.put(fileName, bitmap)
                    if (thumb != null) thumbs.put(fileName, thumb)
                    mapRef?.get()?.postInvalidate()
                }
            }
        }
        // Solange das große Bild lädt: die kleine Vorschau (gleiches Format).
        return thumbs.get(fileName)
    }
}

/**
 * Foto-Polaroids auf der Karte. Das Bild wird nie verzogen: Der Rahmen passt
 * sich dem Seitenverhältnis an. Alle Ränder sind gleich breit, nur der untere
 * Rand ist für die Beschriftung dicker. Die Nadelspitze zeigt auf die Mitte
 * des oberen weißen Rahmens. Die Größe wächst und schrumpft mit dem Zoom,
 * damit man auch beim Rauszoomen alle Einträge überblicken kann.
 *
 * Stapel öffnen und schließen sich mit Bewegung: Beim Auffächern fliegen die
 * Fotos nacheinander aus dem Stapel an ihren Platz und federn leicht nach,
 * beim Zusammenlegen gleiten sie zurück. Auch Stapel, die beim Zoomen
 * entstehen oder zerfallen, rücken weich zusammen und auseinander.
 */
class PolaroidOverlay(
    private val photos: List<Photo>,
    private val filePath: (String) -> String,
    private val onPhotoClick: (List<String>) -> Unit,
    private val frontPhotoId: String? = null,
    /** Fotos, die gerade aufgefächert sind (per Tipp oder durch die zl). */
    private val expandedPhotoIds: Set<String> = emptySet(),
    /** Langes Halten auf einem Polaroid löscht dieses Foto (mit Rückfrage). */
    private val onPhotoLongClick: (String) -> Unit = {},
    /** Zuletzt geöffnetes Foto: roter Rahmen in der Farbe des Siegels. */
    private val highlightPhotoId: String? = null,
    /** Zoomstufe beim Auffächern: zoomt man deutlich heraus, schließt sich der Fächer wieder. */
    private val expandedAtZoom: Double = 0.0,
    /** Pins der Reise. Sie werden hier gezeichnet, gemeinsam mit ihren Fotos. */
    private val pins: () -> List<MapPin> = { emptyList() },
    /** Zu welchem Pin gehört ein Foto (direkt oder über seinen Eintrag)? */
    private val stopIdOf: (Photo) -> String? = { it.stopId },
    /** Schrift der Bildunterschrift (gleiche Schrift wie in der App). */
    private val captionTypeface: Typeface? = null,
    /** Bewegungs-Gedächtnis, das das Neubauen dieser Ebene überlebt. */
    private val motion: PolaroidMotion = PolaroidMotion(),
    /** Per Tipp geöffnet: Schleier und „zusammenlegen“-Zettel zeigen. */
    private val openedByTap: Boolean = false,
    /** Der Fächer soll sich schließen (Tipp daneben, Zettel, Rauszoomen). */
    private val onCollapse: () -> Unit = {},
) : Overlay() {

    /** Fotos mit Ort, nach Aufnahmezeit – einmal vorbereitet statt bei jedem Bild. */
    private val placedPhotos = photos.filter { it.latitude != null && it.longitude != null }
        .sortedBy { it.capturedAt ?: Long.MAX_VALUE }
    private val places = placedPhotos.map { GeoPoint(it.latitude!!, it.longitude!!) }
    private val stopIds = HashMap<String, String?>().also { map ->
        placedPhotos.forEach { map[it.id] = stopIdOf(it) }
    }
    private val pixel = Point()
    /** Sichtbarer Kartenausschnitt in Pixeln. */
    private var screen = Rect()

    /** Ein Pin auf der Karte: Ort und fertig skaliertes Symbol. */
    class MapPin(val stopId: String, val position: GeoPoint, val icon: Drawable?)

    /** Ein Stapel (oder ein einzelnes Foto) in Ruhelage. [cards] von hinten nach vorn. */
    private class Stack(val key: String, val cards: List<Photo>, val stopId: String?)

    /** Pin und seine Stapel bilden eine Einheit (Pins liegen nie über fremden Fotos). */
    private class PinUnit(val pin: MapPin?, val stacks: MutableList<Stack>)

    private class Target(val key: String, val pose: CardPose, val kind: Int, val order: Int)

    private class Layout(
        val stacks: List<Stack>,
        val fan: List<Photo>,
        val targets: Map<String, Target>,
        /** Fächer-Rahmen auf dem Bildschirm (für den Zettel darunter). */
        val fanCenterX: Float,
        val fanBottom: Float,
    )

    private var ignoreTapsUntilRelease = false
    private val handler = Handler(Looper.getMainLooper())
    private var longPress: Runnable? = null
    private var downX = 0f
    private var downY = 0f
    /** Beim Karten-Verschieben darf ein Loslassen über einem Bild nichts öffnen. */
    private var tapMoved = false

    private var dotRadius = 8f
    private val hitAreas = mutableListOf<Triple<RectF, List<String>, String>>()
    /** Für jeden gezeichneten Pin: wie viele Foto-Flächen lagen zu dem Zeitpunkt schon darunter. */
    private val pinOrder = mutableMapOf<String, Int>()
    private var closeArea: RectF? = null

    /** Damit langes Halten auf einem Polaroid keinen neuen Pin erzeugt. */
    fun isPhotoAt(x: Float, y: Float): Boolean =
        hitAreas.any { it.first.contains(x, y) } || closeArea?.contains(x, y) == true

    /** Liegt an dieser Stelle ein Foto über dem Pin? Dann gehört der Tap dem Foto. */
    fun isPinCoveredAt(stopId: String, x: Float, y: Float): Boolean {
        val drawnBefore = pinOrder[stopId] ?: return false
        return hitAreas.drop(drawnBefore).any { it.first.contains(x, y) }
    }

    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = SealRed.toArgb()
    }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FBF4E4")
    }
    private val emptyImagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6D9BF")
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55000000")
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#3B2B20")
    }
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B2B20")
    }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D99B52")
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val captionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B2B20")
        textAlign = Paint.Align.CENTER
        typeface = captionTypeface ?: Typeface.DEFAULT
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val veilPaint = Paint().apply { color = Color.parseColor("#FBF4E4") }
    private val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FBF4E4")
    }
    private val noteTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B2B20")
        textAlign = Paint.Align.CENTER
        typeface = captionTypeface ?: Typeface.DEFAULT
    }

    // Maße einer Karte bei der aktuellen Zoomstufe.
    private var zoomFactor = 1f
    private var scale = 4f
    private var imageWidth = 0f
    private var padding = 0f
    private var captionHeight = 0f
    private var shadowOffset = 0f
    private var needleLength = 0f

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        hitAreas.clear()
        pinOrder.clear()
        closeArea = null
        motion.mapRef = WeakReference(mapView)
        val now = SystemClock.uptimeMillis()

        // Zoom 14 entspricht der Normalgröße. Die Bilder wachsen nur etwa
        // 30 % mit, nicht 1:1 mit der Karte – dadurch bleiben sie gut lesbar
        // und verdecken auch bei starkem Hineinzoomen nicht die Umgebung.
        zoomFactor = (1.0 + (mapView.zoomLevelDouble - 14.0) * 0.075)
            .coerceIn(0.8, 1.3).toFloat()
        scale = 4f * zoomFactor
        imageWidth = 88f * scale
        padding = 5f * scale
        captionHeight = 12f * scale
        shadowOffset = 3f * scale
        needleLength = 18f * zoomFactor
        val density = mapView.resources.displayMetrics.density
        borderPaint.strokeWidth = 2f * scale
        markPaint.strokeWidth = 4f * scale
        pinPaint.strokeWidth = 1.6f * density
        dotRadius = 3.5f * density
        badgeTextPaint.textSize = 34f * zoomFactor
        captionPaint.textSize = 36f * zoomFactor
        noteTextPaint.textSize = 17f * density

        val projection = mapView.projection
        screen = projection.intrinsicScreenRect
        val placed = placedPhotos
        val own = HashMap<String, Pair<Float, Float>>(placed.size * 2)
        placed.forEachIndexed { index, photo ->
            projection.toPixels(places[index], pixel)
            own[photo.id] = pixel.x.toFloat() to pixel.y.toFloat()
        }

        val layout = layout(mapView, placed, own)
        val running = animate(layout, now)

        // Fotos und Pins zu Einheiten zusammenfassen (Pin + seine Stapel).
        val units = linkedMapOf<String, PinUnit>()
        pins().forEach { pin -> units[pin.stopId] = PinUnit(pin, mutableListOf()) }
        layout.stacks.forEach { stack ->
            val unit = stack.stopId?.let { units[it] }
            if (unit != null) {
                unit.stacks.add(stack)
            } else {
                units["photo-" + stack.key] = PinUnit(null, mutableListOf(stack))
            }
        }
        fun anchorY(unit: PinUnit): Float {
            unit.pin?.let { return projection.toPixels(it.position, null).y.toFloat() }
            return unit.stacks.maxOf { stack ->
                val front = stack.cards.last()
                val pose = motion.cards[front.id]?.current
                (own[front.id]?.second ?: 0f) + (pose?.oy ?: 0f)
            }
        }
        units.values.map { it to anchorY(it) }.sortedBy { it.second }.forEach { (unit, _) ->
            unit.stacks.forEach { stack -> drawStack(canvas, stack, own) }
            unit.pin?.let { pin ->
                val icon = pin.icon ?: return@let
                val point = projection.toPixels(pin.position, null)
                val width = icon.bounds.width().takeIf { it > 0 } ?: icon.intrinsicWidth
                val height = icon.bounds.height().takeIf { it > 0 } ?: icon.intrinsicHeight
                // Spitze unten mittig auf dem Ort – wie vorher beim Marker.
                icon.setBounds(
                    point.x - width / 2, point.y - height,
                    point.x - width / 2 + width, point.y,
                )
                icon.draw(canvas)
                icon.setBounds(0, 0, width, height)
                pinOrder[pin.stopId] = hitAreas.size
            }
        }

        // Der offene Fächer liegt über allem. Per Tipp geöffnet, legt sich ein
        // zarter Papierschleier über die Karte, damit die Fotos hervortreten.
        val fanProgress = motion.fanProgress(now)
        val veil = if (openedByTap) fanProgress else 0f
        if (veil > 0.01f) {
            veilPaint.alpha = (veil * 0.32f * 255).toInt()
            canvas.drawPaint(veilPaint)
        }
        layout.fan.forEach { photo ->
            val pose = motion.cards[photo.id]?.current ?: return@forEach
            val (px, py) = own[photo.id] ?: return@forEach
            drawCard(canvas, photo, px, py, pose, count = 1, badgeAlpha = 0f, marked = photo.id == highlightPhotoId)
        }
        // Klarer Weg zurück: kleiner Zettel „zusammenlegen“ unter dem Fächer.
        if (openedByTap && layout.fan.isNotEmpty() && veil > 0.01f) {
            drawCloseNote(canvas, layout.fanCenterX, layout.fanBottom + 14f * density, veil, density)
        }

        if (running || (fanProgress > 0f && fanProgress < 1f)) {
            mapView.postInvalidateOnAnimation()
        }
    }

    /** Zeichnet einen Stapel von hinten nach vorn; nur die oberen drei sind zu sehen. */
    private fun drawStack(canvas: Canvas, stack: Stack, own: Map<String, Pair<Float, Float>>) {
        val front = stack.cards.last()
        stack.cards.forEach { photo ->
            val pose = motion.cards[photo.id]?.current ?: return@forEach
            if (pose.alpha < 0.02f) return@forEach
            val (px, py) = own[photo.id] ?: return@forEach
            val isFront = photo.id == front.id
            val card = motion.cards[photo.id]
            val settled = card == null || card.duration == 0L
            drawCard(
                canvas, photo, px, py, pose,
                count = if (isFront) stack.cards.size else 1,
                badgeAlpha = if (isFront && settled) 1f else 0f,
                marked = isFront && stack.cards.any { it.id == highlightPhotoId },
                hitIds = if (isFront) stack.cards.map { it.id } else null,
            )
        }
    }

    // ---- Anordnung --------------------------------------------------------

    /**
     * Stapel entstehen nach dem Abstand auf dem Bildschirm: Liegen zwei
     * Polaroids so nah, dass sie sich deutlich überdecken würden, wandern sie
     * auf einen Stapel. Damit Stapel an der Grenze nicht flackern, trennen
     * sich Fotos, die schon zusammen liegen, erst etwas später wieder.
     * Aufgefächerte Fotos liegen ordentlich im Raster um ihre Stapelmitte.
     */
    private fun layout(
        mapView: MapView,
        placed: List<Photo>,
        own: Map<String, Pair<Float, Float>>,
    ): Layout {
        val zoom = mapView.zoomLevelDouble
        val cardWidth = 88f * scale + 10f * scale
        val cardHeight = 5f * scale + 88f * scale * 0.75f + 12f * scale
        val needle = needleLength

        // Fächer offen? Deutlich herauszoomen legt ihn wieder zusammen.
        val zoomedAway = expandedPhotoIds.isNotEmpty() && zoom < expandedAtZoom - 0.75
        val expanded = if (zoomedAway) emptySet() else expandedPhotoIds
        if (zoomedAway && motion.collapseRequestedFor != expandedPhotoIds) {
            motion.collapseRequestedFor = expandedPhotoIds
            handler.post { onCollapse() }
        }

        // Jedes Foto wird mit allen davor verglichen. Deshalb nur einfache
        // Zahlenfelder: Bei hunderten Fotos bremste das Nachschlagen jedes Bild.
        val previous = motion.bucketOf
        val count = placed.size
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val before = arrayOfNulls<String>(count)
        val bucketAt = IntArray(count)
        val buckets = mutableListOf<MutableList<Photo>>()
        for (index in 0 until count) {
            val photo = placed[index]
            val (x, y) = own.getValue(photo.id)
            xs[index] = x
            ys[index] = y
            before[index] = previous[photo.id]
            var bucket = Int.MAX_VALUE
            for (other in 0 until index) {
                if (bucketAt[other] >= bucket) continue
                val dx = abs(x - xs[other])
                val dy = abs(y - ys[other])
                if (dx >= cardWidth * 0.95f || dy >= cardHeight * 0.95f) continue
                val together = before[index] != null && before[index] == before[other]
                if (together || (dx < cardWidth * 0.8f && dy < cardHeight * 0.8f)) {
                    bucket = bucketAt[other]
                }
            }
            if (bucket == Int.MAX_VALUE) {
                bucket = buckets.size
                buckets.add(mutableListOf())
            }
            bucketAt[index] = bucket
            buckets[bucket].add(photo)
        }
        val nextBucketOf = HashMap<String, String>()
        buckets.forEach { bucket -> bucket.forEach { nextBucketOf[it.id] = bucket.first().id } }
        motion.bucketOf = nextBucketOf

        fun stopOf(items: List<Photo>) = items.mapNotNull { stopIds[it.id] }
            .groupingBy { it }.eachCount()
            .maxByOrNull { it.value }?.key

        fun center(items: List<Photo>): Pair<Float, Float> {
            val xs = items.map { own.getValue(it.id).first }
            val ys = items.map { own.getValue(it.id).second }
            return xs.average().toFloat() to ys.average().toFloat()
        }

        fun tilt(photo: Photo, range: Int): Float =
            ((photo.id.hashCode() ushr 4) % range).toFloat() - (range / 2).toFloat()

        val stacks = mutableListOf<Stack>()
        val fan = mutableListOf<Photo>()
        val targets = HashMap<String, Target>()
        var fanLeft = Float.MAX_VALUE
        var fanRight = -Float.MAX_VALUE
        var fanBottom = -Float.MAX_VALUE

        buckets.forEach { items ->
            val opening = items.filter { it.id in expanded }
            // Fächer, sobald aus diesem Stapel etwas aufgeklappt ist. Ein
            // einzelnes Foto, das allein liegt, braucht keinen Fächer.
            val fanned = if (items.size > 1) opening else emptyList()
            val rest = items.filter { photo -> fanned.none { it.id == photo.id } }

            if (rest.isNotEmpty()) {
                val (cx, cy) = center(rest)
                // Das gerade in der Mitte der Timeline liegende Bild kommt nach vorn.
                val frontPhoto = frontPhotoId?.let { id -> rest.firstOrNull { it.id == id } }
                val ordered = if (frontPhoto != null) rest.filter { it.id != frontPhoto.id } + frontPhoto else rest
                // Fester Name des Stapels (ältestes Foto): wechselt nur das
                // vordere Foto, wird nur umgelegt, nicht neu geflogen.
                val key = "stack:" + rest.first().id + ":" + rest.size
                stacks.add(Stack(key, ordered, stopOf(rest)))
                val frontTilt = tilt(ordered.last(), 11)
                ordered.forEachIndexed { index, photo ->
                    val layer = ordered.size - 1 - index
                    val (px, py) = own.getValue(photo.id)
                    val shown = min(layer, 2)
                    val pose = CardPose(
                        x = cx - px + shown * 14f * zoomFactor,
                        y = cy - py - shown * 12f * zoomFactor,
                        ox = cx - px,
                        oy = cy - py,
                        rotation = frontTilt + shown * 5f,
                        alpha = if (layer <= 2) 1f else 0f,
                        needle = if (layer == 0) 1f else 0f,
                    )
                    targets[photo.id] = Target("$key:$layer", pose, kind = 0, order = 0)
                }
            }

            if (fanned.isNotEmpty()) {
                val (cx, cy) = center(fanned)
                val columns = when {
                    fanned.size <= 2 -> fanned.size
                    fanned.size <= 4 -> 2
                    else -> 3
                }
                val rows = (fanned.size + columns - 1) / columns
                val stepX = cardWidth * 1.06f
                val stepY = (cardHeight + needle) * 1.04f
                fanned.forEachIndexed { index, photo ->
                    val column = index % columns
                    val row = index / columns
                    val inRow = min(columns, fanned.size - row * columns)
                    val (px, py) = own.getValue(photo.id)
                    val tx = cx + (column - (inRow - 1) / 2f) * stepX
                    val ty = cy + (row - (rows - 1) / 2f) * stepY - (cardHeight + needle) / 2f
                    fanLeft = min(fanLeft, tx - cardWidth / 2f)
                    fanRight = max(fanRight, tx + cardWidth / 2f)
                    fanBottom = max(fanBottom, ty + needle + cardHeight)
                    val pose = CardPose(
                        x = tx - px,
                        y = ty - py,
                        ox = 0f,
                        oy = 0f,
                        rotation = tilt(photo, 5),
                        alpha = 1f,
                        needle = 1f,
                    )
                    targets[photo.id] = Target("fan:$index", pose, kind = 1, order = index)
                }
                fan.addAll(fanned)
            }
        }
        if (fan.isNotEmpty()) {
            motion.collapseRequestedFor = null
        }
        return Layout(
            stacks = stacks,
            fan = fan,
            targets = targets,
            fanCenterX = if (fan.isEmpty()) 0f else (fanLeft + fanRight) / 2f,
            fanBottom = fanBottom,
        )
    }

    // ---- Bewegung ---------------------------------------------------------

    /** Bringt jede Karte ein Stück näher an ihr Ziel. true = es bewegt sich noch etwas. */
    private fun animate(layout: Layout, now: Long): Boolean {
        motion.setFanOpen(layout.fan.isNotEmpty(), now)
        motion.cards.keys.retainAll(layout.targets.keys)
        var running = false
        layout.targets.forEach { (id, target) ->
            val card = motion.cards[id]
            if (card == null) {
                motion.cards[id] = PolaroidMotion.Card(target.key, target.pose)
                return@forEach
            }
            if (card.key != target.key && sameStack(card.key, target.key)) {
                // Nur die Reihenfolge im selben Stapel ändert sich (z. B. das
                // Foto der zl kommt nach vorn): sofort umlegen, nicht fliegen.
                // Sonst zuckten beim Wischen durch die zl alle Karten.
                card.key = target.key
                if (card.duration != 0L && card.kind != 0) {
                    card.from = card.current
                    card.start = now
                    card.delay = 0L
                    card.kind = 0
                    card.duration = 160L
                } else {
                    card.duration = 0L
                }
            }
            if (card.key != target.key) {
                val wasFan = card.key.startsWith("fan:")
                card.from = card.current
                card.key = target.key
                card.start = now
                when {
                    target.kind == 1 -> {
                        // Auffächern: nacheinander, mit leichtem Nachfedern.
                        card.kind = 1
                        card.delay = min(target.order * 45L, 320L)
                        card.duration = 460L
                    }
                    wasFan -> {
                        card.kind = 2
                        card.delay = 0L
                        card.duration = 340L
                    }
                    else -> {
                        card.kind = 0
                        card.delay = 0L
                        card.duration = 300L
                    }
                }
            }
            if (card.duration == 0L) {
                card.current = target.pose
                return@forEach
            }
            val elapsed = now - card.start - card.delay
            val t = (elapsed / card.duration.toFloat()).coerceIn(0f, 1f)
            if (t >= 1f) {
                card.current = target.pose
                card.duration = 0L
                return@forEach
            }
            running = true
            val eased = when (card.kind) {
                1 -> easeOutBack(t)
                2 -> easeInOutCubic(t)
                else -> easeOutCubic(t)
            }
            card.current = lerp(card.from, target.pose, eased)
        }
        return running
    }

    /** Gleicher Stapel, nur andere Lage darin? ("stack:<id>:<anzahl>:<lage>") */
    private fun sameStack(a: String, b: String): Boolean =
        a.startsWith("stack:") && b.startsWith("stack:") &&
            a.substringBeforeLast(':') == b.substringBeforeLast(':')

    private fun lerp(a: CardPose, b: CardPose, t: Float): CardPose {
        val clamped = t.coerceIn(0f, 1f)
        return CardPose(
            x = a.x + (b.x - a.x) * t,
            y = a.y + (b.y - a.y) * t,
            ox = a.ox + (b.ox - a.ox) * clamped,
            oy = a.oy + (b.oy - a.oy) * clamped,
            rotation = a.rotation + (b.rotation - a.rotation) * t,
            alpha = a.alpha + (b.alpha - a.alpha) * clamped,
            needle = a.needle + (b.needle - a.needle) * clamped,
        )
    }

    private fun easeOutCubic(t: Float): Float {
        val u = 1f - t
        return 1f - u * u * u
    }

    private fun easeInOutCubic(t: Float): Float =
        if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f

    /** Schießt minimal über das Ziel hinaus und federt zurück. */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.25f
        val c3 = c1 + 1f
        val u = t - 1f
        return 1f + c3 * u * u * u + c1 * u * u
    }

    // ---- Zeichnen ---------------------------------------------------------

    private fun drawCard(
        canvas: Canvas,
        photo: Photo,
        ownX: Float,
        ownY: Float,
        pose: CardPose,
        count: Int,
        badgeAlpha: Float,
        marked: Boolean,
        hitIds: List<String>? = listOf(photo.id),
    ) {
        // Weit außerhalb: nichts zeichnen und nichts laden. Knapp außerhalb nur
        // das Bild vorladen, damit beim Verschieben kein leerer Rahmen kommt.
        val reach = 140f * scale + needleLength + 24f * zoomFactor
        val outside = maxOf(
            screen.left - (ownX + pose.x), ownX + pose.x - screen.right,
            screen.top - (ownY + pose.y), ownY + pose.y - screen.bottom,
        )
        if (outside > reach + maxOf(screen.width(), screen.height()) / 2f) return
        val bitmap = motion.bitmap(photo.fileName) { filePath(photo.fileName) }
        if (outside > reach) return
        // Gleiches Format wie in zl, Notizbuch und Detail (PolaroidFormat).
        val ratio = bitmap?.let { PolaroidFormat.aspect(it.width, it.height) }
            ?: PolaroidFormat.DEFAULT_ASPECT
        val naturalHeight = imageWidth / ratio
        // Rahmen passt sich an: Breite wird proportional mitgezogen, nie verzerrt.
        val imageHeight = naturalHeight.coerceIn(60f * scale, 120f * scale)
        val fittedWidth = imageWidth * (imageHeight / naturalHeight)
        // Hochkant: gedrehtes Polaroid, dicker Rand mit Beschriftung rechts.
        val sideways = bitmap != null && PolaroidFormat.isSideways(bitmap.width, bitmap.height)
        val cardWidth = if (sideways) padding + fittedWidth + captionHeight else fittedWidth + 2f * padding
        val cardHeight = if (sideways) 2f * padding + imageHeight else padding + imageHeight + captionHeight

        // Oberer weißer Rand: die Spitze der Nadel landet in seiner Mitte.
        val top = needleLength - padding / 2f
        val rect = RectF(-cardWidth / 2f, top, cardWidth / 2f, top + cardHeight)
        val pinX = ownX + pose.x
        val pinY = ownY + pose.y
        val alpha = pose.alpha.coerceIn(0f, 1f)
        val faded = alpha < 0.99f
        if (faded) canvas.saveLayerAlpha(null, (alpha * 255).toInt())

        canvas.save()
        canvas.translate(pinX, pinY)
        canvas.rotate(pose.rotation)
        canvas.drawRect(
            rect.left + shadowOffset,
            rect.top + shadowOffset,
            rect.right + shadowOffset,
            rect.bottom + shadowOffset,
            shadowPaint,
        )
        canvas.drawRect(rect, framePaint)
        val imageRect = if (sideways) {
            RectF(rect.left + padding, rect.top + padding, rect.right - captionHeight, rect.bottom - padding)
        } else {
            RectF(rect.left + padding, rect.top + padding, rect.right - padding, rect.bottom - captionHeight)
        }
        if (bitmap != null) {
            val crop = PolaroidFormat.cropRect(bitmap.width, bitmap.height)
            canvas.drawBitmap(
                bitmap,
                Rect(crop[0], crop[1], crop[2], crop[3]),
                imageRect,
                bitmapPaint,
            )
        } else {
            canvas.drawRect(imageRect, emptyImagePaint)
        }
        canvas.drawRect(rect, if (marked) markPaint else borderPaint)
        val title = photo.caption.take(12)
        if (title.isNotBlank()) {
            if (sideways) {
                // Von unten nach oben lesbar, mittig im rechten Rand.
                val stripX = rect.right - captionHeight / 2f
                val stripY = rect.centerY()
                canvas.save()
                canvas.rotate(-90f, stripX, stripY)
                val baseline = stripY - (captionPaint.descent() + captionPaint.ascent()) / 2f
                canvas.drawText(title, stripX, baseline, captionPaint)
                canvas.restore()
            } else {
                canvas.drawText(title, 0f, rect.bottom - 14f * zoomFactor, captionPaint)
            }
        }
        canvas.restore()

        // Nadel vom Ort bis zur Mitte des oberen weißen Rahmens.
        if (pose.needle > 0.02f) {
            val originX = ownX + pose.ox
            val originY = ownY + pose.oy
            val needleAlpha = (pose.needle.coerceIn(0f, 1f) * 255).toInt()
            pinPaint.alpha = needleAlpha
            canvas.drawLine(originX, originY, pinX, pinY + top, pinPaint)
            canvas.drawCircle(originX, originY, dotRadius, pinPaint)
            pinPaint.alpha = 255
        }
        if (count > 1 && badgeAlpha > 0f) {
            val badgeRadius = 34f * zoomFactor
            val badgeX = pinX + cardWidth / 2f - badgeRadius * 0.35f
            val badgeY = pinY + needleLength + 28f * zoomFactor
            canvas.drawCircle(badgeX, badgeY, badgeRadius, badgePaint)
            val label = "×$count"
            val textY = badgeY - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2
            canvas.drawText(label, badgeX, textY, badgeTextPaint)
        }
        if (faded) canvas.restore()

        if (hitIds != null && alpha > 0.5f) {
            val hitPad = 24f * zoomFactor
            hitAreas.add(
                Triple(
                    RectF(
                        pinX - cardWidth / 2f - hitPad,
                        pinY - hitPad,
                        pinX + cardWidth / 2f + hitPad,
                        pinY + top + cardHeight + hitPad,
                    ),
                    hitIds,
                    photo.id,
                ),
            )
        }
    }

    /** Kleiner Papierzettel mit Tintenrand: ein Tipp legt den Fächer zusammen. */
    private fun drawCloseNote(canvas: Canvas, centerX: Float, top: Float, alpha: Float, density: Float) {
        val label = "▴ zusammenlegen"
        val textWidth = noteTextPaint.measureText(label)
        val width = textWidth + 28f * density
        val height = 34f * density
        val rect = RectF(centerX - width / 2f, top, centerX + width / 2f, top + height)
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        canvas.save()
        canvas.rotate(-2f, rect.centerX(), rect.centerY())
        shadowPaint.alpha = (a * 0x55) / 255
        canvas.drawRoundRect(
            RectF(rect.left + 2f * density, rect.top + 2f * density, rect.right + 2f * density, rect.bottom + 2f * density),
            6f * density, 6f * density, shadowPaint,
        )
        shadowPaint.alpha = 0x55
        notePaint.alpha = a
        canvas.drawRoundRect(rect, 6f * density, 6f * density, notePaint)
        val oldStroke = borderPaint.strokeWidth
        borderPaint.strokeWidth = 1.5f * density
        borderPaint.alpha = a
        canvas.drawRoundRect(rect, 6f * density, 6f * density, borderPaint)
        borderPaint.strokeWidth = oldStroke
        borderPaint.alpha = 255
        noteTextPaint.alpha = a
        val baseline = rect.centerY() - (noteTextPaint.descent() + noteTextPaint.ascent()) / 2f
        canvas.drawText(label, rect.centerX(), baseline, noteTextPaint)
        canvas.restore()
        // Großzügige Tippfläche.
        val pad = 10f * density
        closeArea = RectF(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad)
    }

    // ---- Berührung --------------------------------------------------------

    private fun cancelLongPress() {
        longPress?.let { handler.removeCallbacks(it) }
        longPress = null
    }

    override fun onTouchEvent(event: MotionEvent, mapView: MapView): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.pointerCount == 1) {
                    downX = event.x
                    downY = event.y
                    tapMoved = false
                    val hit = hitAreas.lastOrNull { it.first.contains(event.x, event.y) }
                    if (hit != null) {
                        val photoId = hit.third
                        longPress = Runnable {
                            longPress = null
                            onPhotoLongClick(photoId)
                        }.also {
                            // Übliches Android-Haltesignal, nicht zwei Sekunden.
                            handler.postDelayed(
                                it,
                                ViewConfiguration.getLongPressTimeout().toLong(),
                            )
                        }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > 12f || abs(event.y - downY) > 12f) {
                    tapMoved = true
                    cancelLongPress()
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                ignoreTapsUntilRelease = true
                cancelLongPress()
            }
            MotionEvent.ACTION_UP -> {
                cancelLongPress()
                val blocked = ignoreTapsUntilRelease || tapMoved ||
                    abs(event.x - downX) > 12f || abs(event.y - downY) > 12f
                ignoreTapsUntilRelease = false
                tapMoved = false
                if (blocked) return false
                if (closeArea?.contains(event.x, event.y) == true) {
                    mapView.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    onCollapse()
                    return true
                }
                val hit = hitAreas.lastOrNull { it.first.contains(event.x, event.y) }
                if (hit != null) {
                    onPhotoClick(hit.second)
                    return true
                }
                // Tipp daneben auf die freie Karte: der Fächer legt sich zusammen.
                if (motion.fanOpen && expandedPhotoIds.isNotEmpty()) {
                    onCollapse()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                ignoreTapsUntilRelease = false
                tapMoved = false
                cancelLongPress()
            }
        }
        return false
    }
}
