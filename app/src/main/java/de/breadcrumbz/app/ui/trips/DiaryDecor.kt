package de.breadcrumbz.app.ui.trips

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.domain.model.PAGE_UNITS
import de.breadcrumbz.app.domain.model.PageColor
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.PageFont
import de.breadcrumbz.app.domain.model.PageItem
import de.breadcrumbz.app.domain.model.emojiStickerName
import de.breadcrumbz.app.domain.model.emojisIn
import de.breadcrumbz.app.ui.theme.FontChoice
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.PaperCard
import de.breadcrumbz.app.ui.theme.SealRed
import de.breadcrumbz.app.ui.theme.Sepia
import de.breadcrumbz.app.ui.theme.fontSetOf
import java.util.UUID
import kotlin.random.Random

/**
 * Gestalten einer Tagebuchseite. Jede Änderung wird sofort über [save]
 * gespeichert; „Rückgängig“ geht Schritt für Schritt zurück bis zum Stand
 * beim Öffnen.
 */
@Stable
internal class DecorSession(
    val entryId: String,
    initial: PageDecor,
    private val save: (PageDecor) -> Unit,
) {
    var active by mutableStateOf(true)
        private set
    var items by mutableStateOf(initial.items)
        private set
    var selectedId by mutableStateOf<String?>(null)
        private set

    /** Höhe der Buchseite in Seiteneinheiten, von der Seite selbst gemeldet. */
    var pageHeight = initial.pageHeight

    /** Text, der gerade im Dialog bearbeitet wird; leere id = neuer Text. */
    var editingText by mutableStateOf<PageItem?>(null)

    /** Ist die Eingabe für Emojis offen? */
    var addingEmoji by mutableStateOf(false)

    private val history = mutableStateListOf<List<PageItem>>()

    val selected: PageItem? get() = items.firstOrNull { it.id == selectedId }
    val canUndo: Boolean get() = history.isNotEmpty()

    fun resume() {
        active = true
    }

    fun finish() {
        selectedId = null
        editingText = null
        addingEmoji = false
        active = false
        persist()
    }

    fun select(id: String?) {
        selectedId = id
    }

    /** Vor einer Geste: Stand merken. Danach [transform], am Ende [persist]. */
    fun markUndo() {
        history.add(items)
        if (history.size > MAX_UNDO) history.removeAt(0)
    }

    fun transform(id: String, dx: Float = 0f, dy: Float = 0f, zoom: Float = 1f, turn: Float = 0f) {
        items = items.map { if (it.id == id) it.moved(dx, dy, zoom, turn) else it }
    }

    fun persist() = save(PageDecor(items, pageHeight))

    private fun edit(change: (List<PageItem>) -> List<PageItem>) {
        markUndo()
        items = change(items)
        persist()
    }

    fun undo() {
        items = history.removeLastOrNull() ?: return
        if (selected == null) selectedId = null
        persist()
    }

    fun addSticker(sticker: PageSticker) = add(PageItem(id = "", sticker = sticker.name, size = sticker.startSize))

    /** Klebt jedes Emoji als eigenen Sticker auf; „Rückgängig“ nimmt alle zusammen zurück. */
    fun addEmojis(emojis: List<String>) {
        addingEmoji = false
        if (emojis.isEmpty()) return
        val placed = emojis.mapIndexed { index, emoji ->
            val item = place(PageItem(id = "", sticker = emojiStickerName(emoji), size = EMOJI_SIZE), items.size)
            // Mehrere liegen in Reihen nebeneinander statt aufeinander.
            val row = index / EMOJIS_PER_ROW
            val inRow = minOf(emojis.size - row * EMOJIS_PER_ROW, EMOJIS_PER_ROW)
            if (emojis.size == 1) {
                item
            } else {
                item.copy(x = 0.5f + (index % EMOJIS_PER_ROW - (inRow - 1) / 2f) * 0.19f, y = 0.4f + row * 0.1f)
                    .moved() // bleibt auf der Seite, auch bei sehr vielen
            }
        }
        edit { it + placed }
        selectedId = placed.last().id
    }

    private fun add(item: PageItem) {
        val placed = place(item, items.size)
        edit { it + placed }
        selectedId = placed.id
    }

    /** Etwas versetzt und leicht schief, damit nichts genau übereinander klebt. */
    private fun place(item: PageItem, step: Int): PageItem =
        item.copy(
            id = UUID.randomUUID().toString(),
            x = 0.5f + (step % 5 - 2) * 0.07f,
            y = 0.45f + (step % 4 - 1.5f) * 0.06f,
            rotation = if (item.isText) 0f else Random.nextInt(-8, 9).toFloat(),
        )

    fun saveText(item: PageItem) {
        editingText = null
        when {
            item.text.isBlank() -> if (item.id.isNotEmpty()) delete(item.id)
            item.id.isEmpty() -> add(item)
            else -> edit { list -> list.map { if (it.id == item.id) item else it } }
        }
    }

    fun adjustSelected(zoom: Float = 1f, turn: Float = 0f) {
        val id = selectedId ?: return
        edit { list -> list.map { if (it.id == id) it.moved(zoom = zoom, turn = turn) else it } }
    }

    fun bringToFront() {
        val item = selected ?: return
        edit { list -> list.filterNot { it.id == item.id } + item }
    }

    fun deleteSelected() {
        selectedId?.let(::delete)
    }

    private fun delete(id: String) {
        edit { list -> list.filterNot { it.id == id } }
        if (selectedId == id) selectedId = null
    }

    private companion object {
        const val MAX_UNDO = 60
        const val EMOJI_SIZE = 120f
        const val EMOJIS_PER_ROW = 5
    }
}

