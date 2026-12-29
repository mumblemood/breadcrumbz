package de.breadcrumbz.app.ui.trips

import androidx.annotation.DrawableRes
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import android.content.Intent
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import de.breadcrumbz.app.ui.map.PolaroidCard
import de.breadcrumbz.app.ui.map.PolaroidFormat
import de.breadcrumbz.app.data.photo.PhotoImporter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.util.PhotoOriginal
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.domain.util.haversineMeters
import de.breadcrumbz.app.state.TripMapViewModel
import de.breadcrumbz.app.ui.map.PlacePinIcon
import de.breadcrumbz.app.ui.theme.ActiveFonts
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.HandFont
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.NoteFrame
import de.breadcrumbz.app.ui.theme.NotePaper
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.PaperMenuItem
import de.breadcrumbz.app.ui.theme.PaperMenuSection
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.PhotoEmpty
import de.breadcrumbz.app.ui.theme.PhotoInk
import de.breadcrumbz.app.ui.theme.PolaroidWhite
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Papier und Tinte des geltenden Themes; das große Foto ist immer ein heller Abzug.
private val paper: Color get() = NotePaper
private val ink: Color get() = Ink
private val frame: Color get() = NoteFrame
private val photoPaper = Color(0xFFF6EFE1)

/** TextButton mit Lesbarkeit auf dem festen Papierhintergrund. */
@Composable
private fun InkTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.textButtonColors(contentColor = ink),
        content = content,
    )
}

@Composable
private fun rememberBigImage(viewModel: TripMapViewModel, fileName: String): ImageBitmap? {
    // Im Hintergrund und auf Bildschirmgröße verkleinert laden: ein volles
    // 50-MP-Foto würde sonst ruckeln oder die App abstürzen lassen.
    val image by produceState<ImageBitmap?>(initialValue = null, fileName) {
        value = withContext(Dispatchers.IO) {
            PhotoImporter.decode(viewModel.photoPath(fileName), maxSide = BIG_IMAGE_MAX_SIDE)
                ?.asImageBitmap()
        }
    }
    return image
}

private const val BIG_IMAGE_MAX_SIDE = 2048

private fun dateText(time: Long?): String =
    time?.let { SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY).format(Date(it)) }
        ?: "Ohne Zeit"

/** Zeit und Ort: bewusst klein, damit der Text des Eintrags im Vordergrund steht. */
private val MetaTextStyle = androidx.compose.ui.text.TextStyle(fontSize = 11.sp, lineHeight = 13.sp)

/** Zeit und Ort stehen klein unter dem Bild und haben ggf. einen Pin davor. */
@Composable
private fun SmallMeta(text: String, withPin: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (withPin) {
            PlacePinIcon(tint = ink, size = 14.dp)
            Spacer(Modifier.width(4.dp))
        }
        Text(text, color = ink, fontSize = 10.sp, lineHeight = 12.sp)
    }
}

/**
 * Das Polaroid selbst: Der Rand wird gemeinsam mit dem Bild verschoben und gezoomt, das Bild
 * bleibt auf ein normales 4:3-Format zugeschnitten. Ein Klick auf den Titel
 * schaltet ihn in den Bearbeitungsmodus, ein Klick auf das Bild öffnet das
 * Original im Android-Bildviewer.
 */
