package de.breadcrumbz.app.data.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import de.breadcrumbz.app.BuildConfig
import de.breadcrumbz.app.data.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

sealed interface UpdateState {
    /** Nichts anzuzeigen. */
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    /** @param progress 0..1 */
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    /** Heruntergeladen und geprüft; Android fragt beim Installieren noch einmal nach. */
    data class Ready(val release: ReleaseInfo, val file: File) : UpdateState
    /** @param release gesetzt, wenn der Download wiederholt werden kann. */
    data class Failed(val message: String, val release: ReleaseInfo?) : UpdateState
}

/**
 * Sucht im GitHub-Release „latest“ nach einer neueren Version, lädt sie und
 * übergibt sie an den Android-Installer. Dabei werden keine Reisedaten
 * gesendet. Die Installation läuft immer über die bestehende App: Android
 * behält alle Daten und lehnt eine APK mit fremder Signatur ab.
 */
class AppUpdater(
    context: Context,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val folder = File(appContext.cacheDir, "updates")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Beim App-Start: höchstens einmal am Tag und ohne Meldung, wenn nichts Neues da ist. */
    fun checkOnStart() {
        if (_state.value != UpdateState.Idle) return
        // Manche Android-Versionen beenden die App, sobald die Installation
        // erlaubt wird. Dann geht es hier direkt weiter.
        val resume = settings.updateInstallPending
        settings.updateInstallPending = false
        val age = System.currentTimeMillis() - settings.lastUpdateCheck
        val due = age < 0 || age >= CHECK_INTERVAL_MS
        if (resume || (settings.autoUpdateCheck.value && due)) check(silent = true)
    }

    /** Aus dem Menü: meldet auch „alles aktuell“ und Fehler. */
    fun checkNow() = check(silent = false)

    private fun check(silent: Boolean) {
        job?.cancel()
        if (!silent) _state.value = UpdateState.Checking
        job = scope.launch {
            val result = try {
                val release = parseRelease(readText(RELEASE_URL))
                settings.lastUpdateCheck = System.currentTimeMillis()
                when {
                    release == null -> UpdateState.Failed(
                        "Gerade wird eine neue Version bereitgestellt. " +
                            "Bitte versuche es in ein paar Minuten noch einmal.",
                        null,
                    )
                    compareVersions(release.version, BuildConfig.VERSION_NAME) <= 0 -> {
                        folder.deleteRecursively()
                        UpdateState.UpToDate
                    }
                    else -> {
                        // Schon geladen? Dann nicht noch einmal herunterladen.
                        val file = apkFile(release)
                        if (file.exists() && problemWith(file, release) == null) {
                            UpdateState.Ready(release, file)
                        } else {
                            UpdateState.Available(release)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateState.Failed(
                    "Die Suche nach Updates hat nicht geklappt. Bitte prüfe deine Internetverbindung.",
                    null,
                )
            }
            coroutineContext.ensureActive()
            val worthShowing = result is UpdateState.Available || result is UpdateState.Ready
            _state.value = if (silent && !worthShowing) UpdateState.Idle else result
        }
    }

    fun download(release: ReleaseInfo) {
        job?.cancel()
        _state.value = UpdateState.Downloading(release, 0f)
        job = scope.launch {
            val result = try {
                folder.deleteRecursively()
                folder.mkdirs()
                val file = apkFile(release)
                loadTo(file, release)
                val problem = problemWith(file, release)
                if (problem == null) {
                    UpdateState.Ready(release, file)
                } else {
                    file.delete()
                    UpdateState.Failed(problem, release)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UpdateState.Failed(
                    "Der Download wurde unterbrochen. Bitte prüfe Internetverbindung und freien " +
                        "Speicherplatz. Deine App und deine Daten sind unverändert.",
                    release,
                )
            }
            coroutineContext.ensureActive()
            _state.value = result
        }
    }

    /** Schließt das Fenster und bricht eine laufende Suche oder einen Download ab. */
    fun dismiss() {
        job?.cancel()
        _state.value = UpdateState.Idle
    }

    fun canInstall(): Boolean = appContext.packageManager.canRequestPackageInstalls()

    /** Systemseite „Unbekannte Apps installieren“ für Breadcrumbz (einmalig nötig). */
    fun permissionIntent(): Intent {
        settings.updateInstallPending = true
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        )
    }

    /** Zurück von der Systemseite, ohne dass die App beendet wurde. */
    fun permissionPageClosed() {
        settings.updateInstallPending = false
    }

    /** Öffnet den Android-Installer. */
    fun install(ready: UpdateState.Ready) {
        if (!ready.file.exists()) {
            // Android darf den Cache jederzeit leeren.
            _state.value = UpdateState.Available(ready.release)
            return
        }
        val uri = FileProvider.getUriForFile(
            appContext, "${appContext.packageName}.fileprovider", ready.file,
        )
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            appContext.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            _state.value = UpdateState.Failed(
                "Auf diesem Gerät wurde kein Installationsprogramm gefunden.", ready.release,
            )
        }
    }

    private fun apkFile(release: ReleaseInfo) = File(folder, "Breadcrumbz_v${release.version}.apk")

    /** @return Meldung für den Nutzer oder null, wenn die Datei in Ordnung ist. */
    private fun problemWith(file: File, release: ReleaseInfo): String? {
        val damaged = "Die heruntergeladene Datei ist beschädigt. Bitte lade sie noch einmal."
        if (release.sizeBytes > 0 && file.length() != release.sizeBytes) return damaged
        if (release.sha256 != null && sha256(file) != release.sha256) return damaged

        val packages = appContext.packageManager
        val candidate = packages.getPackageArchiveInfo(file.path, 0) ?: return damaged
        val installed = packages.getPackageInfo(appContext.packageName, 0)
        val fits = candidate.packageName == appContext.packageName &&
            PackageInfoCompat.getLongVersionCode(candidate) >
            PackageInfoCompat.getLongVersionCode(installed)
        return if (fits) null else "Diese Datei ist kein passendes Update für deine App."
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private suspend fun loadTo(file: File, release: ReleaseInfo) {
        val connection = open(release.downloadUrl)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            val total = release.sizeBytes.takeIf { it > 0 } ?: connection.contentLengthLong
            var loaded = 0L
            var shownPercent = 0
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        coroutineContext.ensureActive()
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        loaded += count
                        val percent = if (total > 0) (loaded * 100 / total).toInt() else 0
                        if (percent != shownPercent) {
                            shownPercent = percent
                            _state.value = UpdateState.Downloading(
                                release, (percent / 100f).coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun readText(address: String): String {
        val connection = open(address)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun open(address: String): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            useCaches = false
            setRequestProperty("User-Agent", "Breadcrumbz/${BuildConfig.VERSION_NAME}")
        }

    private companion object {
        const val RELEASE_URL =
            "https://api.github.com/repos/mumblemood/breadcrumbz/releases/tags/latest"
        const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
        const val BUFFER_SIZE = 64 * 1024
    }
}