/** Zeigt Sticker und Texte auf der Seite; Tippen geht hindurch. */
@Composable
internal fun PageDecorLayer(items: List<PageItem>, painter: PageDecorPainter, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    Canvas(modifier) {
        clipRect {
            drawIntoCanvas { painter.draw(it.nativeCanvas, items, size.width, size.height) }
        }
    }
}

/**
 * Fingerbedienung beim Gestalten: ein Finger verschiebt, zwei Finger vergrößern
 * und drehen, Tippen wählt aus. Fängt alle Berührungen der Seite ab, damit
 * dabei nicht geblättert wird.
 */
@Composable
internal fun PageDecorTouchLayer(
    session: DecorSession,
    painter: PageDecorPainter,
    modifier: Modifier = Modifier,
) {
    val current by rememberUpdatedState(session)
    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val s = size.width / PAGE_UNITS
                val hit = painter.hit(
                    items = current.items,
                    selectedId = current.selectedId,
                    x = down.position.x / s,
                    y = down.position.y / s,
                    pageHeight = size.height / s,
                )
                val wasSelected = hit != null && hit.id == current.selectedId
                if (hit != null) current.select(hit.id)
                // Zwei Finger wirken auf das ausgewählte Element, auch wenn sie
                // daneben liegen – kleine Sticker sind sonst kaum zu greifen.
                val targetId = hit?.id ?: current.selectedId
                var moving = false
                var multiTouch = false
                var travelled = Offset.Zero
                do {
                    val event = awaitPointerEvent()
                    val pan = event.calculatePan()
                    if (event.changes.count { it.pressed } > 1) multiTouch = true
                    travelled += pan
                    val mayMove = targetId != null && (hit != null || multiTouch)
                    if (!moving && mayMove && (multiTouch || travelled.getDistance() > viewConfiguration.touchSlop)) {
                        moving = true
                        current.markUndo()
                    }
                    if (moving && targetId != null) {
                        current.transform(
                            id = targetId,
                            dx = pan.x / size.width,
                            dy = pan.y / size.height,
                            zoom = event.calculateZoom(),
                            turn = event.calculateRotation(),
                        )
                    }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                when {
                    moving -> current.persist()
                    // Mit dem Finger über die leere Seite gewischt: nichts tun.
                    travelled.getDistance() > viewConfiguration.touchSlop -> Unit
                    hit == null -> current.select(null)
                    wasSelected && hit.isText -> current.editingText = hit
                }
            }
        },
    ) {
        val s = size.width / PAGE_UNITS
        session.pageHeight = size.height / s
        val item = session.selected ?: return@Canvas
        val (width, height) = painter.sizeOf(item)
        val center = Offset(item.x * size.width, item.y * size.height)
        val frame = Size((width + 14f) * s, (height + 14f) * s)
        val topLeft = Offset(center.x - frame.width / 2f, center.y - frame.height / 2f)
        rotate(item.rotation, center) {
            // Heller Unterzug, damit der Rahmen auch auf dunklen Fotos sichtbar ist.
            drawRoundRect(PaperCard, topLeft, frame, CornerRadius(8f * s), Stroke(4.dp.toPx()))
            drawRoundRect(
                color = SealRed,
                topLeft = topLeft,
                size = frame,
                cornerRadius = CornerRadius(8f * s),
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx())),
                ),
            )
        }
    }
}

