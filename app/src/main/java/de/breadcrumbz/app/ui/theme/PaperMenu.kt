package de.breadcrumbz.app.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Schließt das Menü und führt danach die gewählte Funktion aus. */
class PaperSheetScope(val pick: (() -> Unit) -> Unit)

/**
 * Jedes Menü der App: ein Papierbogen, der von unten hereinfährt. Inhalt sind
 * [PaperMenuSection] mit [PaperMenuItem] und [PaperMenuSwitch].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaperSheet(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    content: @Composable PaperSheetScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutines = rememberCoroutineScope()
    var picked by remember { mutableStateOf(false) }
    val sheetScope = PaperSheetScope { action ->
        // Zweimal schnell getippt: nur einmal ausführen.
        if (!picked) {
            picked = true
            coroutines.launch { state.hide() }.invokeOnCompletion {
                onDismiss()
                action()
            }
        }
    }
    val corner = 22.dp.themedCorner
    val shape = RoundedCornerShape(topStart = corner, topEnd = corner)
    val theme = ActiveLook.current.theme

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        contentColor = Ink,
        tonalElevation = 0.dp,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.9f).dp),
        ) {
            Column(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(PaperCard)
                    // Rahmen ohne Unterkante; außen schneidet clip die halbe Linie ab.
                    .drawWithContent {
                        drawContent()
                        val line = 4.dp.themedLine.toPx()
                        drawRoundRect(
                            color = Ink,
                            size = Size(size.width, size.height + corner.toPx() + line),
                            cornerRadius = CornerRadius(corner.toPx()),
                            style = Stroke(line),
                        )
                    }
                    .padding(horizontal = 16.dp),
            ) {
                Column(
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 20.dp, bottom = 10.dp),
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (subtitle != null) {
                        Text(subtitle, color = Sepia, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    sheetScope.content()
                }
            }
            // Klebeband wie an den Notizzetteln; ohne Klebeband ein kleiner Griff.
            Box(
                modifier = if (theme.tape) {
                    Modifier
                        .align(Alignment.TopCenter)
                        .rotate(-2f)
                        .size(width = 76.dp, height = 20.dp)
                        .background(Tape)
                } else {
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = 17.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .background(ParchmentEdge, RoundedCornerShape(2.dp))
                },
            )
        }
    }
}

/** Zusammengehörige Menüpunkte auf einem Feld, mit kleiner Überschrift. */
@Composable
fun PaperMenuSection(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp.themedCorner)
    Column {
        if (title != null) {
            Text(
                title,
                color = Sepia,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .padding(start = 6.dp, bottom = 4.dp)
                    .semantics { heading() },
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Paper)
                .border(1.dp, ParchmentEdge, shape)
                .padding(vertical = 2.dp),
            content = content,
        )
    }
}

/**
 * Ein Menüpunkt: Symbol, Name, darunter bei Bedarf eine kurze Erklärung und
 * rechts der aktuelle Wert.
 */
@Composable
fun PaperMenuItem(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    value: String? = null,
    enabled: Boolean = true,
) {
    MenuRow(
        icon = icon,
        label = label,
        hint = hint,
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        if (value != null) {
            Text(
                value,
                color = Sepia,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 130.dp),
            )
        }
    }
}

/** Menüpunkt mit Schalter; die ganze Zeile lässt sich antippen. */
@Composable
fun PaperMenuSwitch(
    @DrawableRes icon: Int,
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    hint: String? = null,
) {
    MenuRow(
        icon = icon,
        label = label,
        hint = hint,
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Häkchen mit Text; die ganze Zeile lässt sich antippen. */
@Composable
fun PaperCheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MenuRow(
    @DrawableRes icon: Int,
    label: String,
    hint: String?,
    modifier: Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = Ink,
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(label, color = Ink, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) {
                Text(hint, color = Sepia, style = MaterialTheme.typography.bodySmall)
            }
        }
        trailing()
    }
}
