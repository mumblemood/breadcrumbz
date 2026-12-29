package de.breadcrumbz.app.ui.trips

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.text.TextPaint
import androidx.core.graphics.withSave
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.util.LinePoint
import de.breadcrumbz.app.domain.util.LoopStation
import de.breadcrumbz.app.domain.util.TripDay
import de.breadcrumbz.app.domain.util.calmLines
import de.breadcrumbz.app.ui.map.CityRoutes
import de.breadcrumbz.app.ui.map.LegPainter
import de.breadcrumbz.app.ui.map.TrackPath
import de.breadcrumbz.app.ui.map.TrackStyle
import de.breadcrumbz.app.ui.map.screenPathOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log2

/** Breite einer ganzseitigen Kartenseite in Einheiten. */
internal const val BOOK_PAGE_WIDTH = 800f

/** Was die Karten im Fotobuch zeigen. An- und Abreise sind schon weggelassen. */
class BookRoute(
    /** Pins der Reise; sie bestimmen den Ausschnitt, werden aber nicht gezeichnet. */
    val stops: List<Stop>,
    /** Zusammenhängende Stücke der ruhigen Vorschau-Linie (Titelbild). */
    val runs: List<List<Stop>>,
    /** Linien wie auf der großen Karte (Doppelseite). */
    val tracks: List<TrackPath>,
    val cities: CityRoutes,
    val days: List<TripDay>,
)

/**
 * Kartenausschnitt auf Papier. [world]: Breite der ganzen Weltkarte in
 * Bogeneinheiten, [originX]/[originY]: wo ihre linke obere Ecke liegt.
 */
internal class BookView(
    val width: Float,
    val height: Float,
    val world: Double,
    val originX: Double,
    val originY: Double,
) {
    fun point(latitude: Double, longitude: Double): LinePoint {
        val tiles = MapView.getTileSystem()
        return LinePoint(
            (tiles.getX01FromLongitude(longitude) * world + originX).toFloat(),
            (tiles.getY01FromLatitude(latitude) * world + originY).toFloat(),
        )
    }
}

/** Passt die Punkte in [area] ein; die Karte selbst füllt [width] × [height] ganz. */
internal fun bookView(points: List<GeoPoint>, width: Float, height: Float, area: RectF): BookView {
    val tiles = MapView.getTileSystem()
    val xs = points.map { tiles.getX01FromLongitude(it.longitude) }
    val ys = points.map { tiles.getY01FromLatitude(it.latitude) }
    val spanX = (xs.max() - xs.min()).coerceAtLeast(1e-9)
    val spanY = (ys.max() - ys.min()).coerceAtLeast(1e-9)
    val world = minOf(area.width() / spanX, area.height() / spanY)
        // Mindestens so groß wie der Bogen, damit oben und unten nichts leer bleibt.
        .coerceIn(maxOf(width, height).toDouble(), MAX_WORLD)
    val originY = area.centerY() - (ys.max() + ys.min()) / 2.0 * world
    return BookView(
        width = width,
        height = height,
        world = world,
        originX = area.centerX() - (xs.max() + xs.min()) / 2.0 * world,
        originY = originY.coerceIn(height - world, 0.0),
    )
}

/** Etwa Zoomstufe 13: Eine Reise an nur einem Ort zeigt noch die Umgebung. */
private const val MAX_WORLD = 256.0 * 8192

/** Lädt und zeichnet die Kartenteile für das PDF. */
internal class BookMapTiles(private val filter: ColorFilter?, private val background: Int) {
    internal class Tile(val bitmap: Bitmap, val area: RectF)

