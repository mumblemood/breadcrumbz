package de.breadcrumbz.app.ui.trips

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.breadcrumbz.app.R
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.data.settings.SettingsStore
import de.breadcrumbz.app.data.weather.WeatherService
import de.breadcrumbz.app.domain.model.BookFormat
import de.breadcrumbz.app.domain.model.BookOptions
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.PhotoCrop
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.model.photoWindow
import de.breadcrumbz.app.domain.model.wholePhotoZoom
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.ui.map.PolaroidFormat
import de.breadcrumbz.app.ui.theme.ActiveLook
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.Look
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.PaperMenuItem
import de.breadcrumbz.app.ui.theme.PaperMenuSection
import de.breadcrumbz.app.ui.theme.PaperMenuSwitch
import de.breadcrumbz.app.ui.theme.PaperSheet
import de.breadcrumbz.app.ui.theme.ParchmentEdge
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.Sepia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import kotlin.math.roundToInt

/** Breite der Seiten in Bildpunkten: klein in der Übersicht, groß beim Antippen. */
private const val SMALL_PAGE = 540
private const val LARGE_PAGE = 1_080

private enum class BookEdit { MENU, TITLE, SUBTITLE, COVER }

/** Foto, dessen Ausschnitt gerade geändert wird. [full]: für die ganzseitige Ansicht. */
private class CropTarget(val photo: Photo, val full: Boolean)

/**
 * „Tagebuch als PDF“: zeigt das Fotobuch, bevor es gespeichert oder geteilt
 * wird. Alle Änderungen gelten nur fürs PDF und werden je Reise gemerkt.
 */
