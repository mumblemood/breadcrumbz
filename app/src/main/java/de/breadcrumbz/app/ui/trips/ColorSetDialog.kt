package de.breadcrumbz.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.ui.theme.AppTheme
import de.breadcrumbz.app.ui.theme.ColorSet
import de.breadcrumbz.app.ui.theme.FontChoice
import de.breadcrumbz.app.ui.theme.Ink
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.Palette
import de.breadcrumbz.app.ui.theme.colorOfHex
import de.breadcrumbz.app.ui.theme.fontSetOf
import de.breadcrumbz.app.ui.theme.hex
import de.breadcrumbz.app.ui.theme.toPalette

/** Farbton, Sättigung, Helligkeit: so merkt sich Grau seinen Farbton beim Schieben. */
private data class Hsv(val hue: Float, val saturation: Float, val value: Float) {
    val color: Color get() = Color.hsv(hue, saturation, value)
}

private fun Color.toHsv(): Hsv {
    val parts = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), parts)
    return Hsv(parts[0].coerceIn(0f, 360f), parts[1].coerceIn(0f, 1f), parts[2].coerceIn(0f, 1f))
}

private val ROLES = listOf("Hintergrund", "Schrift", "Akzent", "Markierung")
private val ROLE_HINTS = listOf(
    "Papier, Kacheln, Fenster und die Färbung der Karte",
    "Texte, Rahmen und Symbole",
    "Knopf „+“, Kilometer-Stempel und Hinweise",
    "Hervorhebungen und Klebeband",
)

/**
 * Vier Farben mischen, mit Vorschau. Übernommen wird erst mit „Übernehmen“:
 * so ist die ganze Mischung ein einziger Schritt für „Rückgängig“.
 */
@Composable
fun ColorSetDialog(
    start: ColorSet,
    /** Name des gemerkten Sets, wenn die Farben von dort kommen. */
    startName: String?,
    theme: AppTheme,
    font: FontChoice,
    savedNames: Set<String>,
    /** Der Name ist null, wenn das Set nicht gemerkt werden soll. */
    onUse: (ColorSet, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val shades = remember {
        mutableStateListOf(
            start.paper.toHsv(), start.ink.toHsv(), start.accent.toHsv(), start.highlight.toHsv(),
        )
    }
    var role by remember { mutableIntStateOf(0) }
    var hexInput by remember { mutableStateOf(start.paper.hex) }
    var keep by remember { mutableStateOf(startName != null) }
    var name by remember { mutableStateOf(startName.orEmpty()) }

    val colors = ColorSet(shades[0].color, shades[1].color, shades[2].color, shades[3].color)
    val palette = remember(colors, theme) { colors.toPalette(theme.tape) }

    fun pick(index: Int) {
        role = index
        hexInput = shades[index].color.hex
    }
    fun mix(shade: Hsv) {
        shades[role] = shade
        hexInput = shade.color.hex
    }

    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Eigene Farben") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Die Vorschau bleibt stehen, nur die Regler darunter scrollen.
                ColorPreview(palette, theme, font)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        ROLES.forEachIndexed { index, label ->
                            RoleSwatch(label, shades[index].color, role == index) { pick(index) }
                        }
                    }
                    Text(ROLE_HINTS[role], style = MaterialTheme.typography.bodySmall)

                    val shade = shades[role]
                    ShadeSlider(
                        label = "Farbton",
                        value = shade.hue,
                        range = 0f..360f,
                        track = (0..6).map { Color.hsv(it * 60f, 1f, 1f) },
                    ) { mix(shade.copy(hue = it)) }
                    ShadeSlider(
                        label = "Sättigung",
                        value = shade.saturation,
                        range = 0f..1f,
                        track = listOf(0f, 1f).map { shade.copy(saturation = it).color },
                    ) { mix(shade.copy(saturation = it)) }
                    ShadeSlider(
                        label = "Helligkeit",
                        value = shade.value,
                        range = 0f..1f,
                        track = listOf(0f, 1f).map { shade.copy(value = it).color },
                    ) { mix(shade.copy(value = it)) }
                    OutlinedTextField(
                        value = hexInput,
                        onValueChange = { text ->
                            hexInput = text.take(7)
                            colorOfHex(hexInput)?.let { shades[role] = it.toHsv() }
                        },
                        label = { Text("Farbcode") },
                        isError = colorOfHex(hexInput) == null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    // Die Palette hat eine Farbe verschoben: sagen, warum es anders aussieht.
                    if (palette.paper != colors.paper || palette.ink != colors.ink ||
                        palette.sealRed != colors.accent
                    ) {
                        Text(
                            "Die Vorschau weicht etwas von deinen Farben ab, damit alles lesbar bleibt.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = keep, role = Role.Checkbox, onValueChange = { keep = it })
                            .heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = keep, onCheckedChange = null)
                        Text("Als Farbset merken, auch für andere Reisen")
                    }
                    if (keep) {
                        val replaces = name.trim() in savedNames
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it.take(30) },
                            label = { Text("Name des Farbsets") },
                            supportingText = if (replaces) {
                                { Text("Ersetzt das Farbset mit diesem Namen.") }
                            } else {
                                null
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onUse(colors, name.trim().takeIf { keep }) },
                enabled = !keep || name.isNotBlank(),
            ) { Text("Übernehmen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** So sehen Kachel, Text und Knopf mit den Farben aus. */
@Composable
private fun ColorPreview(colors: Palette, theme: AppTheme, font: FontChoice) {
    val fonts = fontSetOf(font)
    val outer = RoundedCornerShape(14.dp * theme.roundness)
    val inner = RoundedCornerShape(10.dp * theme.roundness)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.paper, outer)
            .border(1.dp, colors.parchmentEdge, outer)
            .padding(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.paperCard, inner)
                .border(2.dp * theme.lineWeight, colors.ink, inner)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Meine Reise",
                    color = colors.ink,
                    fontFamily = fonts.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = (24f * fonts.titleScale).sp,
                )
                Text(
                    "Tag 1 · Bergen",
                    color = colors.sepia,
                    fontFamily = fonts.body,
                    fontSize = (13f * fonts.bodyScale).sp,
                )
            }
            Spacer(Modifier.width(28.dp).height(12.dp).background(colors.copper))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(colors.sealRed, CircleShape)
                    .border(2.dp, colors.sealRedDark, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("+", color = colors.paperCard, fontWeight = FontWeight.Bold, fontSize = 20.sp) }
        }
    }
}

@Composable
private fun RoleSwatch(label: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(
            Modifier
                .size(40.dp)
                .background(color, CircleShape)
                .border(if (selected) 4.dp else 1.dp, Ink, CircleShape),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

/** Regler auf einem Farbverlauf, der zeigt, wohin er führt. */
@Composable
private fun ShadeSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    track: List<Color>,
    onChange: (Float) -> Unit,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box(contentAlignment = Alignment.Center) {
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(16.dp)
                    .background(Brush.horizontalGradient(track), CircleShape)
                    .border(1.dp, Ink, CircleShape),
            )
            Slider(
                value = value,
                onValueChange = onChange,
                valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = Ink,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                ),
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}
