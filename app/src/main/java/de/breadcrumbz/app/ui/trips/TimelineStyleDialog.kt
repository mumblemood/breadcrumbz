package de.breadcrumbz.app.ui.trips

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.domain.model.TimelineStyle
import de.breadcrumbz.app.ui.theme.PaperAlertDialog

/** Art der Zeitleiste wählen. Jeder Tipp gilt sofort. */
@Composable
fun TimelineStyleDialog(
    chosen: TimelineStyle,
    onChange: (TimelineStyle) -> Unit,
    onDismiss: () -> Unit,
) {
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zeitleiste") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Gilt für alle Reisen.", style = MaterialTheme.typography.bodySmall)
                Column(Modifier.selectableGroup()) {
                    TimelineStyle.entries.forEach { style ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = style == chosen,
                                    role = Role.RadioButton,
                                    onClick = { onChange(style) },
                                )
                                .padding(vertical = 8.dp),
                        ) {
                            RadioButton(selected = style == chosen, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(style.label)
                                Text(style.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fertig") } },
    )
}
