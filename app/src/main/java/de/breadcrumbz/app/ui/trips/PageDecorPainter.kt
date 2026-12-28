package de.breadcrumbz.app.ui.trips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withSave
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.PAGE_UNITS
import de.breadcrumbz.app.domain.model.PageFont
import de.breadcrumbz.app.domain.model.PageItem
import de.breadcrumbz.app.domain.model.emojiOfSticker
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ein Sticker zum Aufkleben. [name] steht in den gespeicherten Seiten und darf
 * sich nie ändern. Die Bilder erzeugt tools/stickers/build_stickers.py.
 */
internal class PageSticker(
    val name: String,
    @DrawableRes val image: Int,
    val label: String,
    /** Kantenlänge beim Aufkleben, in Seiteneinheiten. */
    val startSize: Float = 130f,
    /** Sichtbare Höhe im Verhältnis zur Breite (Klebeband ist flach). */
    val heightShare: Float = 1f,
)

internal val pageStickers = listOf(
    PageSticker("heart", R.drawable.sticker_heart, "Herz"),
    PageSticker("star", R.drawable.sticker_star, "Stern"),
    PageSticker("smile", R.drawable.sticker_smile, "Lächeln"),
    PageSticker("sun", R.drawable.sticker_sun, "Sonne"),
    PageSticker("rain", R.drawable.sticker_rain, "Regen"),
    PageSticker("snow", R.drawable.sticker_snow, "Schnee"),
    PageSticker("rainbow", R.drawable.sticker_rainbow, "Regenbogen"),
    PageSticker("mountain", R.drawable.sticker_mountain, "Berge"),
    PageSticker("wave", R.drawable.sticker_wave, "Welle"),
    PageSticker("palm", R.drawable.sticker_palm, "Palme"),
    PageSticker("tree", R.drawable.sticker_tree, "Tanne"),
    PageSticker("flower", R.drawable.sticker_flower, "Blume"),
    PageSticker("tent", R.drawable.sticker_tent, "Zelt"),
    PageSticker("campfire", R.drawable.sticker_campfire, "Lagerfeuer"),
    PageSticker("compass", R.drawable.sticker_compass, "Kompass"),
    PageSticker("camera", R.drawable.sticker_camera, "Kamera"),
    PageSticker("backpack", R.drawable.sticker_backpack, "Rucksack"),
    PageSticker("footprints", R.drawable.sticker_footprints, "Fußspuren"),
    PageSticker("pin", R.drawable.sticker_pin, "Pin"),
    PageSticker("car", R.drawable.sticker_car, "Auto"),
    PageSticker("camper", R.drawable.sticker_camper, "Camper"),
    PageSticker("train", R.drawable.sticker_train, "Zug"),
    PageSticker("plane", R.drawable.sticker_plane, "Flugzeug"),
    PageSticker("boat", R.drawable.sticker_boat, "Boot"),
    PageSticker("bike", R.drawable.sticker_bike, "Fahrrad"),
    PageSticker("coffee", R.drawable.sticker_coffee, "Kaffee"),
    PageSticker("icecream", R.drawable.sticker_icecream, "Eis"),
    PageSticker("pizza", R.drawable.sticker_pizza, "Pizza"),
    PageSticker("fish", R.drawable.sticker_fish, "Fisch"),
    PageSticker("paw", R.drawable.sticker_paw, "Pfote"),
    PageSticker("arrow", R.drawable.sticker_arrow, "Pfeil"),
    PageSticker("stamp", R.drawable.sticker_stamp, "Briefmarke"),
    PageSticker("tape_green", R.drawable.sticker_tape_green, "Klebeband grün", 240f, 0.24f),
    PageSticker("tape_red", R.drawable.sticker_tape_red, "Klebeband rot", 240f, 0.24f),
    PageSticker("tape_yellow", R.drawable.sticker_tape_yellow, "Klebeband gelb", 240f, 0.24f),
)

private val stickersByName = pageStickers.associateBy { it.name }

/** Kennt die Emoji-Schrift dieses Handys das Zeichen? Sonst käme nur ein leeres Kästchen. */
internal fun canDrawEmoji(emoji: String): Boolean = Paint().hasGlyph(emoji)

/** Ein Emoji mit weißem Rand, passend zu den gezeichneten Stickern. */
private fun emojiBitmap(emoji: String, size: Int): Bitmap {
    val border = size * 0.035f
    val room = size * 0.98f - 2 * border
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        color = 0xFF2E241C.toInt() // für Zeichen, die die Schrift nur einfarbig kennt
        textAlign = Paint.Align.CENTER
        textSize = size * 0.8f
    }
    val metrics = paint.fontMetrics
    val extent = maxOf(paint.measureText(emoji), metrics.descent - metrics.ascent)
    paint.textSize *= room / extent
    val baseline = size / 2f - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f
    val glyph = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    Canvas(glyph).drawText(emoji, size / 2f, baseline, paint)

    val result = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    val white = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0xFFFFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
    }
    repeat(BORDER_STEPS) { step ->
        val angle = 2 * PI * step / BORDER_STEPS
        canvas.drawBitmap(glyph, (cos(angle) * border).toFloat(), (sin(angle) * border).toFloat(), white)
    }
    canvas.drawBitmap(glyph, 0f, 0f, null)
    glyph.recycle()
    return result
}

private const val BORDER_STEPS = 24

