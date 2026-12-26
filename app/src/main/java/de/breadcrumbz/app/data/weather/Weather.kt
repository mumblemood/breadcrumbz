package de.breadcrumbz.app.data.weather

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Wetterlage, für die es ein eigenes Symbol gibt. */
enum class WeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, RAIN, SNOW, STORM }

/** Wetter zu einer Stunde. [code] ist der WMO-Code des Wetterdienstes. */
data class Weather(val code: Int, val temperature: Double, val isDay: Boolean) {

    val kind: WeatherKind
        get() = when (code) {
            0 -> WeatherKind.CLEAR
            1, 2 -> WeatherKind.PARTLY_CLOUDY
            45, 48 -> WeatherKind.FOG
            in 51..67, in 80..82 -> WeatherKind.RAIN
            in 71..77, 85, 86 -> WeatherKind.SNOW
            in 95..99 -> WeatherKind.STORM
            else -> WeatherKind.CLOUDY
        }

    val description: String
        get() = when (code) {
            0 -> if (isDay) "Sonnig" else "Klar"
            1 -> "Überwiegend klar"
            2 -> "Leicht bewölkt"
            45, 48 -> "Nebel"
            in 51..55 -> "Nieselregen"
            56, 57, 66, 67 -> "Gefrierender Regen"
            61 -> "Leichter Regen"
            63 -> "Regen"
            65 -> "Starker Regen"
            71 -> "Leichter Schneefall"
            73, 77 -> "Schneefall"
            75 -> "Starker Schneefall"
            in 80..82 -> "Regenschauer"
            85, 86 -> "Schneeschauer"
            in 95..99 -> "Gewitter"
            else -> "Bewölkt"
        }

    /** Ganze Grad mit echtem Minuszeichen; roundToInt kennt kein „-0“. */
    val temperatureText: String
        get() = "${temperature.roundToInt()} °C".replace('-', '−')
}

/**
 * Eine Anfrage: gerundeter Ort und volle Stunde. Der Ort ist auf zwei
 * Nachkommastellen gerundet (etwa 1 km) – genauer muss ihn niemand kennen.
 */
data class WeatherQuery(val latitude: String, val longitude: String, val hour: Long) {
    val key: String get() = "$latitude,$longitude,$hour"

    val date: LocalDate get() = Instant.ofEpochSecond(hour).atOffset(ZoneOffset.UTC).toLocalDate()

    fun address(today: LocalDate): String {
        // Das Archiv hinkt einige Tage hinterher; die letzten Tage kennt der
        // Vorhersagedienst, der bis zu 92 Tage zurückreicht.
        val host = if (ChronoUnit.DAYS.between(date, today) > RECENT_DAYS) ARCHIVE else FORECAST
        return "$host?latitude=$latitude&longitude=$longitude&start_date=$date&end_date=$date" +
            "&hourly=temperature_2m,weather_code,is_day&timeformat=unixtime&timezone=GMT"
    }

    companion object {
        private const val ARCHIVE = "https://archive-api.open-meteo.com/v1/archive"
        private const val FORECAST = "https://api.open-meteo.com/v1/forecast"
        private const val RECENT_DAYS = 14L
        private const val HOUR = 3_600L
        /** So weit reicht das Archiv zurück. */
        private val FIRST_DAY = LocalDate.of(1940, 1, 2)

        /** null, wenn es für diese Zeit kein Wetter geben kann (Zukunft, zu lange her). */
        fun of(latitude: Double, longitude: Double, timeMillis: Long, nowMillis: Long): WeatherQuery? {
            if (timeMillis > nowMillis) return null
            val seconds = Math.floorDiv(timeMillis, 1_000L)
            val query = WeatherQuery(
                latitude = String.format(Locale.US, "%.2f", latitude),
                longitude = String.format(Locale.US, "%.2f", longitude),
                hour = Math.floorDiv(seconds + HOUR / 2, HOUR) * HOUR,
            )
            return query.takeIf { !it.date.isBefore(FIRST_DAY) }
        }
    }
}

/**
 * Ort und Zeit eines Eintrags fürs Wetter. Fehlt eines davon am Eintrag,
 * hilft sein frühestes Foto aus.
 */
fun weatherQueryFor(
    entry: Entry,
    stops: List<Stop>,
    photos: List<Photo>,
    nowMillis: Long,
): WeatherQuery? {
    val own = photos.filter { it.entryId == entry.id }.sortedBy { it.capturedAt ?: Long.MAX_VALUE }
    val time = entry.entryAt ?: own.firstNotNullOfOrNull { it.capturedAt } ?: return null
    val stop = entry.stopId?.let { id -> stops.firstOrNull { it.id == id } }
    if (stop != null) return WeatherQuery.of(stop.latitude, stop.longitude, time, nowMillis)
    return own.firstNotNullOfOrNull { photo ->
        val latitude = photo.latitude ?: return@firstNotNullOfOrNull null
        val longitude = photo.longitude ?: return@firstNotNullOfOrNull null
        latitude to longitude
    }?.let { (latitude, longitude) -> WeatherQuery.of(latitude, longitude, time, nowMillis) }
}

/** Liest die Stunde [hour] aus der Antwort; null, wenn der Dienst dafür (noch) nichts hat. */
internal fun parseWeather(body: String, hour: Long): Weather? {
    val hourly = JSONObject(body).optJSONObject("hourly") ?: return null
    val times = hourly.optJSONArray("time") ?: return null
    val index = (0 until times.length()).firstOrNull { times.optLong(it, -1L) == hour } ?: return null
    val temperature = hourly.optJSONArray("temperature_2m")?.optDouble(index) ?: return null
    val code = hourly.optJSONArray("weather_code")?.optInt(index, -1) ?: return null
    if (temperature.isNaN() || code < 0) return null
    val isDay = hourly.optJSONArray("is_day")?.optInt(index, 1) != 0
    return Weather(code, temperature, isDay)
}
