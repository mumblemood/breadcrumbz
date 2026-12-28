package de.breadcrumbz.app.ui.world

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import de.breadcrumbz.app.R
import de.breadcrumbz.app.domain.util.Country
import de.breadcrumbz.app.domain.util.WorldProjection
import de.breadcrumbz.app.domain.util.visitedCountries
import de.breadcrumbz.app.state.TripOverview
import de.breadcrumbz.app.ui.theme.Copper
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.InkIconTint
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.RiverLight
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.Sepia
import de.breadcrumbz.app.ui.trips.kilometerText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ab so vielen Pixeln je Welt-Einheit lohnen sich die feinen Umrisse. */
private const val FINE_FROM_ZOOM = 14f

private val wholeWorld = Rect(0f, 0f, WORLD, WORLD)

/**
 * Weltkarte aller eigenen Reisen: besuchte Länder eingefärbt, alle Routen als
 * Linie. Die Umrisse stecken in der App, es wird nichts aus dem Internet geladen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorldMapScreen(
    overviews: List<TripOverview>,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val shapes by produceState<WorldShapes?>(initialValue = null) {
        value = withContext(Dispatchers.Default) { WorldShapes.load(context) }
    }
    // Empfangene Reisen sind die Reisen von jemand anderem.
    val own = remember(overviews) { overviews.filterNot { it.trip.isReceived } }
    val travels by produceState<Travels?>(initialValue = null, own, shapes) {
        val finder = shapes?.finder ?: return@produceState
        value = withContext(Dispatchers.Default) {
            Travels(
                routes = own.flatMap { it.routeRuns }.map { run ->
                    RouteShape(run.map { it.latitude to it.longitude })
                },
                countries = visitedCountries(own.map { it.trip.title to it.visitedPlaces }, finder),
                trips = own.size,
                kilometers = own.sumOf { it.distanceKm },
            )
        }
    }

    val camera = remember { WorldCamera() }
    var sized by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Country?>(null) }
    var flight by remember { mutableStateOf<Job?>(null) }
    var placed by remember { mutableStateOf(false) }

    fun travelArea(): Rect = travels?.routes?.map { it.bounds }?.reduceOrNull { a, b ->
        Rect(minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom))
    } ?: wholeWorld

    fun fly(area: Rect) {
        flight?.cancel()
        flight = scope.launch { camera.flyTo(area) }
    }

    // Einmal am Anfang auf die eigenen Reisen einpassen.
    LaunchedEffect(sized, travels) {
        if (sized && travels != null && !placed) {
            camera.show(travelArea())
            placed = travels?.routes?.isNotEmpty() == true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Weltkarte") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Zurück",
                            tint = Ink,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { fly(wholeWorld) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_globe),
                            contentDescription = "Ganze Welt zeigen",
                        )
                    }
                    IconButton(onClick = { fly(travelArea()) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_fit_all),
                            contentDescription = "Alle Reisen zeigen",
                            tint = InkIconTint,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .background(RiverLight)
                    .onSizeChanged {
                        camera.resize(it.toSize())
                        sized = it.width > 0 && it.height > 0
                    },
            ) {
                val currentShapes = shapes
                val currentTravels = travels
                if (currentShapes == null || currentTravels == null) {
                    Text(
                        "Weltkarte wird geladen …",
                        color = Ink,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    WorldCanvas(
                        shapes = currentShapes,
                        travels = currentTravels,
                        camera = camera,
                        selectedCode = selected?.code,
                        onTouch = { flight?.cancel() },
                        onTap = { selected = it },
                        onDoubleTap = { focus ->
                            flight?.cancel()
                            flight = scope.launch { camera.zoomIn(focus) }
                        },
                    )
                    selected?.let { country ->
                        CountryLabel(
                            country = country,
                            trips = currentTravels.byCode[country.code]?.tripTitles.orEmpty(),
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }
                }
            }
            travels?.let { current ->
                TravelPanel(
                    travels = current,
                    onCountry = { country ->
                        selected = country
                        shapes?.mainAreas?.get(country.code)?.let { fly(it.bounds) }
                    },
                )
            }
        }
    }
}

@Composable
private fun WorldCanvas(
    shapes: WorldShapes,
    travels: Travels,
    camera: WorldCamera,
    selectedCode: String?,
    onTouch: () -> Unit,
    onTap: (Country?) -> Unit,
    onDoubleTap: (Offset) -> Unit,
) {
    val tap by rememberUpdatedState(onTap)
    val doubleTap by rememberUpdatedState(onDoubleTap)
    val touch by rememberUpdatedState(onTouch)
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(camera) {
                detectTransformGestures { focus, pan, factor, _ ->
                    touch()
                    camera.drag(focus, pan, factor)
                }
            }
            .pointerInput(camera, shapes) {
                detectTapGestures(
                    onDoubleTap = { doubleTap(it) },
                    onTap = { position ->
                        val point = camera.toWorld(position)
                        tap(
                            shapes.finder.find(
                                latitude = WorldProjection.latitude((point.y / WORLD).toDouble()),
                                longitude = WorldProjection.longitude((point.x / WORLD).toDouble()),
                                // Winzige Inseln trifft man auch knapp daneben.
                                nearMeters = 16.dp.toPx() / camera.zoom * METERS_PER_UNIT,
                            ),
                        )
                    },
                )
            },
    ) {
        drawWorld(shapes, travels, camera, selectedCode)
    }
}

/** Erdumfang geteilt durch [WORLD]. */
private const val METERS_PER_UNIT = 40_030_000.0 / WORLD