    class Loaded internal constructor(
        private val tiles: List<Tile>,
        val complete: Boolean,
        private val filter: ColorFilter?,
        private val background: Int,
    ) {
        /** Leinwand in Bogeneinheiten. */
        fun draw(canvas: Canvas) {
            canvas.drawColor(background)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter }
            tiles.forEach { canvas.drawBitmap(it.bitmap, null, it.area, paint) }
        }
    }

    private val source = standardTiles()

    /** Dieselbe Ablage wie die Karte in der App: Gesehenes wird nicht neu geladen. */
    private val store = SqlTileWriter()

    /**
     * Holt alle Teile für [view]. [pixelsPerUnit]: Druckauflösung. Die Karte wird
     * zwei- bis vierfach vergrößert, sonst wären die Ortsnamen auf Papier winzig.
     */
    suspend fun load(view: BookView, pixelsPerUnit: Float): Loaded = coroutineScope {
        val zoom = floor(log2(view.world * pixelsPerUnit / 256 / 2)).toInt().coerceIn(0, 17)
        val count = 1 shl zoom
        val size = view.world / count
        val columns = floor(-view.originX / size).toInt()..floor((view.width - view.originX) / size).toInt()
        val rows = floor(-view.originY / size).toInt().coerceAtLeast(0)..
            floor((view.height - view.originY) / size).toInt().coerceAtMost(count - 1)
        val wanted = rows.flatMap { row -> columns.map { it to row } }
        val found = mutableListOf<Tile>()
        var failures = 0
        // Nur zwei auf einmal und nach ein paar Fehlern gar nicht mehr: schont den
        // freien Kartendienst und wartet ohne Netz nicht ewig.
        wanted.chunked(2).forEach { pair ->
            val online = failures < 4
            pair.map { (column, row) ->
                async(Dispatchers.IO) {
                    val index = MapTileIndex.getTileIndex(zoom, Math.floorMod(column, count), row)
                    val bitmap = stored(index) ?: if (online) download(index) else null
                    bitmap?.let {
                        val left = view.originX + column * size
                        val top = view.originY + row * size
                        Tile(it, RectF(left.toFloat(), top.toFloat(), (left + size).toFloat(), (top + size).toFloat()))
                    }
                }
            }.awaitAll().forEach { if (it != null) found.add(it) else failures++ }
        }
        Loaded(found, found.size == wanted.size, filter, background)
    }

    private fun stored(index: Long): Bitmap? = try {
        (store.loadTile(source, index) as? BitmapDrawable)?.bitmap
    } catch (_: Exception) {
        null
    }

    private fun download(index: Long): Bitmap? {
        val connection = try {
            URL(source.getTileURLString(index)).openConnection() as HttpURLConnection
        } catch (_: Exception) {
            return null
        }
        return try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", Configuration.getInstance().userAgentValue)
            if (connection.responseCode != 200) return null
            val bytes = connection.inputStream.use { it.readBytes() }
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            runCatching {
                store.saveFile(source, index, ByteArrayInputStream(bytes), System.currentTimeMillis() + KEEP_MILLIS)
            }
            bitmap
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val KEEP_MILLIS = 7L * 24 * 60 * 60 * 1_000
    }
}

