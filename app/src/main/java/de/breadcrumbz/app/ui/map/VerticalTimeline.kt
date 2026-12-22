package de.breadcrumbz.app.ui.map

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.R
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.util.TimelineRow
import de.breadcrumbz.app.domain.util.pairRows
import de.breadcrumbz.app.ui.theme.BodyFont
import de.breadcrumbz.app.ui.theme.Copper
import de.breadcrumbz.app.ui.theme.HandFont
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.Parchment
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.Sepia
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val LineX = 24.dp
private val ContentStart = 50.dp
private val MaxPhotoHeight = 320.dp
/** Mehr Bilder zeigt erst der geöffnete Eintrag. */
private const val MAX_ENTRY_PHOTOS = 6

private val RowTitle = TextStyle(
    fontFamily = HandFont,
    fontWeight = FontWeight.Bold,
    fontSize = 23.sp,
    lineHeight = 25.sp,
)
private val RowSmall = TextStyle(fontFamily = BodyFont, fontSize = 12.sp, lineHeight = 15.sp)

/**
 * Zeitleiste als Liste von oben nach unten: gleiche Reihenfolge, gleiche Tage
 * und gleiche Klickziele wie in der waagerechten zl, aber mit mehr Platz für
 * Text und Bilder.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VerticalTimeline(
    rows: List<TimelineRow>,
    listState: LazyListState,
    photosByEntry: Map<String, List<String>>,
    entryBodies: Map<String, String>,
    /** Titel der Pins, für die Ortszeile eines Eintrags. */
    stopTitles: Map<String, String>,
    /** Schon geladenes kleines Bild; sofort da, während das scharfe lädt. */
    photoBitmap: (String) -> ImageBitmap?,
    photoPath: (String) -> String?,
    onItemClick: (TimelineItem) -> Unit,
    onPhotoClick: (String) -> Unit,
    onPhotoLongPress: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(MaterialTheme.colorScheme.surface)) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            rows.forEach { row ->
                when (row) {
                    is TimelineRow.Day -> stickyHeader(key = row.key, contentType = "day") {
                        DayHeader(row)
                    }
                    is TimelineRow.Element -> item(key = row.key, contentType = row.item.kind) {
                        ElementRow(row.item) {
                            when (row.item.kind) {
                                TimelineKind.STOP -> StopContent(row.item, onItemClick)
                                TimelineKind.ENTRY -> EntryCard(
                                    item = row.item,
                                    body = row.item.entryId?.let { entryBodies[it] }.orEmpty(),
                                    place = row.item.stopId?.let { stopTitles[it] }.orEmpty(),
                                    photoIds = row.item.entryId
                                        ?.let { photosByEntry[it] }.orEmpty(),
                                    photoBitmap = photoBitmap,
                                    photoPath = photoPath,
                                    onItemClick = onItemClick,
                                    onPhotoClick = onPhotoClick,
                                )
                                TimelineKind.PHOTO -> row.item.photoId?.let { id ->
                                    LoosePhoto(
                                        item = row.item,
                                        photoId = id,
                                        photoBitmap = photoBitmap,
                                        photoPath = photoPath,
                                        onClick = { onPhotoClick(id) },
                                        onLongClick = { onPhotoLongPress(id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (rows.isEmpty()) {
            Text(
                text = "Diese Reise hat noch keine Einträge.",
                color = Sepia,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            )
        }
    }
}

private fun formatTime(time: Long): String =
    SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(time)) + " Uhr"

/** Bleibt beim Scrollen oben stehen, bis der nächste Tag kommt. */
@Composable
private fun DayHeader(day: TimelineRow.Day) {
    val shape = RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(shape)
                .background(Parchment)
                .border(1.dp, Ink.copy(alpha = 0.45f), shape)
                .padding(start = 14.dp, end = 16.dp, top = 3.dp, bottom = 3.dp),
        ) {
            Text(text = "Tag ${day.number}", color = Ink, style = RowTitle, maxLines = 1)
            Spacer(Modifier.width(12.dp))
            Text(
                text = SimpleDateFormat("EEEE, d. MMMM yyyy", Locale.GERMANY)
                    .format(Date(day.time)),
                color = Sepia,
                style = RowSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Reiselinie links, darauf Pin (Eintrag, Pin) oder Punkt (Foto), rechts der Inhalt. */
@Composable
private fun ElementRow(item: TimelineItem, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = LineX.toPx()
                val from = Offset(x, 0f)
                val to = Offset(x, size.height)
                drawLine(
                    Color(RouteStyling.UNDER_COLOR), from, to,
                    strokeWidth = RouteStyling.UNDER_WIDTH,
                )
                drawLine(
                    Color(RouteStyling.LINE_COLOR), from, to,
                    strokeWidth = RouteStyling.LINE_WIDTH,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(RouteStyling.DASH_DP.dp.toPx(), RouteStyling.GAP_DP.dp.toPx()),
                    ),
                )
            },
    ) {
        if (item.kind == TimelineKind.PHOTO) {
            Box(
                modifier = Modifier
                    .offset(x = LineX - 7.dp, y = 16.dp)
                    .size(14.dp)
                    .background(PaperCard, CircleShape)
                    .border(2.dp, Ink, CircleShape),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_stop_marker),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.offset(x = LineX - 17.dp, y = 6.dp).size(34.dp),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = ContentStart, end = 14.dp, top = 7.dp, bottom = 9.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun StopContent(item: TimelineItem, onItemClick: (TimelineItem) -> Unit) {
    Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clickable { onItemClick(item) },
    ) {
        Text(
            text = item.title.ifBlank { "Pin" },
            color = Ink,
            style = RowTitle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(text = formatTime(item.time), color = Sepia, style = RowSmall)
    }
}

@Composable
private fun EntryCard(
    item: TimelineItem,
    body: String,
    place: String,
    photoIds: List<String>,
    photoBitmap: (String) -> ImageBitmap?,
    photoPath: (String) -> String?,
    onItemClick: (TimelineItem) -> Unit,
    onPhotoClick: (String) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PaperCard)
            .border(1.dp, Ink.copy(alpha = 0.45f), shape)
            .clickable { onItemClick(item) }
            .padding(10.dp),
    ) {
        Text(
            text = listOf(formatTime(item.time), place).filter { it.isNotBlank() }
                .joinToString(" · "),
            color = Sepia,
            style = RowSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.title.isNotBlank()) {
            Text(text = item.title, color = Ink, style = RowTitle)
        }
        if (body.isNotBlank()) {
            Text(
                text = body,
                color = Ink,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 10,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val shown = photoIds.take(MAX_ENTRY_PHOTOS)
        val hidden = photoIds.size - shown.size
        if (shown.size == 1) {
            val aspect = aspectOf(photoBitmap(shown.first()))
            BoxWithConstraints(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                PhotoTile(
                    photoId = shown.first(),
                    maxSide = 1280,
                    photoBitmap = photoBitmap,
                    photoPath = photoPath,
                    onClick = { onPhotoClick(shown.first()) },
                    modifier = Modifier
                        .width(minOf(maxWidth, MaxPhotoHeight * aspect))
                        .aspectRatio(aspect),
                )
            }
        } else {
            pairRows(shown).forEach { photoRow ->
                // Breite im Verhältnis des Bildformats: so sind alle Bilder
                // einer Reihe gleich hoch und keins wird beschnitten.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    photoRow.forEach { id ->
                        val aspect = aspectOf(photoBitmap(id))
                        val more = if (id == shown.last()) hidden else 0
                        PhotoTile(
                            photoId = id,
                            maxSide = 800,
                            photoBitmap = photoBitmap,
                            photoPath = photoPath,
                            // „+3“ öffnet den Eintrag mit allen Bildern.
                            onClick = { if (more > 0) onItemClick(item) else onPhotoClick(id) },
                            more = more,
                            modifier = Modifier.weight(aspect).aspectRatio(aspect),
                        )
                    }
                }
            }
        }
    }
}

private fun aspectOf(bitmap: ImageBitmap?): Float =
    if (bitmap != null) {
        PolaroidFormat.aspect(bitmap.width, bitmap.height)
    } else {
        PolaroidFormat.DEFAULT_ASPECT
    }

@Composable
private fun PhotoTile(
    photoId: String,
    maxSide: Int,
    photoBitmap: (String) -> ImageBitmap?,
    photoPath: (String) -> String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    more: Int = 0,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(Parchment)
            .border(1.dp, Ink.copy(alpha = 0.3f), shape)
            .clickable(onClick = onClick),
    ) {
        SharpPhoto(photoId, maxSide, photoBitmap, photoPath)
        if (more > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().background(Ink.copy(alpha = 0.55f)),
            ) {
                Text(text = "+$more", color = PaperCard, style = RowTitle)
            }
        }
    }
}

/** Zeigt sofort das kleine Bild und tauscht es gegen ein scharfes aus. */
@Composable
private fun SharpPhoto(
    photoId: String,
    maxSide: Int,
    photoBitmap: (String) -> ImageBitmap?,
    photoPath: (String) -> String?,
) {
    val path = photoPath(photoId)
    val sharp by produceState<ImageBitmap?>(initialValue = null, path, maxSide) {
        value = path?.let {
            withContext(Dispatchers.IO) {
                PhotoImporter.decode(it, maxSide = maxSide)?.asImageBitmap()
            }
        }
    }
    (sharp ?: photoBitmap(photoId))?.let { bitmap ->
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Foto ohne Eintrag als Polaroid, im selben Format wie überall in der App. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LoosePhoto(
    item: TimelineItem,
    photoId: String,
    photoBitmap: (String) -> ImageBitmap?,
    photoPath: (String) -> String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val aspect = aspectOf(photoBitmap(photoId))
    val sideways = aspect < 1f
    val captionSize = 28.dp
    val border = 6.dp
    val shape = RoundedCornerShape(4.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = formatTime(item.time) + if (item.hasLocation) "" else " · Ort fehlt",
            color = if (item.hasLocation) Sepia else SealRed,
            style = RowSmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val room = maxWidth - border - if (sideways) captionSize else border
            val imageWidth = minOf(room, MaxPhotoHeight * aspect)
            PolaroidCard(
                sideways = sideways,
                captionSize = captionSize,
                border = border,
                modifier = Modifier
                    // Leicht schief wie eingeklebt, bei jedem Foto gleich.
                    .rotate(if (photoId.hashCode() % 2 == 0) -1.2f else 1.2f)
                    .clip(shape)
                    .background(PaperCard)
                    .border(1.dp, Copper.copy(alpha = 0.4f), shape)
                    .combinedClickable(onClick = onClick, onLongClick = onLongClick),
                image = {
                    Box(
                        modifier = Modifier
                            .width(imageWidth)
                            .height(imageWidth / aspect)
                            .background(Parchment),
                    ) {
                        SharpPhoto(photoId, 1280, photoBitmap, photoPath)
                    }
                },
                caption = {
                    if (item.title.isNotBlank()) {
                        Text(
                            text = item.title,
                            color = Ink,
                            style = RowTitle.copy(fontSize = 18.sp, lineHeight = 20.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
            )
        }
    }
}