/** Schriften des Tagebuchs für das Zeichnen ohne Compose (freie Texte und PDF). */
internal class DiaryFonts(private val context: Context) {
    /**
     * Freie Texte behalten ihre Schrift, auch wenn die Reise ein anderes
     * Aussehen bekommt – sonst passten sie nicht mehr an ihre Stelle.
     */
    fun paint(font: PageFont, size: Float, color: Int): TextPaint = when (font) {
        PageFont.HAND -> paint(R.font.caveat, "'wght' 600", size, color)
        PageFont.SCRIPT -> paint(R.font.montez, null, size, color)
        PageFont.PLAIN -> paint(R.font.nunito, "'wght' 500", size, color)
    }

    /** [variation]: Strichstärke bei variablen Schriften, sonst null. */
    fun paint(@FontRes font: Int, variation: String?, size: Float, color: Int): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, font) ?: Typeface.DEFAULT
            if (variation != null) setFontVariationSettings(variation)
            textSize = size
            this.color = color
        }
}

/**
 * Zeichnet Sticker und freie Texte. Buchseite und PDF benutzen denselben
 * Code, damit beides gleich aussieht. Nur vom Haupt-Thread oder von genau
 * einem Hintergrund-Thread benutzen.
 */
internal class PageDecorPainter(private val context: Context) {
    private val fonts = DiaryFonts(context)
    private val bitmaps = object : LinkedHashMap<String, Bitmap?>(16, 0.75f, true) {
        // Emojis gibt es viele; ein langes Tagebuch soll den Speicher nicht füllen.
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap?>?): Boolean =
            size > MAX_BITMAPS
    }
    private val layouts = object : LinkedHashMap<PageItem, StaticLayout>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PageItem, StaticLayout>?): Boolean =
            size > 40
    }
    private val stickerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0x38000000, PorterDuff.Mode.SRC_IN)
    }
    private val target = RectF()

    private fun bitmapOf(name: String): Bitmap? = bitmaps.getOrPut(name) {
        emojiOfSticker(name)?.let { return@getOrPut emojiBitmap(it, BITMAP_SIZE) }
        val sticker = stickersByName[name] ?: return@getOrPut null
        val drawable = ResourcesCompat.getDrawable(context.resources, sticker.image, null)
            ?: return@getOrPut null
        Bitmap.createBitmap(BITMAP_SIZE, BITMAP_SIZE, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, BITMAP_SIZE, BITMAP_SIZE)
            drawable.draw(Canvas(it))
        }
    }

    /** Textumbruch in Seiteneinheiten – unabhängig von der Bildschirmgröße. */
    private fun layoutOf(item: PageItem): StaticLayout {
        // Lage und Drehung ändern den Umbruch nicht.
        val key = item.copy(id = "", x = 0f, y = 0f, rotation = 0f)
        return layouts.getOrPut(key) {
            val paint = fonts.paint(item.font, item.size, item.color.argb)
            val width = ceil(Layout.getDesiredWidth(item.text, paint)).toInt() + 2
            StaticLayout.Builder
                .obtain(item.text, 0, item.text.length, paint, width.coerceIn(1, MAX_TEXT_WIDTH))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
        }
    }

    /** Breite und Höhe in Seiteneinheiten. */
    fun sizeOf(item: PageItem): Pair<Float, Float> {
        val name = item.sticker ?: return layoutOf(item).let { it.width.toFloat() to it.height.toFloat() }
        return item.size to item.size * (stickersByName[name]?.heightShare ?: 1f)
    }

    /** Das oberste Element unter dem Finger; das ausgewählte hat Vorrang. */
    fun hit(items: List<PageItem>, selectedId: String?, x: Float, y: Float, pageHeight: Float): PageItem? {
        fun touched(item: PageItem): Boolean {
            val (width, height) = sizeOf(item)
            return item.contains(x, y, pageHeight, width, height)
        }
        return items.firstOrNull { it.id == selectedId && touched(it) } ?: items.lastOrNull(::touched)
    }

    /** Malt alle Elemente auf eine Seite von [width] × [height] Pixeln. */
    fun draw(canvas: Canvas, items: List<PageItem>, width: Float, height: Float) {
        val s = width / PAGE_UNITS
        items.forEach { item ->
            val centerX = item.x * width
            val centerY = item.y * height
            if (item.sticker == null) {
                val layout = layoutOf(item)
                canvas.withSave {
                    translate(centerX, centerY)
                    rotate(item.rotation)
                    scale(s, s)
                    translate(-layout.width / 2f, -layout.height / 2f)
                    layout.draw(this)
                }
            } else {
                // Unbekannte Sticker (aus einer neueren App) bleiben gespeichert,
                // werden hier aber nicht gezeichnet.
                val bitmap = bitmapOf(item.sticker) ?: return@forEach
                val half = item.size * s / 2f
                target.set(-half, -half, half, half)
                canvas.withSave {
                    // Schatten immer nach unten rechts, egal wie der Sticker gedreht ist.
                    translate(centerX + 1.5f * s, centerY + 3f * s)
                    rotate(item.rotation)
                    drawBitmap(bitmap, null, target, shadowPaint)
                }
                canvas.withSave {
                    translate(centerX, centerY)
                    rotate(item.rotation)
                    drawBitmap(bitmap, null, target, stickerPaint)
                }
            }
        }
    }

    private companion object {
        const val BITMAP_SIZE = 400
        const val MAX_BITMAPS = 48
        const val MAX_TEXT_WIDTH = 610
    }
}
