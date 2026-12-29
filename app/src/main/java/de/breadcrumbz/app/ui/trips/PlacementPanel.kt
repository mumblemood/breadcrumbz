package de.breadcrumbz.app.ui.trips

import de.breadcrumbz.app.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.data.place.PlaceHit
import de.breadcrumbz.app.ui.theme.FieldPaper
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.NotePaper
import de.breadcrumbz.app.domain.util.CoordinateParser
import kotlinx.coroutines.launch

private val PanelPaper: Color get() = NotePaper
private val PanelInk: Color get() = Ink
private val NeedleRed = Color(0xFF9E2B25)

/** Höhe der Nadel. Ihre Spitze liegt genau am unteren Rand. */
val NeedleHeight = 46.dp

/**
 * Feste Pinnadel für den Ort-Modus. Mit
 * `Modifier.align(Alignment.Center).offset(y = -NeedleHeight / 2)` sitzt
 * die Spitze genau in der Kartenmitte; verschoben wird die Karte darunter.
 */
@Composable
fun CenterNeedle(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(width = 24.dp, height = NeedleHeight)) {
        val tip = Offset(size.width / 2f, size.height)
        val headCenter = Offset(size.width / 2f, size.width / 2f)
        // Schatten der Spitze, damit man die genaue Stelle sieht.
        drawCircle(Color(0x55000000), radius = 3.dp.toPx(), center = tip)
        drawLine(
            color = PanelInk,
            start = headCenter,
            end = tip,
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(PanelInk, radius = size.width / 2f, center = headCenter)
        drawCircle(NeedleRed, radius = size.width / 2f - 2.dp.toPx(), center = headCenter)
        drawCircle(
            Color(0x88FFFFFF),
            radius = size.width / 7f,
            center = headCenter - Offset(size.width / 8f, size.width / 8f),
        )
    }
}

/**
 * Suchfeld ganz oben auf der Vollbild-Karte im Ort-Modus: Adresse oder
 * Koordinaten. „Hier setzen“ liegt unten (siehe [PlacementConfirmBar]).
 */
@Composable
fun PlacementSearchBar(
    onSearch: suspend (String) -> List<PlaceHit>,
    onGoTo: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PlaceHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    fun runSearch() {
        val text = query.trim()
        if (text.isEmpty()) return
        focus.clearFocus()
        note = null
        val coordinates = CoordinateParser.parse(text)
        if (coordinates != null) {
            results = emptyList()
            onGoTo(coordinates.first, coordinates.second)
            return
        }
        searching = true
        scope.launch {
            val hits = runCatching { onSearch(text) }.getOrDefault(emptyList())
            searching = false
            results = hits
            when {
                hits.isEmpty() -> note = "Nichts gefunden (oder kein Internet)."
                hits.size == 1 -> {
                    onGoTo(hits[0].latitude, hits[0].longitude)
                    results = emptyList()
                }
            }
        }
    }

    Column(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .padding(8.dp)
            .background(PanelPaper, RoundedCornerShape(12.dp))
            .border(2.dp, PanelInk, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = PanelInk),
                cursorBrush = SolidColor(PanelInk),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                modifier = Modifier
                    .weight(1f)
                    .background(FieldPaper, RoundedCornerShape(8.dp))
                    .border(1.dp, PanelInk.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) {
                        Text(
                            "Adresse oder Koordinaten suchen",
                            color = PanelInk.copy(alpha = 0.45f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                },
            )
            Spacer(Modifier.width(6.dp))
            if (searching) {
                CircularProgressIndicator(
                    color = PanelInk,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(22.dp),
                )
            } else {
                IconButton(onClick = { runSearch() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_menu_search),
                        contentDescription = "Suchen",
                        tint = PanelInk,
                    )
                }
            }
        }
        note?.let {
            Text(it, color = PanelInk, style = MaterialTheme.typography.bodySmall)
        }
        if (results.size > 1) {
            Column(
                modifier = Modifier
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                results.forEach { hit ->
                    Text(
                        hit.name,
                        color = PanelInk,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onGoTo(hit.latitude, hit.longitude)
                                results = emptyList()
                            }
                            .padding(vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/** Unterer Rand im Ort-Modus: großer Knopf „Hier setzen“, daneben „Abbrechen“. */
@Composable
fun PlacementConfirmBar(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    Column(
        modifier = modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) {
            Text(
                title,
                color = PanelInk,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier
                    .background(PanelPaper, RoundedCornerShape(12.dp))
                    .border(1.dp, PanelInk, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Abbrechen",
                color = PanelInk,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier
                    .background(PanelPaper, RoundedCornerShape(24.dp))
                    .border(2.dp, PanelInk, RoundedCornerShape(24.dp))
                    .clickable(onClick = onCancel)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            )
            Text(
                "Hier setzen",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .background(NeedleRed, RoundedCornerShape(24.dp))
                    .border(2.dp, PanelInk, RoundedCornerShape(24.dp))
                    .clickable(onClick = onConfirm)
                    .padding(vertical = 14.dp),
            )
        }
    }
}
