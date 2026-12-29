package de.breadcrumbz.app.ui.trips

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.breadcrumbz.app.data.settings.SettingsStore
import de.breadcrumbz.app.domain.model.TripLook
import de.breadcrumbz.app.ui.theme.AppTheme
import de.breadcrumbz.app.ui.theme.ColorSet
import de.breadcrumbz.app.ui.theme.FontChoice
import de.breadcrumbz.app.ui.theme.Look
import de.breadcrumbz.app.ui.theme.Palette
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import de.breadcrumbz.app.ui.theme.colorSetOf
import de.breadcrumbz.app.ui.theme.fontOf
import de.breadcrumbz.app.ui.theme.fontSetOf
import de.breadcrumbz.app.ui.theme.themeOf
import de.breadcrumbz.app.ui.theme.toColorSet
import de.breadcrumbz.app.ui.theme.toPalette

/**
 * Theme und Schrift wählen. Jeder Tipp gilt sofort, dahinter sieht man schon
 * das Ergebnis. [inherited] ist das Aussehen der App, wenn für eine einzelne
 * Reise gewählt wird; für die App selbst ist es null.
 */
@Composable
fun LookDialog(
    title: String,
    chosen: TripLook,
    inherited: Look?,
    settingsStore: SettingsStore,
    onChange: (TripLook) -> Unit,
    onDismiss: () -> Unit,
) {
    val ownTheme = themeOf(chosen.theme)
    val ownFont = fontOf(chosen.font)
    val theme = ownTheme ?: inherited?.theme ?: AppTheme.REISEKARTE
    val ownColors = colorSetOf(chosen.colors).takeIf { ownTheme != null || inherited == null }
    val savedSets by settingsStore.colorSets.collectAsStateWithLifecycle()
    var mixing by remember { mutableStateOf(false) }
    var setToDelete by remember { mutableStateOf<String?>(null) }
    // Welche Schrift ohne eigene Wahl gilt – wie in resolveLook.
    val automaticFont = if (ownTheme == null && inherited != null) inherited.font else theme.defaultFont

    // Eigene Farben brauchen ein Theme für Ecken und Rahmen. Folgte die Reise
    // bisher der App, bleibt dabei auch deren Schrift erhalten.
    fun useColors(colors: ColorSet) {
        val font = ownFont ?: automaticFont.takeIf { it != theme.defaultFont }
        onChange(TripLook(theme = theme.name, font = font?.name, colors = colors.code))
    }

    if (mixing) {
        val start = ownColors ?: (if (ownTheme == null) inherited?.colors else null)
            ?: theme.palette.toColorSet()
        ColorSetDialog(
            start = start,
            startName = savedSets.entries.firstOrNull { it.value == start.code }?.key,
            theme = theme,
            font = ownFont ?: automaticFont,
            savedNames = savedSets.keys,
            onUse = { colors, name ->
                if (name != null) settingsStore.saveColorSet(name, colors.code)
                useColors(colors)
                mixing = false
            },
            onDismiss = { mixing = false },
        )
        return
    }

    setToDelete?.let { name ->
        PaperAlertDialog(
            onDismissRequest = { setToDelete = null },
            title = { Text("Farbset löschen?") },
            text = { Text("„$name“ verschwindet aus deinen Farbsets. Reisen, die es benutzen, behalten ihre Farben.") },
            confirmButton = {
                TextButton(onClick = {
                    settingsStore.deleteColorSet(name)
                    setToDelete = null
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { setToDelete = null }) { Text("Abbrechen") } },
        )
        return
    }

    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (inherited != null) {
                        ChoiceRow(
                            selected = ownTheme == null,
                            onClick = { onChange(chosen.copy(theme = null, colors = null)) },
                        ) { Text("Wie die App (${inherited.theme.label})") }
                    }
                    AppTheme.entries.forEach { option ->
                        ThemeTile(
                            theme = option,
                            selected = ownColors == null &&
                                (if (inherited == null) theme == option else ownTheme == option),
                            onClick = { onChange(chosen.copy(theme = option.name, colors = null)) },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Eigene Farben", style = MaterialTheme.typography.titleMedium)
                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Gewählte Farben, die (noch) kein gemerktes Set sind.
                    if (ownColors != null && ownColors.code !in savedSets.values) {
                        ColorSetTile("Eigene Farben", ownColors, theme, selected = true, onClick = {})
                    }
                    savedSets.forEach { (name, code) ->
                        val colors = colorSetOf(code) ?: return@forEach
                        ColorSetTile(
                            name = name,
                            colors = colors,
                            theme = theme,
                            selected = ownColors == colors,
                            onClick = { useColors(colors) },
                            onDelete = { setToDelete = name },
                        )
                    }
                    TextButton(onClick = { mixing = true }) {
                        Text(if (ownColors == null) "Farben selbst mischen" else "Farben anpassen")
                    }
                }
                Text("Schrift", style = MaterialTheme.typography.titleMedium)
                Column(modifier = Modifier.selectableGroup()) {
                    ChoiceRow(
                        selected = ownFont == null,
                        onClick = { onChange(chosen.copy(font = null)) },
                    ) {
                        val source = if (ownTheme == null && inherited != null) {
                            "Wie die App"
                        } else {
                            "Passend zum Theme"
                        }
                        Text("$source (${automaticFont.label})")
                    }
                    FontChoice.entries.forEach { option ->
                        val fonts = fontSetOf(option)
                        ChoiceRow(
                            selected = ownFont == option,
                            onClick = { onChange(chosen.copy(font = option.name)) },
                        ) {
                            Text(
                                text = option.label,
                                fontFamily = fonts.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = (24f * fonts.titleScale).sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fertig") }
        },
    )
}

/** Kleine Vorschau in den Farben und der Schrift des Themes. */
@Composable
private fun ThemeTile(theme: AppTheme, selected: Boolean, onClick: () -> Unit) {
    PreviewTile(theme.label, theme.description, theme.palette, theme, selected, onClick)
}

@Composable
private fun ColorSetTile(
    name: String,
    colors: ColorSet,
    theme: AppTheme,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val palette = remember(colors, theme) { colors.toPalette(theme.tape) }
    PreviewTile(name, null, palette, theme, selected, onClick) {
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Farbset $name löschen", tint = palette.ink)
            }
        }
    }
}

@Composable
private fun PreviewTile(
    label: String,
    description: String?,
    colors: Palette,
    theme: AppTheme,
    selected: Boolean,
    onClick: () -> Unit,
    end: @Composable () -> Unit = {},
) {
    val fonts = fontSetOf(theme.defaultFont)
    val shape = RoundedCornerShape(14.dp * theme.roundness)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.paper)
            .border(if (selected) 3.dp else 1.dp, if (selected) colors.ink else colors.parchmentEdge, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (selected) "✓ $label" else label,
                color = colors.ink,
                fontFamily = fonts.title,
                fontWeight = FontWeight.Bold,
                fontSize = (24f * fonts.titleScale).sp,
            )
            if (description != null) Text(
                text = description,
                color = colors.sepia,
                fontFamily = fonts.body,
                fontSize = (12f * fonts.bodyScale).sp,
                lineHeight = 16.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(colors.paperCard, colors.copper, colors.sealRed).forEach { color ->
                Spacer(
                    Modifier
                        .size(16.dp)
                        .background(color, CircleShape)
                        .border(1.dp, colors.ink, CircleShape),
                )
            }
        }
        end()
    }
}

@Composable
private fun ChoiceRow(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        label()
    }
}
