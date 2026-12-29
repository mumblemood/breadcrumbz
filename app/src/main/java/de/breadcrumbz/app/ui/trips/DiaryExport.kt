package de.breadcrumbz.app.ui.trips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import androidx.core.graphics.withSave
import de.breadcrumbz.app.data.export.JpegPdfWriter
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.data.weather.WeatherService
import de.breadcrumbz.app.data.weather.weatherQueryFor
import de.breadcrumbz.app.domain.model.BookOptions
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.model.closingBlanks
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.theme.FontChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Reihenfolge der Seiten im Tagebuch – im Buch und im PDF gleich. */
internal fun diaryOrder(entries: List<Entry>): List<Entry> =
    entries.sortedWith(compareBy<Entry>({ it.entryAt ?: Long.MAX_VALUE }, { it.createdAt }))

/** Dateiname für das PDF, z. B. „Tagebuch Italien 2026.pdf“. */
internal fun diaryFileName(title: String): String {
    val clean = title.replace(Regex("[^\\p{L}\\p{N} _.-]"), "").trim().take(60)
    return "Tagebuch ${clean.ifBlank { "Reise" }}.pdf"
}

/**
 * Reisezeitraum für das Titelbild, z. B. „18. Juni – 4. Juli 2025“. Nur ein
 * einziger Tag sähe dort verloren aus: Dann steht nur der Monat da.
 */
internal fun bookPeriod(start: Long?, end: Long?): String? {
    val first = Date(start ?: end ?: return null)
    val last = Date(end ?: first.time)
    fun text(date: Date, pattern: String) = SimpleDateFormat(pattern, Locale.GERMANY).format(date)
    fun same(pattern: String) = text(first, pattern) == text(last, pattern)
    return when {
        same("d.M.yyyy") -> text(first, "MMMM yyyy")
        same("M.yyyy") -> "${text(first, "d.")} – ${text(last, "d. MMMM yyyy")}"
        same("yyyy") -> "${text(first, "d. MMMM")} – ${text(last, "d. MMMM yyyy")}"
        else -> "${text(first, "d. MMMM yyyy")} – ${text(last, "d. MMMM yyyy")}"
    }
}

/** Alles, woraus das Fotobuch entsteht. */
internal class BookSource(
    val trip: Trip,
    entries: List<Entry>,
    val stops: List<Stop>,
    val photos: List<Photo>,
    val recap: TripRecap?,
    /** null = Reise ohne Pins, dann ohne Karte. */
    val route: BookRoute?,
) {
    val entries: List<Entry> = diaryOrder(entries)
    val photosByEntry: Map<String?, List<Photo>> = photos.groupBy { it.entryId }
}

internal enum class BookPageKind { COVER, MAP, ENTRY, PHOTOS, RECAP, BLANK, BACK }

/** Eine Seite des fertigen Buchs. */
internal class BookPage(
    val kind: BookPageKind,
    /** Für [BookOptions.skipped]; null = lässt sich nicht einzeln weglassen. */
    val key: String?,
    /** Name in der Vorschau. */
    val label: String,
    /** Seite 1 ist das Titelbild und liegt rechts. */
    val number: Int,
    val numbered: Boolean,
    val content: DiaryPdfRenderer.Page,
) {
    val left: Boolean get() = number % 2 == 0
}

internal class Book(
    val pages: List<BookPage>,
    /** Weggelassenes, das es noch gibt: Schlüssel und Name. */
    val skipped: List<Pair<String, String>>,
    /** Alle Kartenteile waren da (oder es gibt keine Karte). */
    val mapComplete: Boolean,
)

