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
import kotlin.math.ceil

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

/** Schriften des Tagebuchs für das Zeichnen ohne Compose (freie Texte und PDF). */
internal class DiaryFonts(context: Context) {
    private val hand = load(context, R.font.caveat)
    private val script = load(context, R.font.montez)
    private val plain = load(context, R.font.nunito)

    private fun load(context: Context, @FontRes id: Int): Typeface =
        ResourcesCompat.getFont(context, id) ?: Typeface.DEFAULT

    fun paint(font: PageFont, size: Float, color: Int): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            typeface = when (font) {
                PageFont.HAND -> hand
                PageFont.SCRIPT -> script
                PageFont.PLAIN -> plain
            }
            // Caveat und Nunito sind variable Schriften mit einstellbarer Stärke.
            when (font) {
                PageFont.HAND -> setFontVariationSettings("'wght' 600")
                PageFont.PLAIN -> setFontVariationSettings("'wght' 500")
                PageFont.SCRIPT -> Unit
            }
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
    private val bitmaps = HashMap<String, Bitmap?>()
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
        const val MAX_TEXT_WIDTH = 610
    }
}