/** Die ruhige Linie der Reisevorschau, wie auf der Kachel in der Reiseliste. */
internal fun drawPreviewRoute(canvas: Canvas, view: BookView, runs: List<List<Stop>>, unit: Float) {
    val path = Path()
    runs.forEach { run ->
        calmLines(run.map { LoopStation(it.latitude, it.longitude) }).forEach { line ->
            path.addCalmLine(line.map { view.point(it.latitude, it.longitude) }, minGap = 7f * unit)
        }
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    paint.color = 0xFFFFFFFF.toInt()
    paint.strokeWidth = 5.5f * unit
    canvas.drawPath(path, paint)
    paint.color = 0xFF111111.toInt()
    paint.strokeWidth = 2.5f * unit
    canvas.drawPath(path, paint)
}

/** Dieselben Linien wie auf der großen Karte: Straße, Fußspuren oder Striche. */
internal fun drawTracks(canvas: Canvas, view: BookView, route: BookRoute) {
    val painter = LegPainter()
    val world = view.world / TRACK_SCALE
    val gathered = route.cities.cities.filter { it.isSmall(world, SCREEN_WIDTH) }
    fun draw(points: List<GeoPoint>, style: TrackStyle, subtle: Boolean = false) {
        screenPathOf(points).visibleRuns(
            view.originX / TRACK_SCALE, view.originY / TRACK_SCALE, world,
            -100.0, -100.0, view.width / TRACK_SCALE + 100.0, view.height / TRACK_SCALE + 100.0,
        ).forEach { run ->
            painter.draw(canvas, run.xs, run.ys, style, subtle, SCREEN_DENSITY, null, run.startLength)
        }
    }
    canvas.withSave {
        scale(TRACK_SCALE, TRACK_SCALE)
        // Gestrichelte Stücke liegen unter Straßen und Fußspuren.
        route.tracks.sortedBy { it.style != TrackStyle.DASHED }
            .filterNot { track -> gathered.any { track.key in it.keys } }
            .forEach { draw(it.points, it.style, it.subtle) }
        gathered.forEach { draw(it.points, it.style) }
    }
}

/** Die Linien sind für einen Handybildschirm bemessen; so breit wird ein Bildpunkt davon. */
private const val TRACK_SCALE = 0.42f
private const val SCREEN_WIDTH = 1_080
private const val SCREEN_DENSITY = 2.75f

/** Ein Schild auf der Karte: ein Tag oder mehrere Tage am selben Fleck. */
internal class DayTag(
    val first: Int,
    val last: Int,
    val kilometers: Double,
    val transitKilometers: Double,
    val x: Float,
    val y: Float,
) {
    val title: String get() = if (first == last) "Tag $first" else "Tag $first–$last"

    /** Transit zählt wie überall extra. Null, wenn man am Ort geblieben ist. */
    val distance: String?
        get() = listOfNotNull(
            kilometers.takeIf { it >= 0.1 }?.let(::kilometerText),
            transitKilometers.takeIf { it >= 0.1 }?.let { "${kilometerText(it)} Transit" },
        ).joinToString(" + ").ifEmpty { null }
}

/**
 * Fasst aufeinanderfolgende Tage zusammen, deren Schilder sich sonst verdecken
 * würden – immer zuerst die beiden, die am dichtesten beieinander liegen.
 * Tage ohne Pin zählen zum Ort davor: Dort ist man geblieben.
 */
internal fun dayTags(days: List<TripDay>, length: Int?, view: BookView): List<DayTag> {
    val tags = days.mapIndexed { index, day ->
        val point = view.point(day.end.latitude, day.end.longitude)
        val last = days.getOrNull(index + 1)?.let { it.number - 1 } ?: length ?: day.number
        DayTag(day.number, maxOf(day.number, last), day.kilometers, day.transitKilometers, point.x, point.y)
    }.toMutableList()
    while (tags.size > 1) {
        val gap = { at: Int -> hypot(tags[at].x - tags[at + 1].x, tags[at].y - tags[at + 1].y) }
        val closest = (0 until tags.size - 1).minBy(gap)
        if (gap(closest) >= TAG_GAP && tags.size <= MAX_TAGS) break
        val a = tags[closest]
        val b = tags.removeAt(closest + 1)
        tags[closest] = DayTag(
            a.first, b.last, a.kilometers + b.kilometers, a.transitKilometers + b.transitKilometers, b.x, b.y,
        )
    }
    return tags
}

private const val TAG_GAP = 105f
private const val MAX_TAGS = 40

/**
 * Schilder mit Tag und Kilometern neben der Route. Jedes sucht sich rund um
 * sein Tagesziel den Platz, an dem es am wenigsten von der Route ([line])
 * verdeckt; der Falz in der Mitte ([fold]) und [blocked] bleiben frei.
 */
internal fun drawDayTags(
    canvas: Canvas,
    tags: List<DayTag>,
    view: BookView,
    line: List<LinePoint>,
    fold: Float,
    blocked: List<RectF>,
    titlePaint: TextPaint,
    distancePaint: TextPaint,
) {
    val title = TextPaint(titlePaint).apply { textAlign = Paint.Align.CENTER }
    val distance = TextPaint(distancePaint).apply { textAlign = Paint.Align.CENTER }
    val taken = (blocked + RectF(fold - 26f, 0f, fold + 26f, view.height)).toMutableList()
    val dots = tags.map { RectF(it.x - 9f, it.y - 9f, it.x + 9f, it.y + 9f) }

    // Ein Punkt je Stück Weg genügt, um zu merken, ob ein Schild die Route verdeckt.
    val way = mutableListOf<LinePoint>()
    line.forEach { point ->
        val last = way.lastOrNull()
        if (last == null || hypot(point.x - last.x, point.y - last.y) >= 8f) way.add(point)
    }

    val placed = tags.map { tag ->
        val distanceText = tag.distance
        val width = maxOf(title.measureText(tag.title), distanceText?.let(distance::measureText) ?: 0f) + 24f
        val height = if (distanceText != null) 62f else 40f
        val spots = listOf(24f, 58f, 100f).flatMap { reach ->
            SIDES.map { (sideX, sideY) ->
                val x = tag.x + sideX * (reach + width / 2f)
                val y = tag.y + sideY * (reach + height / 2f)
                RectF(x - width / 2f, y - height / 2f, x + width / 2f, y + height / 2f)
            }
        }
        val best = spots.withIndex().minBy { (index, spot) ->
            val covered = taken.sumOf { overlap(it, spot) } + 2.0 * dots.sumOf { overlap(it, spot) }
            val inside = RectF(MARGIN, MARGIN, view.width - MARGIN, view.height - MARGIN)
            val outside = spot.width().toDouble() * spot.height() - overlap(inside, spot)
            val hiddenRoute = way.count { spot.contains(it.x, it.y) }
            // Bei gleichem Platz gewinnt der nächste.
            covered + 400.0 * hiddenRoute + 3.0 * outside + index * 6.0
        }.value
        taken.add(best)
        Triple(tag, best, distanceText)
    }

    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = TAG_INK
        strokeWidth = 2f
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TAG_PAPER }
    val edge = Paint(ink).apply { style = Paint.Style.STROKE }
    placed.forEach { (tag, spot, _) ->
        val x = tag.x.coerceIn(spot.left, spot.right)
        val y = tag.y.coerceIn(spot.top, spot.bottom)
        canvas.drawLine(tag.x, tag.y, x, y, ink)
        canvas.drawCircle(tag.x, tag.y, 5f, ink)
    }
    placed.forEach { (tag, spot, distanceText) ->
        canvas.drawRoundRect(spot, 7f, 7f, fill)
        canvas.drawRoundRect(spot, 7f, 7f, edge)
        canvas.drawText(tag.title, spot.centerX(), spot.top + 29f, title)
        if (distanceText != null) canvas.drawText(distanceText, spot.centerX(), spot.bottom - 11f, distance)
    }
}

/** Rechts, links, oben, unten und die vier Ecken. */
private val SIDES = listOf(
    1f to 0f, -1f to 0f, 0f to -1f, 0f to 1f, 1f to -1f, -1f to -1f, 1f to 1f, -1f to 1f,
)

/** So viel kann beim Beschneiden im Druck wegfallen, plus Luft. */
private const val MARGIN = 44f
private const val TAG_INK = 0xFF2E241C.toInt()
private const val TAG_PAPER = 0xF2FBF4E4.toInt()

private fun overlap(a: RectF, b: RectF): Double {
    val width = minOf(a.right, b.right) - maxOf(a.left, b.left)
    val height = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
    return if (width > 0 && height > 0) width.toDouble() * height else 0.0
}