/** Kasten unter dem Buch: Sticker-Auswahl oder Werkzeuge für das Ausgewählte. */
@Composable
internal fun PageDecorPanel(session: DecorSession, modifier: Modifier = Modifier) {
    Column(
        modifier
            .shadow(8.dp, RoundedCornerShape(16.dp))
            .background(PaperCard, RoundedCornerShape(16.dp))
            .border(2.dp, Ink, RoundedCornerShape(16.dp))
            // Tippen in den Kasten beendet das Gestalten nicht.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Seite gestalten",
                style = MaterialTheme.typography.titleLarge,
                color = Ink,
                modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            TextButton(enabled = session.canUndo, onClick = { session.undo() }) { Text("Rückgängig") }
            TextButton(onClick = { session.finish() }) { Text("Fertig") }
        }
        val selected = session.selected
        if (selected == null) {
            StickerPicker(session, Modifier.weight(1f))
        } else {
            SelectedTools(session, selected, Modifier.weight(1f))
        }
    }
    session.editingText?.let { PageTextDialog(it, session) }
    if (session.addingEmoji) PageEmojiDialog(session)
}

/**
 * Auswahl der Sticker. Es sind immer nur ganze Reihen zu sehen: Die Höhe wird
 * gleichmäßig auf sie verteilt, und das Scrollen rastet an einer Reihe ein.
 */
@Composable
private fun StickerPicker(session: DecorSession, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columns = (maxWidth / 58.dp).toInt().coerceAtLeast(1)
        val visibleRows = (maxHeight / 50.dp).toInt().coerceAtLeast(1)
        val rowHeight = maxHeight / visibleRows
        val cell = min(rowHeight - 2.dp, 56.dp)
        // Vor den Stickern stehen die Felder für Text und Emoji.
        val rows = remember(columns) { (listOf(TEXT_CELL, EMOJI_CELL) + pageStickers).chunked(columns) }
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(rows.size) { index ->
                Row(Modifier.fillMaxWidth().height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                    rows[index].forEach { entry ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            when (entry) {
                                TEXT_CELL -> AddCell("Aa", "Text", "Text hinzufügen", cell) {
                                    session.editingText = PageItem(id = "", size = 52f)
                                }
                                EMOJI_CELL -> AddCell("😀", "Emoji", "Emoji hinzufügen", cell) {
                                    session.addingEmoji = true
                                }
                                is PageSticker -> Image(
                                    painter = painterResource(entry.image),
                                    contentDescription = entry.label,
                                    modifier = Modifier
                                        .size(cell)
                                        .clickable(role = Role.Button) { session.addSticker(entry) }
                                        .padding(3.dp),
                                )
                            }
                        }
                    }
                    repeat(columns - rows[index].size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        // Schmaler Balken am Rand: zeigt, dass es weiter unten mehr gibt.
        if (rows.size > visibleRows) {
            Canvas(Modifier.align(Alignment.CenterEnd).width(3.dp).fillMaxHeight()) {
                val scrolled = listState.firstVisibleItemIndex +
                    listState.firstVisibleItemScrollOffset / rowHeight.toPx()
                val radius = CornerRadius(size.width / 2f)
                drawRoundRect(Sepia.copy(alpha = 0.2f), cornerRadius = radius)
                drawRoundRect(
                    color = Sepia,
                    topLeft = Offset(0f, size.height * scrolled / rows.size),
                    size = Size(size.width, size.height * visibleRows / rows.size),
                    cornerRadius = radius,
                )
            }
        }
    }
}

private const val TEXT_CELL = "text"
private const val EMOJI_CELL = "emoji"

/** Feld in der Auswahl, das eine Eingabe öffnet. */
@Composable
private fun AddCell(symbol: String, label: String, description: String, size: Dp, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .size(size)
            .border(1.5.dp, Sepia, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(symbol, fontFamily = pageFonts.title, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 25.sp, color = Ink)
        Text(label, style = MaterialTheme.typography.labelSmall, color = Sepia, maxLines = 1)
    }
}

@Composable
private fun SelectedTools(session: DecorSession, selected: PageItem, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Ein Finger verschiebt, zwei Finger vergrößern und drehen.",
            style = MaterialTheme.typography.bodySmall,
            color = Sepia,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tool("−", "Kleiner", Modifier.weight(1f)) { session.adjustSelected(zoom = 1 / 1.15f) }
            Tool("+", "Größer", Modifier.weight(1f)) { session.adjustSelected(zoom = 1.15f) }
            Tool("↺", "Nach links drehen", Modifier.weight(1f)) { session.adjustSelected(turn = -10f) }
            Tool("↻", "Nach rechts drehen", Modifier.weight(1f)) { session.adjustSelected(turn = 10f) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (selected.isText) {
                TextButton(onClick = { session.editingText = selected }) { Text("Ändern") }
            }
            TextButton(onClick = { session.bringToFront() }) { Text("Nach vorn") }
            TextButton(onClick = { session.deleteSelected() }) { Text("Löschen", color = SealRed) }
            TextButton(onClick = { session.select(null) }) { Text("Weitere") }
        }
    }
}

