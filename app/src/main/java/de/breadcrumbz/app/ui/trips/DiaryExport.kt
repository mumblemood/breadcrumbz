package de.breadcrumbz.app.ui.trips

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.withSave
import de.breadcrumbz.app.data.export.JpegPdfWriter
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.data.weather.WeatherService
import de.breadcrumbz.app.data.weather.weatherQueryFor
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.theme.ActiveLook
import de.breadcrumbz.app.ui.theme.FontChoice
import de.breadcrumbz.app.ui.theme.Look
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.Sepia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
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

/** Schreibt das Tagebuch einer Reise als PDF. */
internal class DiaryExporter(
    private val context: Context,
    private val font: FontChoice,
    /** Färbt die Karte passend zum Aussehen der Reise. */
    private val mapFilter: ColorFilter?,
    /** null = Wetter ist ausgeschaltet. */
    private val weatherService: WeatherService?,
    private val photoPath: (String) -> String,
) {
    /** [mapComplete]: Alle Kartenteile waren da (oder es gibt keine Karte). */
    class Result(val pages: Int, val mapComplete: Boolean)

    /**
     * Schreibt das Buch: Titelbild, Karte als Doppelseite, Einträge, Rückblick, Rückseite.
     * Seite 1 liegt rechts, danach wechseln linke und rechte Seiten. [progress] meldet 0 … 1 und kommt vom
     * Hintergrund-Thread.
     */
    suspend fun write(
        target: OutputStream,
        trip: Trip,
        entries: List<Entry>,
        stops: List<Stop>,
        photos: List<Photo>,
        recap: TripRecap?,
        /** null = Reise ohne Pins, dann ohne Karte. */
        route: BookRoute?,
        allPhotos: Boolean,
        progress: (Float) -> Unit,
    ): Result = withContext(Dispatchers.Default) {
        // Doppelte Sicherung zum fehlenden Menüpunkt: Fotos empfangener Reisen
        // dürfen die App nicht verlassen.
        check(!trip.isReceived) { "Empfangene Reisen können nicht exportiert werden." }
        val ordered = diaryOrder(entries)
        val height = pageHeight(ordered)
        val renderer = DiaryPdfRenderer(context, font) { photo ->
            PhotoImporter.decode(photoPath(photo.fileName), maxSide = PHOTO_SIDE)
        }
        val photosByEntry = photos.groupBy { it.entryId }
        val placeById = stops.associate { it.id to it.title }
        val cover = photos.firstOrNull { it.id == trip.coverPhotoId }
            ?: ordered.firstNotNullOfOrNull { photosByEntry[it.id]?.firstOrNull() }

        val weather = weatherOf(ordered, stops, photos)

        val tiles = BookMapTiles(mapFilter, MAP_PAPER)
        val pixels = PAGE_PIXELS / BOOK_PAGE_WIDTH

        var count = 0
        var mapComplete = true
        JpegPdfWriter(target, "Tagebuch ${trip.title}".trim()).use { pdf ->
            fun add(page: DiaryPdfRenderer.Page, numbered: Boolean = true, onMap: Boolean = false) {
                ensureActive()
                val scale = PAGE_PIXELS / page.width
                val bitmap = Bitmap.createBitmap(PAGE_PIXELS, PAGE_PIXELS_HIGH, Bitmap.Config.ARGB_8888)
                val jpeg = try {
                    val canvas = Canvas(bitmap).apply { scale(scale, scale) }
                    val left = count % 2 == 1
                    canvas.withSave { page.draw(this, left) }
                    if (numbered) renderer.drawPageNumber(canvas, page, count + 1, left, onMap)
                    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        .toByteArray()
                } finally {
                    bitmap.recycle()
                }
                pdf.addPage(jpeg, PAGE_PIXELS, PAGE_PIXELS_HIGH, PAGE_POINTS, PAGE_POINTS_HIGH)
                count++
            }
            val period = bookPeriod(recap?.startDate, recap?.endDate)
            var backMap: BookMapTiles.Loaded? = null
            if (route == null) {
                add(renderer.titlePage(trip.title, period, cover, height), numbered = false)
            } else {
                val coverView = renderer.coverView(trip.title, period, route, withPhoto = cover != null)
                val coverMap = tiles.load(coverView, pixels)
                add(renderer.mapCover(trip.title, period, cover, coverView, coverMap, route), numbered = false)
                val spreadView = renderer.spreadView(route)
                val spreadMap = tiles.load(spreadView, pixels)
                renderer.mapSpread(recap, spreadView, spreadMap, route).forEach { add(it, onMap = true) }
                val back = tiles.load(renderer.backView(coverView), pixels)
                backMap = back
                mapComplete = coverMap.complete && spreadMap.complete && back.complete
            }
            ordered.forEachIndexed { index, entry ->
                renderer.entryPages(
                    entry = entry,
                    place = entry.stopId?.let(placeById::get),
                    weather = weather[entry.id],
                    photos = photosByEntry[entry.id].orEmpty(),
                    allPhotos = allPhotos,
                    fallbackHeight = height,
                ).forEach { add(it) }
                progress((index + 1f) / ordered.size)
            }
            // Die Rückseite liegt immer links, die letzte Innenseite also rechts.
            // Ganz unten auf ihr stehen die Quellen.
            val sources = listOfNotNull(
                MAP_CREDIT.takeIf { route != null }, WEATHER_CREDIT.takeIf { weather.isNotEmpty() },
            )
            val recapIsLast = recap != null && count % 2 == 0
            if (recap != null) add(renderer.recapPage(recap, height, if (recapIsLast) sources else emptyList()))
            if (!recapIsLast) {
                if (count % 2 == 1) add(renderer.emptyPage(height))
                add(renderer.emptyPage(height, sources))
            }
            add(renderer.backCover(recap, backMap), numbered = false)
            pdf.finish()
        }
        Result(count, mapComplete)
    }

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

/** „Tagebuch als PDF“: Fotobuch speichern oder über das Teilen-Menü verschicken. */
@Composable
internal fun ExportDiaryDialog(
    trip: Trip,
    entries: List<Entry>,
    stops: List<Stop>,
    photos: List<Photo>,
    /** Letzte Seite; null = keine. */
    recap: TripRecap?,
    /** Für Titelbild und Karte; null = Reise ohne Pins. */
    route: BookRoute?,
    /** null = Wetter ist ausgeschaltet. */
    weatherService: WeatherService?,
    photoPath: (String) -> String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allPhotos by remember { mutableStateOf(true) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val working = job != null
    val exporter = remember {
        val look = ActiveLook.current
        // Dunkle Karten sind für den Bildschirm: Gedruckt wird auf hellem Papier.
        val mapLook = if (look.dark) Look() else look
        DiaryExporter(context.applicationContext, look.font, tileFilter(mapLook), weatherService, photoPath)
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    /** Führt den Export aus; [cleanUp] räumt eine halbe Datei weg. */
    fun run(open: () -> OutputStream?, cleanUp: () -> Unit, done: (DiaryExporter.Result) -> Unit) {
        progress = 0f
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val stream = open() ?: error("Datei nicht schreibbar")
                    stream.use { exporter.write(it, trip, entries, stops, photos, recap, route, allPhotos) { p -> progress = p } }
                }
                done(result)
                if (!result.mapComplete) {
                    toast("Die Karte im PDF hat Lücken. Versuch es mit Internet noch einmal.")
                }
                onDismiss()
            } catch (cancelled: CancellationException) {
                cleanUp()
                throw cancelled
            } catch (error: Exception) {
                cleanUp()
                toast("PDF fehlgeschlagen: ${error.message ?: "unbekannter Fehler"}. Dein Tagebuch ist unverändert.")
            } catch (_: OutOfMemoryError) {
                cleanUp()
                toast("PDF fehlgeschlagen: zu wenig Arbeitsspeicher. Dein Tagebuch ist unverändert.")
            } finally {
                job = null
            }
        }
    }

    fun save(uri: Uri) = run(
        open = { context.contentResolver.openOutputStream(uri) },
        cleanUp = {
            runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
        },
        done = { toast("Tagebuch gespeichert (${it.pages} Seiten).") },
    )

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri -> if (uri != null) save(uri) }

    fun share() {
        // Gleicher Ordner wie beim Reise-Verschicken; Altes wird vorher gelöscht.
        val file = File(File(context.cacheDir, "share"), diaryFileName(trip.title))
        run(
            open = {
                file.parentFile?.apply {
                    deleteRecursively()
                    mkdirs()
                }
                file.outputStream()
            },
            cleanUp = { file.delete() },
            done = {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, trip.title)
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(send, "Tagebuch teilen")) }
                    .onFailure { toast("Keine App zum Teilen gefunden.") }
            },
        )
    }

    PaperAlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Tagebuch als PDF") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    if (entries.isEmpty()) {
                        "Diese Reise hat noch keinen Tagebucheintrag."
                    } else {
                        "Aus „${trip.title}“ wird ein Fotobuch zum Ausdrucken: Titelseite, " +
                            (if (route != null) "Karte als Doppelseite, " else "") +
                            "dann linke und rechte Seiten mit " +
                            (if (entries.size == 1) "deinem Eintrag" else "deinen ${entries.size} Einträgen") +
                            ". Das Format ist A5 und passt auch auf A4."
                    },
                )
                if (entries.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Alle Fotos zeigen")
                            Text(
                                "Zusätzliche Fotoseiten für Einträge mit mehreren Fotos",
                                style = MaterialTheme.typography.bodySmall,
                                color = Sepia,
                            )
                        }
                        Switch(checked = allPhotos, enabled = !working, onCheckedChange = { allPhotos = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    if (working) {
                        Text("Seiten werden gezeichnet …", color = Sepia)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        TextButton(onClick = { saveLauncher.launch(diaryFileName(trip.title)) }) {
                            Text("Als Datei speichern")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !working && entries.isNotEmpty(), onClick = { share() }) { Text("Teilen") }
        },
        dismissButton = {
            TextButton(onClick = {
                val running = job
                if (running != null) running.cancel() else onDismiss()
            }) { Text("Abbrechen") }
        },
    )
}
