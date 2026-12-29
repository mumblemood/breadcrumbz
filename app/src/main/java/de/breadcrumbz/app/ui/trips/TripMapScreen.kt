package de.breadcrumbz.app.ui.trips

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import android.net.Uri
import androidx.compose.material3.LinearProgressIndicator
import de.breadcrumbz.app.data.photo.BulkPhotoSource
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.breadcrumbz.app.R
import de.breadcrumbz.app.data.photo.ImportedPhoto
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.data.photo.PhotoStaging
import de.breadcrumbz.app.data.route.OnlineRoute
import de.breadcrumbz.app.data.route.RouteRequest
import de.breadcrumbz.app.data.route.RoutingService
import de.breadcrumbz.app.data.route.loadRoutes
import de.breadcrumbz.app.data.settings.SettingsStore
import de.breadcrumbz.app.data.share.NearbySync
import de.breadcrumbz.app.data.share.TripShareManager
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.OverlayMode
import de.breadcrumbz.app.domain.model.RouteChoice
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.defaultRouteChoice
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.model.TimelineStyle
import de.breadcrumbz.app.domain.util.visibleRuns
import de.breadcrumbz.app.domain.util.tripDays
import de.breadcrumbz.app.domain.util.TripEnd
import de.breadcrumbz.app.domain.util.content
import de.breadcrumbz.app.domain.util.legKeys
import de.breadcrumbz.app.domain.util.chronologicalStops
import de.breadcrumbz.app.domain.util.fitsTripEnd
import de.breadcrumbz.app.domain.util.haversineMeters
import de.breadcrumbz.app.domain.util.isParkingReturn
import de.breadcrumbz.app.domain.util.legCountsTo
import de.breadcrumbz.app.domain.util.legModes
import de.breadcrumbz.app.domain.util.outerStopsAfterReorder
import de.breadcrumbz.app.domain.util.overviewPoints
import de.breadcrumbz.app.domain.util.realStopId
import de.breadcrumbz.app.domain.util.routeLegs
import de.breadcrumbz.app.domain.util.routeVisits
import de.breadcrumbz.app.domain.util.VisibleRow
import de.breadcrumbz.app.domain.util.RoutePath
import de.breadcrumbz.app.domain.util.RouteSpot
import de.breadcrumbz.app.domain.util.currentListKey
import de.breadcrumbz.app.domain.util.rowIndexFor
import de.breadcrumbz.app.domain.util.segmentKey
import de.breadcrumbz.app.domain.util.stopTimes
import de.breadcrumbz.app.domain.util.timeForTimelineSpot
import de.breadcrumbz.app.domain.util.timelineRows
import de.breadcrumbz.app.domain.util.tripEnds
import de.breadcrumbz.app.domain.util.withLegCounting
import de.breadcrumbz.app.domain.util.tripTimeRange
import de.breadcrumbz.app.state.DuplicateCleanup
import de.breadcrumbz.app.state.LooseImportResult
import de.breadcrumbz.app.state.TripMapViewModel
import de.breadcrumbz.app.ui.map.AdventureTimeline
import de.breadcrumbz.app.ui.map.CityLoopOverlay
import de.breadcrumbz.app.ui.map.CityRoutes
import de.breadcrumbz.app.ui.map.MapCamera
import de.breadcrumbz.app.ui.map.ScrollSync
import de.breadcrumbz.app.ui.map.StyledTimeline
import de.breadcrumbz.app.ui.map.TimelineActions
import de.breadcrumbz.app.ui.map.TimelineLink
import de.breadcrumbz.app.ui.map.DraftPinOverlay
import de.breadcrumbz.app.ui.map.PinInteractionOverlay
import de.breadcrumbz.app.ui.map.ModeStampOverlay
import de.breadcrumbz.app.ui.map.StampPath
import de.breadcrumbz.app.ui.map.PolaroidMotion
import de.breadcrumbz.app.ui.map.PolaroidOverlay
import de.breadcrumbz.app.ui.map.RouteEditOverlay
import de.breadcrumbz.app.ui.map.RouteStyling
import de.breadcrumbz.app.ui.map.TrackOverlay
import de.breadcrumbz.app.ui.map.TrackPath
import de.breadcrumbz.app.ui.map.TrackStyle
import de.breadcrumbz.app.ui.map.TimelineTab
import de.breadcrumbz.app.ui.map.VerticalTimeline
import de.breadcrumbz.app.ui.theme.ActiveFonts
import de.breadcrumbz.app.ui.theme.ActiveLook
import de.breadcrumbz.app.ui.theme.AppTheme
import de.breadcrumbz.app.ui.theme.Copper
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.InkIconTint
import de.breadcrumbz.app.ui.theme.Look
import de.breadcrumbz.app.ui.theme.MutedInk
import de.breadcrumbz.app.ui.theme.PhotoEmpty
import de.breadcrumbz.app.ui.theme.resolveLook
import de.breadcrumbz.app.ui.theme.tileMatrix
import androidx.compose.ui.draw.shadow
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.PaperIconButton
import de.breadcrumbz.app.ui.theme.Parchment
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.SealRedDark
import de.breadcrumbz.app.ui.theme.Sepia
import de.breadcrumbz.app.ui.theme.iconRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal fun standardTiles() = XYTileSource(
    "OSM-Standard",
    0,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.tile.openstreetmap.org/",
        "https://b.tile.openstreetmap.org/",
        "https://c.tile.openstreetmap.org/",
    ),
    "© OpenStreetMap-Mitwirkende",
)

private fun contrastTiles() = XYTileSource(
    "OSM-Kontrast",
    0,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.tile.openstreetmap.fr/hot/",
        "https://b.tile.openstreetmap.fr/hot/",
        "https://c.tile.openstreetmap.fr/hot/",
    ),
    "© OpenStreetMap-Mitwirkende, HOT",
)

/** Färbt die OSM-Kacheln passend zum Aussehen, siehe [tileMatrix]. */
internal fun tileFilter(look: Look) = ColorMatrixColorFilter(ColorMatrix(tileMatrix(look)))

/** Ein gemeinsames Ziel für beide Richtungen der Karten-/Zeitleisten-Synchronisation. */
private data class SyncTarget(
    val key: String?,
    val origin: String,
    val seq: Long,
)

/** Ein Abschnitt gehört immer zu genau einem Start-Ziel-Paar. */
private data class RouteSegment(
    val key: String,
    val fromStopId: String,
    val arrivalStopId: String,
    /** Pins, unter denen Verkehrsmittel und Routenführung gespeichert sind. */
    val storedFromId: String,
    val storedToId: String,
    val points: List<GeoPoint>,
)

/**
 * Abstand eines Tipps zur gezeichneten Linie – nicht nur zu ihren Punkten.
 * Bei dicht beieinander liegenden Abschnitten landet das Pop-up sonst am
 * falschen Abschnitt und zeigt die An-/Abreise-Häkchen nicht an.
 */
private fun distanceToPolylineMeters(point: GeoPoint, points: List<GeoPoint>): Double {
    if (points.isEmpty()) return Double.MAX_VALUE
    if (points.size == 1) {
        return haversineMeters(
            point.latitude, point.longitude,
            points[0].latitude, points[0].longitude,
        )
    }
    var best = Double.MAX_VALUE
    for (index in 0 until points.size - 1) {
        val from = points[index]
        val to = points[index + 1]
        val midLatRad = Math.toRadians(
            (from.latitude + to.latitude + point.latitude) / 3.0,
        )
        val latMeters = 111_320.0
        val lonMeters = latMeters * cos(midLatRad).coerceAtLeast(0.01)
        val ax = from.longitude * lonMeters
        val ay = from.latitude * latMeters
        val bx = to.longitude * lonMeters
        val by = to.latitude * latMeters
        val px = point.longitude * lonMeters
        val py = point.latitude * latMeters
        val dx = bx - ax
        val dy = by - ay
        val lengthSquared = dx * dx + dy * dy
        val part = if (lengthSquared > 0.0) {
            (((px - ax) * dx + (py - ay) * dy) / lengthSquared).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
        val closestX = ax + dx * part
        val closestY = ay + dy * part
        best = minOf(best, hypot(px - closestX, py - closestY))
    }
    return best
}

/** Vorgeschlagener neuer Pin. Die Frage steht oben, wenn sie ihn unten verdecken würde. */
private data class DraftPin(val point: GeoPoint, val askAtTop: Boolean)

/** Das Pop-up zu einem Abschnitt der Route. */
private sealed interface SegmentDialog {
    val segment: RouteSegment
    data class Detail(override val segment: RouteSegment) : SegmentDialog
}

/**
 * Schieberegler zwischen Karte und Zeitleiste: ein Pergamentband mit der
 * gestrichelten Reisespur. Ziehen am Griff bewegt Karte und zl mit. Das
 * Verkehrsmittel zeigt nur die zl, passend zur Bildschirmmitte.
 */
@Composable
private fun RouteScrollbar(
    /** Als Funktion: Beim Wischen wird nur neu gezeichnet, nicht neu aufgebaut. */
    fraction: () -> Float,
    onFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val moveTo by rememberUpdatedState(onFraction)
    var width by remember { mutableStateOf(0f) }
    val thumbPx = with(density) { 36.dp.toPx() }
    val padPx = with(density) { 12.dp.toPx() }
    fun fractionAt(x: Float): Float {
        val usable = width - thumbPx - padPx * 2f
        return if (usable > 0f) ((x - padPx - thumbPx / 2f) / usable).coerceIn(0f, 1f) else 0f
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .onGloballyPositioned { width = it.size.width.toFloat() }
            // Für die Vorlesefunktion ein normaler Schieberegler.
            .semantics {
                contentDescription = "Position in der Reise"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction().coerceIn(0f, 1f), 0f..1f)
                setProgress { target ->
                    onFraction(target.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    moveTo(fractionAt(change.position.x))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset -> moveTo(fractionAt(offset.x)) }
            },
    ) {
        val usable = (width - thumbPx - padPx * 2f).coerceAtLeast(1f)
        // Pergamentband mit Tintenrand, darauf die Spur: zurückgelegt in
        // Tinte, noch vor einem blass. Start als rotes Siegel, Ziel als Kreuz.
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .align(Alignment.Center),
        ) {
            val radius = size.height / 2f
            drawRoundRect(
                color = Parchment,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
            )
            drawRoundRect(
                color = Ink,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
            )
            val y = size.height / 2f
            val startX = padPx + thumbPx / 2f - 6.dp.toPx()
            val endX = size.width - padPx - thumbPx / 2f + 6.dp.toPx()
            val thumbX = padPx + thumbPx / 2f - 6.dp.toPx() + fraction() * usable
            val dash = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx()))
            drawLine(
                color = Sepia.copy(alpha = 0.45f),
                start = androidx.compose.ui.geometry.Offset(thumbX, y),
                end = androidx.compose.ui.geometry.Offset(endX, y),
                strokeWidth = 2.dp.toPx(),
                pathEffect = dash,
            )
            drawLine(
                color = Ink,
                start = androidx.compose.ui.geometry.Offset(startX, y),
                end = androidx.compose.ui.geometry.Offset(thumbX, y),
                strokeWidth = 2.5.dp.toPx(),
                pathEffect = dash,
            )
            drawCircle(SealRed, radius = 5.dp.toPx(), center = androidx.compose.ui.geometry.Offset(startX, y))
            val cross = 4.dp.toPx()
            drawLine(
                SealRed,
                androidx.compose.ui.geometry.Offset(endX - cross, y - cross),
                androidx.compose.ui.geometry.Offset(endX + cross, y + cross),
                strokeWidth = 2.5.dp.toPx(),
            )
            drawLine(
                SealRed,
                androidx.compose.ui.geometry.Offset(endX - cross, y + cross),
                androidx.compose.ui.geometry.Offset(endX + cross, y - cross),
                strokeWidth = 2.5.dp.toPx(),
            )
        }
        // Griff: Papierknopf mit drei Griffrillen.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((padPx - 6.dp.toPx() + fraction() * usable).roundToInt(), 0) }
                .size(36.dp)
                .shadow(3.dp, CircleShape)
                .background(PaperCard, CircleShape)
                .border(2.dp, Ink, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) {
                    Box(Modifier.size(width = 2.dp, height = 14.dp).background(Ink, CircleShape))
                }
            }
        }
    }
}

/**
 * So viele Vorschaubilder kommen beim Laden zuerst dazu, danach jeweils doppelt
 * so viele: Nach jedem Schub ordnet sich die ganze zl neu an.
 */
private const val THUMBNAIL_BATCH = 24

/**
 * Vorschaubilder aller Fotos, je Foto-ID. Sie laden im Hintergrund: Bei einer
 * Reise mit hunderten Fotos stand die App sonst beim Öffnen still.
 */
@Composable
private fun rememberThumbnails(
    viewModel: TripMapViewModel,
    photos: List<Photo>,
): Map<String, ImageBitmap> {
    var loaded by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }
    val files = remember(photos) { photos.associate { it.id to it.fileName } }
    LaunchedEffect(files) {
        // Gelöschte Fotos freigeben.
        if (loaded.keys.any { it !in files }) loaded = loaded.filterKeys { it in files }
        val missing = files.filterKeys { it !in loaded }.entries.toList()
        var start = 0
        var size = THUMBNAIL_BATCH
        while (start < missing.size) {
            val batch = missing.subList(start, minOf(start + size, missing.size))
            start += size
            size *= 2
            val fresh = withContext(Dispatchers.IO) {
                batch.mapNotNull { (id, fileName) ->
                    ensureActive()
                    PhotoImporter.decode(viewModel.photoPath(fileName), sampleSize = 8)
                        ?.let { id to it.asImageBitmap() }
                }
            }
            loaded = loaded + fresh
        }
    }
    return loaded
}

@Composable
private fun rememberFullImage(viewModel: TripMapViewModel, fileName: String): ImageBitmap? {
    // Im Hintergrund und verkleinert laden – schützt vor Abstürzen bei großen Fotos.
    val image by produceState<ImageBitmap?>(initialValue = null, fileName) {
        value = withContext(Dispatchers.IO) {
            PhotoImporter.decode(viewModel.photoPath(fileName), maxSide = 2048)
                ?.asImageBitmap()
        }
    }
    return image
}

private fun formatDate(time: Long?, withYear: Boolean = false): String {
    if (time == null) return "–"
    val pattern = if (withYear) "dd.MM.yyyy HH:mm" else "dd.MM.yyyy"
    return SimpleDateFormat(pattern, Locale.GERMANY).format(Date(time))
}

/** Route und die Stelle jedes zl-Elements darauf (-1 = nicht an der Linie). */
private class AlignedRoute(val path: RoutePath, val indexOf: Map<String, Int>)

