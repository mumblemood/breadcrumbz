package de.breadcrumbz.app.ui.trips

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.breadcrumbz.app.BuildConfig
import de.breadcrumbz.app.data.update.AppUpdater
import de.breadcrumbz.app.data.update.ReleaseInfo
import de.breadcrumbz.app.data.update.UpdateState
import de.breadcrumbz.app.ui.theme.PaperAlertDialog
import java.util.Locale

/** Notizzettel für alle Schritte: suchen, laden, installieren. */
@Composable
fun UpdateDialog(
    updater: AppUpdater,
    /** Solange ein Backup geschrieben wird, darf die App nicht ersetzt werden. */
    backupRunning: Boolean,
    onBackup: () -> Unit,
) {
    val state by updater.state.collectAsStateWithLifecycle()

    val permissionPage = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        updater.permissionPageClosed()
        val ready = updater.state.value as? UpdateState.Ready
        if (ready != null && updater.canInstall()) updater.install(ready)
    }

    when (val current = state) {
        UpdateState.Idle -> Unit

        UpdateState.Checking -> UpdateNote(
            title = "Suche nach Updates …",
            onDismiss = updater::dismiss,
            dismissLabel = "Abbrechen",
        ) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        UpdateState.UpToDate -> UpdateNote(
            title = "Alles aktuell",
            onDismiss = updater::dismiss,
            dismissLabel = "Schließen",
        ) {
            Text("Du hast mit Version ${BuildConfig.VERSION_NAME} die neueste Fassung.")
        }

        is UpdateState.Available -> UpdateNote(
            title = "Update verfügbar",
            onDismiss = updater::dismiss,
            dismissLabel = "Später",
            actionLabel = "Herunterladen",
            onAction = { updater.download(current.release) },
        ) {
            VersionText(current.release)
            if (current.release.notes.isNotBlank()) {
                Text("Neu: ${current.release.notes}")
            }
        }

        is UpdateState.Downloading -> UpdateNote(
            title = "Update wird geladen",
            onDismiss = updater::dismiss,
            dismissLabel = "Abbrechen",
            // Ein Tippen daneben soll den Download nicht abbrechen.
            closeOnOutsideTap = false,
        ) {
            LinearProgressIndicator(
                progress = { current.progress },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("${(current.progress * 100).toInt()} % von ${megabytes(current.release)}")
        }

        is UpdateState.Ready -> UpdateNote(
            title = "Update bereit",
            onDismiss = updater::dismiss,
            dismissLabel = "Später",
            actionLabel = "Installieren",
            actionEnabled = !backupRunning,
            onAction = {
                if (updater.canInstall()) {
                    updater.install(current)
                } else {
                    runCatching { permissionPage.launch(updater.permissionIntent()) }
                }
            },
        ) {
            VersionText(current.release)
            Text(
                "Deine Reisen, Fotos und Einträge bleiben erhalten. Zur Sicherheit " +
                    "empfehlen wir vorher ein Backup.",
            )
            TextButton(onClick = onBackup, enabled = !backupRunning) {
                Text(if (backupRunning) "Backup wird erstellt …" else "Erst Backup erstellen")
            }
            if (!updater.canInstall()) {
                Text(
                    "Beim ersten Mal fragt Android, ob Breadcrumbz Apps installieren darf. " +
                        "Schalte das ein und geh mit „Zurück“ wieder hierher.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        is UpdateState.Failed -> UpdateNote(
            title = "Das hat nicht geklappt",
            onDismiss = updater::dismiss,
            dismissLabel = "Schließen",
            actionLabel = "Nochmal versuchen",
            onAction = {
                val release = current.release
                if (release != null) updater.download(release) else updater.checkNow()
            },
        ) {
            Text(current.message)
        }
    }
}

@Composable
private fun VersionText(release: ReleaseInfo) {
    Text(
        "Version ${release.version} (${megabytes(release)}). " +
            "Installiert ist ${BuildConfig.VERSION_NAME}.",
    )
}

private fun megabytes(release: ReleaseInfo): String =
    String.format(Locale.GERMANY, "%.1f MB", release.sizeBytes / 1_000_000.0)

@Composable
private fun UpdateNote(
    title: String,
    onDismiss: () -> Unit,
    dismissLabel: String,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: () -> Unit = {},
    closeOnOutsideTap: Boolean = true,
    content: @Composable () -> Unit,
) {
    PaperAlertDialog(
        onDismissRequest = { if (closeOnOutsideTap) onDismiss() },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { content() }
        },
        confirmButton = {
            if (actionLabel != null) {
                TextButton(onClick = onAction, enabled = actionEnabled) { Text(actionLabel) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
    )
}