@Composable
internal fun BookPreviewScreen(
    settings: SettingsStore,
    trip: Trip,
    entries: List<Entry>,
    stops: List<Stop>,
    photos: List<Photo>,
    /** Reise in Zahlen; null = noch nichts zu zählen. */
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
    val source = remember(trip, entries, stops, photos, recap, route) {
        BookSource(trip, entries, stops, photos, recap, route)
    }
    var options by remember(trip.id) { mutableStateOf(settings.bookOptions(trip.id)) }
    var book by remember { mutableStateOf<Book?>(null) }
    var failed by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<BookEdit?>(null) }
    /** Fotos, die gerade in der Fotoauswahl stehen. */
    var photoSheet by remember { mutableStateOf<List<Photo>?>(null) }
    var cropTarget by remember { mutableStateOf<CropTarget?>(null) }
    /** Nummer der groß gezeigten Seite. */
    var opened by remember { mutableStateOf<Int?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val working = job != null
    val exporter = remember {
        val look = ActiveLook.current
        // Dunkle Karten sind für den Bildschirm: Gedruckt wird auf hellem Papier.
        val mapLook = if (look.dark) Look() else look
        DiaryExporter(context.applicationContext, look.font, tileFilter(mapLook), weatherService, photoPath)
    }
    val drawn = remember { LruCache<BookPage, ImageBitmap>(16) }

    fun change(new: BookOptions) {
        options = new
        settings.setBookOptions(trip.id, new)
    }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    LaunchedEffect(source, options) {
        if (entries.isEmpty()) return@LaunchedEffect
        try {
            book = exporter.plan(source, options)
            failed = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        } catch (_: OutOfMemoryError) {
            failed = true
        }
    }

    /** Führt den Export aus; [cleanUp] räumt eine halbe Datei weg. */
    fun run(open: () -> OutputStream?, cleanUp: () -> Unit, done: (Book) -> Unit) {
        if (job != null) return
        progress = 0f
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val stream = open() ?: error("Datei nicht schreibbar")
                    stream.use { exporter.write(it, source, options) { p -> progress = p } }
                }
                done(result)
                if (!result.mapComplete) {
                    toast("Die Karte im PDF hat Lücken. Versuch es mit Internet noch einmal.")
                }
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

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        if (uri != null) {
            run(
                open = { context.contentResolver.openOutputStream(uri) },
                cleanUp = { runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) } },
                done = { toast("Fotobuch gespeichert (${it.pages.size} Seiten).") },
            )
        }
    }

    val bookTitle = options.title.ifBlank { trip.title }

    fun share() {
        // Gleicher Ordner wie beim Reise-Verschicken; Altes wird vorher gelöscht.
        val file = File(File(context.cacheDir, "share"), diaryFileName(bookTitle))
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
                    putExtra(Intent.EXTRA_SUBJECT, bookTitle)
                    clipData = ClipData.newRawUri(file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(send, "Fotobuch teilen")) }
                    .onFailure { toast("Keine App zum Teilen gefunden.") }
            },
        )
    }

    BackHandler {
        when {
            working -> job?.cancel()
            opened != null -> opened = null
            else -> onDismiss()
        }
    }

    val shown = book
    val large = opened?.takeIf { shown != null }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = Ink) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { if (large != null) opened = null else onDismiss() },
                    enabled = !working,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "Zurück",
                        tint = Ink,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Fotobuch", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        when {
                            shown == null -> "Zum Ausdrucken"
                            else -> "${shown.pages.size} Seiten, ${shown.format.label}, ${shown.format.size}"
                        },
                        color = Sepia,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    entries.isEmpty() -> Hint("Diese Reise hat noch keinen Tagebucheintrag.")
                    shown == null && failed ->
                        Hint("Die Vorschau hat nicht geklappt. Speichern und Teilen kannst du trotzdem versuchen.")
                    shown == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Hint("Die Vorschau wird vorbereitet …")
                        LinearProgressIndicator(Modifier.padding(horizontal = 48.dp).fillMaxWidth())
                    }
                    large != null -> LargePages(
                        book = shown,
                        start = large - 1,
                        exporter = exporter,
                        enabled = !working,
                        onEdit = { edit = it },
                        onPhotos = { photoSheet = it },
                        onCrop = { photo, full -> cropTarget = CropTarget(photo, full) },
                        onChange = ::change,
                        options = options,
                    )
                    else -> Spreads(shown, exporter, drawn, onOpen = { opened = it })
                }
            }
            if (working) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text("Seiten werden gezeichnet …", color = Sepia)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { job?.cancel() }, modifier = Modifier.align(Alignment.End)) {
                        Text("Abbrechen")
                    }
                }
            } else if (entries.isNotEmpty() && large == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    TextButton(onClick = { edit = BookEdit.MENU }) { Text("Anpassen") }
                    TextButton(onClick = { saveLauncher.launch(diaryFileName(bookTitle)) }) { Text("Speichern") }
                    TextButton(onClick = { share() }) { Text("Teilen") }
                }
            }
        }
    }

    val period = remember(recap) { bookPeriod(recap?.startDate, recap?.endDate).orEmpty() }
    when (edit) {
        BookEdit.MENU -> BookMenu(
            options = options,
            title = bookTitle,
            subtitle = options.subtitle ?: period,
            hasRoute = route != null,
            hasWeather = weatherService != null,
            skipped = shown?.skipped.orEmpty(),
            onChange = ::change,
            onEdit = { edit = it },
            onDismiss = { if (edit == BookEdit.MENU) edit = null },
        )
        BookEdit.TITLE -> BookTextDialog(
            heading = "Titel",
            hint = "Nur im Fotobuch. Deine Reise behält ihren Namen.",
            initial = bookTitle,
            automatic = trip.title,
            automaticLabel = "Name der Reise",
            onDone = { change(options.copy(title = if (it == trip.title) "" else it)) },
            onDismiss = { edit = null },
        )
        BookEdit.SUBTITLE -> BookTextDialog(
            heading = "Untertitel",
            hint = "Steht unter dem Titel. Leer lassen für keinen Untertitel.",
            initial = options.subtitle ?: period,
            automatic = period,
            automaticLabel = "Reisezeitraum",
            onDone = { change(options.copy(subtitle = if (it == period) null else it)) },
            onDismiss = { edit = null },
        )
        BookEdit.COVER -> CoverDialog(
            photos = photos,
            selected = coverPhoto(source, options)?.id,
            photoPath = photoPath,
            onPick = { change(options.copy(coverPhotoId = it)) },
            onDismiss = { edit = null },
        )
        null -> Unit
    }
    photoSheet?.let { list ->
        BookPhotosSheet(
            photos = list,
            options = options,
            photoPath = photoPath,
            onChange = ::change,
            onCrop = { cropTarget = CropTarget(it, it.id in options.fullPhotos) },
            onDismiss = { photoSheet = null },
        )
    }
    cropTarget?.let { target ->
        CropDialog(
            target = target,
            pageAspect = 1f / options.format.ratio,
            initial = options.crops[target.photo.id] ?: PhotoCrop(),
            photoPath = photoPath,
            onDone = { crop ->
                val crops = options.crops - target.photo.id
                change(options.copy(crops = if (crop == PhotoCrop()) crops else crops + (target.photo.id to crop)))
            },
            onDismiss = { cropTarget = null },
        )
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = Sepia, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
}