@Composable
private fun Tool(symbol: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(44.dp)
            .border(1.5.dp, Ink, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(symbol, fontSize = 22.sp, color = Ink)
    }
}

/** Freie Texte benutzen immer diese Schriften, egal welches Aussehen gilt. */
private val pageFonts = fontSetOf(FontChoice.HANDSCHRIFT)

private val PageFont.family: FontFamily
    get() = when (this) {
        PageFont.HAND -> pageFonts.title
        PageFont.SCRIPT -> pageFonts.diaryTitle
        PageFont.PLAIN -> pageFonts.body
    }

private val PageFont.label: String
    get() = when (this) {
        PageFont.HAND -> "Handschrift"
        PageFont.SCRIPT -> "Schwung"
        PageFont.PLAIN -> "Klar"
    }

/** Text schreiben, Schrift und Farbe wählen. */
@Composable
private fun PageTextDialog(initial: PageItem, session: DecorSession) {
    var draft by remember(initial.id) { mutableStateOf(initial) }
    PaperAlertDialog(
        onDismissRequest = { session.editingText = null },
        title = { Text(if (initial.id.isEmpty()) "Text aufkleben" else "Text ändern") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { draft = draft.copy(text = it.take(400)) },
                    label = { Text("Dein Text") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = draft.font.family,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageFont.entries.forEach { font ->
                        val chosen = draft.font == font
                        Box(
                            Modifier
                                .weight(1f)
                                .height(44.dp)
                                .border(
                                    if (chosen) 2.5.dp else 1.dp,
                                    if (chosen) SealRed else Sepia,
                                    RoundedCornerShape(10.dp),
                                )
                                .clickable(role = Role.RadioButton) { draft = draft.copy(font = font) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(font.label, fontFamily = font.family, fontSize = 17.sp, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageColor.entries.forEach { color ->
                        val chosen = draft.color == color
                        Box(
                            Modifier
                                .size(38.dp)
                                .border(
                                    if (chosen) 3.dp else 1.dp,
                                    if (chosen) SealRed else Sepia,
                                    CircleShape,
                                )
                                .padding(6.dp)
                                .background(Color(color.argb), CircleShape)
                                .clickable(role = Role.RadioButton) { draft = draft.copy(color = color) }
                                .semantics { contentDescription = color.label },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = draft.text.isNotBlank(),
                onClick = { session.saveText(draft.copy(text = draft.text.trim())) },
            ) { Text(if (initial.id.isEmpty()) "Aufkleben" else "Übernehmen") }
        },
        dismissButton = {
            TextButton(onClick = { session.editingText = null }) { Text("Abbrechen") }
        },
    )
}

/** Emojis über die normale Tastatur eingeben; jedes wird ein eigener Sticker. */
@Composable
private fun PageEmojiDialog(session: DecorSession) {
    var input by remember { mutableStateOf("") }
    val emojis = remember(input) { emojisIn(input) }
    val usable = remember(emojis) { emojis.filter(::canDrawEmoji) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    PaperAlertDialog(
        onDismissRequest = { session.addingEmoji = false },
        title = { Text("Emoji aufkleben") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Öffne auf deiner Tastatur die Emojis (Smiley-Taste) und tippe eines oder mehrere an.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(200) },
                    label = { Text("Deine Emojis") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 30.sp, lineHeight = 38.sp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp).focusRequester(focus),
                )
                val hint = when {
                    usable.size < emojis.size -> "Dein Handy kann nicht alle davon zeichnen. Diese werden weggelassen."
                    input.isNotBlank() && emojis.isEmpty() ->
                        "Das ist kein Emoji. Für Buchstaben gibt es das Feld „Text“."
                    else -> null
                }
                if (hint != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = SealRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = usable.isNotEmpty(),
                onClick = { session.addEmojis(usable) },
            ) { Text("Aufkleben") }
        },
        dismissButton = {
            TextButton(onClick = { session.addingEmoji = false }) { Text("Abbrechen") }
        },
    )
}

/** Legt die Sticker-Ebene samt Bedienung über eine Seite. */
@Composable
internal fun PageDecorOverlay(
    pageDecor: String,
    session: DecorSession?,
    painter: PageDecorPainter,
) {
    // Während und nach dem Gestalten gilt der Stand auf dem Bildschirm; er ist
    // immer mindestens so neu wie der in der Datenbank.
    val stored = remember(pageDecor) { PageDecor.decode(pageDecor).items }
    PageDecorLayer(session?.items ?: stored, painter, Modifier.fillMaxSize())
    if (session?.active == true) PageDecorTouchLayer(session, painter, Modifier.fillMaxSize())
}