@Composable
private fun PhotoPolaroidDetail(
    photo: Photo,
    bitmap: ImageBitmap?,
    placeText: String,
    viewModel: TripMapViewModel,
    scale: Float,
    pan: Offset,
    /** Mit zwei Fingern gedreht – wie ein Foto in der Hand. */
    rotation: Float = 0f,
    onOpenOriginal: () -> Unit,
    /** Empfangene Reise: kein Original öffnen, Titel nicht bearbeiten. */
    readOnly: Boolean = false,
    /** Tipp auf die Zeitangabe: Datum und Uhrzeit wählen. */
    onTimeClick: () -> Unit = {},
    /** Tipp auf die Ortsangabe: Ortsauswahl starten. */
    onPlaceClick: () -> Unit = {},
) {
    var editingTitle by remember(photo.id) { mutableStateOf(false) }
    // Nur an das Foto gebunden: jede Speicherung würde sonst die Eingabe zurücksetzen.
    var titleDraft by remember(photo.id) { mutableStateOf(photo.caption) }
    DisposableEffect(photo.id) {
        onDispose { viewModel.flushPendingTexts() }
    }
    val focusRequester = remember { FocusRequester() }
    // Titel sofort fokussieren, damit Tippen ihn wirklich bearbeitbar macht.
    LaunchedEffect(editingTitle) {
        if (editingTitle) focusRequester.requestFocus()
    }
    // Bei jedem Öffnen ein neuer, kleiner Schrägwinkel.
    val tilt = remember(photo.id) { (-9..9).random().toFloat() }
    val titleIsEmpty = titleDraft.isBlank()
    // Ortsnamen wie überall: „Stadt, Staat". Koordinaten erscheinen nie.
    var resolvedPlace by remember(photo.id, placeText) {
        mutableStateOf(placeText)
    }
    LaunchedEffect(photo.id, photo.latitude, photo.longitude, placeText) {
        val lat = photo.latitude
        val lon = photo.longitude
        if (lat != null && lon != null &&
            (placeText == "Ort wird geladen" || placeText == "Ohne Ort")
        ) {
            resolvedPlace = viewModel.placeName(lat, lon) ?: "Ohne Ort"
        } else {
            resolvedPlace = placeText
        }
    }

    val photoAspect = bitmap?.let { PolaroidFormat.aspect(it.width, it.height) }
        ?: PolaroidFormat.DEFAULT_ASPECT
    // Hochkant: das Polaroid liegt gedreht, der dicke Rand mit Titel, Zeit
    // und Ort sitzt rechts und läuft von unten nach oben.
    val sideways = bitmap != null && PolaroidFormat.isSideways(bitmap.width, bitmap.height)
    val imageWidth = if (sideways) 340.dp * photoAspect else 276.dp
    PolaroidCard(
        sideways = sideways,
        captionSize = 84.dp,
        border = 12.dp,
        modifier = Modifier
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                rotationZ = tilt + rotation,
                translationX = pan.x,
                translationY = pan.y,
            )
            .clip(RoundedCornerShape(4.dp))
            .background(photoPaper)
            .border(3.dp, PhotoInk, RoundedCornerShape(4.dp)),
        image = {
            Box(
                modifier = Modifier
                    // Gleiches Format wie auf Karte, zl und im Notizbuch.
                    .size(width = imageWidth, height = imageWidth / photoAspect)
                    .clip(RoundedCornerShape(2.dp))
                    .background(PhotoEmpty)
                    .clickable(enabled = !readOnly) {
                        if (editingTitle) {
                            editingTitle = false
                        } else {
                            onOpenOriginal()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = if (readOnly) "Foto" else "Original anzeigen",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text("Foto konnte nicht geladen werden", color = PhotoInk)
                }
            }
        },
        caption = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (editingTitle && !readOnly) {
                    BasicTextField(
                        value = titleDraft,
                        onValueChange = {
                            titleDraft = it
                            viewModel.updatePhotoCaption(photo.id, it)
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(
                            color = PhotoInk,
                            fontFamily = HandFont,
                            fontSize = (24f * ActiveFonts.titleScale).sp,
                            textAlign = TextAlign.Center,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                } else {
                    Text(
                        text = titleDraft.ifBlank { "Titel" },
                        color = if (titleIsEmpty) PhotoInk.copy(alpha = 0.55f) else PhotoInk,
                        fontFamily = HandFont,
                        fontSize = (24f * ActiveFonts.titleScale).sp,
                        fontStyle = if (titleIsEmpty) FontStyle.Italic else FontStyle.Normal,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.clickable(enabled = !readOnly) { editingTitle = true },
                    )
                }
                Spacer(Modifier.height(8.dp))
                // Ort und Zeitpunkt ganz unten, in einer Zeile und bewusst blasser
                // als der Titel – sie sollen nicht vom Foto ablenken.
                val metaInk = PhotoInk.copy(alpha = 0.55f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Zeitangabe antippen öffnet Datum und Uhrzeit.
                    Row(
                        modifier = Modifier
                            .clickable(enabled = !readOnly, onClick = onTimeClick)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_clock),
                            contentDescription = "Zeitpunkt",
                            tint = metaInk,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = dateText(photo.capturedAt ?: photo.createdAt),
                            color = metaInk,
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = if (photo.capturedAt == null) {
                                FontStyle.Italic
                            } else {
                                FontStyle.Normal
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    // Ortsangabe antippen startet die Ortsauswahl.
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable(enabled = !readOnly, onClick = onPlaceClick)
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlacePinIcon(tint = metaInk, size = 13.dp)
                        Spacer(Modifier.width(4.dp))
                        // Geschätzter Ort: kursiv mit „≈“, wie andere übernommene Angaben.
                        Text(
                            text = if (photo.locationEstimated) "≈ $resolvedPlace (geschätzt)" else resolvedPlace,
                            color = metaInk,
                            style = MaterialTheme.typography.labelSmall,
                            fontStyle = if (photo.locationEstimated) FontStyle.Italic else FontStyle.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
    )
}

/**
 * Pop-up für jedes Element: Foto, Pin oder Eintrag. Der Hauptbereich bleibt
 * sichtbar und wird nur leicht abgedunkelt.
 */
@Composable
fun FullscreenElement(
    elementKey: String,
    viewModel: TripMapViewModel,
    stops: List<Stop>,
    photos: List<Photo>,
    entries: List<Entry>,
    photoBitmap: (String) -> ImageBitmap?,
    onClose: () -> Unit,
    onOpenElement: (String) -> Unit,
    onAddPhotos: (String) -> Unit,
    onAddEntry: (String) -> Unit,
    onAdoptPhotoLocation: (String) -> Unit,
    /** Empfangene Reise: nur ansehen. */
    readOnly: Boolean = false,
    /** Ort eines Pins ändern: Ortsauswahl auf der Karte starten. */
    onPlaceStop: (String) -> Unit = {},
    /** Knöpfe unter dem Foto: Eintrag, Ort, Titelbild, lösen, löschen. */
    onPhotoAction: (String, PhotoAction) -> Unit = { _, _ -> },
    /** Aktuelles Titelbild der Reise – dafür kein „Titelbild“-Knopf. */
    coverPhotoId: String? = null,
    /** Rückblick als letzte Seite im Tagebuch; null = noch nichts zu zeigen. */
    recap: TripRecap? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // Die Foto-Detailansicht zeigt wirklich nur das Polaroid – kein Extra-Kartenform.
    val photoOnly = elementKey.startsWith("photo-")
    val entryOnly = elementKey.startsWith("entry-")
    val detailPhoto = if (photoOnly) {
        photos.firstOrNull { it.id == elementKey.removePrefix("photo-") }
    } else {
        null
    }
    // Gesten wirken über den ganzen Bildschirm, nicht nur auf einem Kartenausschnitt.
    var photoScale by remember(detailPhoto?.id) { mutableStateOf(1f) }
    var photoPan by remember(detailPhoto?.id) { mutableStateOf(Offset.Zero) }
    var photoRotation by remember(detailPhoto?.id) { mutableStateOf(0f) }
    // Blättern im Notizbuch: vorheriger und nächster Eintrag der Reise.
    val orderedEntries = remember(entries) { diaryOrder(entries) }
    // „Seite gestalten“: bleibt nach „Fertig“ bestehen, bis eine andere Seite kommt.
    var decorSession by remember(elementKey) { mutableStateOf<DecorSession?>(null) }
    // Zurück-Taste und Tippen daneben beenden erst das Gestalten, dann das Buch.
    val closeStep = {
        val session = decorSession
        if (session?.active == true) session.finish() else onClose()
    }
    val bookPages = if (recap == null) orderedEntries else orderedEntries + recapPage

    // Ab Android 15 sitzt das Pop-up-Fenster um die Statusleiste tiefer und
    // reicht unten aus dem Bild, ohne dass Android das als Abstand meldet.
    // Darum hier selbst messen, wie viel unten verdeckt ist (in Pixeln).
    val hostView = LocalView.current
    var hiddenBottom by remember { mutableStateOf(0) }

    Dialog(
        onDismissRequest = closeStep,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            // Das Pop-up ist ein eigenes Fenster: Bildschirmfoto-Sperre hier
            // ausdrücklich setzen, sonst wären die Fotos darin abfotografierbar.
            securePolicy = if (readOnly) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
    ) {
        // Etwas dunkler dimmen, damit sich die Detailansicht klar abhebt.
        // Muss im Dialog-Fenster selbst gesetzt werden, nicht im Hauptfenster.
        val dialogView = LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        if (dialogWindow != null) {
            val params = dialogWindow.attributes
            params.dimAmount = 0.38f
            dialogWindow.attributes = params
            dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { area ->
                    val location = IntArray(2)
                    dialogView.getLocationOnScreen(location)
                    val areaBottom = location[1] + area.positionInRoot().y.toInt() + area.size.height
                    hostView.rootView.getLocationOnScreen(location)
                    val bars = ViewCompat.getRootWindowInsets(hostView)
                        ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
                    val visibleBottom = location[1] + hostView.rootView.height - bars
                    hiddenBottom = (areaBottom - visibleBottom).coerceAtLeast(0)
                }
                .then(
                    if (photoOnly || entryOnly) Modifier else Modifier.padding(20.dp),
                )
                .clickable { closeStep() }
                .then(
                    if (photoOnly) {
                        Modifier.pointerInput(detailPhoto?.id) {
                            detectTransformGestures { _, panChange, zoom, turn ->
                                photoScale = (photoScale * zoom).coerceIn(1f, 5f)
                                photoRotation += turn
                                photoPan = Offset(
                                    (photoPan.x + panChange.x)
                                        .coerceIn(-1_200f * photoScale, 1_200f * photoScale),
                                    (photoPan.y + panChange.y)
                                        .coerceIn(-1_600f * photoScale, 1_600f * photoScale),
                                )
                            }
                        }
                    } else {
                        Modifier
                    },
                ),
            // Das aufgeschlagene Buch liegt links am Rand und vertikal in der Mitte.
            contentAlignment = when {
                photoOnly -> Alignment.Center
                // Das Notizbuch liegt oben und lässt die zl größtenteils frei.
                entryOnly -> Alignment.TopStart
                else -> Alignment.TopStart
            },
        ) {
            val diaryEntryId = elementKey.removePrefix("entry-")
            if (entryOnly && bookPages.any { it.id == diaryEntryId }) {
                // Das Tagebuch: aufgeschlagenes Lederbuch, Seiten blättern mit dem Finger.
                DiaryBook(
                    entryId = diaryEntryId,
                    orderedEntries = bookPages,
                    stops = stops,
                    photos = photos,
                    photoBitmap = photoBitmap,
                    viewModel = viewModel,
                    readOnly = readOnly,
                    onOpenElement = onOpenElement,
                    onAddPhotos = onAddPhotos,
                    onClose = onClose,
                    recap = recap,
                    // Oben liegend und so hoch, dass es die zl nur zu etwa 30 % verdeckt.
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .fillMaxHeight(0.7f),
                    decorSession = decorSession,
                    onDecorate = {
                        val running = decorSession
                        if (running != null) {
                            running.resume()
                        } else {
                            entries.firstOrNull { it.id == diaryEntryId }?.let { entry ->
                                decorSession = DecorSession(
                                    entryId = entry.id,
                                    initial = PageDecor.decode(entry.pageDecor),
                                    save = { viewModel.setPageDecor(entry.id, it) },
                                )
                            }
                        }
                    },
                )
                decorSession?.takeIf { it.active }?.let { session ->
                    PageDecorPanel(
                        session = session,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = with(density) { hiddenBottom.toDp() })
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .fillMaxWidth()
                            .fillMaxHeight(0.27f),
                    )
                }
            } else DetailSurface(
                plain = false,
                // Keine runden Ecken mehr – das Detailfenster ist eine flache Fläche.
                shape = RectangleShape,
                colors = CardDefaults.cardColors(
                    // Beim Notizbuch malt die Seite selbst ihr Papier (sie blättert).
                    containerColor = if (photoOnly || entryOnly) Color.Transparent else paper,
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier
                    .then(
                        when {
                            photoOnly -> Modifier.fillMaxSize()
                            else -> Modifier.fillMaxWidth().heightIn(max = 620.dp)
                        },
                    )
                    // Klicks im Kartenbereich nicht nach außen durchreichen.
                    .clickable { if (photoOnly) onClose() },
            ) {
                CompositionLocalProvider(LocalContentColor provides ink) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                when {
                                    photoOnly -> Modifier.fillMaxHeight()
                                    else -> Modifier.verticalScroll(rememberScrollState())
                                },
                            )
                            .then(
                                when {
                                    photoOnly -> Modifier
                                    else -> Modifier.padding(
                                        horizontal = 16.dp, vertical = 10.dp,
                                    )
                                },
                            ),
                        verticalArrangement = if (photoOnly) {
                            Arrangement.Center
                        } else {
                            Arrangement.Top
                        },
                        horizontalAlignment = if (photoOnly) {
                            Alignment.CenterHorizontally
                        } else {
                            Alignment.Start
                        },
                    ) {
                        // Kein Zurück-Knopf: Tippen daneben oder die Back-Taste schließen.
                        when {
                            elementKey.startsWith("photo-") -> {
                                val id = elementKey.removePrefix("photo-")
                                val currentPhoto = photos.firstOrNull { it.id == id }
                                if (currentPhoto == null) {
                                    MissingElement(onClose)
                                } else {
                                    // Bis das große Bild da ist, steht hier schon das kleine.
                                    val bitmap = rememberBigImage(viewModel, currentPhoto.fileName)
                                        ?: photoBitmap(currentPhoto.id)
                                    // Liegt das Foto weit weg vom Pin (Ort im Eintrag
                                    // zurückgesetzt), gilt sein eigener Ort.
                                    val photoStopTitle = currentPhoto.stopId?.let { stopId ->
                                        stops.firstOrNull { it.id == stopId }
                                    }?.takeIf { stop ->
                                        val lat = currentPhoto.latitude
                                        val lon = currentPhoto.longitude
                                        lat == null || lon == null || haversineMeters(
                                            lat, lon, stop.latitude, stop.longitude,
                                        ) < 1_000.0
                                    }?.title
                                    fun pickPhotoTime() {
                                        pickDateTime(
                                            context,
                                            currentPhoto.capturedAt ?: currentPhoto.createdAt,
                                        ) { viewModel.setPhotoTime(currentPhoto.id, it) }
                                    }
                                    val photoPlaceText = when {
                                        !photoStopTitle.isNullOrBlank() -> photoStopTitle
                                        currentPhoto.latitude != null &&
                                            currentPhoto.longitude != null -> "Ort wird geladen"
                                        else -> "Ohne Ort"
                                    }
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PhotoPolaroidDetail(
                                            photo = currentPhoto,
                                            bitmap = bitmap,
                                            placeText = photoPlaceText,
                                            viewModel = viewModel,
                                            scale = photoScale,
                                            pan = photoPan,
                                            rotation = photoRotation,
                                            readOnly = readOnly,
                                            onTimeClick = { pickPhotoTime() },
                                            onPlaceClick = {
                                                onPhotoAction(currentPhoto.id, PhotoAction.PLACE)
                                            },
                                            onOpenOriginal = {
                                                if (readOnly) return@PhotoPolaroidDetail
                                                val file = File(viewModel.photoPath(currentPhoto.fileName))
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    file,
                                                )
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(uri, "image/*")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(
                                                    Intent.createChooser(intent, "Original anzeigen"),
                                                )
                                            },
                                        )
                                        if (!readOnly) {
                                            PhotoActionBar(
                                                photo = currentPhoto,
                                                isCover = currentPhoto.id == coverPhotoId,
                                                viewModel = viewModel,
                                                onPickTime = { pickPhotoTime() },
                                                onAction = { action ->
                                                    onPhotoAction(currentPhoto.id, action)
                                                },
                                                // Über der Navigationsleiste, mit Luft
                                                // nach unten, damit alles sichtbar ist.
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .navigationBarsPadding()
                                                    .padding(bottom = 48.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            elementKey.startsWith("stop-") -> {
                                val id = elementKey.removePrefix("stop-")
                                val stop = stops.firstOrNull { it.id == id }
                                if (stop == null) {
                                    MissingElement(onClose)
                                } else {
                                    val linkedEntries = entries.filter { it.stopId == stop.id }
                                    val linkedPhotos = photos.filter {
                                        it.stopId == stop.id ||
                                            it.entryId in linkedEntries.map { entry -> entry.id }
                                    }
                                    var confirmDeletePin by remember(stop.id) {
                                        mutableStateOf(false)
                                    }
                                    // Ohne eigene Zeit gilt die des Eintrags.
                                    val shownTime = stop.visitedAt
                                        ?: linkedEntries.firstNotNullOfOrNull { it.entryAt }
                                    fun pickStopDateTime() {
                                        pickDateTime(context, shownTime) { chosen ->
                                            viewModel.setStopVisitedAt(stop.id, chosen)
                                        }
                                    }
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            PlacePinIcon(
                                                tint = ink,
                                                size = with(density) {
                                                    MaterialTheme.typography.headlineSmall.fontSize.toDp()
                                                },
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (stop.title.isBlank()) "Pin" else stop.title,
                                                style = MaterialTheme.typography.headlineSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = ink,
                                            )
                                        }
                                        // Zeitpunkt immer mit Uhr-Symbol; Tippen stellt ihn
                                        // ein, der Pin sortiert sich danach in der Route neu ein.
                                        Spacer(Modifier.height(4.dp))
                                        Row(
                                            modifier = Modifier.clickable(enabled = !readOnly) {
                                                pickStopDateTime()
                                            },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_clock),
                                                contentDescription = "Datum und Uhrzeit",
                                                tint = ink,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = shownTime?.let { dateText(it) } ?: "Datum + Uhrzeit",
                                                color = if (shownTime == null) ink.copy(alpha = 0.45f) else ink,
                                                style = MetaTextStyle.copy(fontSize = 12.sp, lineHeight = 14.sp),
                                                fontStyle = if (stop.visitedAt == null) {
                                                    FontStyle.Italic
                                                } else {
                                                    FontStyle.Normal
                                                },
                                            )
                                        }
                                        // Ort darunter, wie beim Foto: Tippen startet
                                        // die Ortsauswahl auf der Karte.
                                        val placeText by produceState<String?>(
                                            initialValue = null,
                                            stop.latitude, stop.longitude,
                                        ) {
                                            value = viewModel.placeName(stop.latitude, stop.longitude)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clickable(enabled = !readOnly) { onPlaceStop(stop.id) }
                                                .padding(vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            PlacePinIcon(tint = ink, size = 14.dp)
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = placeText ?: "Ort auf der Karte",
                                                color = ink,
                                                style = MetaTextStyle.copy(fontSize = 12.sp, lineHeight = 14.sp),
                                            )
                                        }
                                        // Häkchen: Pin ohne Eintrag in der Zeitleiste
                                        // zeigen oder nur auf der Karte lassen.
                                        if (stop.entryId == null && linkedEntries.isEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = !readOnly) {
                                                        viewModel.setStopShowInTimeline(
                                                            stop.id,
                                                            !stop.showInTimeline,
                                                        )
                                                    }
                                                    .padding(end = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Checkbox(
                                                    checked = stop.showInTimeline,
                                                    onCheckedChange = null,
                                                    enabled = !readOnly,
                                                    colors = CheckboxDefaults.colors(
                                                        checkedColor = ink,
                                                        uncheckedColor = ink,
                                                        checkmarkColor = frame,
                                                    ),
                                                )
                                                Text(
                                                    "In der Zeitleiste anzeigen",
                                                    color = ink,
                                                    style = MetaTextStyle.copy(fontSize = 13.sp, lineHeight = 15.sp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(enabled = !readOnly) {
                                                    viewModel.setStopParking(stop.id, !stop.isParking)
                                                }
                                                .padding(end = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Checkbox(
                                                checked = stop.isParking,
                                                onCheckedChange = null,
                                                enabled = !readOnly,
                                                colors = CheckboxDefaults.colors(
                                                    checkedColor = ink,
                                                    uncheckedColor = ink,
                                                    checkmarkColor = frame,
                                                ),
                                            )
                                            Text(
                                                "Parkplatz",
                                                color = ink,
                                                style = MetaTextStyle.copy(fontSize = 13.sp, lineHeight = 15.sp),
                                            )
                                        }
                                        if (stop.isParking) {
                                            Text(
                                                "Gehst du von hier zu Fuß weiter, führt die Route " +
                                                    "danach von selbst hierher zurück.",
                                                color = ink.copy(alpha = 0.7f),
                                                style = MetaTextStyle.copy(fontSize = 12.sp, lineHeight = 14.sp),
                                            )
                                        }
                                        // Pins haben kein Verkehrsmittel. Das
                                        // wird ausschließlich am Reiseabschnitt
                                        // eingestellt (Tippen auf die Linie).
                                        linkedEntries.forEach { entry ->
                                            Spacer(Modifier.height(12.dp))
                                            InkTextButton(onClick = {
                                                onOpenElement("entry-${entry.id}")
                                            }) {
                                                Text(entry.title.ifBlank { "Eintrag" })
                                            }
                                            if (entry.body.isNotBlank()) {
                                                Text(entry.body, color = ink)
                                            }
                                        }
                                        if (linkedPhotos.isNotEmpty()) {
                                            Spacer(Modifier.height(12.dp))
                                            Text("Fotos", fontWeight = FontWeight.Bold, color = ink)
                                            Row(
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                linkedPhotos.forEach { photo ->
                                                    val bitmap = photoBitmap(photo.id)
                                                    Box(
                                                        modifier = Modifier
                                                            .size(96.dp)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(frame)
                                                            .clickable {
                                                                onOpenElement("photo-${photo.id}")
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (bitmap != null) {
                                                            Image(
                                                                bitmap = bitmap,
                                                                contentDescription = photo.caption,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize(),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        Spacer(Modifier.height(12.dp))
                                        // Dieselben Knöpfe wie unter einem Foto.
                                        if (!readOnly) Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (stop.entryId == null && linkedEntries.isEmpty()) {
                                                // Einträge entstehen nur hier, von Hand: ein
                                                // leerer tbe an diesem Pin, mit der Zeit des Pins.
                                                PhotoActionButton(R.drawable.ic_menu_entry, "Neuer Eintrag") {
                                                    onAddEntry(stop.id)
                                                }
                                            }
                                            PhotoActionButton(R.drawable.ic_menu_pin, "Ort ändern") {
                                                onPlaceStop(stop.id)
                                            }
                                            PhotoActionButton(R.drawable.ic_menu_clock, "Zeit ändern") {
                                                pickStopDateTime()
                                            }
                                            PhotoActionButton(R.drawable.ic_menu_trash, "Löschen") {
                                                confirmDeletePin = true
                                            }
                                        }
                                        if (confirmDeletePin) {
                                            PaperAlertDialog(
                                                onDismissRequest = { confirmDeletePin = false },
                                                title = { Text("Pin löschen?") },
                                                text = {
                                                    Text(
                                                        "Einträge und Fotos bleiben erhalten. " +
                                                            "Ein Eintrag an diesem Pin steht danach " +
                                                            "ohne Ort in der Zeitleiste.",
                                                    )
                                                },
                                                confirmButton = {
                                                    TextButton(onClick = {
                                                        viewModel.deleteStop(stop.id)
                                                        viewModel.selectStop(null)
                                                        confirmDeletePin = false
                                                        onClose()
                                                    }) { Text("Löschen", color = SealRed) }
                                                },
                                                dismissButton = {
                                                    TextButton(onClick = {
                                                        confirmDeletePin = false
                                                    }) { Text("Abbrechen") }
                                                },
                                            )
                                        }
                                    }
                                }
                            }

                            else -> MissingElement(onClose)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingElement(onClose: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Dieses Element gibt es nicht mehr.", color = ink)
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onClose,
            colors = ButtonDefaults.buttonColors(
                containerColor = ink,
                contentColor = paper,
            ),
        ) { Text("← Zurück", color = paper) }
    }
}

/** Wie eine Card – im Notizbuch aber ohne Zuschnitt, damit Fotos über den Rand dürfen. */
@Composable
private fun DetailSurface(
    plain: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
    colors: androidx.compose.material3.CardColors,
    elevation: androidx.compose.material3.CardElevation,
    modifier: Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    if (plain) {
        Column(modifier = modifier, content = content)
    } else {
        Card(shape = shape, colors = colors, elevation = elevation, modifier = modifier, content = content)
    }
}

/** Was man mit einem Foto in der Detailansicht tun kann. */
enum class PhotoAction { NEW_ENTRY, PLACE, COVER, DETACH, DELETE }

/**
 * Papierknöpfe unter dem Polaroid. Löschen fragt vorher nach; das Foto
 * verschwindet dann aus der Reise (die Datei in der Galerie bleibt).
 */
@Composable
private fun PhotoActionBar(
    photo: Photo,
    isCover: Boolean,
    viewModel: TripMapViewModel,
    onPickTime: () -> Unit,
    onAction: (PhotoAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by remember(photo.id) { mutableStateOf(false) }
    var resetOpen by remember(photo.id) { mutableStateOf(false) }
    // Ursprüngliche Werte; bis sie gelesen sind, fehlt „Zurücksetzen“.
    val original by produceState<PhotoOriginal?>(initialValue = null, photo) {
        value = viewModel.originalOf(photo)
    }
    val timeChanged = original?.timeChanged(photo) == true
    val placeChanged = original?.placeChanged(photo) == true
    val loose = photo.entryId == null
    val needsPlace = loose &&
        (photo.latitude == null || photo.longitude == null || photo.locationEstimated)
    Column(
        modifier = modifier
            .background(paper.copy(alpha = 0.96f), RoundedCornerShape(14.dp))
            .border(2.dp, ink, RoundedCornerShape(14.dp))
            // Tippen auf die Leiste schließt nicht das Foto.
            .clickable(enabled = true, onClick = {})
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Oben Zeit und Ort, darunter alles andere – in einer Reihe wäre es zu breit.
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            PhotoActionButton(R.drawable.ic_menu_clock, "Zeit ändern", onPickTime)
            if (loose) {
                PhotoActionButton(R.drawable.ic_menu_pin, if (needsPlace) "Ort setzen" else "Ort ändern") {
                    onAction(PhotoAction.PLACE)
                }
            }
            if (timeChanged || placeChanged) {
                PhotoActionButton(R.drawable.ic_menu_undo, "Zurücksetzen") { resetOpen = true }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            PhotoActionButton(R.drawable.ic_menu_entry, "Neuer Eintrag") { onAction(PhotoAction.NEW_ENTRY) }
            if (!loose) PhotoActionButton(R.drawable.ic_menu_detach, "Lösen") { onAction(PhotoAction.DETACH) }
            if (!isCover) {
                PhotoActionButton(R.drawable.ic_menu_cover, "Titelbild") { onAction(PhotoAction.COVER) }
            }
            PhotoActionButton(R.drawable.ic_menu_trash, "Löschen") { confirmDelete = true }
        }
    }
    val resetTo = original
    if (resetOpen && resetTo != null) {
        PhotoResetDialog(
            original = resetTo,
            timeChanged = timeChanged,
            placeChanged = placeChanged,
            inEntry = !loose,
            viewModel = viewModel,
            onResetTime = {
                resetOpen = false
                viewModel.resetPhotoTime(photo.id)
            },
            onResetPlace = {
                resetOpen = false
                viewModel.resetPhotoPlace(photo.id)
            },
            onDismiss = { resetOpen = false },
        )
    }
    if (confirmDelete) {
        PaperAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Foto löschen?") },
            text = {
                Text(
                    "Das Foto verschwindet aus dieser Reise. Das Original in deiner " +
                        "Galerie bzw. in Google Fotos bleibt erhalten.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onAction(PhotoAction.DELETE)
                }) { Text("Löschen", color = SealRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") }
            },
        )
    }
}

/** Zeit und Ort einzeln zurücksetzen; zeigt vorher, was danach gilt. */
@Composable
private fun PhotoResetDialog(
    original: PhotoOriginal,
    timeChanged: Boolean,
    placeChanged: Boolean,
    inEntry: Boolean,
    viewModel: TripMapViewModel,
    onResetTime: () -> Unit,
    onResetPlace: () -> Unit,
    onDismiss: () -> Unit,
) {
    val place by produceState<String?>(initialValue = null, original) {
        val lat = original.latitude
        val lon = original.longitude
        value = if (lat != null && lon != null) viewModel.placeName(lat, lon) else null
    }
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zurücksetzen") },
        text = {
            Column {
                if (timeChanged) {
                    Text(
                        original.capturedAt?.let { "Zeit bei der Aufnahme: ${dateText(it)}" }
                            ?: "Zu diesem Foto ist keine Aufnahmezeit bekannt. Es bekommt " +
                                "wieder die Zeit, zu der du es eingefügt hast.",
                    )
                    Spacer(Modifier.height(6.dp))
                    PaperMenuSection {
                        PaperMenuItem(R.drawable.ic_menu_clock, "Zeit zurücksetzen", onResetTime)
                    }
                }
                if (placeChanged) {
                    if (timeChanged) Spacer(Modifier.height(8.dp))
                    Text(
                        when {
                            !original.hasPlace ->
                                "Zu diesem Foto ist kein Aufnahmeort bekannt. Dein " +
                                    "gesetzter Ort wird entfernt und, wenn möglich, aus der " +
                                    "Reise geschätzt."
                            inEntry ->
                                "Ort der Aufnahme: ${place ?: "auf der Karte"}. Nur dieses " +
                                    "Foto zieht um, der Eintrag bleibt an seinem Ort."
                            else -> "Ort der Aufnahme: ${place ?: "auf der Karte"}"
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    PaperMenuSection {
                        PaperMenuItem(R.drawable.ic_menu_pin, "Ort zurücksetzen", onResetPlace)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun PhotoActionButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(24.dp),
        )
        Text(
            label,
            color = ink,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}
