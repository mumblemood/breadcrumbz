package de.breadcrumbz.app.ui.trips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withSave
import de.breadcrumbz.app.R
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.domain.model.BookFormat
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.PAGE_UNITS
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.PhotoCrop
import de.breadcrumbz.app.domain.model.photoWindow
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.map.PolaroidFormat
import de.breadcrumbz.app.ui.theme.FontChoice
import de.breadcrumbz.app.ui.theme.fontSetOf
import de.breadcrumbz.app.ui.theme.iconRes
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zeichnet das Tagebuch für das PDF: dieselben Bildteile und Maße wie
 * [DiaryBook], aber ohne Bedienelemente und als linke und rechte Druckseiten. Alles in Seiteneinheiten, die
 * Leinwand ist passend skaliert. Nicht vom Haupt-Thread benutzen.
 */
internal class DiaryPdfRenderer(
    context: Context,
    /** Schrift der Reise, wie im Buch. */
    font: FontChoice,
    private val format: BookFormat,
    /** Zweiter Wert: So viele Bildpunkte braucht die längere Seite höchstens. */
    private val loadPhoto: (Photo, Int) -> Bitmap?,
) {
    /** Breite einer randlosen Seite (Karte, Foto) in Einheiten. */
    val mapWidth: Float = if (format == BookFormat.SQUARE) 1_000f else BOOK_PAGE_WIDTH
    private val mapHeight = mapWidth * format.ratio

    /**
     * A5 übernimmt die Seite aus der App. Größere Formate bekommen breitere
     * Zeilen statt nur größerer Schrift.
     */
    private val wide = format != BookFormat.A5
    private val contentWidth = if (wide) WIDE_CONTENT else PAGE_UNITS
    private val textRight = contentWidth - (PAGE_UNITS - TEXT_RIGHT)
    private val pageCenter = contentWidth / 2f
    private val photosPerPage = if (format == BookFormat.SQUARE) 4 else 6
    private val coverTitleWidth = (mapWidth - 220f).toInt()
    private val coverPhotoCenter = if (format == BookFormat.SQUARE) 800f else 865f
    private val coverPhotoHeight = if (format == BookFormat.SQUARE) 240f else 310f

    private val resources = context.resources
    private val fonts = DiaryFonts(context)
    private val decorPainter = PageDecorPainter(context)
    private val paper = sprite(R.drawable.diary_page)

    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = RULE
        strokeWidth = 2f
    }
    private val fontSet = fontSetOf(font)
    private val titlePaint = when (font) {
        FontChoice.HANDSCHRIFT -> fonts.paint(R.font.montez, null, TITLE_SIZE, INK)
        FontChoice.NOTIZ -> fonts.paint(R.font.patrick_hand, null, TITLE_SIZE, INK)
        FontChoice.BUCH -> fonts.paint(R.font.lora, "'wght' 400", TITLE_SIZE, INK)
        FontChoice.SCHREIBMASCHINE -> fonts.paint(R.font.courier_prime, null, TITLE_SIZE, INK)
        FontChoice.SCHLICHT -> fonts.paint(R.font.nunito, "'wght' 400", TITLE_SIZE, INK)
    }.apply { textSize *= fontSet.diaryTitleScale }
    private val bodyPaint = when (font) {
        FontChoice.HANDSCHRIFT, FontChoice.SCHLICHT -> fonts.paint(R.font.nunito, "'wght' 500", BODY_SIZE, INK)
        FontChoice.NOTIZ -> fonts.paint(R.font.patrick_hand, null, BODY_SIZE, INK)
        FontChoice.BUCH -> fonts.paint(R.font.lora, "'wght' 500", BODY_SIZE, INK)
        FontChoice.SCHREIBMASCHINE -> fonts.paint(R.font.courier_prime, null, BODY_SIZE, INK)
    }.apply { textSize *= fontSet.bodyScale }
    private val metaPaint = TextPaint(bodyPaint).apply {
        color = META
        textSize = META_SIZE * fontSet.bodyScale
        textSkewX = -0.2f
    }
    private val captionPaint =
        fonts.paint(fontSet.captionRes, fontSet.captionVariation, 25f * fontSet.titleScale, INK)

    /** Grundlinie der Zeile mit Zeit und Ort. */
    private val metaBaseline = META_CENTER - (metaPaint.ascent() + metaPaint.descent()) / 2f

    private fun sprite(@DrawableRes id: Int): Bitmap =
        BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })

    /**
     * Eine Druckseite, [width] Einheiten breit. [draw] malt sie;
     * es muss wissen, ob sie im Buch links oder rechts liegt.
     */
    class Page(val width: Float, val height: Float, val draw: (Canvas, Boolean) -> Unit)

    /**
     * Seite mit Papier, darauf der Inhalt in Handy-Maßen ([contentWidth] × [height]).
     * Er sitzt zum Außenrand versetzt, damit im Falz nichts verschwindet.
     */
    private fun paperPage(height: Float, draw: (Canvas) -> Unit): Page {
        val width = maxOf(height / format.ratio, contentWidth + MIN_SPARE)
        return Page(width, width * format.ratio) { canvas, left ->
            drawPaper(canvas, width, width * format.ratio, left)
            val spare = width - contentWidth
            canvas.withSave {
                translate(spare * if (left) 0.36f else 0.64f, (width * format.ratio - height) / 2f)
                draw(this)
            }
        }
    }

    /** Leere Seite vor der Rückseite, damit die letzte Innenseite rechts liegt. */
    fun emptyPage(height: Float, sources: List<String> = emptyList()) = paperPage(height) { canvas ->
        drawRules(canvas, CONTINUED_BASELINE, height - sourcesHeight(sources))
        drawSources(canvas, sources, height)
    }

    /** Quellen und Lizenzen: klein, ganz unten auf der letzten Innenseite, über der Seitenzahl. */
    private fun drawSources(canvas: Canvas, sources: List<String>, height: Float) {
        val paint = centered(metaPaint, SOURCE_SCALE)
        sources.asReversed().forEachIndexed { index, line ->
            canvas.drawText(line, pageCenter, height - SOURCES_FROM_BOTTOM - index * SOURCE_STEP, paint)
        }
    }

    private fun sourcesHeight(sources: List<String>) = sources.size * SOURCE_STEP

    /** Seitenzahl unten außen. Auf der Karte ([onMap]) liegt sie auf einem Papierschild. */
    fun drawPageNumber(canvas: Canvas, page: Page, number: Int, left: Boolean, onMap: Boolean) {
        // Auf jedem Format gleich groß gedruckt.
        val unit = page.width / BOOK_PAGE_WIDTH * BookFormat.A5.widthMm / format.widthMm
        val paint = centered(metaPaint, 1f).apply {
            textSize = 25f * unit
            textSkewX = 0f
        }
        val x = if (left) 62f * unit else page.width - 62f * unit
        val y = page.height - 38f * unit
        if (onMap) {
            val half = paint.measureText("$number") / 2f + 13f * unit
            canvas.drawRoundRect(
                x - half, y - 27f * unit, x + half, y + 10f * unit, 7f * unit, 7f * unit,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FBF4E4.toInt() },
            )
        }
        canvas.drawText("$number", x, y, paint)
    }

    /**
     * Rückseite mit den Zahlen der Reise. Die Karte läuft vom Titelbild aus
     * weiter: Aufgeklappt liegt die Rückseite links daneben ([backView]).
     */
    fun backCover(recap: TripRecap?, map: BookMapTiles.Loaded?) = Page(mapWidth, mapHeight) draw@{ canvas, left ->
        val height = mapHeight
        if (map != null) map.draw(canvas) else drawPaper(canvas, mapWidth, height, left)
        if (recap == null) return@draw
        val days = recap.days?.let { if (it == 1) "1 Tag unterwegs" else "$it Tage unterwegs" }
        val facts = listOfNotNull(
            recap.places.takeIf { it > 0 }?.let { if (it == 1) "1 Ort" else "$it Orte" },
            recap.totalKilometers.takeIf { it >= 0.1 }?.let(::kilometerText),
            recap.photos.takeIf { it > 0 }?.let { if (it == 1) "1 Foto" else "$it Fotos" },
        ).joinToString(" · ")
        val heading = centered(titlePaint, 1.1f)
        val factsPaint = centered(metaPaint, 1.2f)
        val width = maxOf(days?.let(heading::measureText) ?: 0f, factsPaint.measureText(facts))
        if (width == 0f) return@draw
        val center = mapWidth / 2f
        val card = RectF(center - width / 2f - 45f, height / 2f - 75f, center + width / 2f + 45f, height / 2f + 75f)
        drawPlate(canvas, card)
        if (days != null) canvas.drawText(days, center, card.top + if (facts.isEmpty()) 92f else 72f, heading)
        if (facts.isNotEmpty()) canvas.drawText(facts, center, card.bottom - if (days == null) 66f else 32f, factsPaint)
    }

    /** Ausschnitt für [backCover]: was links neben dem Titelbild [cover] liegt. */
    fun backView(cover: BookView) =
        BookView(cover.width, cover.height, cover.world, cover.originX + cover.width, cover.originY)

    /**
     * Titelbild wie die Kachel in der Reiseliste: Karte mit der ruhigen Route,
     * darauf der Titel und das Titelfoto. [view] kommt aus [coverView].
     */
    fun mapCover(
        title: String,
        period: String?,
        cover: Photo?,
        crop: PhotoCrop?,
        view: BookView,
        map: BookMapTiles.Loaded,
        route: BookRoute,
    ) = Page(mapWidth, mapHeight) { canvas, _ ->
        map.draw(canvas)
        drawPreviewRoute(canvas, view, route.runs, unit = 2f)

        val center = mapWidth / 2f
        val block = coverTitle(title)
        val card = coverCard(block, period)
        drawPlate(canvas, card)
        canvas.withSave {
            translate(center - coverTitleWidth / 2f, card.top + 40f)
            block.draw(this)
        }
        if (period != null) {
            canvas.drawText(period, center, card.bottom - 24f, centered(metaPaint, 1.2f))
        }

        val bitmap = cover?.let { loadPhoto(it, polaroidSide(canvas)) }
        if (bitmap != null) {
            drawPolaroid(canvas, bitmap, center, coverPhotoCenter, 470f, coverPhotoHeight, -3f, crop)
            bitmap.recycle()
        }
    }

    /** Titel für das Titelbild: möglichst eine Zeile, sonst zwei. */
    private fun coverTitle(title: String): StaticLayout {
        val name = title.ifBlank { "Reisetagebuch" }
        val paint = TextPaint(titlePaint).apply { textSize *= 1.7f }
        val width = paint.measureText(name)
        if (width > coverTitleWidth) {
            paint.textSize *= (coverTitleWidth * 0.98f / width).coerceAtLeast(0.6f)
        }
        return StaticLayout.Builder.obtain(name, 0, name.length, paint, coverTitleWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    private fun coverCard(block: StaticLayout, period: String?): RectF =
        RectF(80f, 84f, mapWidth - 80f, 84f + 46f + block.height + if (period != null) 58f else 24f)

    /** Ausschnitt für [mapCover]: Die Route liegt zwischen Titel und Foto. */
    fun coverView(title: String, period: String?, route: BookRoute, withPhoto: Boolean): BookView {
        val height = mapHeight
        val bottom = if (withPhoto) coverPhotoCenter - coverPhotoHeight / 2f - 60f else height - 130f
        return bookView(
            route.stops.map { GeoPoint(it.latitude, it.longitude) },
            mapWidth, height, RectF(100f, coverCard(coverTitle(title), period).bottom + 50f, mapWidth - 100f, bottom),
        )
    }

    /** Ausschnitt für [mapSpread], über beide Seiten. */
    fun spreadView(route: BookRoute): BookView {
        val height = mapHeight
        val points = route.stops.map { GeoPoint(it.latitude, it.longitude) } + route.tracks.flatMap { it.points }
        return bookView(points, mapWidth * 2f, height, RectF(150f, 240f, mapWidth * 2f - 150f, height - 130f))
    }

    /** Die Karte als Doppelseite: ohne Pins, mit Tagen und Kilometern. */
    fun mapSpread(
        recap: TripRecap?,
        view: BookView,
        map: BookMapTiles.Loaded,
        route: BookRoute,
    ): List<Page> {
        fun draw(canvas: Canvas) {
            map.draw(canvas)
            if (route.tracks.isEmpty()) {
                drawPreviewRoute(canvas, view, route.runs, unit = 2.4f)
            } else {
                drawTracks(canvas, view, route)
            }
            val facts = listOfNotNull(
                recap?.days?.let { if (it == 1) "1 Tag" else "$it Tage" },
                recap?.takeIf { it.kilometers.isNotEmpty() }?.let { "${kilometerText(it.totalKilometers)} Luftlinie" },
                recap?.takeIf { it.transitKilometers > 0.0 }?.let { "${kilometerText(it.transitKilometers)} Transit" },
            ).joinToString(" · ")
            val factsPaint = centered(metaPaint, 1.1f)
            val heading = centered(titlePaint, 1f)
            val cardWidth = maxOf(heading.measureText(ROUTE_TITLE), factsPaint.measureText(facts)) + 70f
            val card = RectF(60f, 60f, 60f + cardWidth, if (facts.isEmpty()) 150f else 186f)
            drawDayTags(
                canvas, dayTags(route.days, recap?.days, view), view,
                line = route.tracks.flatMap { it.points }.map { view.point(it.latitude, it.longitude) },
                fold = mapWidth, blocked = listOf(card),
                titlePaint = TextPaint(captionPaint).apply { textSize *= 1.25f },
                distancePaint = TextPaint(metaPaint).apply {
                    textSize *= 0.95f
                    textSkewX = 0f
                },
            )
            drawPlate(canvas, card)
            canvas.drawText(ROUTE_TITLE, card.centerX(), card.top + 64f, heading)
            if (facts.isNotEmpty()) canvas.drawText(facts, card.centerX(), card.bottom - 26f, factsPaint)
        }
        return listOf(
            Page(mapWidth, mapHeight) { canvas, _ -> draw(canvas) },
            Page(mapWidth, mapHeight) { canvas, _ ->
                canvas.translate(-mapWidth, 0f)
                draw(canvas)
            },
        )
    }

    private fun centered(paint: TextPaint, scale: Float) = TextPaint(paint).apply {
        textSize *= scale
        textAlign = Paint.Align.CENTER
    }

    /** Papierschild mit doppeltem Tintenrand. */
    private fun drawPlate(canvas: Canvas, area: RectF) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0x38000000
        canvas.drawRoundRect(area.left + 2f, area.top + 5f, area.right + 2f, area.bottom + 5f, 10f, 10f, paint)
        paint.color = PLATE
        canvas.drawRoundRect(area, 10f, 10f, paint)
        paint.color = INK
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        canvas.drawRoundRect(area, 10f, 10f, paint)
        paint.strokeWidth = 1f
        canvas.drawRoundRect(area.left + 7f, area.top + 7f, area.right - 7f, area.bottom - 7f, 6f, 6f, paint)
    }

    /** Titelseite einer Reise ohne Pins, also ohne Karte. */
    fun titlePage(title: String, period: String?, cover: Photo?, crop: PhotoCrop?, height: Float) = paperPage(height) { canvas ->
        val name = title.ifBlank { "Reisetagebuch" }
        val paint = TextPaint(titlePaint).apply { textSize *= 1.64f }
        val block = StaticLayout.Builder
            .obtain(name, 0, name.length, paint, (textRight - TEXT_X).toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(4)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        val top = height * 0.16f
        canvas.withSave {
            translate(TEXT_X, top)
            block.draw(this)
        }
        var y = top + block.height + 40f
        if (period != null) {
            val periodPaint = TextPaint(metaPaint).apply {
                textSize *= 1.25f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(period, pageCenter, y, periodPaint)
        }
        y += 50f
        val bitmap = cover?.let { loadPhoto(it, polaroidSide(canvas)) }
        if (bitmap != null) {
            drawPolaroid(canvas, bitmap, pageCenter, (y + height - 60f) / 2f, 460f, height - 60f - y - 70f, -2f, crop)
            bitmap.recycle()
        }
    }

    /** Buchseite eines Eintrags und Fortsetzungen für langen Text. */
    fun entryPages(
        entry: Entry,
        place: String?,
        weather: Weather?,
        photos: List<Photo>,
        crops: Map<String, PhotoCrop>,
        stickers: Boolean,
        fallbackHeight: Float,
    ): List<Page> {
        val decor = PageDecor.decode(entry.pageDecor)
        // Auf dieser Seitenhöhe wurden die Sticker geklebt – nur so sitzen sie richtig.
        val height = entryHeight(decor, fallbackHeight)
        // Auf breiteren Seiten wandern die Sticker mit, bleiben aber gleich groß.
        val items = decor.items.map { it.copy(x = it.x * contentWidth / PAGE_UNITS) }
        val lines = bodyLines(entry.body)
        val bodyBottom = if (photos.isEmpty()) {
            height - LAST_RULE_FROM_BOTTOM
        } else {
            height - PHOTOS_BOTTOM_FROM_BOTTOM - PHOTOS_HEIGHT
        }
        val firstCount = linesBetween(BODY_BASELINE, bodyBottom)
        val rest = lines.drop(firstCount)
        val restCount = linesBetween(CONTINUED_BASELINE, height - LAST_RULE_FROM_BOTTOM)

        return buildList {
            add(
                paperPage(height) { canvas ->
                    canvas.drawLine(TEXT_X, FIRST_RULE, textRight, FIRST_RULE, rulePaint)
                    drawRules(canvas, BODY_BASELINE, height)
                    drawHead(canvas, entry, place)
                    if (weather != null) drawWeather(canvas, weather)
                    drawLines(canvas, lines.take(firstCount), BODY_BASELINE)
                    drawStacks(canvas, photos, crops, height)
                    if (stickers) decorPainter.draw(canvas, items, PAGE_UNITS, height)
                },
            )
            rest.chunked(restCount).forEach { part ->
                add(
                    paperPage(height) { canvas ->
                        drawRules(canvas, CONTINUED_BASELINE, height)
                        drawLines(canvas, part, CONTINUED_BASELINE)
                    },
                )
            }
        }
    }

    /**
     * Fotoseiten eines Eintrags, jede mit ihrem ersten Foto. Im Buch blättert man
     * durch den Stapel; auf Papier geht das nicht.
     */
    fun photoPages(
        entry: Entry,
        photos: List<Photo>,
        crops: Map<String, PhotoCrop>,
        fallbackHeight: Float,
    ): List<Pair<Photo, Page>> {
        if (photos.size < 2) return emptyList()
        val height = entryHeight(PageDecor.decode(entry.pageDecor), fallbackHeight)
        return photos.chunked(photosPerPage).map { part ->
            part.first() to paperPage(height) { canvas -> drawPhotoGrid(canvas, part, crops, height) }
        }
    }

    /** Seitenhöhe; [phone]: wie im Buch auf diesem Handy, gilt nur für A5. */
    fun pageHeight(phone: Float): Float = if (wide) WIDE_PAGE * format.ratio else phone

    /** Ein Foto randlos auf einer eigenen Seite. */
    fun fullPhotoPage(photo: Photo, crop: PhotoCrop) = Page(mapWidth, mapHeight) draw@{ canvas, left ->
        drawPaper(canvas, mapWidth, mapHeight, left)
        val side = (maxOf(canvas.width, canvas.height) * 1.4f).toInt().coerceAtMost(FULL_SIDE)
        val bitmap = loadPhoto(photo, side) ?: return@draw
        drawPhoto(canvas, bitmap, RectF(0f, 0f, mapWidth, mapHeight), crop)
        bitmap.recycle()
    }

    private fun polaroidSide(canvas: Canvas) = minOf(canvas.width, POLAROID_SIDE)

    /** Malt den Ausschnitt [crop] in [area]; was über das Foto hinausragt, bleibt frei. */
    private fun drawPhoto(canvas: Canvas, bitmap: Bitmap, area: RectF, crop: PhotoCrop) {
        val window = photoWindow(bitmap.width, bitmap.height, area.width() / area.height(), crop)
        val scale = area.width() / window.width
        val left = area.left - window.left * scale
        val top = area.top - window.top * scale
        canvas.withSave {
            clipRect(area)
            drawBitmap(bitmap, null, RectF(left, top, left + bitmap.width * scale, top + bitmap.height * scale), smooth)
        }
    }

    private fun entryHeight(decor: PageDecor, fallback: Float): Float =
        if (wide) fallback else decor.pageHeight.takeIf { it > 0f }?.let(::usableDiaryHeight) ?: fallback

    /** „Reise-Rückblick“: die Reise in Zahlen, wie auf der letzten Seite im Buch. */
    fun recapPage(recap: TripRecap, height: Float, sources: List<String>) = paperPage(height) { canvas ->
        canvas.drawLine(TEXT_X, FIRST_RULE, textRight, FIRST_RULE, rulePaint)
        drawRules(canvas, BODY_BASELINE, height - sourcesHeight(sources))
        drawSources(canvas, sources, height)
        canvas.drawText("Reise-Rückblick", TEXT_X, TITLE_BASELINE, titlePaint)
        canvas.drawText(recapDates(recap), TEXT_X, metaBaseline, metaPaint)
        var baseline = BODY_BASELINE
        recapRows(recap).forEach { row ->
            val mode = row.mode
            if (mode != null) drawIcon(canvas, mode.iconRes(), TEXT_X + 18f, baseline - 13f, 34f)
            canvas.drawText(row.label, TEXT_X + if (mode != null) 66f else 0f, baseline, bodyPaint)
            canvas.drawText(row.value, textRight - bodyPaint.measureText(row.value), baseline, bodyPaint)
            baseline += RULE_STEP
        }
        if (recap.hasDistance) {
            canvas.drawText("Luftlinie von Pin zu Pin, ohne An- und Abreise", TEXT_X, baseline, metaPaint)
        }
    }

    private fun linesBetween(firstBaseline: Float, bottom: Float): Int =
        (((bottom - firstBaseline) / RULE_STEP).toInt() + 1).coerceAtLeast(1)

    private fun bodyLines(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val layout = StaticLayout.Builder
            // Etwas Luft: Auf dem Handy passt durch Runden manchmal ein Wort mehr
            // in die Zeile, und die Sticker sollen über demselben Text liegen.
            .obtain(text, 0, text.length, bodyPaint, (textRight - TEXT_X).toInt() + 10)
            .build()
        return (0 until layout.lineCount).map { line ->
            text.substring(layout.getLineStart(line), layout.getLineEnd(line)).trimEnd()
        }
    }

    /**
     * Papier bis an den Rand: der glatte Teil der Buchseite, ohne ihre runden
     * Ecken. Zum Falz hin wird es etwas dunkler; linke Seiten sind gespiegelt.
     */
    private fun drawPaper(canvas: Canvas, width: Float, height: Float, left: Boolean) {
        canvas.drawColor(PAPER)
        canvas.withSave {
            if (left) scale(-1f, 1f, width / 2f, 0f)
            drawBitmap(paper, Rect(26, 40, 640, 1140), RectF(0f, 0f, width, height), smooth)
            val fold = width * 0.07f
            drawRect(
                0f, 0f, fold, height,
                Paint().apply {
                    shader = LinearGradient(0f, 0f, fold, 0f, 0x2E5A3C1E, 0x005A3C1E, Shader.TileMode.CLAMP)
                },
            )
        }
    }

    private fun drawRules(canvas: Canvas, firstBaseline: Float, height: Float) {
        var y = firstBaseline + RULE_BELOW_BASELINE
        while (y <= height - LAST_RULE_FROM_BOTTOM + 1f) {
            canvas.drawLine(TEXT_X, y, textRight, y, rulePaint)
            y += RULE_STEP
        }
    }

    private fun drawHead(canvas: Canvas, entry: Entry, place: String?) {
        if (entry.title.isNotBlank()) {
            // Lange Titel werden kleiner statt abgeschnitten.
            val paint = TextPaint(titlePaint)
            val available = textRight - TEXT_X
            val width = paint.measureText(entry.title)
            if (width > available) paint.textSize = (paint.textSize * available / width).coerceAtLeast(30f)
            val title = TextUtils.ellipsize(entry.title, paint, available, TextUtils.TruncateAt.END)
            canvas.drawText(title.toString(), TEXT_X, TITLE_BASELINE, paint)
        }
        val baseline = metaBaseline
        var x = TEXT_X
        entry.entryAt?.let { time ->
            val text = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY).format(Date(time))
            drawIcon(canvas, R.drawable.ic_clock, x, META_CENTER, 22f)
            canvas.drawText(text, x + 30f, baseline, metaPaint)
            x += 30f + metaPaint.measureText(text) + 26f
        }
        if (!place.isNullOrBlank()) {
            drawIcon(canvas, R.drawable.ic_stop_marker, x, META_CENTER, 22f)
            val text = TextUtils.ellipsize(place, metaPaint, textRight - x - 28f, TextUtils.TruncateAt.END)
            canvas.drawText(text.toString(), x + 28f, baseline, metaPaint)
        }
    }

    /** Symbol und Temperatur oben rechts, bündig mit dem Text. */
    private fun drawWeather(canvas: Canvas, weather: Weather) {
        val paint = TextPaint(metaPaint).apply { textSize = WEATHER_SIZE }
        val text = weather.temperatureText
        val x = textRight - paint.measureText(text)
        canvas.drawText(text, x, WEATHER_CENTER - (paint.ascent() + paint.descent()) / 2f, paint)
        drawIcon(canvas, weatherIcon(weather), x - 8f - WEATHER_ICON, WEATHER_CENTER, WEATHER_ICON)
    }

    private fun drawIcon(canvas: Canvas, @DrawableRes id: Int, left: Float, centerY: Float, size: Float) {
        val icon = ResourcesCompat.getDrawable(resources, id, null)?.mutate() ?: return
        icon.setTint(META)
        icon.setBounds(0, 0, ICON_PIXELS, ICON_PIXELS)
        canvas.withSave {
            translate(left, centerY - size / 2f)
            scale(size / ICON_PIXELS, size / ICON_PIXELS)
            icon.draw(this)
        }
    }

    private fun drawLines(canvas: Canvas, lines: List<String>, firstBaseline: Float) {
        lines.forEachIndexed { index, line ->
            canvas.drawText(line, TEXT_X, firstBaseline + index * RULE_STEP, bodyPaint)
        }
    }

    /** Fotostapel unten auf der Seite; auf breiten Seiten zwei nebeneinander. */
    private fun drawStacks(canvas: Canvas, photos: List<Photo>, crops: Map<String, PhotoCrop>, height: Float) {
        if (!wide || photos.size < 2) return drawStack(canvas, photos, crops, height, TEXT_X, PHOTOS_WIDTH - 30f)
        val room = (textRight - TEXT_X) / 2f
        photos.withIndex().groupBy({ it.index % 2 }, { it.value }).forEach { (column, part) ->
            drawStack(canvas, part, crops, height, TEXT_X + column * (room + 15f), room - 65f)
        }
    }

    /** Fotostapel mit Büroklammer, wie er im Buch liegt. */
    private fun drawStack(
        canvas: Canvas,
        photos: List<Photo>,
        crops: Map<String, PhotoCrop>,
        height: Float,
        x: Float,
        maxWidth: Float,
    ) {
        if (photos.isEmpty()) return
        val top = height - PHOTOS_BOTTOM_FROM_BOTTOM - PHOTOS_HEIGHT + 18f
        photos.take(4).withIndex().reversed().forEach { (index, photo) ->
            val bitmap = loadPhoto(photo, polaroidSide(canvas)) ?: return@forEach
            val ratio = PolaroidFormat.aspect(bitmap.width, bitmap.height)
            val imageWidth = minOf(260f * ratio, maxWidth)
            val imageHeight = imageWidth / ratio
            val sideways = PolaroidFormat.isSideways(bitmap.width, bitmap.height)
            val width = imageWidth + SIDE + if (sideways) THICK else SIDE
            val fullHeight = imageHeight + SIDE + if (sideways) SIDE else THICK
            val centerX = x + index * 6f + width / 2f
            val centerY = top + fullHeight / 2f
            val tilt = floatArrayOf(-2f, 1.5f, -1f, 2.5f)[index]
            if (photos.size == 1) {
                canvas.withSave {
                    translate(centerX + 6f, centerY + 5f)
                    rotate(tilt + 1.6f)
                    drawCard(this, width, fullHeight)
                }
            }
            drawPolaroid(canvas, bitmap, centerX, centerY, imageWidth, imageHeight, tilt, crops[photo.id])
            if (index == 0) {
                canvas.withSave {
                    translate(centerX, centerY)
                    rotate(tilt)
                    translate(width / 2f - 26f - 22f, -fullHeight / 2f - 18f)
                    drawClip(this)
                }
            }
            bitmap.recycle()
        }
    }

    private fun drawPhotoGrid(canvas: Canvas, photos: List<Photo>, crops: Map<String, PhotoCrop>, height: Float) {
        val columns = if (photos.size == 1) 1 else 2
        val rows = (photos.size + columns - 1) / columns
        val cellWidth = (contentWidth - 60f) / columns
        val cellHeight = (height - 130f) / maxOf(rows, 2)
        // Wenige Fotos stehen mittig auf der Seite statt oben zu kleben.
        val top = (height - cellHeight * rows) / 2f
        photos.forEachIndexed { index, photo ->
            val bitmap = loadPhoto(photo, polaroidSide(canvas)) ?: return@forEachIndexed
            // Ein einzelnes Foto in der letzten Reihe steht in der Mitte.
            val alone = columns == 2 && index == photos.lastIndex && index % 2 == 0
            val centerX = if (alone) pageCenter else 30f + cellWidth * (index % columns + 0.5f)
            val centerY = top + cellHeight * (index / columns + 0.5f)
            val tilt = floatArrayOf(-2f, 1.5f, 1f, -1.5f, -1f, 2f)[index % 6]
            drawPolaroid(
                canvas, bitmap, centerX, centerY,
                cellWidth - 76f, cellHeight - 80f, tilt, crops[photo.id], photo.caption,
            )
            bitmap.recycle()
        }
    }

    /** Polaroid mit Mitte bei ([centerX], [centerY]); das Bild passt in [maxWidth] × [maxHeight]. */
    private fun drawPolaroid(
        canvas: Canvas,
        bitmap: Bitmap,
        centerX: Float,
        centerY: Float,
        maxWidth: Float,
        maxHeight: Float,
        tilt: Float,
        crop: PhotoCrop?,
        caption: String = "",
    ) {
        val ratio = PolaroidFormat.aspect(bitmap.width, bitmap.height)
        // Hochkant: gedrehtes Polaroid, dicker Rand mit Beschriftung rechts.
        val sideways = PolaroidFormat.isSideways(bitmap.width, bitmap.height)
        val imageWidth = minOf(maxWidth, maxHeight * ratio)
        val imageHeight = imageWidth / ratio
        val width = imageWidth + SIDE + if (sideways) THICK else SIDE
        val height = imageHeight + SIDE + if (sideways) SIDE else THICK
        canvas.withSave {
            translate(centerX, centerY)
            rotate(tilt)
            drawCard(this, width, height)
            val left = -width / 2f + SIDE
            val top = -height / 2f + SIDE
            val shown = crop ?: PhotoCrop()
            drawPhoto(
                this, bitmap, RectF(left, top, left + imageWidth, top + imageHeight),
                shown.copy(zoom = shown.zoom.coerceAtLeast(1f)),
            )
            if (caption.isNotBlank()) {
                val room = if (sideways) imageHeight else imageWidth
                val text = TextUtils.ellipsize(caption, captionPaint, room, TextUtils.TruncateAt.END).toString()
                val textWidth = captionPaint.measureText(text)
                if (sideways) {
                    translate(left + imageWidth + THICK / 2f, 0f)
                    rotate(-90f)
                    drawText(text, -textWidth / 2f, 8f, captionPaint)
                } else {
                    drawText(text, left + (imageWidth - textWidth) / 2f, top + imageHeight + THICK / 2f + 8f, captionPaint)
                }
            }
        }
    }

    /** Leere Polaroid-Karte um den Nullpunkt, mit weichem Schatten. */
    private fun drawCard(canvas: Canvas, width: Float, height: Float) {
        val rect = RectF(-width / 2f, -height / 2f, width / 2f, height / 2f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // setShadowLayer wirkt nicht überall gleich; ein paar Säume genügen.
        for (step in 5 downTo 1) {
            paint.color = Color.argb(13, 40, 28, 18)
            val grow = step * 1.3f
            canvas.drawRoundRect(
                rect.left - grow + 1f, rect.top - grow + 3f, rect.right + grow + 1f, rect.bottom + grow + 3f,
                grow, grow, paint,
            )
        }
        paint.color = POLAROID
        canvas.drawRect(rect, paint)
        paint.color = EDGE
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        canvas.drawRect(rect, paint)
    }

    /** Büroklammer, 26 Einheiten breit – gleiche Form wie im Buch. */
    private fun drawClip(canvas: Canvas) {
        val u = 2f
        val clip = Path().apply {
            moveTo(4.6f * u, 27f * u)
            lineTo(4.6f * u, 8.5f * u)
            arcTo(RectF(4.6f * u, 6.2f * u, 9.2f * u, 10.8f * u), 180f, 180f, false)
            lineTo(9.2f * u, 32f * u)
            arcTo(RectF(1.6f * u, 28.2f * u, 9.2f * u, 35.8f * u), 0f, 180f, false)
            lineTo(1.6f * u, 5.4f * u)
            arcTo(RectF(1.6f * u, 0.8f * u, 11.4f * u, 10.6f * u), 180f, 180f, false)
            lineTo(11.4f * u, 24f * u)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        fun stroke(dx: Float, dy: Float, color: Int, width: Float) = canvas.withSave {
            translate(dx * u, dy * u)
            paint.color = color
            paint.strokeWidth = width * u
            drawPath(clip, paint)
        }
        stroke(1f, 1.6f, 0x40000000, 1.8f)
        stroke(0f, 0f, 0xFF8D8F94.toInt(), 1.8f)
        stroke(-0.35f, -0.35f, 0xFFE3E4E8.toInt(), 0.7f)
    }

    private companion object {
        /** Textbreite samt Rand auf Seiten größer als A5. */
        const val WIDE_CONTENT = 900f
        const val WIDE_PAGE = 1_000f
        const val POLAROID_SIDE = 1_600
        const val FULL_SIDE = 3_600
        /** So viel breiter als die Handyseite ist eine Druckseite mindestens. */
        const val MIN_SPARE = 60f
        /** Unterste Quellenzeile, Abstand vom Seitenende. */
        const val SOURCES_FROM_BOTTOM = 62f
        const val SOURCE_STEP = 22f
        const val SOURCE_SCALE = 0.72f
        const val ROUTE_TITLE = "Die Route"
        const val PLATE = 0xFFFBF4E4.toInt()
        const val SIDE = 15f
        const val THICK = 35f
        const val ICON_PIXELS = 100
        /** Fortsetzungsseiten beginnen weiter oben, die Linien liegen gleich. */
        const val CONTINUED_BASELINE = BODY_BASELINE - 3 * RULE_STEP
        const val INK = 0xFF2E241C.toInt()
        const val META = 0xFF5E5246.toInt()
        const val RULE = 0xFFE0D1B8.toInt()
        const val PAPER = 0xFFF3E6CC.toInt()
        const val POLAROID = 0xFFF8F5EE.toInt()
        const val EDGE = 0xFFD9C9A8.toInt()
    }
}

/** Sinnvolle Seitenhöhen in Einheiten; schützt vor kaputten Werten. */
internal fun usableDiaryHeight(height: Float): Float = height.coerceIn(900f, 1700f)
