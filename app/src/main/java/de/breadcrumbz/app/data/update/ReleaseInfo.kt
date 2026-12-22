package de.breadcrumbz.app.data.update

import org.json.JSONObject

/** Eine herunterladbare Version aus dem GitHub-Release „latest“. */
data class ReleaseInfo(
    /** Sichtbare Version, z. B. „0.46“. */
    val version: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    /** Prüfsumme der APK (klein geschrieben, ohne „sha256:“); null, wenn GitHub keine liefert. */
    val sha256: String?,
    /** Kurzer Text „Was ist neu“; leer, wenn keiner da ist. */
    val notes: String,
)

private const val DOWNLOAD_PREFIX = "https://github.com/mumblemood/breadcrumbz/releases/download/"
private val APK_NAME = Regex("""Breadcrumbz_v(\d+(?:\.\d+)*)\.apk""")

/**
 * Liest die Antwort der GitHub-Schnittstelle.
 *
 * @return null, wenn gerade keine APK bereitliegt (während eines Neubaus wird
 *   die alte Datei kurz entfernt).
 */
fun parseRelease(json: String): ReleaseInfo? {
    val release = JSONObject(json)
    val assets = release.optJSONArray("assets") ?: return null
    return (0 until assets.length())
        .mapNotNull { index ->
            val asset = assets.getJSONObject(index)
            val version = APK_NAME.matchEntire(asset.optString("name"))?.groupValues?.get(1)
            val url = asset.optString("browser_download_url")
            if (version == null || !url.startsWith(DOWNLOAD_PREFIX)) return@mapNotNull null
            // „starter“ heißt: Datei wird noch hochgeladen.
            if (asset.optString("state", "uploaded") != "uploaded") return@mapNotNull null
            ReleaseInfo(
                version = version,
                downloadUrl = url,
                sizeBytes = asset.optLong("size", 0L),
                sha256 = asset.optString("digest")
                    .takeIf { it.startsWith("sha256:") }
                    ?.removePrefix("sha256:")
                    ?.lowercase(),
                notes = if (release.isNull("body")) "" else release.optString("body").trim(),
            )
        }
        .maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
}

/** Vergleicht Zahl für Zahl: 0.9 ist älter als 0.10. */
fun compareVersions(a: String, b: String): Int {
    val left = a.split('.').map { it.toIntOrNull() ?: 0 }
    val right = b.split('.').map { it.toIntOrNull() ?: 0 }
    for (index in 0 until maxOf(left.size, right.size)) {
        val result = left.getOrElse(index) { 0 }.compareTo(right.getOrElse(index) { 0 })
        if (result != 0) return result
    }
    return 0
}