/** Mitte und Zoomstufe, mit der ein zl-Element „gut sichtbar“ ist. */
private data class ItemView(val center: GeoPoint, val zoom: Double)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripMapScreen(
    viewModel: TripMapViewModel,
    routingService: RoutingService,
    shareManager: TripShareManager,
    settingsStore: SettingsStore,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Aus Google Fotos (o. Ä.) geteilte Fotos, die in diese Reise sollen. */
    incomingPhotos: List<ImportedPhoto>? = null,
    onIncomingPhotosHandled: () -> Unit = {},
) {
    val trip by viewModel.trip.collectAsStateWithLifecycle()
    // Empfangene Reise: nur ansehen, keine Bildschirmfotos.
    val readOnly = trip?.isReceived == true
    SecureScreen(enabled = readOnly)
    var shareDialogOpen by remember { mutableStateOf(false) }
    var diaryExportOpen by remember { mutableStateOf(false) }
    val stops by viewModel.stops.collectAsStateWithLifecycle()
    val photos by viewModel.photos.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val allEntries by viewModel.allEntries.collectAsStateWithLifecycle()
    val allTimeline by viewModel.timeline.collectAsStateWithLifecycle()
    /** Einträge, deren Zwischenstationen (Pins) gerade ausgeklappt sind. */
    var openPinEntries by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Eingeklappte Pins fehlen in zl und Liste; Karte und Route behalten sie.
    /** Transit-Fahrten, deren Umstiege gerade ausgeklappt sind. */
    var openTransits by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val timeline = remember(allTimeline, openPinEntries, openTransits) {
        allTimeline.filter {
            (it.hostEntryId == null || it.hostEntryId in openPinEntries) &&
                (it.transitId == null || it.kind == TimelineKind.TRANSIT || it.transitId in openTransits)
        }
    }
    val transit by viewModel.transit.collectAsStateWithLifecycle()
    val transitLegs = remember(transit) { transit.legKeys }
    val transferIds = remember(transit) { transit.content.stopIds }
    val pinHosts = remember(allTimeline) {
        buildMap {
            allTimeline.forEach { item ->
                val stopId = item.stopId
                val hostId = item.hostEntryId
                if (stopId != null && hostId != null) put(stopId, hostId)
            }
        }
    }
    val waypoints by viewModel.waypoints.collectAsStateWithLifecycle()
    val storedSegmentModes by viewModel.segmentModes.collectAsStateWithLifecycle()
    val onlineRouting by viewModel.onlineRouting.collectAsStateWithLifecycle()
    val routeReady by viewModel.routeReady.collectAsStateWithLifecycle()
    val activeStopId by viewModel.selectedStopId.collectAsStateWithLifecycle()
    val pendingPhotoId by viewModel.pendingPhotoId.collectAsStateWithLifecycle()
    val pendingEntryId by viewModel.pendingEntryId.collectAsStateWithLifecycle()
    // Ort-Modus: Karte im Vollbild, ohne Kopfzeile, Regler und Zeitleiste.
    val pendingPin by viewModel.pendingPin.collectAsStateWithLifecycle()
    val createdStopId by viewModel.createdStopId.collectAsStateWithLifecycle()
    val placing = pendingPhotoId != null || pendingEntryId != null || pendingPin != null
    /** Nach langem Halten vorgeschlagener Pin; erst „Hier setzen“ speichert ihn. */
    var draftPin by remember { mutableStateOf<DraftPin?>(null) }

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    /** zl über die Lasche eingeklappt: Karte groß, Schieberegler bleibt. */
    var timelineCollapsed by rememberSaveable { mutableStateOf(false) }
    /** Senkrechte Ansicht: alle Einträge untereinander, liegt über der Karte. */
    var listView by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    /** Letzte gemeldete Scrollposition der zl (0..1); löst kein Neuzeichnen aus. */
    val timelineFraction = remember { floatArrayOf(0f) }
    /** Stand der Liste, der schon zur zl passt (nach Öffnen oder Antippen). */
    var listSyncedAt by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    /** Aus der Liste neu angelegter Eintrag, der nach dem Schließen gezeigt wird. */
    var revealInList by remember { mutableStateOf<String?>(null) }
    /** Höhe der klebenden Tagesüberschrift in der Liste. */
    val listHeaderPx = with(LocalDensity.current) { 48.dp.roundToPx() }

    var didCenter by remember { mutableStateOf(false) }
    /** Rohwert der Karte; wird erst nach kurzer Ruhe weitergegeben. */
    var rawMapCenter by remember { mutableStateOf<GeoPoint?>(null) }
    /** Kurz nach einer programmgesteuerten Bewegung kein Echo zurückschicken. */
    var syncLockUntil by remember { mutableStateOf(0L) }
    var syncSeq by remember { mutableStateOf(0L) }
    var syncTarget by remember { mutableStateOf<SyncTarget?>(null) }
    var scrollSync by remember { mutableStateOf(ScrollSync(0f, "start", 0L)) }
    var fullscreenKey by remember { mutableStateOf<String?>(null) }
    val recap by viewModel.recap.collectAsStateWithLifecycle()
    /** Tagebuch, das unter einem daraus geöffneten Polaroid offen bleibt. */
    var diaryUnderKey by remember { mutableStateOf<String?>(null) }
    var centerKey by remember { mutableStateOf<String?>(null) }
    val markers = remember { mutableMapOf<String, Marker>() }
    var stackPhotoIds by remember { mutableStateOf<List<String>>(emptyList()) }
    /** Zoomstufe, bei der der Fächer aufging (deutlich herauszoomen schließt ihn). */
    var stackAtZoom by remember { mutableStateOf(0.0) }
    /** Fächer per Tipp geöffnet (nicht durch die zl): mit Schleier und Zettel. */
    var stackByTap by remember { mutableStateOf(false) }
    /** Wo jede Foto-Karte gerade liegt – überlebt das Neubauen der Foto-Ebene. */
    val polaroidMotion = remember { PolaroidMotion() }
    /** Element, für das Stapel gerade automatisch aufgefächert sind. */
    var autoStackKey by remember { mutableStateOf<String?>(null) }
    var coverPickerOpen by remember { mutableStateOf(false) }
    var lookPickerOpen by remember { mutableStateOf(false) }
    var segmentDialog by remember { mutableStateOf<SegmentDialog?>(null) }
    var defaultModePickerOpen by remember { mutableStateOf(false) }
    /** Menü „An- und Abreise“; bleibt während der Ortsauswahl vorgemerkt. */
    var tripEndsOpen by remember { mutableStateOf(false) }
    var hiddenLegsOpen by remember { mutableStateOf(false) }
    /** Transit-Abschnitt, dessen Pop-up gleich aufgehen soll. */
    var transitToOpen by remember { mutableStateOf<String?>(null) }
    // Überlebt auch, wenn Android die App während der Fotoauswahl beendet.
    var photoTargetEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    // „+“ → „Bild einfügen“: Auswahl landet als lose Fotos in der zl.
    var pickLoosePhotos by rememberSaveable { mutableStateOf(false) }
    var addMenuOpen by remember { mutableStateOf(false) }
    // Loses Foto lang gedrückt (ohne Ziehen): kleines Menü dazu.
    var photoMenuId by remember { mutableStateOf<String?>(null) }
    var zoomOutToCurrent by remember { mutableStateOf(false) }
    var didRequestEmptyLocation by remember { mutableStateOf(false) }
    var mapBounds by remember { mutableStateOf(Rect.Zero) }
    /** Zuletzt geöffnetes Foto: roter Rahmen auf Karte und Zeitleiste, bis man weiterwischt. */
    var highlightedPhotoId by remember { mutableStateOf<String?>(null) }
    /** Springt die Zeitleiste gezielt zu einem Foto, statt nach Kartennähe zu raten. */
    var focusKey by remember { mutableStateOf<String?>(null) }
    var lastFocusAt by remember { mutableStateOf(0L) }
    var photoToDelete by remember { mutableStateOf<String?>(null) }
    var waypointToDelete by remember { mutableStateOf<String?>(null) }

    var editingTitle by remember { mutableStateOf(false) }
    var titleDraft by remember { mutableStateOf("") }
    var tripMenuExpanded by remember { mutableStateOf(false) }
    val look = ActiveLook.current
    var appliedOverlayMode by remember { mutableStateOf<OverlayMode?>(null) }
    var appliedLook by remember { mutableStateOf<Look?>(null) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val undoState by viewModel.undoState.collectAsStateWithLifecycle()
    val undoMessages = remember { SnackbarHostState() }
    // Nach einer neuen Änderung gibt es nichts mehr zu wiederholen.
    LaunchedEffect(undoState.redoLabel) {
        if (undoState.redoLabel == null) undoMessages.currentSnackbarData?.dismiss()
    }

    val thumbnails = rememberThumbnails(viewModel, photos)
    // Stabile Lambda: sonst wird die Zeitleiste bei jeder Recomposition neu vermessen.
    val bitmapForPhoto = remember(thumbnails) { { id: String -> thumbnails[id] } }
    val photosByEntry = remember(photos) {
        photos.filter { it.entryId != null }
            .sortedBy { it.capturedAt ?: it.createdAt }
            .groupBy { it.entryId.orEmpty() }
            .mapValues { entry -> entry.value.map { it.id } }
    }
    val timelinePhotoPath = remember(photos) {
        val names = photos.associate { it.id to it.fileName }
        val path = { id: String -> names[id]?.let { viewModel.photoPath(it) } }
        path
    }
    val timelineStyle by settingsStore.timelineStyle.collectAsStateWithLifecycle()
    var timelineStyleOpen by remember { mutableStateOf(false) }
    val entryBodies = remember(allEntries) { allEntries.associate { it.id to it.body } }
    val photoTimes = remember(photos) {
        photos.associate { it.id to (it.capturedAt ?: it.createdAt) }
    }

    /** Kanonische Position eines Timeline-Eintrags – auch ohne eigenen Pin. */
    fun geoFor(item: TimelineItem): GeoPoint? {
        val stop = item.stopId?.let { id -> stops.firstOrNull { it.id == id } }
        if (stop != null) return GeoPoint(stop.latitude, stop.longitude)
        if (item.kind == TimelineKind.TRANSIT) {
            // Mitte der Fahrt: der mittlere Umstieg oder die Mitte der Strecke.
            val stations = transit.firstOrNull { it.id == item.transitId }?.stations ?: return null
            val before = stations[(stations.size - 1) / 2]
            val after = stations[stations.size / 2]
            return GeoPoint(
                (before.latitude + after.latitude) / 2.0,
                (before.longitude + after.longitude) / 2.0,
            )
        }
        val entryPhotoIds = item.entryId?.let { photosByEntry[it] }.orEmpty()
        val photoId = item.photoId ?: entryPhotoIds.firstOrNull()
        val photo = photoId?.let { id -> photos.firstOrNull { it.id == id } }
        if (photo?.latitude != null && photo.longitude != null) {
            return GeoPoint(photo.latitude, photo.longitude)
        }
        return null
    }

    // Alle Orte der Zeitleiste in Reihenfolge. Daraus lässt sich jede Position
    // zwischen zwei Einträgen berechnen – die Synchronisation läuft fließend.
    val geoPath = remember(timeline, stops, photosByEntry, photos, transit) {
        timeline.mapNotNull { geoFor(it) }
    }

    fun pointAtFraction(fraction: Float): GeoPoint? {
        if (geoPath.isEmpty()) return null
        if (geoPath.size == 1) return geoPath.first()
        val scaled = fraction.coerceIn(0f, 1f) * (geoPath.size - 1).toFloat()
        val index = scaled.toInt().coerceAtMost(geoPath.size - 2)
        val part = scaled - index
        val from = geoPath[index]
        val to = geoPath[index + 1]
        return GeoPoint(
            from.latitude + (to.latitude - from.latitude) * part,
            from.longitude + (to.longitude - from.longitude) * part,
        )
    }

    fun fractionForGeo(point: GeoPoint): Float? {
        if (geoPath.isEmpty()) return null
        if (geoPath.size == 1) return 0f
        var bestDistance = Double.MAX_VALUE
        var bestFraction = 0.0
        for (index in 0 until geoPath.size - 1) {
            val from = geoPath[index]
            val to = geoPath[index + 1]
            val dx = to.longitude - from.longitude
            val dy = to.latitude - from.latitude
            val lengthSquared = dx * dx + dy * dy
            val part = if (lengthSquared > 0.0) {
                (((point.longitude - from.longitude) * dx +
                    (point.latitude - from.latitude) * dy) / lengthSquared)
                    .coerceIn(0.0, 1.0)
            } else {
                0.0
            }
            val px = from.longitude + dx * part
            val py = from.latitude + dy * part
            val distance = (point.longitude - px) * (point.longitude - px) +
                (point.latitude - py) * (point.latitude - py)
            if (distance < bestDistance) {
                bestDistance = distance
                bestFraction = (index + part) / (geoPath.size - 1).toDouble()
            }
        }
        return bestFraction.toFloat().coerceIn(0f, 1f)
    }

    fun photoKey(id: String): String =
        if (photos.firstOrNull { it.id == id }?.entryId != null) {
            "entryphoto-$id"
        } else {
            "photo-$id"
        }

    val frontPhotoId = remember(centerKey, highlightedPhotoId) {
        val key = highlightedPhotoId?.let { photoKey(it) } ?: centerKey
        when {
            key?.startsWith("photo-") == true -> key.removePrefix("photo-")
            key?.startsWith("entryphoto-") == true -> key.removePrefix("entryphoto-")
            else -> null
        }
    }

    LaunchedEffect(trip?.id, trip?.title) {
        if (!editingTitle) titleDraft = trip?.title.orEmpty()
    }

    /** Letzte Änderung zurücknehmen ([again] = wiederholen) und sagen, was es war. */
    fun stepBack(again: Boolean = false) {
        scope.launch {
            val label = try {
                if (again) viewModel.redo() else viewModel.undo()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                Toast.makeText(
                    context,
                    "Das hat nicht geklappt. Es wurde nichts geändert.",
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            } ?: return@launch
            // Fotos oder Pins können gerade verschwunden sein.
            focusKey = null
            highlightedPhotoId = null
            stackPhotoIds = emptyList()
            undoMessages.currentSnackbarData?.dismiss()
            val answer = undoMessages.showSnackbar(
                message = if (again) "Wiederholt: $label" else "Rückgängig gemacht: $label",
                actionLabel = if (again) "Rückgängig" else "Wiederholen",
                duration = SnackbarDuration.Short,
            )
            if (answer == SnackbarResult.ActionPerformed) stepBack(!again)
        }
    }

    BackHandler {
        val dialog = segmentDialog
        when {
            fullscreenKey != null -> fullscreenKey = null
            placing -> viewModel.cancelPlacement()
            draftPin != null && !listView -> draftPin = null
            photoTargetEntryId != null -> photoTargetEntryId = null
            coverPickerOpen -> coverPickerOpen = false
            defaultModePickerOpen -> defaultModePickerOpen = false
            dialog is SegmentDialog.Detail -> segmentDialog = null
            listView -> listView = false
            stackPhotoIds.isNotEmpty() -> stackPhotoIds = emptyList()
            activeStopId != null -> viewModel.selectStop(null)
            else -> onBack()
        }
    }

    // Geteilte Fotos: ohne tbe in die zl, später per Drag & Drop zuordnen.
    val tripLoaded = trip != null
    LaunchedEffect(incomingPhotos, tripLoaded) {
        val photos = incomingPhotos ?: return@LaunchedEffect
        if (!tripLoaded) return@LaunchedEffect
        if (readOnly) {
            onIncomingPhotosHandled()
            return@LaunchedEffect
        }
        try {
            val result = viewModel.addLoosePhotos(photos)
            Toast.makeText(
                context,
                looseImportMessage(result),
                Toast.LENGTH_LONG,
            ).show()
        } catch (_: Throwable) {
            Toast.makeText(
                context,
                "Fotos konnten nicht gespeichert werden.",
                Toast.LENGTH_SHORT,
            ).show()
        }
        onIncomingPhotosHandled()
    }

    // Android-Fotoauswahl mit Bitte um Ortsdaten (sonst Datei-Dialog).
    val dialogImageLauncher = rememberLauncherForActivityResult(
        PickPhotosWithLocation(),
    ) { uris ->
        val targetId = photoTargetEntryId
        if (pickLoosePhotos) {
            // „+“ → „Bild einfügen“: Fotos ohne Eintrag in die zl, ihr Ort
            // und ihre Zeit kommen aus den Bilddaten.
            pickLoosePhotos = false
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            if (uris.size > 5) {
                Toast.makeText(
                    context,
                    "${uris.size} Fotos werden übernommen …",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            scope.launch(Dispatchers.IO) {
                // Foto für Foto in den Cache – nie alle gleichzeitig im Speicher.
                val imported = uris.mapNotNull { uri ->
                    try {
                        PhotoStaging.stage(context, uri)
                    } catch (_: Throwable) {
                        null
                    }
                }
                val message = try {
                    looseImportMessage(
                        viewModel.addLoosePhotos(imported) +
                            LooseImportResult(failed = uris.size - imported.size),
                    )
                } catch (_: Throwable) {
                    "Fotos konnten nicht gespeichert werden."
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            }
            return@rememberLauncherForActivityResult
        }
        if (uris.isNotEmpty() && targetId != null) {
            scope.launch(Dispatchers.IO) {
                val imported = mutableListOf<ImportedPhoto>()
                uris.forEach { uri ->
                    try {
                        PhotoStaging.stage(context, uri)?.let { imported.add(it) }
                    } catch (_: Throwable) {
                        // Dieses eine Foto überspringen – die App bleibt stabil.
                    }
                }
                if (imported.isNotEmpty()) {
                    try {
                        // Erst fertig speichern, dann das Elementfenster öffnen.
                        viewModel.addPhotosToEntry(targetId, imported)
                        withContext(Dispatchers.Main) {
                            photoTargetEntryId = null
                            fullscreenKey = "entry-$targetId"
                        }
                    } catch (_: Throwable) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "Fotos konnten nicht gespeichert werden.",
                                Toast.LENGTH_SHORT,
                            ).show()
                            photoTargetEntryId = null
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            context,
                            "Kein lesbares Bild gefunden.",
                            Toast.LENGTH_SHORT,
                        ).show()
                        photoTargetEntryId = null
                    }
                }
            }
        } else {
            photoTargetEntryId = null
        }
    }

    // Was nach der Galerie-Erlaubnis passieren soll (Standard: Fotoauswahl).
    var afterGalleryPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val requestGalleryPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val action = afterGalleryPermission
        afterGalleryPermission = null
        if (action != null) action() else dialogImageLauncher.launch(Unit)
    }

    // ---- Viele Fotos auf einmal: Reisezeitraum oder Ordner ----
    var bulkConfirm by remember { mutableStateOf<BulkConfirm?>(null) }
    var bulkProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var bulkJob by remember { mutableStateOf<Job?>(null) }
    var duplicateCheck by remember { mutableStateOf<DuplicateCleanup?>(null) }

    fun runBulkImport(uris: List<Uri>) {
        if (readOnly || uris.isEmpty()) return
        bulkProgress = 0 to uris.size
        bulkJob = scope.launch(Dispatchers.IO) {
            // Schon vorhandene Fotos erkennt addLoosePhotos selbst und überspringt sie.
            var total = LooseImportResult()
            var done = 0
            try {
                uris.chunked(20).forEach { chunk ->
                    ensureActive()
                    val staged = chunk.mapNotNull { uri ->
                        try {
                            PhotoStaging.stage(context, uri)
                        } catch (_: Throwable) {
                            null
                        }
                    }
                    if (staged.isNotEmpty()) total += viewModel.addLoosePhotos(staged)
                    total += LooseImportResult(failed = chunk.size - staged.size)
                    done += chunk.size
                    bulkProgress = done to uris.size
                }
            } catch (_: Throwable) {
                // Abgebrochen oder Fehler: Bereits Übernommenes bleibt erhalten.
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    bulkProgress = null
                    bulkJob = null
                    Toast.makeText(context, looseImportMessage(total), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun withGalleryPermissions(action: () -> Unit) {
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
        }
        afterGalleryPermission = action
        requestGalleryPermissions.launch(permissions.toTypedArray())
    }

    fun startPeriodImport() {
        if (readOnly) return
        val range = tripTimeRange(stops, allEntries, photos)
        val from = trip?.startDate ?: range.first
        val to = trip?.endDate ?: range.second
        if (from == null || to == null) {
            Toast.makeText(
                context,
                "Die Reise hat noch kein Datum. Setz zuerst einen Pin, einen " +
                    "Eintrag oder ein Foto mit Zeit.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        withGalleryPermissions {
            scope.launch(Dispatchers.IO) {
                val start = BulkPhotoSource.startOfDay(minOf(from, to))
                val end = BulkPhotoSource.endOfDay(maxOf(from, to))
                val uris = BulkPhotoSource.photosBetween(context, start, end)
                val format = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
                withContext(Dispatchers.Main) {
                    bulkConfirm = BulkConfirm(
                        title = "Fotos aus dem Reisezeitraum",
                        text = "Vom ${format.format(Date(start))} bis " +
                            "${format.format(Date(end))} liegen ${uris.size} Fotos auf " +
                            "dem Handy. Fotos, die schon in der Reise sind, werden " +
                            "übersprungen. Fotos nur in der Google-Fotos-Cloud fehlen hier.",
                        uris = uris,
                    )
                }
            }
        }
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val uris = BulkPhotoSource.imagesInFolder(context, treeUri)
            withContext(Dispatchers.Main) {
                bulkConfirm = BulkConfirm(
                    title = "Fotos aus dem Ordner",
                    text = "Im Ordner liegen ${uris.size} Bilder (mit Unterordnern). " +
                        "Fotos, die schon in der Reise sind, werden übersprungen." +
                        if (uris.size > 300) " Das sind viele – der Import dauert eine Weile." else "",
                    uris = uris,
                )
            }
        }
    }

    fun startFolderImport() {
        if (readOnly) return
        // Die Erlaubnis hilft, GPS aus den Originalen zu lesen.
        withGalleryPermissions { folderLauncher.launch(null) }
    }

    fun startGalleryPick() {
        if (readOnly) return
        afterGalleryPermission = null
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
        }
        if (permissions.isEmpty()) {
            dialogImageLauncher.launch(Unit)
        } else {
            requestGalleryPermissions.launch(permissions.toTypedArray())
        }
    }

    fun openNewEntry(stopId: String? = null) {
        if (readOnly) return
        scope.launch {
            // Über „+“ ohne Pin: nur behalten, wenn etwas eingetragen wird.
            val entry = if (stopId == null) {
                viewModel.createDraftEntry()
            } else {
                viewModel.createEntry(stopId)
            }
            fullscreenKey = "entry-${entry.id}"
            if (listView) revealInList = "entry-${entry.id}"
        }
    }

    // Ist der neue „+“-Eintrag nicht mehr offen (auch nicht beim Foto-Auswählen
    // oder Verorten), wird er gelöscht, falls er leer geblieben ist.
    LaunchedEffect(fullscreenKey, photoTargetEntryId, pendingEntryId) {
        val draft = viewModel.currentDraftEntryId ?: return@LaunchedEffect
        if (fullscreenKey != "entry-$draft" &&
            photoTargetEntryId != draft &&
            pendingEntryId != draft
        ) {
            viewModel.finishDraftEntry()
        }
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(standardTiles())
            setMultiTouchControls(true)
            // Nicht weiter raus als ein Kartenbildschirm in der Höhe: oben
            // und unten nie über den Rand der Weltkarte hinaus.
            minZoomLevel = 1.0
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(
                MapView.getTileSystem().maxLatitude,
                MapView.getTileSystem().minLatitude,
                0,
            )
            addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                if (bottom - top > 0) {
                    val fill = maxOf(1.0, log2((bottom - top) / 256.0))
                    minZoomLevel = fill
                    if (zoomLevelDouble < fill) controller.setZoom(fill)
                }
            }
            controller.setZoom(14.0)
            controller.setCenter(GeoPoint(51.0, 10.0))
        }
    }

    /** Weiche Kartenfahrt beim Wischen und Einrasten der zl. */
    val camera = remember {
        MapCamera(mapView, scope) {
            // Von der zl gezogen: Die Karte meldet das nicht als Wischen zurück.
            syncLockUntil = maxOf(syncLockUntil, System.currentTimeMillis() + 300L)
            rawMapCenter = null
        }
    }

    val locationOverlay = remember {
        MyLocationNewOverlay(GpsMyLocationProvider(context), mapView)
    }

    val mapListener = remember {
        object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                val now = System.currentTimeMillis()
                // Ein bewusster Fokus bleibt kurz erhalten; danach führt die Karte.
                if (focusKey != null && now - lastFocusAt > 600L) focusKey = null
                if (now >= syncLockUntil) {
                    rawMapCenter = GeoPoint(
                        mapView.mapCenter.latitude,
                        mapView.mapCenter.longitude,
                    )
                }
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean {
                val now = System.currentTimeMillis()
                if (focusKey != null && now - lastFocusAt > 600L) focusKey = null
                if (now >= syncLockUntil) {
                    rawMapCenter = GeoPoint(
                        mapView.mapCenter.latitude,
                        mapView.mapCenter.longitude,
                    )
                }
                return false
            }
        }
    }

    /** Foto in beiden Ansichten markieren, Karte und Zeitleiste darauf ausrichten. */
    fun focusPhoto(photoId: String, moveMap: Boolean) {
        val photo = photos.firstOrNull { it.id == photoId } ?: return
        val key = photoKey(photoId)
        highlightedPhotoId = photoId
        centerKey = key
        focusKey = key
        lastFocusAt = System.currentTimeMillis()
        syncSeq += 1
        syncTarget = SyncTarget(key, "focus", syncSeq)
        if (moveMap) syncLockUntil = System.currentTimeMillis() + 700L
        if (moveMap) {
            val entryStopId = photo.entryId
                ?.let { id -> allEntries.firstOrNull { it.id == id }?.stopId }
            val stop = entryStopId?.let { id -> stops.firstOrNull { it.id == id } }
            val point = if (photo.latitude != null && photo.longitude != null) {
                GeoPoint(photo.latitude, photo.longitude)
            } else {
                stop?.let { GeoPoint(it.latitude, it.longitude) }
            }
            if (point != null) {
                // Programmbewegung darf nicht als Nutzer-Wisch zurückkommen.
                rawMapCenter = null
                fractionForGeo(point)?.let { fraction ->
                    scrollSync = ScrollSync(fraction, "focus", syncSeq)
                }
                camera.stop()
                mapView.controller.animateTo(
                    point,
                    mapView.zoomLevelDouble,
                    600L,
                )
            }
        }
        stackPhotoIds = emptyList()
        fullscreenKey = "photo-$photoId"
    }

    val placedPhotos = remember(photos) {
        photos.filter { it.latitude != null && it.longitude != null }
    }
    val entryStopIds = remember(allEntries) {
        allEntries.associate { it.id to it.stopId }
    }
    val captionFont = ActiveFonts.captionRes
    val captionTypeface = remember(context, captionFont) {
        runCatching { ResourcesCompat.getFont(context, captionFont) }.getOrNull()
    }
    val polaroidOverlay = remember(
        placedPhotos, viewModel, frontPhotoId, stackPhotoIds, highlightedPhotoId,
        entryStopIds, captionTypeface, readOnly, stackAtZoom, stackByTap, look,
    ) {
        PolaroidOverlay(
            photos = placedPhotos,
            filePath = { name -> viewModel.photoPath(name) },
            onPhotoClick = { ids ->
                if (ids.size == 1) {
                    // Foto aus einem offenen Fächer: Der Fächer bleibt offen,
                    // damit man nach dem Vollbild das nächste Foto antippen kann.
                    val openFan = stackPhotoIds
                    val openByTap = stackByTap
                    val openZoom = stackAtZoom
                    focusPhoto(ids.first(), moveMap = false)
                    if (ids.first() in openFan) {
                        stackPhotoIds = openFan
                        stackByTap = openByTap
                        stackAtZoom = openZoom
                    }
                } else {
                    autoStackKey = null
                    stackAtZoom = mapView.zoomLevelDouble
                    stackByTap = true
                    stackPhotoIds = ids
                    // Noch kein Foto gewählt: keins markieren. Sonst hob die Karte
                    // das erste Foto hervor, die zl aber das in ihrer Mitte.
                    highlightedPhotoId = null
                    mapView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                }
            },
            onCollapse = {
                stackPhotoIds = emptyList()
                autoStackKey = null
            },
            motion = polaroidMotion,
            openedByTap = stackByTap,
            frontPhotoId = frontPhotoId,
            expandedPhotoIds = stackPhotoIds.toSet(),
            onPhotoLongClick = { id -> if (!readOnly) photoToDelete = id },
            highlightPhotoId = highlightedPhotoId,
            expandedAtZoom = stackAtZoom,
            // Pins werden mit ihren Fotos gezeichnet: kein Pin liegt über
            // einem fremden Foto, das vor ihm liegt.
            pins = {
                markers.map { (id, marker) ->
                    PolaroidOverlay.MapPin(id, marker.position, marker.icon)
                }
            },
            stopIdOf = { photo -> photo.stopId ?: photo.entryId?.let { entryStopIds[it] } },
            captionTypeface = captionTypeface,
            captionVariation = ActiveFonts.captionVariation,
        )
    }

    // Die Linie fährt die Pins in der Reihenfolge ihrer Zeiten ab. Ändert sich
    // Datum oder Uhrzeit, wandert der Pin und damit der ganze Abschnitt sofort.
    // Beim Öffnen erst, wenn alles geladen ist: sonst wechselt die Reihenfolge.
    val orderedRouteStops = remember(routeReady, stops, photos, allEntries) {
        if (routeReady) chronologicalStops(stops, allEntries, photos) else emptyList()
    }
    // Dasselbe mit den Rückwegen zum Parkplatz: danach richtet sich die Linie.
    val storedModes = remember(storedSegmentModes) {
        storedSegmentModes.associate { it.id to it.mode }
    }
    val tripDefaultMode = trip?.defaultTransportMode ?: TransportMode.CAR
    val routeStations = remember(orderedRouteStops, storedModes, tripDefaultMode) {
        routeVisits(orderedRouteStops, storedModes, tripDefaultMode)
    }
    val legs = remember(routeStations) { routeLegs(routeStations) }

    // Zieht eine Zeitänderung die Reihenfolge um, wandern Anreise und Abreise
    // mit an die neuen Endpunkte. Die Rollen werden eindeutig aus dem alten
    // ersten/letzten Pin gelesen und gemeinsam geschrieben – ohne Race und ohne
    // Sonderfall, der bei zwei Pins beide Häkchen auf denselben Pin setzte.
    var previousRouteIds by remember { mutableStateOf<List<String>>(emptyList()) }
    // Ort-Modus startet: Karte auf den bisherigen Ort des Fotos/Eintrags/Pins.
    LaunchedEffect(pendingPhotoId, pendingEntryId, pendingPin) {
        val pin = pendingPin
        val point = when {
            pendingPhotoId != null -> photos.firstOrNull { it.id == pendingPhotoId }?.let { photo ->
                val lat = photo.latitude
                val lon = photo.longitude
                if (lat != null && lon != null) GeoPoint(lat, lon) else null
            }
            pendingEntryId != null -> allEntries.firstOrNull { it.id == pendingEntryId }
                ?.stopId?.let { id -> stops.firstOrNull { it.id == id } }
                ?.let { GeoPoint(it.latitude, it.longitude) }
            pin?.stopId != null -> stops.firstOrNull { it.id == pin.stopId }
                ?.let { GeoPoint(it.latitude, it.longitude) }
            pin?.startLatitude != null && pin.startLongitude != null ->
                GeoPoint(pin.startLatitude, pin.startLongitude)
            else -> null
        } ?: return@LaunchedEffect
        camera.stop()
        mapView.controller.animateTo(point, maxOf(mapView.zoomLevelDouble, 15.0), 600L)
    }

    /** Pins eines Eintrags zeigen oder verbergen; zl und Karte bleiben dabei stehen. */
    fun togglePins(entryId: String) {
        openPinEntries = if (entryId in openPinEntries) {
            openPinEntries - entryId
        } else {
            openPinEntries + entryId
        }
        syncSeq += 1
        scrollSync = ScrollSync(timelineFraction[0], "focus", syncSeq)
    }

    /** Ticket angetippt: Umstiege ein- oder ausklappen, ohne Umstieg die Strecke öffnen. */
    fun onTransitClick(ticket: TimelineItem) {
        val id = ticket.transitId ?: return
        if (ticket.pinCount == 0) {
            if (readOnly) return
            val leg = transit.firstOrNull { it.id == id }?.legKeys?.firstOrNull()
            transitToOpen = leg
            return
        }
        openTransits = if (id in openTransits) openTransits - id else openTransits + id
        syncSeq += 1
        scrollSync = ScrollSync(timelineFraction[0], "focus", syncSeq)
    }

    // Ein neu gesetzter Pin soll nie gleich eingeklappt verschwinden.
    var revealPinId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(revealPinId, pinHosts) {
        val hostId = pinHosts[revealPinId ?: return@LaunchedEffect] ?: return@LaunchedEffect
        revealPinId = null
        if (hostId !in openPinEntries) openPinEntries = openPinEntries + hostId
    }

    // Neuer Pin gespeichert: sein Fenster zeigt Zeit und Ort zum Anpassen.
    LaunchedEffect(createdStopId, stops) {
        val id = createdStopId ?: return@LaunchedEffect
        if (stops.none { it.id == id }) return@LaunchedEffect
        viewModel.createdStopShown()
        revealPinId = id
        viewModel.selectStop(id)
        fullscreenKey = "stop-$id"
    }

    LaunchedEffect(orderedRouteStops) {
        val ids = orderedRouteStops.map { it.id }
        val oldIds = previousRouteIds
        previousRouteIds = ids
        if (oldIds.isEmpty() || oldIds == ids) return@LaunchedEffect
        // Nur bei einer reinen Umsortierung (gleiche Pins, neue Reihenfolge)
        // wandern die Häkchen mit. Kommt ein Pin dazu oder fällt einer weg –
        // z. B. ein neuer Pin ohne Zeit, der deshalb ans Ende rutscht –, bleiben
        // An- und Abreise dort, wo sie gesetzt wurden.
        if (oldIds.toSet() != ids.toSet()) return@LaunchedEffect
        val byId = stops.associateBy { it.id }
        viewModel.setOuterStops(outerStopsAfterReorder(oldIds.mapNotNull { byId[it] }, ids))
    }

    // Jeder Abschnitt mit allen selbst gesetzten Zwischenpunkten in Fahrtrichtung.
    // Der Schlüssel enthält Start und Ziel – bei einer neuen Reihenfolge wird
    // deshalb eine völlig neue Route berechnet.
    val routeSegments = remember(legs, waypoints) {
        legs.map { leg ->
            val extra = waypoints.filter { it.afterStopId == leg.to.id }
                .sortedBy { it.sortIndex }
            RouteSegment(
                key = leg.key,
                fromStopId = leg.from.id,
                arrivalStopId = leg.to.id,
                storedFromId = leg.storedFromId,
                storedToId = leg.storedToId,
                points = buildList {
                    add(GeoPoint(leg.from.latitude, leg.from.longitude))
                    extra.forEach { add(GeoPoint(it.latitude, it.longitude)) }
                    add(GeoPoint(leg.to.latitude, leg.to.longitude))
                },
            )
        }
    }

    // Wechselt die Reihenfolge, während das Pop-up offen ist, gehört der alte
    // Abschnitt nicht mehr zur Reise. Das Pop-up wird geschlossen statt mit
    // veralteten Pinen weiterzuarbeiten.
    LaunchedEffect(routeSegments) {
        val open = segmentDialog
        if (open != null && routeSegments.none { it.key == open.segment.key }) {
            segmentDialog = null
        }
    }

    LaunchedEffect(transitToOpen) {
        val leg = transitToOpen ?: return@LaunchedEffect
        transitToOpen = null
        routeSegments.firstOrNull { it.key == leg }?.let { segmentDialog = SegmentDialog.Detail(it) }
    }

    // Modus pro Abschnitt – gespeichert unter Start>Ziel und nicht am Pin.
    // Der Key ist eine Zeichenkette, damit ein Moduswechsel sofort sichtbar wird.
    val segmentModes = remember(legs, storedModes, tripDefaultMode) {
        legModes(legs, storedModes, tripDefaultMode)
    }

    // Ausgeblendete Abschnitte: auf der Karte keine Linie, in zl und Liste blass.
    val hiddenLegs = remember(legs, storedSegmentModes) {
        val stored = storedSegmentModes.filter { it.hidden }.mapTo(mutableSetOf()) { it.id }
        legs.filter { it.storedKey in stored }.mapTo(mutableSetOf()) { it.key }
    }

    // Symbole auf der Linie: von Hand gewählte Verkehrsmittel und jeder Flug.
    // Karte und Liste zeigen genau diese; die zl zeigt nur das der Bildschirmmitte.
    val stampModes = remember(legs, segmentModes, storedModes, hiddenLegs) {
        val manual = buildSet {
            legs.forEachIndexed { index, leg ->
                // Der Rückweg zum Parkplatz gehört zur Wanderung davor.
                val walk = legs.getOrNull(index - 1)?.takeIf { leg.to.isParkingReturn }
                if (leg.storedKey in storedModes || walk?.storedKey in storedModes) add(leg.key)
            }
        }
        segmentModes.filter { (key, mode) ->
            key !in hiddenLegs && (key in manual || mode == TransportMode.PLANE)
        }
    }
    // Linienart je Abschnitt, ebenfalls für alle drei Ansichten.
    val routeMode = trip?.routeMode ?: RouteMode.AUTO
    val segmentStyles = remember(segmentModes, routeMode, hiddenLegs) {
        segmentModes.mapValues { (key, mode) ->
            if (key in hiddenLegs) TrackStyle.HIDDEN else RouteStyling.trackStyle(mode, routeMode)
        }
    }
    val defaultStyle = RouteStyling.trackStyle(
        trip?.defaultTransportMode ?: TransportMode.CAR, routeMode,
    )

    // Dieselben Zwischenpunkte ein mal als GeoPoint – für Linie und Griff-Overlay.
    val waypointPointsByStop = remember(waypoints) {
        waypoints.groupBy({ it.afterStopId.orEmpty() }) { waypoint ->
            GeoPoint(waypoint.latitude, waypoint.longitude)
        }
    }

    // Routenführung pro Abschnitt: eigenes Häkchen oder automatisch passend
    // zum Verkehrsmittel (Auto → Straßen, zu Fuß → alle Wege, Bahn → Gleise).
    val segmentRouting = remember(legs, storedSegmentModes, segmentModes) {
        val stored = storedSegmentModes.associate { it.id to it.routing }
        buildMap {
            legs.forEach { leg ->
                val mode = segmentModes[leg.key] ?: return@forEach
                val choice = stored[leg.storedKey] ?: mode.defaultRouteChoice()
                if (choice != null) put(leg.key, choice)
            }
        }
    }

    fun profileFor(choice: RouteChoice?): RoutingService.Profile? = when (choice) {
        RouteChoice.ROADS -> RoutingService.Profile.DRIVING
        RouteChoice.ALL_PATHS -> RoutingService.Profile.WALKING
        RouteChoice.RAILS -> RoutingService.Profile.RAIL
        else -> null
    }

    // null = gespeicherte Routen noch nicht nachgesehen; bis dahin keine Linie,
    // damit sie beim Öffnen nicht erst vereinfacht erscheint und dann springt.
    var onlinePoints by remember { mutableStateOf<Map<String, OnlineRoute>?>(null) }
    LaunchedEffect(
        routeReady, routeSegments, segmentModes, segmentRouting, onlineRouting, routeMode,
    ) {
        if (!routeReady) return@LaunchedEffect
        if (!onlineRouting || routeMode == RouteMode.DIRECT) {
            onlinePoints = emptyMap()
            return@LaunchedEffect
        }
        loadRoutes(
            requests = routeSegments.mapNotNull { segment ->
                if (segmentModes[segment.key] == TransportMode.PLANE) return@mapNotNull null
                profileFor(segmentRouting[segment.key])?.let { profile ->
                    RouteRequest(segment.key, segment.points, profile)
                }
            },
            shown = onlinePoints.orEmpty(),
            stored = { routingService.stored(it.points, it.profile) },
            fetch = { routingService.route(it.points, it.profile) },
            publish = { onlinePoints = it },
        )
    }

    // Nur Abschnitte, die gerade eine Online-Route haben sollen. Wer auf Flug
    // oder Luftlinie umstellt, sieht die alte Straße sofort nicht mehr.
    val effectiveOnlinePoints: Map<String, OnlineRoute> = remember(
        onlinePoints, segmentModes, segmentRouting, routeSegments, onlineRouting, routeMode,
    ) {
        if (!onlineRouting || routeMode == RouteMode.DIRECT) return@remember emptyMap()
        val allowed = routeSegments.map { it.key }.filter { key ->
            segmentModes[key] != TransportMode.PLANE && profileFor(segmentRouting[key]) != null
        }.toSet()
        onlinePoints.orEmpty().filterKeys { it in allowed }
    }

    // Zum Antippen zählt die gezeichnete Linie, nicht die gerade Verbindung.
    // Ausgeblendetes lässt sich auf der Karte nicht antippen oder ziehen.
    val routeEditSegments = remember(routeSegments, effectiveOnlinePoints, hiddenLegs) {
        routeSegments.filterNot { it.key in hiddenLegs }.map { segment ->
            segment.key to (effectiveOnlinePoints[segment.key]?.points ?: segment.points)
        }
    }

    // Nur neu bauen, wenn sich Pins oder Verkehrsmittel ändern – nicht bei
    // jeder Kartenbewegung. So bleiben die Striche der Reiselinie stabil.
    val legPaths = remember { mutableMapOf<String, List<GeoPoint>>() }
    val trackPaths = remember { mutableListOf<TrackPath>() }
    val storedRoutesChecked = onlinePoints != null
    // Verworrene Stadtwege erscheinen von weitem als ein Bogen durch alle Pins.
    val cityRoutes = remember(
        storedRoutesChecked, routeStations, segmentModes, tripDefaultMode, routeMode, hiddenLegs, transitLegs,
    ) {
        CityRoutes.of(
            stations = if (storedRoutesChecked) routeStations else emptyList(),
            segmentModes = segmentModes,
            defaultMode = trip?.defaultTransportMode ?: TransportMode.CAR,
            routeMode = routeMode,
            hidden = hiddenLegs + transitLegs,
        )
    }
    val routeLines = remember(
        storedRoutesChecked, routeStations, segmentModes, trip?.defaultTransportMode, trip?.routeMode,
        effectiveOnlinePoints, waypointPointsByStop, routeEditSegments, segmentRouting, cityRoutes, hiddenLegs, transitLegs,
    ) {
        legPaths.clear()
        trackPaths.clear()
        RouteStyling.build(
            legPaths = legPaths,
            trackPaths = trackPaths,
            cityRoutes = cityRoutes,
            transit = transitLegs,
            segmentRouting = segmentRouting,
            mapView = mapView,
            stops = if (storedRoutesChecked) routeStations else emptyList(),
            defaultMode = trip?.defaultTransportMode ?: TransportMode.CAR,
            routeMode = trip?.routeMode ?: RouteMode.AUTO,
            segmentModes = segmentModes,
            overridePoints = effectiveOnlinePoints,
            waypoints = waypointPointsByStop,
            hidden = hiddenLegs,
            // Tippen auf die Linie öffnet die Verkehrsmittelwahl,
            // keine Sprechblase (InfoWindow ist in RouteStyling null).
            onLineClick = { clicked ->
                // Die Berührung gehört zum nächsten gezeichneten Abschnitt –
                // nicht einfach zum nächsten Pin. Der erste Pin hat selbst
                // keinen Abschnitt und darf hier nicht ausgewählt werden.
                val nearestKey = routeEditSegments.filterNot { (key, _) ->
                    cityRoutes.isHidden(key, mapView)
                }.minByOrNull { (_, points) ->
                    distanceToPolylineMeters(clicked, points)
                }?.first
                val nearest = routeSegments.firstOrNull { it.key == nearestKey }
                if (!readOnly) segmentDialog = nearest?.let { SegmentDialog.Detail(it) }
            },
        )
    }

    val trackOverlay = remember(routeLines) { TrackOverlay(trackPaths.toList(), cityRoutes) }
    val cityLoopOverlay = remember(cityRoutes) {
        CityLoopOverlay(cityRoutes) { point, zoom ->
            camera.stop()
            mapView.controller.animateTo(point, zoom, 600L)
        }
    }
    val stampOverlay = remember(routeLines, stampModes, look) {
        val icons = stampModes.values.toSet().associateWith { mode ->
            ContextCompat.getDrawable(context, mode.iconRes())?.mutate()
                ?.apply { setTint(Ink.toArgb()) }
        }
        ModeStampOverlay(
            paths = stampModes.mapNotNull { (key, mode) ->
                legPaths[key]?.let { StampPath(key, it, mode) }
            },
            cityRoutes = cityRoutes,
            iconOf = { icons[it] },
        )
    }

    // Pins nur neu bauen, wenn sich an ihnen etwas ändert – nicht jedes Mal,
    // wenn ein anderes Foto in die Mitte der zl kommt.
    remember(stops, activeStopId, transferIds) {
        markers.clear()
        stops.forEach { stop ->
            val marker = Marker(mapView)
            marker.position = GeoPoint(stop.latitude, stop.longitude)
            marker.title = stop.title
            marker.snippet = ""
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)

            val icon = ContextCompat.getDrawable(
                context,
                when {
                    stop.isParking -> R.drawable.ic_parking_marker
                    stop.id in transferIds -> R.drawable.ic_transfer_marker
                    else -> R.drawable.ic_stop_marker
                },
            )?.mutate()
            icon?.let {
                // Ausgewählter Pin: 1,5× größer, Spitze bleibt auf dem Ort.
                val factor = if (stop.id == activeStopId) 1.5f else 1f
                val width = (it.intrinsicWidth * factor).roundToInt()
                val height = (it.intrinsicHeight * factor).roundToInt()
                // osmdroid setzt den Anker selbst (unten mittig).
                // Doppelte Offsets würden den Pin verschieben.
                it.setBounds(0, 0, width, height)
                marker.icon = it
            }
            marker.isDraggable = false
            // Nicht als eigenes Overlay: die Polaroid-Ebene zeichnet jeden
            // Pin zusammen mit seinen Fotos.
            markers[stop.id] = marker
        }
        markers.size
    }

    // Griffe auf der Linie: ziehen verschiebt, langes Halten setzt einen neuen Punkt.
    val routeEditOverlay = remember(mapView, waypoints, routeEditSegments, cityRoutes) {
        val hiddenTargets = routeSegments.filter { it.key in hiddenLegs }.map { it.arrivalStopId }
        RouteEditOverlay(
            mapView = mapView,
            waypoints = waypoints.filterNot { it.afterStopId in hiddenTargets },
            segments = routeEditSegments,
            isHidden = { key -> cityRoutes.isHidden(key, mapView) },
            segmentOf = { point ->
                routeSegments.firstOrNull { it.arrivalStopId == point.afterStopId }?.key
            },
            onMove = { id, latitude, longitude ->
                waypoints.firstOrNull { it.id == id }?.let { point ->
                    viewModel.moveWaypoint(point, latitude, longitude)
                }
            },
            onCreate = { key, latitude, longitude ->
                // Das Overlay kennt den Abschnitt, gespeichert wird der Zielpin.
                routeSegments.firstOrNull { it.key == key }?.let { segment ->
                    viewModel.addWaypoint(segment.arrivalStopId, latitude, longitude)
                }
            },
            onTapWaypoint = { waypointToDelete = it },
        )
    }

    val pinOverlay = remember(stops, activeStopId, polaroidOverlay, routeEditOverlay, readOnly) {
        PinInteractionOverlay(
            markers = markers,
            stops = stops,
            selectedStopId = activeStopId,
            allowCreate = !readOnly,
            allowMove = !readOnly,
            onTap = { id ->
                viewModel.selectStop(id)
                fullscreenKey = "stop-$id"
            },
            onEmptyTap = {
                draftPin = null
                viewModel.selectStop(null)
            },
            onCreateStop = { latitude, longitude ->
                if (!viewModel.onMapLongPress(latitude, longitude)) {
                    val point = GeoPoint(latitude, longitude)
                    val y = mapView.projection.toPixels(point, null).y
                    draftPin = DraftPin(point, askAtTop = y > mapView.height * 0.6f)
                }
            },
            onMove = { id, latitude, longitude, moveLinkedContent ->
                viewModel.moveStop(
                    id,
                    latitude,
                    longitude,
                    moveLinkedContent = moveLinkedContent,
                )
            },
            // Halten auf Foto oder Linie erzeugt weder Pin noch Foto-Löschdialog.
            ignoreLongPress = { x, y ->
                polaroidOverlay.isPhotoAt(x, y) || routeEditOverlay.isRouteAt(x, y)
            },
            isPinHidden = { id, x, y -> polaroidOverlay.isPinCoveredAt(id, x, y) },
        )
    }

    val draftPinOverlay = remember(draftPin) {
        val point = draftPin?.point ?: return@remember null
        ContextCompat.getDrawable(context, R.drawable.ic_stop_marker)?.mutate()
            ?.let { DraftPinOverlay(point, it) }
    }

    // Wer etwas anderes öffnet, wollte den vorgeschlagenen Pin nicht.
    LaunchedEffect(placing, listView, fullscreenKey) {
        if (placing || listView || fullscreenKey != null) draftPin = null
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (results.values.any { it }) {
            locationOverlay.enableMyLocation()
            val zoom = if (zoomOutToCurrent) fillZoom(mapView) else 15.0
            zoomOutToCurrent = false
            camera.stop()
            focusCurrentPosition(mapView, locationOverlay, zoom)
        }
    }

    fun showMyLocation() {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
        )
    }

    // Leere Reise: aktuelle Position in die Mitte, nicht die ganze Welt.
    // Erst wenn alles geladen ist – vorher sieht jede Reise leer aus, und die
    // Karte spränge auch bei gefüllten Reisen zum eigenen Standort.
    LaunchedEffect(routeReady) {
        if (!routeReady || didRequestEmptyLocation) return@LaunchedEffect
        didRequestEmptyLocation = true
        if (viewModel.stops.value.isEmpty() && viewModel.photos.value.isEmpty()) {
            zoomOutToCurrent = true
            showMyLocation()
        } else if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            // Schon erlaubt: eigenen Punkt zeigen, die Karte bleibt stehen.
            locationOverlay.enableMyLocation()
        }
    }

    DisposableEffect(mapView) {
        mapView.onResume()
        mapView.addMapListener(mapListener)
        // Finger auf der Karte: Die Fahrt endet sofort, der Finger führt.
        mapView.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                camera.stop()
                syncLockUntil = 0L
            }
            false
        }
        onDispose {
            camera.stop()
            mapView.removeMapListener(mapListener)
            mapView.onPause()
            mapView.onDetach()
        }
    }

    fun handleTimelineClick(item: TimelineItem) {
        when (item.kind) {
            TimelineKind.PHOTO -> {
                item.photoId?.let { focusPhoto(it, moveMap = true) }
            }
            TimelineKind.TRANSIT -> onTransitClick(item)
            TimelineKind.STOP -> {
                val stop = stops.firstOrNull { it.id == item.stopId }
                if (stop != null) {
                    syncSeq += 1
                    syncTarget = SyncTarget(item.id, "focus", syncSeq)
                    syncLockUntil = System.currentTimeMillis() + 700L
                    val point = GeoPoint(stop.latitude, stop.longitude)
                    rawMapCenter = null
                    fractionForGeo(point)?.let { fraction ->
                        scrollSync = ScrollSync(fraction, "focus", syncSeq)
                    }
                    camera.stop()
                    focusStop(mapView, stop.latitude, stop.longitude)
                    fullscreenKey = "stop-${stop.id}"
                    viewModel.selectStop(stop.id)
                }
            }
            TimelineKind.ENTRY -> {
                if (item.entryId != null) {
                    syncSeq += 1
                    syncTarget = SyncTarget(item.id, "focus", syncSeq)
                    val point = geoFor(item)
                    if (point != null) {
                        syncLockUntil = System.currentTimeMillis() + 700L
                        rawMapCenter = null
                        fractionForGeo(point)?.let { fraction ->
                            scrollSync = ScrollSync(fraction, "focus", syncSeq)
                        }
                        camera.stop()
                        mapView.controller.animateTo(
                            point,
                            mapView.zoomLevelDouble,
                            350L,
                        )
                    }
                    fullscreenKey = "entry-${item.entryId}"
                    if (!item.hasLocation) {
                        // Ort setzen bleibt im Vollbild möglich.
                        viewModel.cancelPlacement()
                    }
                }
            }
        }
    }

    // ---- Kontrollierter Fluss durch die Reise ----
    // Rastet die zl auf einem Element ein, zoomt die Karte sanft auf alles,
    // was zu diesem Element gehört (Pin + Fotos), und Stapel fächern sich auf.
    // Beim Weiterwischen folgt die Karte der gezeichneten Route und gleitet
    // in der Zoomstufe vom einen Element zum nächsten.

    /** Fotos, die zu einem zl-Element gehören. */
    fun photoIdsFor(item: TimelineItem): List<String> = when (item.kind) {
        TimelineKind.PHOTO -> listOfNotNull(item.photoId)
        TimelineKind.TRANSIT -> emptyList()
        TimelineKind.ENTRY -> item.entryId?.let { photosByEntry[it] }.orEmpty()
        TimelineKind.STOP -> photos.filter { it.stopId != null && it.stopId == item.stopId }.map { it.id } +
            allEntries.filter { it.stopId == item.stopId }.flatMap { photosByEntry[it.id].orEmpty() }
    }.distinct()

    /** Alle Orte, die für ein Element gut sichtbar sein sollen. */
    fun focusPointsFor(item: TimelineItem): List<GeoPoint> {
        if (item.kind == TimelineKind.TRANSIT) {
            return transit.firstOrNull { it.id == item.transitId }?.stations.orEmpty()
                .map { GeoPoint(it.latitude, it.longitude) }
        }
        val ids = photoIdsFor(item).toSet()
        val photoPoints = photos.filter { it.id in ids && it.latitude != null && it.longitude != null }
            .map { GeoPoint(it.latitude!!, it.longitude!!) }
        return (listOfNotNull(geoFor(item)) + photoPoints)
    }

    fun boxZoom(box: BoundingBox): Double {
        val border = (90 * context.resources.displayMetrics.density / 2.6f).toInt()
        val width = (mapView.width - 2 * border).coerceAtLeast(80)
        val height = (mapView.height - 2 * border).coerceAtLeast(80)
        return MapView.getTileSystem().getBoundingBoxZoom(box, width, height)
    }

    val itemViews = remember(timeline, photos, allEntries, mapBounds, transit) { mutableMapOf<String, ItemView?>() }
    fun itemView(key: String): ItemView? = itemViews.getOrPut(key) {
        val item = timeline.firstOrNull { it.id == key } ?: return@getOrPut null
        val points = focusPointsFor(item)
        if (points.isEmpty()) return@getOrPut null
        if (points.size == 1 || points.all { it.distanceToAsDouble(points.first()) < 120.0 }) {
            return@getOrPut ItemView(points.first(), 15.5)
        }
        val box = BoundingBox.fromGeoPoints(points).increaseByScale(1.3f)
        if (mapView.width <= 0) return@getOrPut ItemView(box.centerWithDateLine, 14.0)
        ItemView(box.centerWithDateLine, boxZoom(box).coerceIn(if (item.kind == TimelineKind.TRANSIT) 3.0 else 10.0, 17.0))
    }

    // Die gezeichnete Route als eine durchgehende Punktfolge. Die Zuordnung der
    // Elemente rechnet im Hintergrund; bis dahin fährt die Karte geradeaus.
    val alignedRoute by produceState<AlignedRoute?>(null, routeLines, timeline, geoPath) {
        val lines = legs.map { leg -> legPaths[leg.key].orEmpty() }
        val stationIndex = HashMap<String, Int>()
        routeStations.forEachIndexed { index, stop -> stationIndex.putIfAbsent(stop.id, index) }
        val spots = timeline.map { item ->
            geoFor(item)?.let { RouteSpot(it.latitude, it.longitude, stationIndex[item.stopId]) }
        }
        val ids = timeline.map { it.id }
        value = withContext(Dispatchers.Default) {
            val count = lines.sumOf { it.size }
            val latitudes = DoubleArray(count)
            val longitudes = DoubleArray(count)
            val starts = IntArray(lines.size + 1)
            var at = 0
            lines.forEachIndexed { index, line ->
                starts[index] = at.coerceAtMost((count - 1).coerceAtLeast(0))
                line.forEach { point ->
                    latitudes[at] = point.latitude
                    longitudes[at] = point.longitude
                    at++
                }
            }
            starts[lines.size] = (count - 1).coerceAtLeast(0)
            val path = RoutePath(latitudes, longitudes, starts)
            val aligned = path.align(spots)
            AlignedRoute(path, ids.indices.associate { ids[it] to aligned[it] })
        }
    }

    fun routePointBetween(a: GeoPoint, b: GeoPoint, keyA: String, keyB: String, part: Float): GeoPoint {
        val route = alignedRoute
        val onRoute = route?.path?.between(
            route.indexOf[keyA] ?: -1, route.indexOf[keyB] ?: -1, part,
        )
        return onRoute?.let { GeoPoint(it.latitude, it.longitude) } ?: GeoPoint(
            a.latitude + (b.latitude - a.latitude) * part,
            a.longitude + (b.longitude - a.longitude) * part,
        )
    }

    /** Pin aus der zl: Zeit aus der Lage dort, Vorschlag für den Ort auf der Route. */
    fun createPinBetween(before: TimelineItem?, after: TimelineItem?, part: Float, dayTime: Long?) {
        val times = stopTimes(stops, allEntries, photos)
        val ends = tripEnds(orderedRouteStops)
        val time = timeForTimelineSpot(
            before = before?.time,
            after = after?.time,
            part = part,
            dayTime = dayTime,
            notBefore = ends.arrival.lastOrNull()?.let { times[it.id] },
            notAfter = ends.departure.firstOrNull()?.let { times[it.id] },
        )
        val from = before?.let { geoFor(it) }
        val to = after?.let { geoFor(it) }
        val start = if (before != null && after != null && from != null && to != null) {
            routePointBetween(from, to, before.id, after.id, part)
        } else {
            from ?: to
        }
        viewModel.beginNewStop(time, start?.latitude, start?.longitude)
    }

    fun followRoute(previousKey: String, nextKey: String, part: Float) {
        // Verlässt man den Bereich des eingerasteten Elements, schließen sich die Stapel.
        val stay = (previousKey == autoStackKey && part < 0.3f) ||
            (nextKey == autoStackKey && part > 0.7f)
        if (autoStackKey != null && !stay) {
            autoStackKey = null
            stackPhotoIds = emptyList()
        }
        // Wer weiterwischt, will weiterfahren: Das zuletzt geöffnete Foto ist erledigt.
        highlightedPhotoId = null
        val itemA = timeline.firstOrNull { it.id == previousKey } ?: return
        val itemB = timeline.firstOrNull { it.id == nextKey } ?: return
        val geoA = geoFor(itemA) ?: geoFor(itemB) ?: return
        val geoB = geoFor(itemB) ?: geoA
        // Ohne eigenen Ausschnitt nah genug, dass Fotos gut zu sehen sind –
        // nie die aktuelle (vielleicht weit herausgezoomte) Stufe übernehmen.
        val viewA = itemView(previousKey) ?: ItemView(geoA, 14.5)
        val viewB = itemView(nextKey) ?: ItemView(geoB, viewA.zoom)
        // Direkt am Element steht die Karte kurz, dazwischen fährt sie die
        // Route entlang. Mit 0.3 stand sie auf über der Hälfte des Wegs still,
        // das Wischen fühlte sich dann nicht mehr nach Fahren an.
        val hold = 0.12f
        val part = ((part - hold) / (1f - 2f * hold)).coerceIn(0f, 1f).let { t ->
            t * t * (3f - 2f * t)
        }
        val onRoute = routePointBetween(geoA, geoB, previousKey, nextKey, part)
        // An den Elementen genau dort, wo die Karte auch einrastet, unterwegs
        // auf der Linie: Der Unterschied blendet auf dem ersten und letzten
        // Stück weich aus. So springt nichts, auch wenn ein Foto abseits liegt.
        val startA = routePointBetween(geoA, geoB, previousKey, nextKey, 0f)
        val endB = routePointBetween(geoA, geoB, previousKey, nextKey, 1f)
        val nearA = (1f - part) * (1f - part) * (1f - part)
        val nearB = part * part * part
        val center = GeoPoint(
            onRoute.latitude + (viewA.center.latitude - startA.latitude) * nearA +
                (viewB.center.latitude - endB.latitude) * nearB,
            onRoute.longitude + (viewA.center.longitude - startA.longitude) * nearA +
                (viewB.center.longitude - endB.longitude) * nearB,
        )
        // Zoom: von Element zu Element gleiten; auf langen Wegen dazwischen
        // weich herauszoomen, sodass der Abschnitt sichtbar wird.
        val base = viewA.zoom + (viewB.zoom - viewA.zoom) * part
        var zoom = base
        if (previousKey != nextKey && mapView.width > 0 && geoA.distanceToAsDouble(geoB) > 50.0) {
            val legZoom = boxZoom(BoundingBox.fromGeoPoints(listOf(geoA, geoB)).increaseByScale(1.25f))
            // Höchstens gut zwei Stufen heraus, sonst sind Fotos zu weit weg.
            val dip = (base - legZoom).coerceIn(0.0, 2.5)
            zoom = base - dip * sin(Math.PI * part)
        }
        camera.glideTo(center, zoom.coerceIn(mapView.minZoomLevel, 17.0), MapCamera.FOLLOW_MS)
    }

    /** Die zl ist eingerastet: sanft auf alles zoomen, was dazugehört. */
    fun settleOn(key: String) {
        val item = timeline.firstOrNull { it.id == key } ?: return
        val view = itemView(key) ?: return
        val ids = photoIdsFor(item)
        if (ids.size > 1 || item.kind == TimelineKind.PHOTO) {
            // Zielzoom merken: Während die Karte hinzoomt, bleibt der Fächer offen.
            stackAtZoom = min(view.zoom, mapView.zoomLevelDouble)
            stackByTap = false
            stackPhotoIds = ids
            autoStackKey = key
        } else if (autoStackKey != null) {
            stackPhotoIds = emptyList()
            autoStackKey = null
        }
        camera.glideTo(view.center, view.zoom, MapCamera.SETTLE_MS)
    }

    // Die Karte meldet viele Scroll-Ereignisse. Die Position wird kurz
    // geglättet und fortlaufend an Zeitleiste und Schieberegler gegeben.
    // Nicht im Aufbau gelesen: sonst baut jede Kartenbewegung alles neu auf.
    val liveFractionForGeo = rememberUpdatedState<(GeoPoint) -> Float?>({ fractionForGeo(it) })
    LaunchedEffect(Unit) {
        snapshotFlow { rawMapCenter }.collectLatest { center ->
            if (center == null) return@collectLatest
            delay(90L)
            if (System.currentTimeMillis() < syncLockUntil) return@collectLatest
            val fraction = liveFractionForGeo.value(center) ?: return@collectLatest
            syncTarget = null
            focusKey = null
            if (scrollSync.origin != "map" || abs(fraction - scrollSync.fraction) > 0.004f) {
                syncSeq += 1
                scrollSync = ScrollSync(fraction, "map", syncSeq)
            }
        }
    }

    // An-/Abreise bleiben im Reisedatum außen vor, sind aber weiter sichtbar.
    val effectiveRange = remember(stops, allEntries, photos) {
        tripTimeRange(stops, allEntries, photos)
    }

    fun commitTitle() {
        if (titleDraft.isNotBlank()) {
            viewModel.setTripTitle(titleDraft)
        } else {
            titleDraft = trip?.title.orEmpty()
        }
        editingTitle = false
        keyboardController?.hide()
    }

    var timelineHeightPx by remember { mutableStateOf(0) }
    val timelineHidden = (placing || timelineCollapsed) && timelineHeightPx > 0
    val listRows = remember(timeline, allTimeline) { timelineRows(timeline, allTimeline) }

    // Zurück aus der Liste: zl, Regler und Karte gehen zu der Stelle, zu der
    // man dort gescrollt hat. Wurde nicht gescrollt, bleibt alles, wie es war.
    var listWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(listView) {
        if (listView) {
            listWasOpen = true
            // Erst nach dem Aufbau steht fest, wo die Liste wirklich beginnt.
            repeat(2) { withFrameNanos { } }
            listSyncedAt = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
            return@LaunchedEffect
        }
        if (!listWasOpen) return@LaunchedEffect
        listWasOpen = false
        val position = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        if (position == listSyncedAt) return@LaunchedEffect
        val key = currentListKey(
            rows = listRows,
            visible = listState.layoutInfo.visibleItemsInfo
                .map { VisibleRow(it.index, it.offset + it.size) },
            topPx = listHeaderPx + listHeaderPx / 6,
            atEnd = !listState.canScrollForward && listState.canScrollBackward,
        ) ?: return@LaunchedEffect
        highlightedPhotoId = null
        centerKey = key
        focusKey = null
        syncSeq += 1
        syncTarget = SyncTarget(key, "jump", syncSeq)
        val located = timeline.filter { geoFor(it) != null }
        val index = located.indexOfFirst { it.id == key }
        if (index >= 0) {
            val fraction = if (located.size > 1) index / (located.size - 1f) else 0f
            scrollSync = ScrollSync(fraction, "focus", syncSeq)
        }
        settleOn(key)
    }

    // Neuer Eintrag aus der Liste: nach dem Schließen dorthin scrollen, wo er
    // einsortiert wurde – sonst sieht man ihn oft nicht. Leere Einträge werden
    // kurz nach dem Schließen verworfen, deshalb das kleine Warten.
    LaunchedEffect(revealInList, fullscreenKey, photoTargetEntryId, placing, listRows) {
        val key = revealInList ?: return@LaunchedEffect
        if (fullscreenKey != null || photoTargetEntryId != null || placing) return@LaunchedEffect
        delay(300L)
        val index = listRows.indexOfFirst { it.key == key }
        val seen = listState.layoutInfo.visibleItemsInfo.any { it.key == key }
        if (listView && index >= 0 && !seen) listState.animateScrollToItem(index, -listHeaderPx)
        revealInList = null
    }

    // „+“ immer unten rechts, auf der Karte wie in der Liste: Auswahl Neuer
    // Eintrag, Pin oder Bilder. Nur eine der beiden Ansichten zeigt ihn.
    val addButton: @Composable (Modifier) -> Unit = { place ->
        if (!readOnly && !placing && draftPin == null) Box(
            modifier = place.padding(16.dp),
        ) {
        FloatingActionButton(
            onClick = { addMenuOpen = true },
            // Rotes Siegel mit dunklerem Prägerand.
            shape = CircleShape,
            containerColor = SealRed,
            contentColor = PaperCard,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .border(3.dp, SealRedDark, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = "Hinzufügen",
                )
            }
        }
        DropdownMenu(
            expanded = addMenuOpen,
            onDismissRequest = { addMenuOpen = false },
        ) {
            DropdownMenuItem(
                text = { Text("📝  Neuer Eintrag") },
                onClick = {
                    addMenuOpen = false
                    openNewEntry()
                },
            )
            DropdownMenuItem(
                text = { Text("📍  Pin setzen") },
                onClick = {
                    addMenuOpen = false
                    viewModel.beginNewStop()
                },
            )
            DropdownMenuItem(
                text = { Text("🖼  Bild einfügen") },
                onClick = {
                    addMenuOpen = false
                    photoTargetEntryId = null
                    pickLoosePhotos = true
                    startGalleryPick()
                },
            )
            DropdownMenuItem(
                text = { Text("🗓  Fotos aus dem Reisezeitraum") },
                onClick = {
                    addMenuOpen = false
                    startPeriodImport()
                },
            )
            DropdownMenuItem(
                text = { Text("📁  Fotos aus einem Ordner") },
                onClick = {
                    addMenuOpen = false
                    startFolderImport()
                },
            )
        }
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = {
            SnackbarHost(undoMessages) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = PaperCard,
                    contentColor = Ink,
                    actionColor = Ink,
                )
            }
        },
        topBar = {
            if (!placing) TopAppBar(
                title = {
                    if (editingTitle) {
                        OutlinedTextField(
                            value = titleDraft,
                            onValueChange = { titleDraft = it },
                            placeholder = { Text("Reisetitel") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { commitTitle() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        // Nur der Reisetitel – das Datum steht in der zl.
                        val titleText = trip?.title ?: "Reise"
                        Text(
                            text = titleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontStyle = if (trip?.titleIsAuto == true) {
                                FontStyle.Italic
                            } else {
                                FontStyle.Normal
                            },
                            modifier = Modifier.clickable(enabled = !readOnly) {
                                titleDraft = trip?.title.orEmpty()
                                editingTitle = true
                            },
                        )
                    }
                },
                navigationIcon = {
                    // Großer, gut treffbarer Zurück-Pfeil (48 dp Tippfläche).
                    IconButton(
                        onClick = { if (listView) listView = false else onBack() },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Zurück",
                            tint = Ink,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                },
                actions = {
                    if (undoState.undoLabel != null) {
                        IconButton(onClick = { stepBack() }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_undo),
                                contentDescription = "Rückgängig: ${undoState.undoLabel}",
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (!listView) {
                                // Dort beginnen, wo die zl gerade steht. Platz
                                // lassen für die Tagesüberschrift, die oben klebt.
                                // An den Enden erreicht die Mitte der zl das erste
                                // bzw. letzte Element nicht – dort zählt der Rand.
                                val index = when {
                                    timelineFraction[0] <= 0.001f -> 0
                                    timelineFraction[0] >= 0.999f -> listRows.lastIndex
                                    else -> rowIndexFor(listRows, centerKey, photosByEntry)
                                }
                                if (index >= 0) {
                                    listState.requestScrollToItem(
                                        index,
                                        if (index == 0) 0 else -listHeaderPx,
                                    )
                                }
                            }
                            listView = !listView
                        },
                    ) {
                        Icon(
                            painter = painterResource(
                                if (listView) R.drawable.ic_map else R.drawable.ic_list,
                            ),
                            contentDescription = if (listView) {
                                "Karte anzeigen"
                            } else {
                                "Einträge als Liste anzeigen"
                            },
                        )
                    }
                    Box {
                        IconButton(onClick = { tripMenuExpanded = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_menu),
                                contentDescription = "Reise-Einstellungen",
                            )
                        }
                        DropdownMenu(
                            expanded = tripMenuExpanded,
                            onDismissRequest = { tripMenuExpanded = false },
                        ) {
                          undoState.undoLabel?.let { label ->
                            DropdownMenuItem(
                                text = { Text("Rückgängig: $label") },
                                onClick = {
                                    tripMenuExpanded = false
                                    stepBack()
                                },
                            )
                          }
                          undoState.redoLabel?.let { label ->
                            DropdownMenuItem(
                                text = { Text("Wiederholen: $label") },
                                onClick = {
                                    tripMenuExpanded = false
                                    stepBack(again = true)
                                },
                            )
                          }
                          if (recap != null) {
                            DropdownMenuItem(
                                text = { Text("Reise-Rückblick") },
                                onClick = {
                                    tripMenuExpanded = false
                                    fullscreenKey = "entry-$RECAP_PAGE_ID"
                                },
                            )
                          }
                            DropdownMenuItem(
                                text = { Text("Zeitleiste: ${timelineStyle.label} …") },
                                onClick = {
                                    tripMenuExpanded = false
                                    timelineStyleOpen = true
                                },
                            )
                          if (readOnly) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "Empfangen" +
                                            trip?.receivedFrom?.let { " von $it" }.orEmpty() +
                                            " – nur ansehen",
                                    )
                                },
                                enabled = false,
                                onClick = {},
                            )
                          } else {
                            DropdownMenuItem(
                                text = { Text("An- und Abreise …") },
                                onClick = {
                                    tripMenuExpanded = false
                                    tripEndsOpen = true
                                },
                            )
                            if (hiddenLegs.isNotEmpty()) DropdownMenuItem(
                                text = { Text("Ausgeblendete Abschnitte (${hiddenLegs.size}) …") },
                                onClick = {
                                    tripMenuExpanded = false
                                    hiddenLegsOpen = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Reise verschicken …") },
                                onClick = {
                                    tripMenuExpanded = false
                                    shareDialogOpen = true
                                },
                            )
                            // Platzhalter, siehe NearbySync: noch ohne Funktion.
                            DropdownMenuItem(
                                text = { Text("Abgleichen (kommt später)") },
                                enabled = NearbySync.AVAILABLE,
                                onClick = {},
                            )
                            DropdownMenuItem(
                                text = { Text("Tagebuch als PDF …") },
                                onClick = {
                                    tripMenuExpanded = false
                                    diaryExportOpen = true
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (trip?.routeMode == RouteMode.DIRECT) {
                                            "Linie: direkt"
                                        } else {
                                            "Linie: automatisch"
                                        },
                                    )
                                },
                                onClick = {
                                    tripMenuExpanded = false
                                    viewModel.setRouteMode(
                                        if (trip?.routeMode == RouteMode.DIRECT) {
                                            RouteMode.AUTO
                                        } else {
                                            RouteMode.DIRECT
                                        },
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (trip?.overlayMode == OverlayMode.POSTER) {
                                            "Karte: Kontrast"
                                        } else {
                                            if (look.colors != null) {
                                                "Karte: Eigene Farben"
                                            } else if (look.theme == AppTheme.REISEKARTE) {
                                                "Karte: Altes Papier"
                                            } else {
                                                "Karte: ${look.theme.label}"
                                            }
                                        },
                                    )
                                },
                                onClick = {
                                    tripMenuExpanded = false
                                    viewModel.setOverlayMode(
                                        if (trip?.overlayMode == OverlayMode.POSTER) {
                                            OverlayMode.STANDARD
                                        } else {
                                            OverlayMode.POSTER
                                        },
                                    )
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Aussehen dieser Reise") },
                                onClick = {
                                    tripMenuExpanded = false
                                    lookPickerOpen = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Titelbild wählen") },
                                onClick = {
                                    tripMenuExpanded = false
                                    coverPickerOpen = true
                                },
                            )
                            if (!readOnly) DropdownMenuItem(
                                text = { Text("Doppelte Fotos aufräumen") },
                                onClick = {
                                    tripMenuExpanded = false
                                    Toast.makeText(
                                        context,
                                        "Suche doppelte Fotos …",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                    scope.launch {
                                        duplicateCheck = viewModel.findDuplicates()
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    val current = trip?.defaultTransportMode ?: TransportMode.CAR
                                    Text(
                                        "Standardverkehrsmittel: ${current.label}",
                                    )
                                },
                                onClick = {
                                    tripMenuExpanded = false
                                    defaultModePickerOpen = true
                                },
                            )
                          }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            // Karte: drei Fünftel, Zeitleiste: zwei Fünftel des Bildschirms.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(3f)
                    // Linien der Karte dürfen nicht unter der Zeitleiste
                    // hervorschauen (schräger Strich am unteren Rand).
                    .clipToBounds()
                    .onGloballyPositioned { mapBounds = it.boundsInRoot() },
            ) {
                AndroidView(
                    factory = { mapView },
                    modifier = Modifier.fillMaxSize().clipToBounds(),
                    update = { view ->
                        val mode = trip?.overlayMode ?: OverlayMode.STANDARD
                        if (appliedOverlayMode != mode) {
                            view.setTileSource(
                                if (mode == OverlayMode.POSTER) contrastTiles() else standardTiles(),
                            )
                        }
                        if (appliedOverlayMode != mode || appliedLook != look) {
                            // Standard = Farben des Themes (Reisekarte: altes Papier).
                            // Kontrast bleibt farbig und gut lesbar.
                            view.overlayManager.tilesOverlay.setColorFilter(
                                if (mode == OverlayMode.POSTER) null else tileFilter(look),
                            )
                            appliedOverlayMode = mode
                            appliedLook = look
                            view.invalidate()
                        }

                        // Erst wenn alles geladen ist: Einträge und Pins entscheiden,
                        // welche Fotos zur An- und Abreise gehören.
                        if (!didCenter && routeReady && view.height > 0 &&
                            (stops.isNotEmpty() || photos.isNotEmpty())
                        ) {
                            // Beim Öffnen: dieselbe Gesamtansicht wie über den Knopf und
                            // die zl am Anfang lassen (kein Echo der Kartenbewegung).
                            syncLockUntil = System.currentTimeMillis() + 2_000L
                            rawMapCenter = null
                            overviewPoints(stops, allEntries, photos, transit)
                                .takeIf { it.isNotEmpty() }?.let { showWholeTrip(view, it) }
                            didCenter = true
                        }

                        view.overlays.clear()
                        view.overlays.add(locationOverlay)

                        // Die Linien reagieren auf Tippen; zu sehen sind sie im
                        // trackOverlay. Es liegt unter den Bildern: Fotos sind
                        // immer sichtbar und bekommen den Tap zuerst.
                        routeLines.forEach { view.overlays.add(it) }
                        view.overlays.add(cityLoopOverlay)
                        view.overlays.add(trackOverlay)
                        // Verkehrsmittel-Symbole, wie in zl und Liste.
                        view.overlays.add(stampOverlay)

                        // Polaroids bleiben auch in der Gesamtansicht sichtbar.
                        // Sie werden nur kleiner, niemals durch Clustering ersetzt.
                        view.overlays.add(polaroidOverlay)

                        view.overlays.add(pinOverlay)
                        draftPinOverlay?.let { view.overlays.add(it) }
                        // Empfangene Reise: keine Griffe zum Verbiegen der Linie.
                        if (!readOnly) view.overlays.add(routeEditOverlay)
                        view.invalidate()
                    },
                )

                // Während der Titelbearbeitung beendet ein Tap auf die Karte
                // die Bearbeitung und speichert den eingegebenen Titel.
                if (editingTitle) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { commitTitle() },
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PaperIconButton(
                        onClick = { showMyLocation() },
                        icon = R.drawable.ic_location,
                        contentDescription = "Standort anzeigen",
                    )
                    IconButton(
                        onClick = {
                            // An- und Abreise bleiben auf der Karte sichtbar,
                            // bestimmen aber nicht den Ausschnitt.
                            val points = overviewPoints(stops, allEntries, photos, transit)
                            if (points.isEmpty()) {
                                // Ohne Einträge nur so weit raus, dass die Karte
                                // die Höhe füllt – Mitte ist die aktuelle Position.
                                zoomOutToCurrent = true
                                showMyLocation()
                            } else {
                                camera.stop()
                                showWholeTrip(mapView, points)
                            }
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .background(PaperCard, CircleShape)
                            .border(2.dp, Ink, CircleShape),
                    ) {
                        // Vier Rahmen-Ecken: die ganze Reise ins Bild einpassen.
                        Icon(
                            painter = painterResource(R.drawable.ic_fit_all),
                            contentDescription = "Ganze Reise vollständig anzeigen",
                            tint = InkIconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                // Die OpenStreetMap-Lizenz verlangt den Namen auf der Karte.
                Text(
                    text = if (trip?.overlayMode == OverlayMode.POSTER) {
                        "© OpenStreetMap, HOT"
                    } else {
                        "© OpenStreetMap"
                    },
                    color = Ink,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        // Im Ort-Modus liegt oben das Suchfeld.
                        .padding(start = 4.dp, top = if (placing) 72.dp else 4.dp)
                        .background(PaperCard.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                        .clickable(onClickLabel = "Lizenz der Karte öffnen") {
                            runCatching {
                                uriHandler.openUri("https://www.openstreetmap.org/copyright")
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )

                if (placing) {
                    // Ort-Modus: Nadel fest in der Kartenmitte, die Karte wird
                    // darunter verschoben. Langes Drücken geht weiterhin auch.
                    CenterNeedle(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(y = -NeedleHeight / 2),
                    )
                    PlacementSearchBar(
                        onSearch = { query -> viewModel.searchPlaces(query) },
                        onGoTo = { latitude, longitude ->
                            mapView.controller.animateTo(
                                GeoPoint(latitude, longitude),
                                maxOf(mapView.zoomLevelDouble, 15.0),
                                600L,
                            )
                        },
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                    PlacementConfirmBar(
                        onConfirm = {
                            val center = mapView.mapCenter
                            viewModel.confirmPlacement(center.latitude, center.longitude)
                        },
                        onCancel = { viewModel.cancelPlacement() },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        title = pendingPin?.let { pin ->
                            when (pin.tripEnd) {
                                TripEnd.ARRIVAL ->
                                    if (pin.stopover) "Zwischenstopp der Anreise" else "🏠  Startort der Anreise"
                                TripEnd.DEPARTURE ->
                                    if (pin.stopover) "Zwischenstopp der Abreise" else "🏠  Zielort der Abreise"
                                null -> null
                            }
                        },
                    )
                }

                // Langes Halten legt nicht gleich einen Pin an: erst nachfragen.
                draftPin?.let { draft ->
                    PlacementConfirmBar(
                        title = "Neuen Pin an dieser Stelle?",
                        onConfirm = {
                            draftPin = null
                            viewModel.addPinFromMap(draft.point.latitude, draft.point.longitude)
                        },
                        onCancel = { draftPin = null },
                        // Oben unter den Kartenknöpfen, wenn der Pin unten liegt.
                        modifier = if (draft.askAtTop) {
                            Modifier.align(Alignment.TopCenter).padding(top = 56.dp)
                        } else {
                            Modifier.align(Alignment.BottomCenter)
                        },
                    )
                }

                if (!placing && draftPin == null) TimelineTab(
                    collapsed = timelineCollapsed,
                    onToggle = { timelineCollapsed = !timelineCollapsed },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                // In der Liste sitzt derselbe Knopf an derselben Ecke (siehe unten).
                if (!listView) addButton(Modifier.align(Alignment.BottomEnd))
            }

            // Sichtbarer Schieberegler genau zwischen Karte und Zeitleiste.
            // Im Ort-Modus eingeklappt (bleibt aber erhalten).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (placing) Modifier.height(0.dp).clipToBounds() else Modifier)
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                RouteScrollbar(
                    fraction = { scrollSync.fraction },
                    onFraction = { fraction ->
                        syncSeq += 1
                        scrollSync = ScrollSync(fraction, "bar", syncSeq)
                        syncTarget = null
                        focusKey = null
                        // Direkt mitnehmen, ohne Animation: die zl folgt
                        // ebenfalls sofort und meldet die Route-Position.
                        pointAtFraction(fraction)?.let { point ->
                            syncLockUntil = System.currentTimeMillis() + 250L
                            rawMapCenter = null
                            camera.stop()
                            mapView.controller.setCenter(point)
                        }
                    },
                )
            }

            // Zeitleiste: untere zwei Fünftel, von links nach rechts.
            // Im Ort-Modus und über die Lasche auf 0 eingeklappt, aber mit alter Höhe weiter
            // gemessen – so bleibt die Scrollposition der zl erhalten.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (timelineHidden) {
                            Modifier.height(0.dp).clipToBounds()
                        } else {
                            Modifier
                                .weight(2f)
                                .onSizeChanged { if (!placing) timelineHeightPx = it.height }
                        },
                    )
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                Box(
                    modifier = if (timelineHidden) {
                        Modifier
                            .wrapContentHeight(align = Alignment.Top, unbounded = true)
                            .requiredHeight(with(LocalDensity.current) { timelineHeightPx.toDp() })
                    } else {
                        Modifier.fillMaxSize()
                    },
                ) {
                if (routeReady && timeline.isEmpty()) {
                    Text(
                        text = if (readOnly) {
                            "Diese Reise hat noch keine Einträge."
                        } else {
                            "Hier entsteht deine Zeitleiste.\nTippe auf das rote „+“ für " +
                                "Fotos, einen Eintrag oder einen Pin."
                        },
                        color = Sepia,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                }
                val onTimelineScroll = { fraction: Float, fromUser: Boolean ->
                    timelineFraction[0] = fraction
                    if (fromUser) {
                        syncSeq += 1
                        scrollSync = ScrollSync(fraction, "timeline", syncSeq)
                        syncTarget = null
                        focusKey = null
                    }
                }
                val onTimelineSegment = { fromId: String, toId: String ->
                    routeSegments.firstOrNull { it.key == segmentKey(fromId, toId) }
                        ?.takeIf { !readOnly }
                        ?.let { segmentDialog = SegmentDialog.Detail(it) }
                    Unit
                }
                if (timelineStyle != TimelineStyle.KLASSISCH) {
                    StyledTimeline(
                        style = timelineStyle,
                        items = timeline,
                        allItems = allTimeline,
                        stops = routeStations,
                        photosByEntry = photosByEntry,
                        entryBodies = entryBodies,
                        photoBitmap = bitmapForPhoto,
                        photoPath = timelinePhotoPath,
                        segmentModes = segmentModes,
                        segmentStyles = segmentStyles,
                        defaultStyle = defaultStyle,
                        transitLegs = transitLegs,
                        pinHosts = pinHosts,
                        openPinEntries = openPinEntries,
                        actions = TimelineActions(
                            onItemClick = { handleTimelineClick(it) },
                            onPhotoClick = { focusPhoto(it, moveMap = true) },
                            onPhotoLongPress = { if (!readOnly) photoMenuId = it },
                            onPinClick = { stopId ->
                                viewModel.selectStop(stopId)
                                fullscreenKey = "stop-$stopId"
                            },
                            onSegmentClick = onTimelineSegment,
                            onTogglePins = { togglePins(it) },
                            onTransitClick = { onTransitClick(it) },
                        ),
                        link = TimelineLink(
                            externalKey = syncTarget?.key ?: focusKey,
                            externalSeq = syncTarget?.seq ?: 0L,
                            externalOrigin = syncTarget?.origin,
                            externalScroll = { scrollSync },
                            onScrollFraction = onTimelineScroll,
                            onCenterBetween = { a, b, part -> followRoute(a, b, part) },
                            onSettleKey = { settleOn(it) },
                            onCenterKeyChange = { centerKey = it },
                        ),
                        onCreatePin = { before, after, part, dayTime ->
                            if (!readOnly) createPinBetween(before, after, part, dayTime)
                        },
                    )
                } else {
                AdventureTimeline(
                    items = timeline,
                    allItems = allTimeline,
                    pinHosts = pinHosts,
                    openPinEntries = openPinEntries,
                    onTogglePins = { togglePins(it) },
                    transitLegs = transitLegs,
                    onTransitClick = { onTransitClick(it) },
                    stops = routeStations,
                    photosByEntry = photosByEntry,
                    entryBodies = entryBodies,
                    onItemClick = { item -> handleTimelineClick(item) },
                    onPhotoClick = { id -> focusPhoto(id, moveMap = true) },
                    onPhotoLongPress = { id -> if (!readOnly) photoMenuId = id },
                    onCreatePin = { before, after, part, dayTime ->
                        if (!readOnly) createPinBetween(before, after, part, dayTime)
                    },
                    onSegmentClick = onTimelineSegment,
                    photoBitmap = bitmapForPhoto,
                    photoTimes = photoTimes,
                    externalKey = syncTarget?.key ?: focusKey,
                    externalSeq = syncTarget?.seq ?: 0L,
                    externalOrigin = syncTarget?.origin,
                    externalScroll = { scrollSync },
                    onPinClick = { stopId ->
                        viewModel.selectStop(stopId)
                        fullscreenKey = "stop-$stopId"
                    },
                    highlightPhotoId = highlightedPhotoId,
                    // Fortlaufende Scrollposition: Karte und Regler folgen dem
                    // Finger während des Wischens, nicht erst beim Loslassen.
                    onScrollFraction = onTimelineScroll,
                    // Die Karte folgt der gezeichneten Route zwischen zwei Elementen.
                    onCenterBetween = { previousKey, nextKey, part ->
                        followRoute(previousKey, nextKey, part)
                    },
                    onSettleKey = { key -> settleOn(key) },
                    segmentModes = segmentModes,
                    segmentStyles = segmentStyles,
                    defaultStyle = defaultStyle,
                    // Das mittlere Element dient nur noch der Markierung.
                    onUserCenterKey = { key -> centerKey = key },
                    onDropElement = { source, entryId ->
                        viewModel.assignElementToEntry(source, entryId)
                    },
                    onDropEntry = { entryId, screenX, screenY ->
                        if (screenY >= mapBounds.top && screenY <= mapBounds.bottom &&
                            screenX >= mapBounds.left && screenX <= mapBounds.right
                        ) {
                            val pixelX = screenX - mapBounds.left
                            val pixelY = screenY - mapBounds.top
                            val targetStopId = markers.entries.firstOrNull { (_, marker) ->
                                val pixels = mapView.projection.toPixels(marker.position, null)
                                kotlin.math.hypot(
                                    pixels.x.toDouble() - pixelX,
                                    pixels.y.toDouble() - pixelY,
                                ) < 40.0
                            }?.key
                            if (targetStopId != null) {
                                viewModel.assignEntryToStop(entryId, targetStopId)
                            } else {
                                val geo = mapView.projection.fromPixels(
                                    pixelX.roundToInt(),
                                    pixelY.roundToInt(),
                                )
                                viewModel.placeEntryAt(entryId, geo.latitude, geo.longitude)
                            }
                        }
                    },
                    onDropPhoto = { photoId, screenX, screenY ->
                        val photo = photos.firstOrNull { it.id == photoId }
                        val onMap = screenY >= mapBounds.top && screenY <= mapBounds.bottom &&
                            screenX >= mapBounds.left && screenX <= mapBounds.right
                        // Nur lose Fotos bekommen so einen Ort; Fotos in
                        // Einträgen folgen dem Ort ihres Eintrags.
                        if (readOnly || photo == null || photo.entryId != null || !onMap) {
                            false
                        } else {
                            val pixelX = screenX - mapBounds.left
                            val pixelY = screenY - mapBounds.top
                            val targetStopId = markers.entries.firstOrNull { (_, marker) ->
                                val pixels = mapView.projection.toPixels(marker.position, null)
                                kotlin.math.hypot(
                                    pixels.x.toDouble() - pixelX,
                                    pixels.y.toDouble() - pixelY,
                                ) < 40.0
                            }?.key
                            if (targetStopId != null) {
                                viewModel.assignPhotoToStop(photoId, targetStopId)
                            } else {
                                val geo = mapView.projection.fromPixels(
                                    pixelX.roundToInt(),
                                    pixelY.roundToInt(),
                                )
                                viewModel.placePhotoAt(photoId, geo.latitude, geo.longitude)
                            }
                            true
                        }
                    },
                    onCenterKeyChange = { key -> centerKey = key },
                    modifier = Modifier.fillMaxHeight(),
                )
                }
                }
            }
        }

        // Liegt nur über Karte und zl: beide behalten Ausschnitt und Position.
        // Zum Setzen eines Ortes macht sie der Karte Platz.
        if (listView && !placing) {
            VerticalTimeline(
                rows = listRows,
                listState = listState,
                photosByEntry = photosByEntry,
                entryBodies = entryBodies,
                stopTitles = stops.associate { it.id to it.title },
                photoBitmap = bitmapForPhoto,
                photoPath = { id ->
                    photos.firstOrNull { it.id == id }?.let { viewModel.photoPath(it.fileName) }
                },
                onItemClick = { item ->
                    // zl und Karte springen dorthin – die Liste passt wieder dazu.
                    listSyncedAt = listState.firstVisibleItemIndex to
                        listState.firstVisibleItemScrollOffset
                    handleTimelineClick(item)
                },
                onPhotoClick = { id ->
                    // zl und Karte springen dorthin – die Liste passt wieder dazu.
                    listSyncedAt = listState.firstVisibleItemIndex to
                        listState.firstVisibleItemScrollOffset
                    focusPhoto(id, moveMap = true)
                },
                onPhotoLongPress = { id -> if (!readOnly) photoMenuId = id },
                stops = routeStations,
                segmentModes = stampModes,
                segmentStyles = segmentStyles,
                defaultStyle = defaultStyle,
                onHiddenClick = { fromId, toId ->
                    routeSegments.firstOrNull { it.key == segmentKey(fromId, toId) }
                        ?.takeIf { !readOnly }
                        ?.let { segmentDialog = SegmentDialog.Detail(it) }
                },
                pinHosts = pinHosts,
                openPinEntries = openPinEntries,
                onTogglePins = { togglePins(it) },
                transitLegs = transitLegs,
                onTransitClick = { onTransitClick(it) },
                modifier = Modifier.fillMaxSize().padding(padding),
            )
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                addButton(Modifier.align(Alignment.BottomEnd))
            }
        }
    }

    // Standardverkehrsmittel: genau ein Menüeintrag öffnet dieses Pop-up.
    if (defaultModePickerOpen) {
        var pickedDefault by remember { mutableStateOf(tripDefaultMode) }
        PaperAlertDialog(
            onDismissRequest = { defaultModePickerOpen = false },
            title = { Text("Standardverkehrsmittel") },
            text = {
                TransportModeWheel(
                    initial = tripDefaultMode,
                    tripDefault = tripDefaultMode,
                    onCentered = { pickedDefault = it },
                )
            },
            dismissButton = {
                TextButton(onClick = { defaultModePickerOpen = false }) { Text("Abbrechen") }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setDefaultTransportMode(pickedDefault)
                    defaultModePickerOpen = false
                }) { Text("Übernehmen") }
            },
        )
    }

    // Verkehrsmittel und An-/Abreise für einen Abschnitt – nach Tap auf die Linie.
    fun segmentTitle(segment: RouteSegment): String {
        val from = stops.firstOrNull { it.id == realStopId(segment.fromStopId) }
        val to = stops.firstOrNull { it.id == realStopId(segment.arrivalStopId) }
        fun label(stop: Stop?) = stop?.title?.takeIf { it.isNotBlank() } ?: "Pin"
        return "Abschnitt: ${label(from)} → ${label(to)}"
    }

    // Verkehrsmittel ohne eigene Wahl; der Rückweg zum Parkplatz ist zu Fuß.
    fun automaticMode(segment: RouteSegment): TransportMode =
        if (segment.arrivalStopId != segment.storedToId) TransportMode.WALK else tripDefaultMode

    fun setHidden(segment: RouteSegment, hidden: Boolean, mode: TransportMode) =
        viewModel.setSegmentHidden(
            segment.storedFromId, segment.storedToId, hidden, mode, automaticMode(segment),
        )

    fun setTransit(segment: RouteSegment, transit: Boolean, mode: TransportMode) =
        viewModel.setSegmentTransit(
            segment.storedFromId, segment.storedToId, transit, mode, automaticMode(segment),
        )

    if (hiddenLegsOpen && !readOnly) {
        PaperAlertDialog(
            onDismissRequest = { hiddenLegsOpen = false },
            title = { Text("Ausgeblendete Abschnitte") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val hidden = routeSegments.filter { it.key in hiddenLegs }
                    if (hidden.isEmpty()) Text("Alle Abschnitte sind wieder auf der Karte.")
                    hidden.forEach { segment ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                segmentTitle(segment).removePrefix("Abschnitt: "),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                setHidden(segment, false, segmentModes[segment.key] ?: tripDefaultMode)
                            }) { Text("Einblenden") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { hiddenLegsOpen = false }) { Text("Fertig") }
            },
        )
    }

    // Vor dem Abschnitts-Pop-up, damit dieses darüber liegt.
    if (tripEndsOpen && !placing && !readOnly) {
        val times = remember(stops, allEntries, photos) { stopTimes(stops, allEntries, photos) }
        // Anreise: die Strecke ab diesem Pin, Abreise: die Strecke zu ihm hin.
        fun segmentAt(end: TripEnd, stop: Stop): RouteSegment? = routeSegments.firstOrNull {
            stop.id == if (end == TripEnd.ARRIVAL) it.fromStopId else it.arrivalStopId
        }
        TripEndsDialog(
            orderedStops = orderedRouteStops,
            stopTimes = times,
            modeAt = { end, stop -> segmentAt(end, stop)?.let { segmentModes[it.key] ?: tripDefaultMode } },
            actions = TripEndActions(
                onPickPlace = { end, stopover -> viewModel.beginTripEnd(end, stopover) },
                onSamePlace = { end, other ->
                    viewModel.createTripEnd(end, other.latitude, other.longitude)
                },
                onUseStop = { end, stop -> viewModel.markTripEnd(end, stop.id) },
                onChangeTime = { end, stop ->
                    pickDateTime(context, times[stop.id]) { chosen ->
                        if (fitsTripEnd(end, stop.id, chosen, orderedRouteStops, times)) {
                            viewModel.setStopVisitedAt(stop.id, chosen)
                        } else {
                            Toast.makeText(
                                context,
                                if (end == TripEnd.ARRIVAL) {
                                    "Die Anreise muss vor den Pins der Reise liegen."
                                } else {
                                    "Die Abreise muss nach den Pins der Reise liegen."
                                },
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                },
                onChangePlace = { stop -> viewModel.beginStopPlacement(stop.id) },
                onChangeMode = { end, stop ->
                    segmentAt(end, stop)?.let { segmentDialog = SegmentDialog.Detail(it) }
                },
                onOpenPin = { stop ->
                    tripEndsOpen = false
                    viewModel.selectStop(stop.id)
                    fullscreenKey = "stop-${stop.id}"
                },
                onUnmark = { stop -> viewModel.unmarkTripEnd(stop.id) },
            ),
            onDismiss = { tripEndsOpen = false },
        )
    }

    when (val dialog = segmentDialog) {
        is SegmentDialog.Detail -> {
            // Immer den aktuellen Abschnitt benutzen, auch wenn sich die
            // Reihenfolge während des offenen Pop-ups geändert hat.
            val segment = routeSegments.firstOrNull { it.key == dialog.segment.key }
                ?: dialog.segment
            val effectiveMode = segmentModes[segment.key]
                ?: trip?.defaultTransportMode
                ?: TransportMode.CAR
            // Gewählt, aber noch nicht gespeichert: das Rad dreht sich noch.
            var pickedMode by remember(segment.key) { mutableStateOf<TransportMode?>(null) }
            fun savePickedMode() {
                val mode = pickedMode ?: return
                pickedMode = null
                viewModel.chooseSegmentMode(
                    segment.storedFromId,
                    segment.storedToId,
                    mode,
                    automatic = automaticMode(segment),
                )
                // Direktmodus ignoriert Verkehrsmittel – einmal umstellen.
                if (trip?.routeMode == RouteMode.DIRECT) viewModel.setRouteMode(RouteMode.AUTO)
            }
            fun closeSegmentDialog() {
                savePickedMode()
                segmentDialog = null
            }
            PaperAlertDialog(
                onDismissRequest = ::closeSegmentDialog,
                title = { Text(segmentTitle(segment)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            "Verkehrsmittel in diesem Abschnitt",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TransportModeWheel(
                            initial = effectiveMode,
                            tripDefault = tripDefaultMode,
                            onCentered = { pickedMode = it },
                            onSettled = ::savePickedMode,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        // Routenführung per Häkchen. Flüge bleiben Bögen.
                        if (effectiveMode != TransportMode.PLANE) {
                            val ownChoice = storedSegmentModes
                                .firstOrNull {
                                    it.id == segmentKey(segment.storedFromId, segment.storedToId)
                                }?.routing
                            val shownChoice = ownChoice ?: effectiveMode.defaultRouteChoice()
                            Text(
                                "Routenführung",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                            RouteChoice.entries.filter {
                                it != RouteChoice.RAILS || effectiveMode == TransportMode.TRAIN
                            }.forEach { choice ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = shownChoice == choice,
                                        onCheckedChange = { checked ->
                                            val mode = pickedMode ?: effectiveMode
                                            savePickedMode()
                                            // Häkchen weg = wieder automatisch. Gleise sind
                                            // bei der Bahn automatisch: Wechselt später das
                                            // Verkehrsmittel, fährt kein Auto auf Schienen.
                                            viewModel.setSegmentRouting(
                                                segment.storedFromId,
                                                segment.storedToId,
                                                choice.takeIf { checked && it != RouteChoice.RAILS },
                                                mode,
                                            )
                                            if (trip?.routeMode == RouteMode.DIRECT) {
                                                viewModel.setRouteMode(RouteMode.AUTO)
                                            }
                                        },
                                    )
                                    Text(choice.label, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            val hint = when {
                                shownChoice == null ->
                                    "Ohne Häkchen: Linie wird von Hand gezeichnet."
                                shownChoice == RouteChoice.DIRECT -> null
                                !onlineRouting ->
                                    "Online-Routing ist in den Einstellungen aus – " +
                                        "die Linie wird lokal gezeichnet."
                                shownChoice == RouteChoice.RAILS ->
                                    "Ohne Gleisverbindung wird das fehlende Stück " +
                                        "automatisch als Luftlinie ergänzt. Fährt die Linie " +
                                        "über die falsche Strecke, zieh sie mit einem " +
                                        "Zwischenpunkt auf die richtige."
                                else ->
                                    "Ohne Weg- oder Straßenverbindung wird das fehlende " +
                                        "Stück automatisch als Luftlinie ergänzt."
                            }
                            hint?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedInk,
                                )
                            }
                        }
                        if (segment.arrivalStopId != segment.storedToId) {
                            Text(
                                "Rückweg zum Parkplatz, automatisch ergänzt. Das Häkchen " +
                                    "„Parkplatz“ am Pin schaltet ihn ab.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedInk,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        val hidden = segment.key in hiddenLegs
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 6.dp),
                        ) {
                            Checkbox(
                                checked = hidden,
                                onCheckedChange = { checked ->
                                    val mode = pickedMode ?: effectiveMode
                                    savePickedMode()
                                    setHidden(segment, checked, mode)
                                },
                            )
                            Text(
                                "Auf der Karte ausblenden",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (hidden) {
                            Text(
                                "Pins, Fotos und Kilometer bleiben. Wieder einblenden: auf das " +
                                    "Auge in der Zeitleiste tippen oder im Reise-Menü.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedInk,
                            )
                        }
                        // Transit gibt es nur mitten in der Reise.
                        val inner = legs.firstOrNull { it.key == segment.key }?.let {
                            !it.from.isArrivalDeparture && !it.to.isArrivalDeparture
                        } == true
                        if (inner) {
                            val counts = segment.key in transitLegs
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = counts,
                                    onCheckedChange = { checked ->
                                        val mode = pickedMode ?: effectiveMode
                                        savePickedMode()
                                        setTransit(segment, checked, mode)
                                    },
                                )
                                Text(
                                    "Transit (zählt extra)",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (counts) {
                                Text(
                                    "Die Kilometer zählen nicht zur Reise, sondern extra. Mehrere " +
                                        "Transit-Strecken hintereinander gehören zusammen, der Pin " +
                                        "dazwischen gilt als Umstieg.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedInk,
                                )
                            }
                        }
                        // Nur an Strecken, die an die An- oder Abreise anschließen.
                        // Der Rückweg zum Parkplatz ist keine eigene Strecke.
                        TripEnd.entries.forEach { end ->
                            val from = segment.fromStopId
                            val to = segment.arrivalStopId
                            legCountsTo(end, from, to, orderedRouteStops)?.let { counts ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = counts,
                                        onCheckedChange = { checked ->
                                            viewModel.setOuterStops(
                                                withLegCounting(
                                                    end, from, to, checked, orderedRouteStops,
                                                ),
                                            )
                                        },
                                    )
                                    Text(
                                        if (end == TripEnd.ARRIVAL) {
                                            "Zählt zur Anreise"
                                        } else {
                                            "Zählt zur Abreise"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = ::closeSegmentDialog) { Text("Fertig") }
                },
            )
        }
        null -> Unit
    }

    if (lookPickerOpen) {
        val current = trip
        if (current != null) {
            val appLook by settingsStore.look.collectAsStateWithLifecycle()
            LookDialog(
                title = "Aussehen dieser Reise",
                chosen = current.look,
                inherited = resolveLook(appLook, null),
                settingsStore = settingsStore,
                onChange = { viewModel.setLook(it) },
                onDismiss = { lookPickerOpen = false },
            )
        }
    }

    if (timelineStyleOpen) {
        TimelineStyleDialog(
            chosen = timelineStyle,
            onChange = { settingsStore.setTimelineStyle(it) },
            onDismiss = { timelineStyleOpen = false },
        )
    }

    if (coverPickerOpen) {
        PaperAlertDialog(
            onDismissRequest = { coverPickerOpen = false },
            title = { Text("Titelbild wählen") },
            text = {
                Column {
                    Text(
                        "Ein Foto antippen. Es liegt danach als Polaroid auf der " +
                            "Karte dieser Reise in der Reiseliste.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (photos.isEmpty()) {
                        Text("Diese Reise hat noch keine Fotos.")
                    } else {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            photos.forEach { photo ->
                                val bitmap = thumbnails[photo.id]
                                Box(
                                    modifier = Modifier
                                        .size(76.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (photo.id == trip?.coverPhotoId) {
                                                Copper
                                            } else {
                                                PhotoEmpty
                                            },
                                        )
                                        .clickable {
                                            viewModel.setCoverPhoto(photo.id)
                                            coverPickerOpen = false
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (bitmap != null) {
                                        Image(
                                            bitmap = bitmap,
                                            contentDescription =
                                                photo.caption.ifBlank { "Foto" },
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(68.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { coverPickerOpen = false }) { Text("Schließen") }
            },
            dismissButton = {
                if (trip?.coverPhotoId != null) {
                    TextButton(onClick = {
                        viewModel.clearCoverPhoto()
                        coverPickerOpen = false
                    }) { Text("Titelbild entfernen") }
                }
            },
        )
    }

    bulkConfirm?.let { confirm ->
        PaperAlertDialog(
            onDismissRequest = { bulkConfirm = null },
            title = { Text(confirm.title) },
            text = { Text(confirm.text) },
            confirmButton = {
                if (confirm.uris.isNotEmpty()) {
                    TextButton(onClick = {
                        bulkConfirm = null
                        runBulkImport(confirm.uris)
                    }) { Text("${confirm.uris.size} Fotos holen") }
                }
            },
            dismissButton = {
                TextButton(onClick = { bulkConfirm = null }) {
                    Text(if (confirm.uris.isEmpty()) "OK" else "Abbrechen")
                }
            },
        )
    }

    duplicateCheck?.let { check ->
        val count = check.photoIds.size
        PaperAlertDialog(
            onDismissRequest = { duplicateCheck = null },
            title = { Text("Doppelte Fotos") },
            text = {
                Text(
                    if (count == 0) {
                        "Keine doppelten Fotos gefunden."
                    } else {
                        "$count Fotos sind doppelt in der Reise. Pro Foto bleibt das " +
                            "beste Exemplar: im Eintrag, mit Titel oder mit echtem Ort. " +
                            "Gelöscht werden nur lose Kopien ohne Titel. Vorher ein " +
                            "Backup zu machen schadet nicht."
                    },
                )
            },
            confirmButton = {
                if (count > 0) {
                    TextButton(onClick = {
                        duplicateCheck = null
                        scope.launch {
                            val removed = viewModel.removeDuplicates(check)
                            Toast.makeText(
                                context,
                                if (removed == 1) "1 doppeltes Foto entfernt."
                                else "$removed doppelte Fotos entfernt.",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }) { Text("$count löschen") }
                }
            },
            dismissButton = {
                TextButton(onClick = { duplicateCheck = null }) {
                    Text(if (count == 0) "OK" else "Abbrechen")
                }
            },
        )
    }

    bulkProgress?.let { (done, total) ->
        PaperAlertDialog(
            onDismissRequest = {},
            title = { Text("Fotos werden übernommen …") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { if (total > 0) done.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("$done von $total")
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { bulkJob?.cancel() }) { Text("Abbrechen") }
            },
        )
    }

    photoMenuId?.let { id ->
        PaperAlertDialog(
            onDismissRequest = { photoMenuId = null },
            title = { Text("Foto") },
            text = {
                val menuPhoto = photos.firstOrNull { it.id == id }
                val inEntry = menuPhoto?.entryId != null
                Column {
                    Text(
                        if (inEntry) {
                            "Neuen Tagebucheintrag mit diesem Foto anlegen? Das Foto " +
                                "wandert dann aus seinem bisherigen Eintrag in den neuen. " +
                                "Zum Verschieben in einen anderen Eintrag: lang drücken und ziehen."
                        } else {
                            "Dieses Foto hat noch keinen Tagebucheintrag. Zum Zuordnen " +
                                "an einen bestehenden Eintrag: lang drücken und ziehen."
                        },
                    )
                    if (menuPhoto != null && !inEntry) {
                        val placeHint = when {
                            menuPhoto.latitude == null || menuPhoto.longitude == null ->
                                "Ort fehlt. „Ort setzen“ tippen oder das Foto auf die Karte ziehen."
                            menuPhoto.locationEstimated ->
                                "Ort nur geschätzt (aus der Reise). Mit „Ort setzen“ genau festlegen."
                            else -> null
                        }
                        if (placeHint != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(placeHint, fontStyle = FontStyle.Italic)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    photoMenuId = null
                    scope.launch {
                        val entry = viewModel.createEntryFromPhoto(id)
                        if (entry != null) fullscreenKey = "entry-${entry.id}"
                    }
                }) { Text("Neuer Eintrag") }
            },
            dismissButton = {
                val menuPhoto = photos.firstOrNull { it.id == id }
                val canPlace = menuPhoto != null && menuPhoto.entryId == null &&
                    (menuPhoto.latitude == null || menuPhoto.longitude == null ||
                        menuPhoto.locationEstimated)
                Row {
                    if (canPlace) {
                        TextButton(onClick = {
                            photoMenuId = null
                            viewModel.beginPlacement(id)
                        }) { Text("Ort setzen") }
                    }
                    TextButton(onClick = { photoMenuId = null }) { Text("Abbrechen") }
                }
            },
        )
    }

    waypointToDelete?.let { id ->
        PaperAlertDialog(
            onDismissRequest = { waypointToDelete = null },
            title = { Text("Routenpunkt") },
            text = { Text("Diesen selbst gesetzten Punkt von der Linie entfernen?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteWaypoint(id)
                    waypointToDelete = null
                }) { Text("Entfernen") }
            },
            dismissButton = {
                TextButton(onClick = { waypointToDelete = null }) { Text("Abbrechen") }
            },
        )
    }

    photoToDelete?.let { id ->
        PaperAlertDialog(
            onDismissRequest = { photoToDelete = null },
            title = { Text("Foto löschen?") },
            text = {
                Text(
                    "Das Foto wird von der Karte und aus seinem Eintrag entfernt. " +
                        "Der Eintrag selbst bleibt erhalten.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePhoto(id)
                    if (highlightedPhotoId == id) highlightedPhotoId = null
                    if (focusKey == photoKey(id)) focusKey = null
                    if (fullscreenKey == "photo-$id") fullscreenKey = null
                    stackPhotoIds = stackPhotoIds.filterNot { it == id }
                    photoToDelete = null
                }) { Text("Löschen") }
            },
            dismissButton = {
                TextButton(onClick = { photoToDelete = null }) { Text("Abbrechen") }
            },
        )
    }

    // Ein Polaroid aus dem Tagebuch öffnet sich über dem Tagebuch; schließt
    // man es, liegt das Tagebuch wieder offen da.
    LaunchedEffect(fullscreenKey) {
        if (fullscreenKey?.startsWith("photo-") != true) diaryUnderKey = null
    }
    val activeFullscreenKey = fullscreenKey
    val openKeys = listOfNotNull(
        diaryUnderKey?.takeIf { activeFullscreenKey?.startsWith("photo-") == true },
        activeFullscreenKey,
    )
    openKeys.forEach { elementKey ->
        key(elementKey) {
            FullscreenElement(
                elementKey = elementKey,
                viewModel = viewModel,
                stops = stops,
                photos = photos,
                entries = allEntries,
                photoBitmap = { id -> thumbnails[id] },
                onClose = {
                    val under = diaryUnderKey
                    if (elementKey.startsWith("photo-") && under != null) {
                        fullscreenKey = under
                        diaryUnderKey = null
                    } else {
                        diaryUnderKey = null
                        fullscreenKey = null
                    }
                },
                onOpenElement = { next ->
                    if (elementKey.startsWith("entry-") && next.startsWith("photo-")) {
                        diaryUnderKey = elementKey
                    }
                    fullscreenKey = next
                },
                onAddPhotos = { entryId ->
                    diaryUnderKey = null
                    fullscreenKey = null
                    photoTargetEntryId = entryId
                    startGalleryPick()
                },
                onAddEntry = { stopId -> openNewEntry(stopId) },
                onPlaceStop = { stopId ->
                    diaryUnderKey = null
                    fullscreenKey = null
                    viewModel.beginStopPlacement(stopId)
                },
                onAdoptPhotoLocation = { id -> viewModel.adoptPhotoLocation(id) },
                readOnly = readOnly,
                coverPhotoId = trip?.coverPhotoId,
                recap = recap,
                onPhotoAction = { id, action ->
                    when (action) {
                        PhotoAction.NEW_ENTRY -> scope.launch {
                            val entry = viewModel.createEntryFromPhoto(id)
                            diaryUnderKey = null
                            fullscreenKey = entry?.let { "entry-${it.id}" }
                        }
                        PhotoAction.PLACE -> {
                            // Detail schließen, dann lange auf die Karte drücken.
                            diaryUnderKey = null
                            fullscreenKey = null
                            // Jedes Foto hat seinen eigenen Ort – auch im tbe.
                            // Der Ort des Eintrags bleibt davon unberührt.
                            viewModel.beginPlacement(id)
                        }
                        PhotoAction.COVER -> {
                            viewModel.setCoverPhoto(id)
                            Toast.makeText(context, "Als Titelbild gesetzt.", Toast.LENGTH_SHORT).show()
                        }
                        PhotoAction.DETACH -> {
                            viewModel.assignElementToEntry("photo-$id", null)
                            Toast.makeText(
                                context,
                                "Foto aus dem Eintrag gelöst – es liegt jetzt lose in der Zeitleiste.",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        PhotoAction.DELETE -> {
                            val under = diaryUnderKey
                            fullscreenKey = under
                            diaryUnderKey = null
                            viewModel.deletePhoto(id)
                        }
                    }
                },
            )
        }
    }

    val shareTrip = trip
    if (shareDialogOpen && shareTrip != null && !readOnly) {
        ShareTripDialog(
            tripId = shareTrip.id,
            tripTitle = shareTrip.title,
            shareManager = shareManager,
            settingsStore = settingsStore,
            onDismiss = { shareDialogOpen = false },
        )
    }
    if (diaryExportOpen && shareTrip != null && !readOnly) {
        ExportDiaryDialog(
            trip = shareTrip,
            entries = allEntries,
            stops = stops,
            photos = photos,
            recap = recap,
            route = remember(routeLines, routeStations, hiddenLegs, transitLegs, allEntries, photos, recap) {
                val inner = routeStations.filterNot { it.isArrivalDeparture }
                val start = recap?.startDate
                if (inner.isEmpty()) {
                    null
                } else {
                    BookRoute(
                        stops = inner,
                        runs = visibleRuns(
                            routeStations,
                            legs.filter { it.key in hiddenLegs }.mapTo(mutableSetOf()) { it.storedKey },
                        ),
                        tracks = trackPaths.filter { !it.subtle || it.key in transitLegs },
                        cities = cityRoutes,
                        days = if (start == null) {
                            emptyList()
                        } else {
                            tripDays(
                                routeStations, stopTimes(stops, allEntries, photos),
                                start, recap?.endDate ?: start, transitLegs,
                            )
                        },
                    )
                }
            },
            weatherService = viewModel.weatherService.takeIf { viewModel.weatherEnabled.value },
            photoPath = viewModel::photoPath,
            onDismiss = { diaryExportOpen = false },
        )
    }
}

private fun focusStop(mapView: MapView, latitude: Double, longitude: Double) {
    // Kein Zoomsprung: die Karte behält ihren Maßstab und bewegt sich nur weich.
    mapView.controller.animateTo(
        GeoPoint(latitude, longitude),
        mapView.zoomLevelDouble,
        450L,
    )
}

/** Kleinster Zoom, bei dem die Weltkartenhöhe den Kartenbildschirm füllt. */
private fun fillZoom(mapView: MapView): Double {
    val heightPx = mapView.height.takeIf { it > 0 }?.toDouble() ?: 512.0
    return maxOf(1.0, log2(heightPx / 256.0))
}

/** Gesamtansicht: alle Orte aus [overviewPoints] mit Rand einpassen. */
private fun showWholeTrip(view: MapView, places: List<Pair<Double, Double>>) {
    val points = places.map { (latitude, longitude) -> GeoPoint(latitude, longitude) }
    val box = BoundingBox.fromGeoPoints(points)
    val latMargin = maxOf((box.latNorth - box.latSouth) * 0.15, 0.02)
    val lonMargin = maxOf((box.lonEast - box.lonWest) * 0.15, 0.02)
    val padded = BoundingBox(
        (box.latNorth + latMargin).coerceAtMost(85.0),
        (box.lonEast + lonMargin).coerceAtMost(180.0),
        (box.latSouth - latMargin).coerceAtLeast(-85.0),
        (box.lonWest - lonMargin).coerceAtLeast(-180.0),
    )
    view.zoomToBoundingBox(padded, true, 140)
}

/** Aktuelle Position weich in die Mitte bringen. */
private fun focusCurrentPosition(
    mapView: MapView,
    locationOverlay: MyLocationNewOverlay,
    zoom: Double,
) {
    val fix = locationOverlay.lastFix
    if (fix != null) {
        mapView.controller.animateTo(
            GeoPoint(fix.latitude, fix.longitude), zoom, 600L,
        )
    } else {
        locationOverlay.runOnFirstFix {
            mapView.post {
                locationOverlay.myLocation?.let { point ->
                    mapView.controller.animateTo(point, zoom, 600L)
                }
            }
        }
    }
}

/** Kurze Rückmeldung nach dem Import: wie viele Fotos, wie viele Orte geschätzt/fehlen. */
private fun looseImportMessage(result: LooseImportResult): String {
    val skipped = when (result.duplicates) {
        0 -> null
        1 -> "1 Foto war schon in der Reise und wurde übersprungen."
        else -> "${result.duplicates} Fotos waren schon in der Reise und wurden übersprungen."
    }
    val unreadable = when (result.failed) {
        0 -> null
        1 -> "1 Bild war nicht lesbar und fehlt."
        else -> "${result.failed} Bilder waren nicht lesbar und fehlen."
    }
    if (result.added == 0) {
        val reasons = listOfNotNull(skipped, unreadable.takeIf { skipped != null })
        return if (reasons.isEmpty()) {
            "Kein lesbares Bild gefunden."
        } else {
            "Keine neuen Fotos. " + reasons.joinToString(" ")
        }
    }
    val parts = mutableListOf(
        if (result.added == 1) "1 Foto in die Zeitleiste übernommen."
        else "${result.added} Fotos in die Zeitleiste übernommen.",
    )
    skipped?.let { parts += it }
    unreadable?.let { parts += it }
    if (result.estimated > 0) {
        parts += if (result.estimated == 1) "1 Ort aus der Reise geschätzt."
        else "${result.estimated} Orte aus der Reise geschätzt."
    }
    if (result.withoutPlace > 0) {
        parts += if (result.withoutPlace == 1) {
            "1 Foto ohne Ort: in der Zeitleiste auf die Karte ziehen."
        } else {
            "${result.withoutPlace} Fotos ohne Ort: in der Zeitleiste auf die Karte ziehen."
        }
    }
    return parts.joinToString(" ")
}

/** Rückfrage vor einem großen Import: was gefunden wurde und was passiert. */
private data class BulkConfirm(
    val title: String,
    val text: String,
    val uris: List<Uri>,
)