private fun DrawScope.drawWorld(
    shapes: WorldShapes,
    travels: Travels,
    camera: WorldCamera,
    selectedCode: String?,
) {
    val zoom = camera.zoom
    if (zoom <= 0f) return
    val center = camera.center
    val half = Offset(size.width / 2, size.height / 2)
    val visible = Rect(center - half / zoom, center + half / zoom)
    val line = 1.dp.toPx() / zoom
    fun onScreen(point: Offset) = (point - center) * zoom + half

    withTransform({
        translate(half.x - center.x * zoom, half.y - center.y * zoom)
        scale(zoom, zoom, pivot = Offset.Zero)
    }) {
        val areas = if (zoom >= FINE_FROM_ZOOM) shapes.fine else shapes.coarse
        val shown = areas.filter {
            // Inselchen unter einem Pixel kosten nur Zeit.
            it.bounds.overlaps(visible) && maxOf(it.bounds.width, it.bounds.height) * zoom > 1f
        }
        val border = Stroke(width = line * 0.7f, join = StrokeJoin.Round)
        shown.forEach { area ->
            drawPath(area.path, PaperCard)
            if (area.code in travels.byCode) drawPath(area.path, Copper.copy(alpha = 0.6f))
            drawPath(area.path, Sepia.copy(alpha = 0.6f), style = border)
        }
        val highlight = Stroke(width = line * 2.2f, join = StrokeJoin.Round)
        shown.forEach { area ->
            if (area.code == selectedCode) drawPath(area.path, SealRed, style = highlight)
        }
    }

    // Kleine Länder wie Malta oder Monaco wären sonst nicht zu sehen.
    travels.countries.forEach { (country, _) ->
        val area = shapes.mainAreas[country.code] ?: return@forEach
        if (maxOf(area.bounds.width, area.bounds.height) * zoom < 8.dp.toPx() &&
            visible.overlaps(area.bounds)
        ) {
            val dot = onScreen(area.bounds.center)
            drawCircle(Copper, radius = 4.dp.toPx(), center = dot)
            drawCircle(Sepia, radius = 4.dp.toPx(), center = dot, style = Stroke(1.dp.toPx()))
        }
    }

    travels.routes.forEach { route ->
        // Eine Linie über die Datumsgrenze ist auf beiden Seiten der Karte zu sehen.
        listOf(-WORLD, 0f, WORLD).forEach { shift ->
            val bounds = route.bounds.translate(shift, 0f)
            if (!bounds.inflate(line).overlaps(visible)) return@forEach
            if (maxOf(bounds.width, bounds.height) * zoom < 10.dp.toPx()) {
                // Aus der Ferne ist eine kurze Reise nur ein Punkt.
                val dot = onScreen(bounds.center)
                drawCircle(Color.White, radius = 4.dp.toPx(), center = dot)
                drawCircle(SealRed, radius = 3.dp.toPx(), center = dot)
            } else {
                withTransform({
                    translate(half.x - (center.x - shift) * zoom, half.y - center.y * zoom)
                    scale(zoom, zoom, pivot = Offset.Zero)
                }) {
                    val path = route.path(zoom, gap = 7.dp.toPx())
                    drawPath(path, Color.White, style = routeStroke(line * 4f))
                    drawPath(path, Color(0xFF111111), style = routeStroke(line * 1.8f))
                }
            }
        }
    }
}

private fun routeStroke(width: Float) =
    Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** Zettel über der Karte: angetipptes Land und die Reisen dorthin. */
@Composable
private fun CountryLabel(country: Country, trips: List<String>, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .padding(12.dp)
            .background(PaperCard, RoundedCornerShape(12.dp))
            .border(2.dp, Ink, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(country.name, color = Ink, style = MaterialTheme.typography.titleLarge)
        Text(
            text = if (trips.isEmpty()) "Noch keine Reise dorthin" else trips.joinToString(", "),
            color = Sepia,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            maxLines = 3,
        )
    }
}

/** Unter der Karte: Zahlen und die Liste der besuchten Länder. */
@Composable
private fun TravelPanel(travels: Travels, onCountry: (Country) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PaperCard)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (travels.countries.isEmpty()) {
            Text(
                "Noch keine Orte. Sobald eine Reise Pins oder Fotos mit Ort hat, " +
                    "färbt sich hier das Land ein.",
                color = Ink,
            )
            return@Column
        }
        val countries = travels.countries.size
        Text(
            text = listOf(
                if (countries == 1) "1 Land" else "$countries Länder",
                if (travels.trips == 1) "1 Reise" else "${travels.trips} Reisen",
                kilometerText(travels.kilometers),
            ).joinToString(" · "),
            color = Ink,
            style = MaterialTheme.typography.titleLarge,
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 190.dp)) {
            items(travels.countries, key = { it.country.code }) { visited ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Auf der Karte zeigen") { onCountry(visited.country) }
                        .padding(vertical = 7.dp),
                ) {
                    Text(visited.country.name, color = Ink, fontWeight = FontWeight.Bold)
                    Text(
                        visited.tripTitles.joinToString(", "),
                        color = Sepia,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