/** Setzt das Fotobuch einer Reise zusammen, für die Vorschau und als PDF. */
internal class DiaryExporter(
    private val context: Context,
    font: FontChoice,
    /** Färbt die Karte passend zum Aussehen der Reise. */
    mapFilter: ColorFilter?,
    /** null = Wetter ist ausgeschaltet. */
    private val weatherService: WeatherService?,
    private val photoPath: (String) -> String,
) {
    private val renderer = DiaryPdfRenderer(context, font) { photo, pageWidth ->
        PhotoImporter.decode(photoPath(photo.fileName), maxSide = minOf(pageWidth, PHOTO_SIDE))
    }
    private val tiles = BookMapTiles(mapFilter, MAP_PAPER)

    /** Der Zeichner teilt sich Farben und Schriften: immer nur eine Seite auf einmal. */
    private val drawing = Mutex()
    private val planning = Mutex()

    /** Geladene Karten: Ausschnitt und Bilder. Nach einer Änderung muss so meist nichts neu laden. */
    private val maps = mutableMapOf<BookPageKind, Pair<List<Double>, BookMapTiles.Loaded>>()
    private var weather: Pair<BookSource, Map<String, Weather>>? = null

    /**
     * Seitenfolge: Titelbild, Karte als Doppelseite, Einträge, Rückblick,
     * Rückseite. [retryMaps]: Karten mit Lücken noch einmal laden.
     */
    suspend fun plan(source: BookSource, options: BookOptions, retryMaps: Boolean = false): Book =
        withContext(Dispatchers.Default) {
            planning.withLock { planPages(source, options, retryMaps) }
        }

    private suspend fun planPages(source: BookSource, options: BookOptions, retryMaps: Boolean): Book {
        // Doppelte Sicherung zum fehlenden Menüpunkt: Fotos empfangener Reisen
        // dürfen die App nicht verlassen.
        check(!source.trip.isReceived) { "Empfangene Reisen können nicht exportiert werden." }
        val recap = source.recap
        val route = source.route
        val height = pageHeight(source.entries)
        val pages = mutableListOf<BookPage>()
        val skipped = mutableListOf<Pair<String, String>>()
        var mapComplete = true

        fun add(kind: BookPageKind, label: String, page: DiaryPdfRenderer.Page, key: String? = null) {
            val numbered = options.pageNumbers && kind != BookPageKind.COVER && kind != BookPageKind.BACK
            pages += BookPage(kind, key, label, pages.size + 1, numbered, page)
        }

        suspend fun load(kind: BookPageKind, view: BookView): BookMapTiles.Loaded {
            val area = listOf(view.width.toDouble(), view.height.toDouble(), view.world, view.originX, view.originY)
            val known = maps[kind]?.takeIf { it.first == area && (it.second.complete || !retryMaps) }?.second
            val map = known ?: tiles.load(view, PAGE_PIXELS / BOOK_PAGE_WIDTH).also { maps[kind] = area to it }
            if (!map.complete) mapComplete = false
            return map
        }

        val title = options.title.ifBlank { source.trip.title }
        val period = (options.subtitle ?: bookPeriod(recap?.startDate, recap?.endDate))?.takeIf { it.isNotBlank() }
        val cover = coverPhoto(source, options)
        var backMap: BookMapTiles.Loaded? = null
        if (route == null) {
            add(BookPageKind.COVER, "Titelbild", renderer.titlePage(title, period, cover, height))
        } else {
            val view = renderer.coverView(title, period, route, withPhoto = cover != null)
            val map = load(BookPageKind.COVER, view)
            add(BookPageKind.COVER, "Titelbild", renderer.mapCover(title, period, cover, view, map, route))
            if (options.map) {
                val spread = renderer.spreadView(route)
                renderer.mapSpread(recap, spread, load(BookPageKind.MAP, spread), route)
                    .forEach { add(BookPageKind.MAP, "Karte", it) }
            }
            if (options.back) backMap = load(BookPageKind.BACK, renderer.backView(view))
        }

        val placeById = source.stops.associate { it.id to it.title }
        val weather = if (options.weather) weatherOf(source) else emptyMap()
        var weatherShown = false
        source.entries.forEach { entry ->
            val key = BookOptions.entryKey(entry.id)
            val label = entryLabel(entry)
            if (key in options.skipped) {
                skipped += key to label
                return@forEach
            }
            val photos = source.photosByEntry[entry.id].orEmpty()
            if (weather[entry.id] != null) weatherShown = true
            renderer.entryPages(
                entry = entry,
                place = entry.stopId?.let(placeById::get),
                weather = weather[entry.id],
                photos = photos,
                stickers = options.stickers,
                fallbackHeight = height,
            ).forEach { add(BookPageKind.ENTRY, label, it, key) }
            if (!options.allPhotos) return@forEach
            renderer.photoPages(entry, photos, height).forEach { (first, page) ->
                val photosKey = BookOptions.photosKey(first.id)
                val photosLabel = "Fotos zu „$label“"
                if (photosKey in options.skipped) {
                    skipped += photosKey to photosLabel
                } else {
                    add(BookPageKind.PHOTOS, photosLabel, page, photosKey)
                }
            }
        }

        // Quellen stehen ganz unten auf der letzten Innenseite.
        val sources = listOfNotNull(MAP_CREDIT.takeIf { route != null }, WEATHER_CREDIT.takeIf { weatherShown })
        val lastRecap = recap?.takeIf { options.recap }
        val blanks = closingBlanks(
            count = pages.size + if (lastRecap != null) 1 else 0,
            back = options.back,
            sources = sources.isNotEmpty(),
            lastTakesSources = lastRecap != null,
        )
        if (lastRecap != null) {
            val page = renderer.recapPage(lastRecap, height, if (blanks == 0) sources else emptyList())
            add(BookPageKind.RECAP, "Reise-Rückblick", page)
        }
        repeat(blanks) { index ->
            val page = renderer.emptyPage(height, if (index == blanks - 1) sources else emptyList())
            add(BookPageKind.BLANK, "Leere Seite", page)
        }
        if (options.back) add(BookPageKind.BACK, "Rückseite", renderer.backCover(recap, backMap))
        return Book(pages, skipped, mapComplete)
    }

    /** Zeichnet eine Seite, [width] Bildpunkte breit. */
    suspend fun render(page: BookPage, width: Int): Bitmap = withContext(Dispatchers.Default) {
        drawing.withLock {
            ensureActive()
            val bitmap = Bitmap.createBitmap(width, width * PAGE_PIXELS_HIGH / PAGE_PIXELS, Bitmap.Config.ARGB_8888)
            val scale = width / page.content.width
            val canvas = Canvas(bitmap).apply { scale(scale, scale) }
            canvas.withSave { page.content.draw(this, page.left) }
            if (page.numbered) {
                renderer.drawPageNumber(canvas, page.content, page.number, page.left, page.kind == BookPageKind.MAP)
            }
            bitmap
        }
    }

    /** Schreibt das Buch als PDF. [progress] meldet 0 … 1 und kommt vom Hintergrund-Thread. */
    suspend fun write(
        target: OutputStream,
        source: BookSource,
        options: BookOptions,
        progress: (Float) -> Unit,
    ): Book {
        val book = plan(source, options, retryMaps = true)
        val title = options.title.ifBlank { source.trip.title }
        JpegPdfWriter(target, "Tagebuch $title".trim()).use { pdf ->
            book.pages.forEachIndexed { index, page ->
                val bitmap = render(page, PAGE_PIXELS)
                val jpeg = try {
                    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        .toByteArray()
                } finally {
                    bitmap.recycle()
                }
                pdf.addPage(jpeg, PAGE_PIXELS, PAGE_PIXELS_HIGH, PAGE_POINTS, PAGE_POINTS_HIGH)
                progress((index + 1f) / book.pages.size)
            }
            pdf.finish()
        }
        return book
    }

    private fun entryLabel(entry: Entry): String = entry.title.ifBlank {
        entry.entryAt?.let { "Eintrag vom " + SimpleDateFormat("d. MMMM", Locale.GERMANY).format(Date(it)) } ?: "Eintrag"
    }

    private suspend fun weatherOf(source: BookSource): Map<String, Weather> =
        weather?.takeIf { it.first === source }?.second
            ?: weatherOf(source.entries, source.stops, source.photos).also { weather = source to it }

    /** Wetter je Eintrag, wie es im Buch steht. */
    private suspend fun weatherOf(
        entries: List<Entry>,
        stops: List<Stop>,
        photos: List<Photo>,
    ): Map<String, Weather> {
        val service = weatherService ?: return emptyMap()
        val now = System.currentTimeMillis()
        // Klappt das Laden einmal nicht (kein Netz), zählt nur noch das
        // Gespeicherte. Sonst wartet der Export bei jedem Eintrag aufs Netz.
        var online = true
        return buildMap {
            entries.forEach { entry ->
                val query = weatherQueryFor(entry, stops, photos, now) ?: return@forEach
                val found = service.stored(query)
                    ?: if (online) service.load(query).also { online = it != null } else null
                if (found != null) put(entry.id, found)
            }
        }
    }

    /** Seitenhöhe wie im Buch auf diesem Handy, damit alle Seiten gleich groß sind. */
    private fun pageHeight(entries: List<Entry>): Float {
        val used = entries.firstNotNullOfOrNull { entry ->
            PageDecor.decode(entry.pageDecor).pageHeight.takeIf { it > 0f }
        }
        if (used != null) return usableDiaryHeight(used)
        val screen = context.resources.displayMetrics
        val book = screen.heightPixels * 0.7f * SRC_W / screen.widthPixels
        return usableDiaryHeight(book - (SRC_H - PAGE_H))
    }

    private companion object {
        /** A5 mit 300 Bildpunkten pro Zoll; auf A4 vergrößert noch gut 200. */
        const val PAGE_PIXELS = 1748
        const val PAGE_PIXELS_HIGH = 2480
        /** A5 (148 × 210 mm) in Punkt. */
        const val PAGE_POINTS = 419.53f
        const val PAGE_POINTS_HIGH = 595.28f
        const val PHOTO_SIDE = 1600
        const val MAP_PAPER = 0xFFF4E9D2.toInt()
        /** Die Lizenz der Karte verlangt diese Angabe. */
        const val MAP_CREDIT = "Karten: © OpenStreetMap-Mitwirkende, ODbL · openstreetmap.org/copyright"
        /** Die Lizenz der Wetterdaten verlangt diese Angabe. */
        const val WEATHER_CREDIT = "Wetterdaten: Open-Meteo.com, CC BY 4.0"
    }
}

/** Das Foto auf dem Titelbild, null = keins. */
internal fun coverPhoto(source: BookSource, options: BookOptions): Photo? {
    if (options.coverPhotoId == "") return null
    return source.photos.firstOrNull { it.id == options.coverPhotoId }
        ?: source.photos.firstOrNull { it.id == source.trip.coverPhotoId }
        ?: source.entries.firstNotNullOfOrNull { source.photosByEntry[it.id]?.firstOrNull() }
}
