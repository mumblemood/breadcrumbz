package de.breadcrumbz.app.domain.model

import org.json.JSONArray
import org.json.JSONObject

/** Papierformat des Fotobuchs. Die Namen stehen in den gespeicherten Einstellungen. */
enum class BookFormat(val label: String, val size: String, val widthMm: Int, val heightMm: Int) {
    A5("A5", "14,8 × 21 cm", 148, 210),
    A4("A4", "21 × 29,7 cm", 210, 297),
    SQUARE("Quadratisch", "21 × 21 cm", 210, 210),
    ;

    /** Höhe durch Breite. */
    val ratio: Float get() = heightMm.toFloat() / widthMm
}

/**
 * Ausschnitt eines Fotos im Buch. [x] und [y]: Bildstelle in der Mitte, als
 * Anteil des Fotos. [zoom] 1 = füllt den Rahmen gerade eben; kleiner (nur
 * ganzseitig) lässt Papier am Rand frei.
 */
data class PhotoCrop(val x: Float = 0.5f, val y: Float = 0.5f, val zoom: Float = 1f)

/** Der sichtbare Teil eines Fotos in Bildpunkten; ragt bei [PhotoCrop.zoom] < 1 über das Bild hinaus. */
class PhotoWindow(val left: Float, val top: Float, val width: Float, val height: Float)

/** Teil eines Fotos von [width] × [height], der einen Rahmen mit [aspect] (Breite durch Höhe) füllt. */
fun photoWindow(width: Int, height: Int, aspect: Float, crop: PhotoCrop): PhotoWindow {
    val w = minOf(width.toFloat(), height * aspect) / crop.zoom
    val h = w / aspect
    // Nie über den Bildrand schieben; passt das Bild ganz hinein, liegt es mittig.
    fun start(center: Float, visible: Float, size: Int): Float =
        if (visible >= size) (size - visible) / 2f else (center * size - visible / 2f).coerceIn(0f, size - visible)
    return PhotoWindow(start(crop.x, w, width), start(crop.y, h, height), w, h)
}

/** Zoom, bei dem das ganze Foto in den Rahmen passt (höchstens 1). */
fun wholePhotoZoom(width: Int, height: Int, aspect: Float): Float {
    val actual = width.toFloat() / height
    return minOf(actual / aspect, aspect / actual)
}

/**
 * Was am Fotobuch einer Reise von der Voreinstellung abweicht. Gilt nur für das
 * PDF; Reise und Tagebuch bleiben, wie sie sind.
 */
data class BookOptions(
    val format: BookFormat = BookFormat.A5,
    /** Leer = Name der Reise. */
    val title: String = "",
    /** null = Zeitraum der Reise, leer = keiner. */
    val subtitle: String? = null,
    /** null = Titelfoto der Reise, leer = keins. */
    val coverPhotoId: String? = null,
    val map: Boolean = true,
    val recap: Boolean = true,
    val back: Boolean = true,
    val pageNumbers: Boolean = true,
    val weather: Boolean = true,
    val stickers: Boolean = true,
    /** Zusätzliche Fotoseiten für Einträge mit mehreren Fotos. */
    val allPhotos: Boolean = true,
    /** Weggelassene Einträge und Fotoseiten ([entryKey], [photosKey]). */
    val skipped: Set<String> = emptySet(),
    /** Fotos, die nur im Buch fehlen. */
    val hiddenPhotos: Set<String> = emptySet(),
    /** Fotos mit eigener, randloser Seite. */
    val fullPhotos: Set<String> = emptySet(),
    val crops: Map<String, PhotoCrop> = emptyMap(),
) {
    fun encode(): String = JSONObject().apply {
        put("format", format.name)
        put("title", title)
        subtitle?.let { put("subtitle", it) }
        coverPhotoId?.let { put("cover", it) }
        put("map", map)
        put("recap", recap)
        put("back", back)
        put("pageNumbers", pageNumbers)
        put("weather", weather)
        put("stickers", stickers)
        put("allPhotos", allPhotos)
        put("skipped", JSONArray(skipped.toList()))
        put("hiddenPhotos", JSONArray(hiddenPhotos.toList()))
        put("fullPhotos", JSONArray(fullPhotos.toList()))
        put(
            "crops",
            JSONObject().apply {
                crops.forEach { (id, crop) ->
                    put(id, JSONArray(listOf(crop.x.toDouble(), crop.y.toDouble(), crop.zoom.toDouble())))
                }
            },
        )
    }.toString()

    companion object {
        fun entryKey(entryId: String) = "entry:$entryId"

        /** Eine Fotoseite heißt nach ihrem ersten Foto. */
        fun photosKey(firstPhotoId: String) = "photos:$firstPhotoId"

        /** Unlesbares zählt wie „nichts geändert“. */
        fun decode(text: String?): BookOptions = runCatching {
            val json = JSONObject(text ?: return BookOptions())
            BookOptions(
                format = BookFormat.entries.firstOrNull { it.name == json.optString("format") } ?: BookFormat.A5,
                title = json.optString("title"),
                subtitle = if (json.has("subtitle")) json.getString("subtitle") else null,
                coverPhotoId = if (json.has("cover")) json.getString("cover") else null,
                map = json.optBoolean("map", true),
                recap = json.optBoolean("recap", true),
                back = json.optBoolean("back", true),
                pageNumbers = json.optBoolean("pageNumbers", true),
                weather = json.optBoolean("weather", true),
                stickers = json.optBoolean("stickers", true),
                allPhotos = json.optBoolean("allPhotos", true),
                skipped = json.names("skipped"),
                hiddenPhotos = json.names("hiddenPhotos"),
                fullPhotos = json.names("fullPhotos"),
                crops = json.optJSONObject("crops")?.let { all ->
                    all.keys().asSequence().associateWith { id ->
                        val crop = all.getJSONArray(id)
                        PhotoCrop(
                            crop.getDouble(0).toFloat(), crop.getDouble(1).toFloat(),
                            crop.getDouble(2).toFloat().coerceIn(0.05f, 10f),
                        )
                    }
                }.orEmpty(),
            )
        }.getOrDefault(BookOptions())

        private fun JSONObject.names(key: String): Set<String> = optJSONArray(key)?.let { list ->
            (0 until list.length()).mapTo(mutableSetOf()) { list.getString(it) }
        }.orEmpty()
    }
}

/**
 * Wie viele leere Seiten ans Ende der Innenseiten kommen, bei [count] Seiten bis
 * dahin (samt Titelbild). Die Rückseite ([back]) liegt immer links, die Seite
 * davor also rechts; ohne Rückseite muss die Seitenzahl gerade aufgehen. Die
 * Quellen ([sources]) brauchen eine leere Seite, wenn die letzte sie nicht
 * aufnehmen kann ([lastTakesSources]).
 */
fun closingBlanks(count: Int, back: Boolean, sources: Boolean, lastTakesSources: Boolean): Int {
    val fits = (count % 2 == 1) == back
    return when {
        !fits -> 1
        sources && !lastTakesSources -> 2
        else -> 0
    }
}
