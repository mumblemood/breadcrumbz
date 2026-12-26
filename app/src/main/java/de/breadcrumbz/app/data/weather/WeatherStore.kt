package de.breadcrumbz.app.data.weather

import java.io.File

/**
 * Merkt sich geladenes Wetter dauerhaft auf dem Handy, eine Zeile je Ort und
 * Stunde. So steht es auch ohne Internet im Tagebuch. Alles hier lässt sich
 * neu laden und gehört deshalb in kein Backup.
 */
class WeatherStore(private val file: File) {
    private var loaded: MutableMap<String, Weather>? = null

    @Synchronized
    fun load(key: String): Weather? = entries()[key]

    /** Speichern darf scheitern (Speicher voll) – das Wetter wird trotzdem gezeigt. */
    @Synchronized
    fun save(key: String, weather: Weather) {
        entries()[key] = weather
        try {
            file.parentFile?.mkdirs()
            // Zeilenumbruch davor: Eine abgebrochene Zeile verdirbt nicht die nächste.
            file.appendText("\n$key;${weather.code};${weather.temperature};${weather.isDay}")
        } catch (_: Exception) {
            return
        }
    }

    private fun entries(): MutableMap<String, Weather> = loaded ?: read().also { loaded = it }

    private fun read(): MutableMap<String, Weather> {
        val result = mutableMapOf<String, Weather>()
        try {
            if (file.isFile) file.forEachLine { line -> decode(line)?.let { result[it.first] = it.second } }
        } catch (_: Exception) {
            // Nicht lesbar: Das Wetter wird bei Bedarf neu geladen.
        }
        return result
    }

    private fun decode(line: String): Pair<String, Weather>? {
        val parts = line.split(';')
        if (parts.size != 4) return null
        val code = parts[1].toIntOrNull() ?: return null
        val temperature = parts[2].toDoubleOrNull() ?: return null
        val isDay = parts[3].toBooleanStrictOrNull() ?: return null
        return parts[0] to Weather(code, temperature, isDay)
    }
}
