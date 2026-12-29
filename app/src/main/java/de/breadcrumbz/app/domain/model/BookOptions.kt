package de.breadcrumbz.app.domain.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Was am Fotobuch einer Reise von der Voreinstellung abweicht. Gilt nur für das
 * PDF; Reise und Tagebuch bleiben, wie sie sind.
 */
data class BookOptions(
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
) {
    fun encode(): String = JSONObject().apply {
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
    }.toString()

    companion object {
        fun entryKey(entryId: String) = "entry:$entryId"

        /** Eine Fotoseite heißt nach ihrem ersten Foto. */
        fun photosKey(firstPhotoId: String) = "photos:$firstPhotoId"

        /** Unlesbares zählt wie „nichts geändert“. */
        fun decode(text: String?): BookOptions = runCatching {
            val json = JSONObject(text ?: return BookOptions())
            BookOptions(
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
                skipped = json.optJSONArray("skipped")?.let { list ->
                    (0 until list.length()).mapTo(mutableSetOf()) { list.getString(it) }
                }.orEmpty(),
            )
        }.getOrDefault(BookOptions())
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
