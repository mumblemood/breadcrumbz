package de.breadcrumbz.app.domain.model

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Breite einer Tagebuchseite in Seiteneinheiten (Pixel der Buchvorlage). */
const val PAGE_UNITS = 667f

/** Schriften für frei platzierten Text. Die Namen stehen in den gespeicherten Daten. */
enum class PageFont { HAND, SCRIPT, PLAIN }

/** Farben für frei platzierten Text (ARGB). */
enum class PageColor(val argb: Int, val label: String) {
    INK(0xFF2E241C.toInt(), "Tinte"),
    RED(0xFFB8452F.toInt(), "Rot"),
    GREEN(0xFF2F6B4A.toInt(), "Grün"),
    BLUE(0xFF2F6485.toInt(), "Blau"),
    OCHRE(0xFFB9771C.toInt(), "Ocker"),
    WHITE(0xFFFFFDF6.toInt(), "Weiß"),
}

/**
 * Etwas, das frei auf einer Tagebuchseite liegt: ein Sticker oder ein Text.
 * [x] und [y] sind die Mitte als Anteil der Seite (0 … 1). [size] ist beim
 * Sticker die Kantenlänge, beim Text die Schriftgröße – in Seiteneinheiten.
 */
data class PageItem(
    val id: String,
    /** Name des Stickers; null = Text. */
    val sticker: String? = null,
    val text: String = "",
    val font: PageFont = PageFont.HAND,
    val color: PageColor = PageColor.INK,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val size: Float = 130f,
    val rotation: Float = 0f,
) {
    val isText: Boolean get() = sticker == null

    /** Verschiebt (Anteile der Seite), vergrößert und dreht in erlaubten Grenzen. */
    fun moved(dx: Float = 0f, dy: Float = 0f, zoom: Float = 1f, turn: Float = 0f): PageItem {
        val sizes = if (isText) TEXT_SIZES else STICKER_SIZES
        return copy(
            x = (x + dx).coerceIn(0.02f, 0.98f),
            y = (y + dy).coerceIn(0.02f, 0.98f),
            size = (size * zoom).coerceIn(sizes.start, sizes.endInclusive),
            rotation = (rotation + turn) % 360f,
        )
    }

    /**
     * Liegt der Punkt ([px], [py], in Seiteneinheiten) auf dem Element? Die
     * Seite ist [pageHeight] Einheiten hoch, das Element [width] × [height] groß.
     */
    fun contains(px: Float, py: Float, pageHeight: Float, width: Float, height: Float): Boolean {
        val dx = px - x * PAGE_UNITS
        val dy = py - y * pageHeight
        val angle = Math.toRadians(-rotation.toDouble())
        val localX = dx * cos(angle) - dy * sin(angle)
        val localY = dx * sin(angle) + dy * cos(angle)
        // Kleine Elemente bleiben mit dem Finger treffbar.
        return abs(localX) <= maxOf(width / 2f, MIN_TOUCH) &&
            abs(localY) <= maxOf(height / 2f, MIN_TOUCH)
    }

    companion object {
        val STICKER_SIZES = 50f..560f
        val TEXT_SIZES = 20f..170f
        private const val MIN_TOUCH = 34f
    }
}

/**
 * Alles, was auf einer Tagebuchseite klebt, von unten nach oben sortiert.
 * [pageHeight] merkt sich die Seitenhöhe (in Einheiten), auf der gestaltet
 * wurde, damit die PDF-Seite genauso aussieht. 0 = unbekannt.
 */
data class PageDecor(
    val items: List<PageItem> = emptyList(),
    val pageHeight: Float = 0f,
) {
    /** Speicherform; leere Seite = leerer Text. */
    fun encode(): String {
        if (items.isEmpty()) return ""
        return JSONObject().apply {
            put("h", pageHeight.toDouble())
            put(
                "items",
                JSONArray(
                    items.map { item ->
                        JSONObject().apply {
                            put("id", item.id)
                            if (item.sticker != null) {
                                put("sticker", item.sticker)
                            } else {
                                put("text", item.text)
                                put("font", item.font.name)
                                put("color", item.color.name)
                            }
                            put("x", item.x.toDouble())
                            put("y", item.y.toDouble())
                            put("size", item.size.toDouble())
                            put("rotation", item.rotation.toDouble())
                        }
                    },
                ),
            )
        }.toString()
    }

    companion object {
        /** Liest die Speicherform tolerant: Kaputtes wird übersprungen. */
        fun decode(json: String): PageDecor {
            if (json.isBlank()) return PageDecor()
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return PageDecor()
            val rows = root.optJSONArray("items") ?: return PageDecor()
            val items = (0 until rows.length()).mapNotNull { index ->
                val row = rows.optJSONObject(index) ?: return@mapNotNull null
                val sticker = row.optString("sticker").ifBlank { null }
                val text = row.optString("text")
                if (sticker == null && text.isBlank()) return@mapNotNull null
                fun number(key: String, fallback: Float): Float =
                    row.optDouble(key, fallback.toDouble()).toFloat().takeIf { it.isFinite() } ?: fallback
                PageItem(
                    id = row.optString("id").ifBlank { "item-$index" },
                    sticker = sticker,
                    text = text,
                    font = PageFont.entries.firstOrNull { it.name == row.optString("font") }
                        ?: PageFont.HAND,
                    color = PageColor.entries.firstOrNull { it.name == row.optString("color") }
                        ?: PageColor.INK,
                    x = number("x", 0.5f),
                    y = number("y", 0.5f),
                    size = number("size", if (sticker == null) 52f else 130f),
                    rotation = number("rotation", 0f),
                ).moved() // bringt auch fremde Werte in die erlaubten Grenzen
            }
            val height = root.optDouble("h", 0.0).toFloat()
            return PageDecor(items, if (height.isFinite()) height else 0f)
        }
    }
}
