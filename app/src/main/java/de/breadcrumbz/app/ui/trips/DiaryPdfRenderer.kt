package de.breadcrumbz.app.ui.trips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withSave
import de.breadcrumbz.app.R
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.PAGE_UNITS
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.map.PolaroidFormat
import de.breadcrumbz.app.ui.theme.FontChoice
import de.breadcrumbz.app.ui.theme.fontSetOf
import de.breadcrumbz.app.ui.theme.iconRes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zeichnet das Tagebuch für das PDF: dieselben Bildteile und Maße wie
 * [DiaryBook], aber ohne Bedienelemente. Alles in Seiteneinheiten, die
 * Leinwand ist passend skaliert. Nicht vom Haupt-Thread benutzen.
 */
internal class DiaryPdfRenderer(
    context: Context,
    /** Schrift der Reise, wie im Buch. */
    font: FontChoice,
    private val loadPhoto: (Photo) -> Bitmap?,
) {
    private val resources = context.resources
    private val fonts = DiaryFonts(context)
    private val decorPainter = PageDecorPainter(context)
    private val paper = sprite(R.drawable.diary_page)
    private val label = sprite(R.drawable.diary_label)

    private val smooth = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadow = Paint(smooth).apply {
        colorFilter = PorterDuffColorFilter(0x38000000, PorterDuff.Mode.SRC_IN)
    }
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

    /** Eine fertig beschriebene Seite: [height] in Einheiten, [draw] malt sie. */
    class Page(val height: Float, val draw: (Canvas) -> Unit)

    fun titlePage(title: String, period: String?, cover: Photo?, credit: String?, height: Float) = Page(height) { canvas ->
        drawPaper(canvas, height)
        drawLabel(canvas)
        val name = title.ifBlank { "Reisetagebuch" }
        val paint = TextPaint(titlePaint).apply { textSize *= 1.64f }
        val block = StaticLayout.Builder
            .obtain(name, 0, name.length, paint, (TEXT_RIGHT - TEXT_X).toInt())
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
            canvas.drawText(period, PAGE_CENTER, y, periodPaint)
        }
        y += 50f
        val bitmap = cover?.let(loadPhoto)
        if (bitmap != null) {
            drawPolaroid(canvas, bitmap, PAGE_CENTER, (y + height - 60f) / 2f, 460f, height - 60f - y - 70f, -2f)
            bitmap.recycle()
        }
        if (credit != null) {
            val creditPaint = TextPaint(metaPaint).apply {
                textSize *= 0.75f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(credit, PAGE_CENTER, height - 26f, creditPaint)
        }
    }

    /** Alle Seiten eines Eintrags: die Buchseite, Fortsetzungen für langen Text, Fotoseiten. */
    fun entryPages(
        entry: Entry,
        place: String?,
        weather: Weather?,
        photos: List<Photo>,
        allPhotos: Boolean,
        fallbackHeight: Float,
    ): List<Page> {
        val decor = PageDecor.decode(entry.pageDecor)
        // Auf dieser Seitenhöhe wurden die Sticker geklebt – nur so sitzen sie richtig.
        val height = decor.pageHeight.takeIf { it > 0f }?.let(::usableDiaryHeight) ?: fallbackHeight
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
                Page(height) { canvas ->
                    drawPaper(canvas, height)
                    canvas.drawLine(TEXT_X, FIRST_RULE, TEXT_RIGHT, FIRST_RULE, rulePaint)
                    drawRules(canvas, BODY_BASELINE, height)
                    drawLabel(canvas)
                    drawHead(canvas, entry, place)
                    if (weather != null) drawWeather(canvas, weather)
                    drawLines(canvas, lines.take(firstCount), BODY_BASELINE)
                    drawStack(canvas, photos, height)
                    decorPainter.draw(canvas, decor.items, PAGE_UNITS, height)
                },
            )
            rest.chunked(restCount).forEach { part ->
                add(
                    Page(height) { canvas ->
                        drawPaper(canvas, height)
                        drawRules(canvas, CONTINUED_BASELINE, height)
                        drawLines(canvas, part, CONTINUED_BASELINE)
                    },
                )
            }
            // Im Buch blättert man durch den Stapel; auf Papier geht das nicht.
            if (allPhotos && photos.size > 1) {
                photos.chunked(PHOTOS_PER_PAGE).forEach { part ->
                    add(
                        Page(height) { canvas ->
                            drawPaper(canvas, height)
                            drawPhotoGrid(canvas, part, height)
                        },
                    )
                }
            }
        }
    }

    /** „Reise-Rückblick“: die Reise in Zahlen, wie auf der letzten Seite im Buch. */
    fun recapPage(recap: TripRecap, height: Float) = Page(height) { canvas ->
        drawPaper(canvas, height)
        canvas.drawLine(TEXT_X, FIRST_RULE, TEXT_RIGHT, FIRST_RULE, rulePaint)
        drawRules(canvas, BODY_BASELINE, height)
        drawLabel(canvas)
        canvas.drawText("Reise-Rückblick", TEXT_X, TITLE_BASELINE, titlePaint)
        canvas.drawText(recapDates(recap), TEXT_X, metaBaseline, metaPaint)
        var baseline = BODY_BASELINE
        recapRows(recap).forEach { row ->
            val mode = row.mode
            if (mode != null) drawIcon(canvas, mode.iconRes(), TEXT_X + 18f, baseline - 13f, 34f)
            canvas.drawText(row.label, TEXT_X + if (mode != null) 66f else 0f, baseline, bodyPaint)
            canvas.drawText(row.value, TEXT_RIGHT - bodyPaint.measureText(row.value), baseline, bodyPaint)
            baseline += RULE_STEP
        }
        if (recap.kilometers.isNotEmpty()) {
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
            .obtain(text, 0, text.length, bodyPaint, (TEXT_RIGHT - TEXT_X).toInt() + 10)
            .build()
        return (0 until layout.lineCount).map { line ->
            text.substring(layout.getLineStart(line), layout.getLineEnd(line)).trimEnd()
        }
    }

    /** Papier wie im Buch: nur der mittlere Streifen dehnt sich in der Höhe. */
    private fun drawPaper(canvas: Canvas, height: Float) {
        // Die Seitenecken der Vorlage sind durchsichtig.
        canvas.drawColor(PAPER)
        val top = (STRETCH_TOP - PAGE_Y0).toInt()
        val bottom = (STRETCH_BOTTOM - PAGE_Y0).toInt()
        val below = height - (paper.height - bottom)
        fun part(from: Int, to: Int, y0: Float, y1: Float) = canvas.drawBitmap(
            paper, Rect(0, from, paper.width, to), RectF(0f, y0, PAGE_UNITS, y1), smooth,
        )
        part(0, top, 0f, top.toFloat())
        part(bottom, paper.height, below, height)
        part(top, bottom, top.toFloat(), below)
    }

    private fun drawRules(canvas: Canvas, firstBaseline: Float, height: Float) {
        var y = firstBaseline + RULE_BELOW_BASELINE
        while (y <= height - LAST_RULE_FROM_BOTTOM + 1f) {
            canvas.drawLine(TEXT_X, y, TEXT_RIGHT, y, rulePaint)
            y += RULE_STEP
        }
    }

    private fun drawLabel(canvas: Canvas) {
        canvas.drawBitmap(label, LABEL_X + 1.5f, LABEL_Y + 3f, shadow)
        canvas.drawBitmap(label, LABEL_X, LABEL_Y, smooth)
    }

    private fun drawHead(canvas: Canvas, entry: Entry, place: String?) {
        if (entry.title.isNotBlank()) {
            // Lange Titel werden kleiner statt abgeschnitten.
            val paint = TextPaint(titlePaint)
            val available = TITLE_RIGHT - TEXT_X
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
            val text = TextUtils.ellipsize(place, metaPaint, TEXT_RIGHT - x - 28f, TextUtils.TruncateAt.END)
            canvas.drawText(text.toString(), x + 28f, baseline, metaPaint)
        }
    }

    /** Symbol und Temperatur zwischen Etikett und Lesebändchen, rechtsbündig wie im Buch. */
    private fun drawWeather(canvas: Canvas, weather: Weather) {
        val paint = TextPaint(metaPaint).apply { textSize = WEATHER_SIZE }
        val text = weather.temperatureText
        val x = WEATHER_RIGHT - 8f - paint.measureText(text)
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

    /** Fotostapel mit Büroklammer, wie er im Buch liegt. */
    private fun drawStack(canvas: Canvas, photos: List<Photo>, height: Float) {
        if (photos.isEmpty()) return
        val top = height - PHOTOS_BOTTOM_FROM_BOTTOM - PHOTOS_HEIGHT + 18f
        photos.take(4).withIndex().reversed().forEach { (index, photo) ->
            val bitmap = loadPhoto(photo) ?: return@forEach
            val ratio = PolaroidFormat.aspect(bitmap.width, bitmap.height)
            val imageWidth = minOf(260f * ratio, PHOTOS_WIDTH - 30f)
            val imageHeight = imageWidth / ratio
            val sideways = PolaroidFormat.isSideways(bitmap.width, bitmap.height)
            val width = imageWidth + SIDE + if (sideways) THICK else SIDE
            val fullHeight = imageHeight + SIDE + if (sideways) SIDE else THICK
            val centerX = TEXT_X + index * 6f + width / 2f
            val centerY = top + fullHeight / 2f
            val tilt = floatArrayOf(-2f, 1.5f, -1f, 2.5f)[index]
            if (photos.size == 1) {
                canvas.withSave {
                    translate(centerX + 6f, centerY + 5f)
                    rotate(tilt + 1.6f)
                    drawCard(this, width, fullHeight)
                }
            }
            drawPolaroid(canvas, bitmap, centerX, centerY, imageWidth, imageHeight, tilt)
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

    private fun drawPhotoGrid(canvas: Canvas, photos: List<Photo>, height: Float) {
        val columns = if (photos.size == 1) 1 else 2
        val rows = (photos.size + columns - 1) / columns
        val cellWidth = (PAGE_UNITS - 60f) / columns
        val cellHeight = (height - 130f) / maxOf(rows, 2)
        // Wenige Fotos stehen mittig auf der Seite statt oben zu kleben.
        val top = (height - cellHeight * rows) / 2f
        photos.forEachIndexed { index, photo ->
            val bitmap = loadPhoto(photo) ?: return@forEachIndexed
            // Ein einzelnes Foto in der letzten Reihe steht in der Mitte.
            val alone = columns == 2 && index == photos.lastIndex && index % 2 == 0
            val centerX = if (alone) PAGE_CENTER else 30f + cellWidth * (index % columns + 0.5f)
            val centerY = top + cellHeight * (index / columns + 0.5f)
            val tilt = floatArrayOf(-2f, 1.5f, 1f, -1.5f, -1f, 2f)[index % 6]
            drawPolaroid(
                canvas, bitmap, centerX, centerY,
                cellWidth - 76f, cellHeight - 80f, tilt, photo.caption,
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
        caption: String = "",
    ) {
        val ratio = PolaroidFormat.aspect(bitmap.width, bitmap.height)
        // Hochkant: gedrehtes Polaroid, dicker Rand mit Beschriftung rechts.
        val sideways = PolaroidFormat.isSideways(bitmap.width, bitmap.height)
        val imageWidth = minOf(maxWidth, maxHeight * ratio)
        val imageHeight = imageWidth / ratio
        val width = imageWidth + SIDE + if (sideways) THICK else SIDE
        val height = imageHeight + SIDE + if (sideways) SIDE else THICK
        val crop = PolaroidFormat.cropRect(bitmap.width, bitmap.height)
        canvas.withSave {
            translate(centerX, centerY)
            rotate(tilt)
            drawCard(this, width, height)
            val left = -width / 2f + SIDE
            val top = -height / 2f + SIDE
            drawBitmap(
                bitmap,
                Rect(crop[0], crop[1], crop[2], crop[3]),
                RectF(left, top, left + imageWidth, top + imageHeight),
                smooth,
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
        const val PAGE_CENTER = PAGE_UNITS / 2f
        const val TITLE_RIGHT = 555f
        const val SIDE = 15f
        const val THICK = 35f
        const val PHOTOS_PER_PAGE = 6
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