/** Übersicht: das aufgeschlagene Buch, Doppelseite unter Doppelseite. */
@Composable
private fun Spreads(
    book: Book,
    exporter: DiaryExporter,
    drawn: LruCache<BookPage, ImageBitmap>,
    onOpen: (Int) -> Unit,
) {
    // Seite 1 liegt allein rechts, die Rückseite allein links.
    val spreads = remember(book) {
        listOf(listOf(null, book.pages.first())) +
            book.pages.drop(1).chunked(2).map { listOf(it.first(), it.getOrNull(1)) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Tippe auf eine Seite, um sie groß zu sehen oder zu ändern.", color = Sepia)
        }
        items(spreads) { spread ->
            Row(Modifier.fillMaxWidth()) {
                spread.forEach { page ->
                    if (page == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        PageImage(
                            book.format, page, exporter, SMALL_PAGE, drawn,
                            Modifier
                                .weight(1f)
                                .border(0.5.dp, ParchmentEdge)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "Groß ansehen",
                                    onClick = { onOpen(page.number) },
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Bis die neue Seite gezeichnet ist, bleibt die alte stehen: So flackert nach Änderungen nichts. */
@Composable
private fun PageImage(
    format: BookFormat,
    page: BookPage,
    exporter: DiaryExporter,
    width: Int,
    drawn: LruCache<BookPage, ImageBitmap>?,
    modifier: Modifier,
) {
    var image by remember { mutableStateOf(drawn?.get(page)) }
    LaunchedEffect(page) {
        val known = drawn?.get(page)
        if (known != null) {
            image = known
            return@LaunchedEffect
        }
        val new = try {
            exporter.render(format, page, width).asImageBitmap()
        } catch (_: OutOfMemoryError) {
            return@LaunchedEffect
        }
        image = new
        drawn?.put(page, new)
    }
    Box(modifier.aspectRatio(1f / format.ratio).background(Color(0xFFF3E6CC))) {
        image?.let {
            Image(
                it,
                contentDescription = "Seite ${page.number}: ${page.label}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Eine Seite groß, zum Wischen, darunter was sich an ihr ändern lässt. */
@Composable
private fun LargePages(
    book: Book,
    start: Int,
    exporter: DiaryExporter,
    enabled: Boolean,
    options: BookOptions,
    onEdit: (BookEdit) -> Unit,
    onPhotos: (List<Photo>) -> Unit,
    onCrop: (Photo, Boolean) -> Unit,
    onChange: (BookOptions) -> Unit,
) {
    val pager = rememberPagerState(initialPage = start.coerceIn(0, book.pages.lastIndex)) { book.pages.size }
    val page = book.pages[pager.currentPage.coerceIn(0, book.pages.lastIndex)]
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 20.dp),
            pageSpacing = 12.dp,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { index ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                book.pages.getOrNull(index)?.let {
                    PageImage(book.format, it, exporter, LARGE_PAGE, null, Modifier.border(0.5.dp, ParchmentEdge))
                }
            }
        }
        Text(
            "Seite ${page.number}: ${page.label}",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
        )
        Row(
            modifier = Modifier.heightIn(min = 52.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            @Composable
            fun photosButton() {
                if (page.photos.isNotEmpty()) {
                    TextButton(enabled = enabled, onClick = { onPhotos(page.photos) }) { Text("Fotos") }
                }
            }

            @Composable
            fun leaveOut(label: String, new: BookOptions) {
                TextButton(enabled = enabled, onClick = { onChange(new) }) { Text(label, color = SealRed) }
            }
            when (page.kind) {
                BookPageKind.COVER -> {
                    TextButton(enabled = enabled, onClick = { onEdit(BookEdit.TITLE) }) { Text("Titel") }
                    TextButton(enabled = enabled, onClick = { onEdit(BookEdit.SUBTITLE) }) { Text("Untertitel") }
                    TextButton(enabled = enabled, onClick = { onEdit(BookEdit.COVER) }) { Text("Foto") }
                    page.photos.firstOrNull()?.let {
                        TextButton(enabled = enabled, onClick = { onCrop(it, false) }) { Text("Ausschnitt") }
                    }
                }
                BookPageKind.MAP -> leaveOut("Karte weglassen", options.copy(map = false))
                BookPageKind.RECAP -> leaveOut("Rückblick weglassen", options.copy(recap = false))
                BookPageKind.BACK -> leaveOut("Rückseite weglassen", options.copy(back = false))
                BookPageKind.ENTRY -> page.key?.let {
                    photosButton()
                    leaveOut("Eintrag weglassen", options.copy(skipped = options.skipped + it))
                }
                BookPageKind.PHOTOS -> page.key?.let {
                    photosButton()
                    leaveOut("Fotoseite weglassen", options.copy(skipped = options.skipped + it))
                }
                BookPageKind.FULL_PHOTO -> page.photos.firstOrNull()?.let { photo ->
                    TextButton(enabled = enabled, onClick = { onCrop(photo, true) }) { Text("Ausschnitt") }
                    leaveOut("Nicht mehr ganzseitig", options.copy(fullPhotos = options.fullPhotos - photo.id))
                }
                BookPageKind.BLANK -> Text(
                    "Damit das Buch beim Drucken aufgeht.",
                    color = Sepia,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** „Anpassen“: alles, was sich am Buch als Ganzes ändern lässt. */
@Composable
private fun BookMenu(
    options: BookOptions,
    title: String,
    subtitle: String,
    hasRoute: Boolean,
    hasWeather: Boolean,
    skipped: List<Pair<String, String>>,
    onChange: (BookOptions) -> Unit,
    onEdit: (BookEdit) -> Unit,
    onDismiss: () -> Unit,
) {
    PaperSheet(
        title = "Fotobuch anpassen",
        subtitle = "Gilt nur fürs PDF. Deine Reise bleibt, wie sie ist.",
        onDismiss = onDismiss,
    ) {
        PaperMenuSection("Format") {
            BookFormat.entries.forEach { format ->
                PaperMenuItem(
                    R.drawable.ic_menu_pdf, format.label, { onChange(options.copy(format = format)) },
                    hint = format.size,
                    value = if (format == options.format) "gewählt" else null,
                )
            }
        }
        PaperMenuSection("Titelbild") {
            PaperMenuItem(R.drawable.ic_menu_pencil, "Titel", { pick { onEdit(BookEdit.TITLE) } }, value = title)
            PaperMenuItem(
                R.drawable.ic_menu_calendar, "Untertitel", { pick { onEdit(BookEdit.SUBTITLE) } },
                value = subtitle.ifBlank { "keiner" },
            )
            PaperMenuItem(
                R.drawable.ic_menu_cover, "Titelfoto", { pick { onEdit(BookEdit.COVER) } },
                value = if (options.coverPhotoId == "") "keins" else null,
            )
        }
        PaperMenuSection("Seiten") {
            if (hasRoute) {
                PaperMenuSwitch(
                    R.drawable.ic_map, "Karte als Doppelseite", options.map, { onChange(options.copy(map = it)) },
                )
            }
            PaperMenuSwitch(
                R.drawable.ic_menu_photo, "Alle Fotos zeigen", options.allPhotos,
                { onChange(options.copy(allPhotos = it)) },
                hint = "Fotoseiten für Einträge mit mehreren Fotos",
            )
            PaperMenuSwitch(
                R.drawable.ic_menu_recap, "Reise-Rückblick", options.recap, { onChange(options.copy(recap = it)) },
            )
            PaperMenuSwitch(
                R.drawable.ic_menu_pdf, "Rückseite", options.back, { onChange(options.copy(back = it)) },
            )
        }
        PaperMenuSection("Auf den Seiten") {
            PaperMenuSwitch(
                R.drawable.ic_list, "Seitenzahlen", options.pageNumbers,
                { onChange(options.copy(pageNumbers = it)) },
            )
            if (hasWeather) {
                PaperMenuSwitch(
                    R.drawable.ic_weather_partly_day, "Wetter", options.weather,
                    { onChange(options.copy(weather = it)) },
                )
            }
            PaperMenuSwitch(
                R.drawable.ic_diary_decorate, "Sticker und freie Texte", options.stickers,
                { onChange(options.copy(stickers = it)) },
            )
        }
        if (skipped.isNotEmpty()) {
            PaperMenuSection("Weggelassen, antippen zum Zurückholen") {
                skipped.forEach { (key, label) ->
                    PaperMenuItem(
                        R.drawable.ic_menu_undo, label, { onChange(options.copy(skipped = options.skipped - key)) },
                    )
                }
            }
        }
        if (options != BookOptions()) {
            PaperMenuSection {
                PaperMenuItem(
                    R.drawable.ic_menu_restore, "Alles wie am Anfang", { pick { onChange(BookOptions()) } },
                )
            }
        }
    }
}

@Composable
private fun BookTextDialog(
    heading: String,
    hint: String,
    initial: String,
    automatic: String,
    automaticLabel: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.replace('\n', ' ').take(80) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(hint, color = Sepia, style = MaterialTheme.typography.bodySmall)
                if (automatic.isNotBlank() && text != automatic) {
                    TextButton(onClick = { text = automatic }) { Text("$automaticLabel einsetzen") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDone(text.trim())
                onDismiss()
            }) { Text("Übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** Titelfoto nur fürs Buch. [onPick]: Foto, leer = keins, null = wie in der Reiseliste. */
@Composable
private fun CoverDialog(
    photos: List<Photo>,
    selected: String?,
    photoPath: (String) -> String,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    fun pick(id: String?) {
        onPick(id)
        onDismiss()
    }
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Titelfoto") },
        text = {
            Column {
                Row {
                    TextButton(onClick = { pick(null) }) { Text("Wie in der Reise") }
                    TextButton(onClick = { pick("") }) { Text("Kein Foto") }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.heightIn(max = 420.dp),
                ) {
                    items(photos, key = { it.id }) { photo ->
                        PhotoTile(photo, photoPath, selected = photo.id == selected, onClick = { pick(photo.id) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

/** Kleines quadratisches Vorschaubild. [note] steht als Streifen darauf. */
@Composable
private fun PhotoTile(
    photo: Photo,
    photoPath: (String) -> String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    val image by produceState<ImageBitmap?>(null, photo.fileName) {
        value = withContext(Dispatchers.IO) {
            PhotoImporter.decode(photoPath(photo.fileName), maxSide = 260)?.asImageBitmap()
        }
    }
    val frame = if (selected) 3.dp else 0.dp
    Box(
        modifier
            .aspectRatio(1f)
            .background(if (selected) SealRed else ParchmentEdge)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(frame),
    ) {
        image?.let {
            Image(
                it,
                contentDescription = photo.caption.ifBlank { "Foto" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (note != null) {
            Text(
                note,
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0x99000000))
                    .padding(vertical = 2.dp),
            )
        }
    }
}

/** Fotos eines Eintrags: eins antippen, darüber steht, was sich ändern lässt. */
@Composable
private fun BookPhotosSheet(
    photos: List<Photo>,
    options: BookOptions,
    photoPath: (String) -> String,
    onChange: (BookOptions) -> Unit,
    onCrop: (Photo) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(photos.first()) }
    val id = selected.id
    val hidden = id in options.hiddenPhotos
    val full = id in options.fullPhotos
    PaperSheet(
        title = "Fotos im Buch",
        subtitle = "Tippe unten auf ein Foto. Dein Tagebuch bleibt, wie es ist.",
        onDismiss = onDismiss,
    ) {
        PaperMenuSection("Ausgewähltes Foto") {
            PaperMenuSwitch(
                R.drawable.ic_menu_photo, "Im Buch zeigen", !hidden,
                { show ->
                    onChange(
                        options.copy(hiddenPhotos = if (show) options.hiddenPhotos - id else options.hiddenPhotos + id),
                    )
                },
            )
            PaperMenuSwitch(
                R.drawable.ic_fullscreen, "Ganze Seite", full && !hidden,
                { on ->
                    onChange(
                        options.copy(
                            fullPhotos = if (on) options.fullPhotos + id else options.fullPhotos - id,
                            hiddenPhotos = if (on) options.hiddenPhotos - id else options.hiddenPhotos,
                        ),
                    )
                },
                hint = "Eigene Seite ohne Rand",
            )
            PaperMenuItem(
                R.drawable.ic_fit_all, "Ausschnitt ändern", { onCrop(selected) }, enabled = !hidden,
            )
        }
        photos.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { photo ->
                    PhotoTile(
                        photo, photoPath,
                        selected = photo.id == id,
                        onClick = { selected = photo },
                        modifier = Modifier.weight(1f),
                        note = when (photo.id) {
                            in options.hiddenPhotos -> "weggelassen"
                            in options.fullPhotos -> "ganze Seite"
                            else -> null
                        },
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Ausschnitt verschieben und vergrößern. Der Rahmen hat das Format, das im Buch gedruckt wird. */
@Composable
private fun CropDialog(
    target: CropTarget,
    pageAspect: Float,
    initial: PhotoCrop,
    photoPath: (String) -> String,
    onDone: (PhotoCrop) -> Unit,
    onDismiss: () -> Unit,
) {
    val image by produceState<ImageBitmap?>(null, target) {
        value = withContext(Dispatchers.IO) {
            PhotoImporter.decode(photoPath(target.photo.fileName), maxSide = 1_400)?.asImageBitmap()
        }
    }
    var crop by remember { mutableStateOf(initial) }
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ausschnitt") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "Mit einem Finger verschieben, mit zwei Fingern vergrößern.",
                    color = Sepia,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                val photo = image
                if (photo == null) {
                    // Platz schon beim Laden freihalten, damit das Fenster nicht nachträglich wächst.
                    Box(
                        Modifier.weight(1f, fill = false).heightIn(max = 440.dp).aspectRatio(pageAspect),
                        contentAlignment = Alignment.Center,
                    ) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                } else {
                    val aspect = if (target.full) pageAspect else PolaroidFormat.aspect(photo.width, photo.height)
                    val whole = wholePhotoZoom(photo.width, photo.height, aspect)
                    val smallest = if (target.full) whole else 1f
                    Canvas(
                        Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = 440.dp)
                            .aspectRatio(aspect)
                            .background(Color(0xFFF3E6CC))
                            .border(1.dp, Ink)
                            .clipToBounds()
                            .semantics { contentDescription = "Fotoausschnitt" }
                            .pointerInput(photo, aspect) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val scaled = crop.copy(zoom = (crop.zoom * zoom).coerceIn(smallest, 4f))
                                    val window = photoWindow(photo.width, photo.height, aspect, scaled)
                                    val perPixel = window.width / size.width
                                    crop = PhotoCrop(
                                        x = (window.left + window.width / 2f - pan.x * perPixel) / photo.width,
                                        y = (window.top + window.height / 2f - pan.y * perPixel) / photo.height,
                                        zoom = scaled.zoom,
                                    )
                                }
                            },
                    ) {
                        val shown = crop.copy(zoom = crop.zoom.coerceAtLeast(smallest))
                        val window = photoWindow(photo.width, photo.height, aspect, shown)
                        val scale = size.width / window.width
                        drawImage(
                            photo,
                            dstOffset = IntOffset((-window.left * scale).roundToInt(), (-window.top * scale).roundToInt()),
                            dstSize = IntSize((photo.width * scale).roundToInt(), (photo.height * scale).roundToInt()),
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                    Row {
                        if (target.full && whole < 0.99f) {
                            TextButton(onClick = { crop = PhotoCrop(zoom = whole) }) { Text("Ganzes Foto") }
                        }
                        TextButton(onClick = { crop = PhotoCrop() }) {
                            Text(if (target.full) "Seite füllen" else "Zurücksetzen")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = image != null, onClick = {
                onDone(crop)
                onDismiss()
            }) { Text("Übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
