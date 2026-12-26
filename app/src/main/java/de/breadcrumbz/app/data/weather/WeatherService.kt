package de.breadcrumbz.app.data.weather

import de.breadcrumbz.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Holt das Wetter von Open-Meteo (kein Konto, kein Schlüssel). Gesendet werden
 * nur der gerundete Ort und das Datum. Was einmal da ist, wird nie neu geladen.
 */
class WeatherService(private val store: WeatherStore) {
    private val lock = Mutex()
    private val failedAt = mutableMapOf<String, Long>()

    /** Gespeichertes Wetter, ohne Internet. */
    suspend fun stored(query: WeatherQuery): Weather? =
        withContext(Dispatchers.IO) { store.load(query.key) }

    /** Gespeichertes oder neu geladenes Wetter; null ohne Verbindung oder ohne Daten. */
    suspend fun load(query: WeatherQuery): Weather? = withContext(Dispatchers.IO) {
        lock.withLock {
            store.load(query.key)?.let { return@withLock it }
            // Beim Hin- und Herblättern nicht ständig dieselbe Anfrage wiederholen.
            val lastFailure = failedAt[query.key]
            if (lastFailure != null && System.currentTimeMillis() - lastFailure < RETRY_MILLIS) {
                return@withLock null
            }
            val weather = fetch(query)
            if (weather != null) {
                failedAt.remove(query.key)
                store.save(query.key, weather)
            } else {
                failedAt[query.key] = System.currentTimeMillis()
            }
            weather
        }
    }

    private fun fetch(query: WeatherQuery): Weather? {
        var connection: HttpURLConnection? = null
        return try {
            val address = query.address(today = LocalDate.now(ZoneOffset.UTC))
            connection = URL(address).openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty(
                "User-Agent",
                "Breadcrumbz/${BuildConfig.VERSION_NAME} (+https://github.com/mumblemood/breadcrumbz)",
            )
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            parseWeather(body, query.hour)
        } catch (_: Exception) {
            // Offline oder Dienst nicht erreichbar: Die Seite bleibt ohne Wetter.
            null
        } finally {
            connection?.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 8_000
        const val RETRY_MILLIS = 30_000L
    }
}
