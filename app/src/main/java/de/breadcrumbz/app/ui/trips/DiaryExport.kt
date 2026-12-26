package de.breadcrumbz.app.ui.trips

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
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
import de.breadcrumbz.app.data.export.JpegPdfWriter
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.data.weather.WeatherService
import de.breadcrumbz.app.data.weather.weatherQueryFor
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.PAGE_UNITS
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.theme.ActiveLook
import de.breadcrumbz.app.ui.theme.FontChoice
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
import kotlin.math.roundToInt

/** Reihenfolge der Seiten im Tagebuch – im Buch und im PDF gleich. */
internal fun diaryOrder(entries: List<Entry>): List<Entry> =
    entries.sortedWith(compareBy<Entry>({ it.entryAt ?: Long.MAX_VALUE }, { it.createdAt }))

/** Dateiname für das PDF, z. B. „Tagebuch Italien 2026.pdf“. */
internal fun diaryFileName(title: String): String {
    val clean = title.replace(Regex("[^\\p{L}\\p{N} _.-]"), "").trim().take(60)
    return "Tagebuch ${clean.ifBlank { "Reise" }}.pdf"
}

/** Schreibt das Tagebuch einer Reise als PDF. */
internal class DiaryExporter(
    private val context: Context,
    private val font: FontChoice,
    /** null = Wetter ist ausgeschaltet. */
    private val weatherService: WeatherService?,
    private val photoPath: (String) -> String,
) {
    /**
     * Gibt die Zahl der Seiten zurück. [progress] meldet 0 … 1 und kommt vom
     * Hintergrund-Thread.
     */
    suspend fun write(
        target: OutputStream,
        trip: Trip,
        entries: List<Entry>,
        stops: List<Stop>,
        photos: List<Photo>,
        recap: TripRecap?,
        allPhotos: Boolean,
        progress: (Float) -> Unit,
    ): Int = withContext(Dispatchers.Default) {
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

        var count = 0
        JpegPdfWriter(target, "Tagebuch ${trip.title}".trim()).use { pdf ->
            fun add(page: DiaryPdfRenderer.Page) {
                ensureActive()
                val width = PAGE_PIXELS
                val scale = width / PAGE_UNITS
                val pixelHeight = (page.height * scale).roundToInt()
                val bitmap = Bitmap.createBitmap(width, pixelHeight, Bitmap.Config.ARGB_8888)
                val jpeg = try {
                    page.draw(Canvas(bitmap).apply { scale(scale, scale) })
                    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                        .toByteArray()
                } finally {
                    bitmap.recycle()
                }
                pdf.addPage(jpeg, width, pixelHeight, PAGE_POINTS, PAGE_POINTS * page.height / PAGE_UNITS)
                count++
            }
            add(renderer.titlePage(trip.title, period(ordered), cover, WEATHER_CREDIT.takeIf { weather.isNotEmpty() }, height))
            ordered.forEachIndexed { index, entry ->
                renderer.entryPages(
                    entry = entry,
                    place = entry.stopId?.let(placeById::get),
                    weather = weather[entry.id],
                    photos = photosByEntry[entry.id].orEmpty(),
                    allPhotos = allPhotos,
                    fallbackHeight = height,
                ).forEach(::add)
                progress((index + 1f) / ordered.size)
            }
            if (recap != null) add(renderer.recapPage(recap, height))
            pdf.finish()
        }
        count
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

    private fun period(entries: List<Entry>): String? {
        val times = entries.mapNotNull { it.entryAt }
        if (times.isEmpty()) return null
        val format = SimpleDateFormat("d. MMMM yyyy", Locale.GERMANY)
        val first = format.format(Date(times.min()))
        val last = format.format(Date(times.max()))
        return if (first == last) first else "$first – $last"
    }

    private companion object {
        /** Breite einer Seite im Bild; bei A5-Breite rund 230 Punkte pro Zoll. */
        const val PAGE_PIXELS = 1334
        /** A5-Breite (148 mm) in Punkt. */
        const val PAGE_POINTS = 419.53f
        const val PHOTO_SIDE = 1000
        /** Die Lizenz der Wetterdaten verlangt diese Angabe. */
        const val WEATHER_CREDIT = "Wetterdaten: Open-Meteo.com (CC BY 4.0)"
    }
}

/** „Tagebuch als PDF“: speichern oder über das Teilen-Menü verschicken. */
@Composable
internal fun ExportDiaryDialog(
    trip: Trip,
    entries: List<Entry>,
    stops: List<Stop>,
    photos: List<Photo>,
    /** Letzte Seite; null = keine. */
    recap: TripRecap?,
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
    val exporter = remember { DiaryExporter(context.applicationContext, ActiveLook.current.font, weatherService, photoPath) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    /** Führt den Export aus; [cleanUp] räumt eine halbe Datei weg. */
    fun run(open: () -> OutputStream?, cleanUp: () -> Unit, done: (Int) -> Unit) {
        progress = 0f
        job = scope.launch {
            try {
                val pages = withContext(Dispatchers.IO) {
                    val stream = open() ?: error("Datei nicht schreibbar")
                    stream.use { exporter.write(it, trip, entries, stops, photos, recap, allPhotos) { p -> progress = p } }
                }
                done(pages)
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
        done = { pages -> toast("Tagebuch gespeichert ($pages Seiten).") },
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
                        "Aus „${trip.title}“ wird ein PDF mit Titelseite und " +
                            (if (entries.size == 1) "einem Eintrag" else "${entries.size} Einträgen") +
                            ", samt Fotos, Stickern und freien Texten. Jeder kann es öffnen, " +
                            "auch ohne Breadcrumbz."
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
