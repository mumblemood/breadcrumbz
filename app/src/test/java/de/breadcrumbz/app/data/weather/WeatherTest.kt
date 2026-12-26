package de.breadcrumbz.app.data.weather

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDate

class WeatherTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = millis("2026-12-26T12:00:00Z")
    private val time = millis("2024-07-10T13:40:00Z")

    private fun millis(text: String) = Instant.parse(text).toEpochMilli()

    private fun entry(stopId: String? = null, entryAt: Long? = null) = Entry(
        id = "e", tripId = "t", stopId = stopId, entryAt = entryAt, title = "", body = "",
        sortIndex = 0, createdAt = now, updatedAt = now,
    )

    private fun stop(id: String, latitude: Double, longitude: Double) = Stop(
        id = id, tripId = "t", entryId = null, title = "", latitude = latitude, longitude = longitude,
        sortIndex = 0, visitedAt = null, source = StopSource.MANUAL, distanceFromPreviousMeters = null,
        distanceSource = null, distanceUpdatedAt = null, createdAt = now, updatedAt = now,
    )

    private fun photo(capturedAt: Long?, latitude: Double?, longitude: Double?, entryId: String? = "e") = Photo(
        id = "p$capturedAt", tripId = "t", stopId = null, entryId = entryId, fileName = "", mimeType = "",
        capturedAt = capturedAt, latitude = latitude, longitude = longitude, caption = "",
        sortIndex = 0, createdAt = now,
    )

    @Test
    fun `Ort wird gerundet und die Zeit auf die naechste volle Stunde gelegt`() {
        val query = WeatherQuery.of(47.123456, -11.987654, time, now)!!
        assertEquals("47.12", query.latitude)
        assertEquals("-11.99", query.longitude)
        assertEquals(Instant.parse("2024-07-10T14:00:00Z").epochSecond, query.hour)
    }

    @Test
    fun `alte Reisen fragen das Archiv, die letzten Tage den Vorhersagedienst`() {
        val today = LocalDate.of(2026, 12, 26)
        val old = WeatherQuery.of(47.0, 11.0, time, now)!!.address(today)
        assertTrue(old, old.startsWith("https://archive-api.open-meteo.com/v1/archive?latitude=47.00&longitude=11.00"))
        assertTrue(old, "start_date=2024-07-10&end_date=2024-07-10" in old)
        val recent = WeatherQuery.of(47.0, 11.0, millis("2026-12-25T08:00:00Z"), now)!!.address(today)
        assertTrue(recent, recent.startsWith("https://api.open-meteo.com/v1/forecast?"))
    }

    @Test
    fun `kurz vor Mitternacht zaehlt der Tag der gerundeten Stunde`() {
        val query = WeatherQuery.of(47.0, 11.0, millis("2024-07-10T23:45:00Z"), now)!!
        assertEquals(LocalDate.of(2024, 7, 11), query.date)
    }

    @Test
    fun `keine Anfrage fuer die Zukunft oder vor Beginn des Archivs`() {
        assertNull(WeatherQuery.of(47.0, 11.0, now + 1, now))
        assertNull(WeatherQuery.of(47.0, 11.0, millis("1935-01-01T12:00:00Z"), now))
    }

    @Test
    fun `Ort und Zeit des Eintrags gehen vor`() {
        val query = weatherQueryFor(
            entry(stopId = "s", entryAt = time),
            listOf(stop("s", 47.0, 11.0)),
            listOf(photo(time - 86_400_000, 1.0, 2.0)),
            now,
        )
        assertEquals(WeatherQuery.of(47.0, 11.0, time, now), query)
    }

    @Test
    fun `ohne eigenen Ort und Zeit hilft das frueheste Foto des Eintrags`() {
        val photos = listOf(
            photo(time + 3_600_000, 5.0, 6.0),
            photo(time, 3.0, 4.0),
            photo(time - 3_600_000, 8.0, 9.0, entryId = "anderer"),
        )
        assertEquals(WeatherQuery.of(3.0, 4.0, time, now), weatherQueryFor(entry(), emptyList(), photos, now))
        assertNull(weatherQueryFor(entry(), emptyList(), listOf(photo(null, 3.0, 4.0)), now))
        assertNull(weatherQueryFor(entry(entryAt = time), emptyList(), emptyList(), now))
    }

    @Test
    fun `liest genau die gesuchte Stunde aus der Antwort`() {
        val body = """{"latitude":47.1,"utc_offset_seconds":0,"hourly_units":{"time":"unixtime"},
            "hourly":{"time":[3600,7200,10800],"temperature_2m":[1.5,-2.6,null],
            "weather_code":[0,71,null],"is_day":[1,0,1]}}"""
        val weather = parseWeather(body, 7_200)!!
        assertEquals(Weather(71, -2.6, isDay = false), weather)
        assertEquals("−3 °C", weather.temperatureText)
        assertEquals(WeatherKind.SNOW, weather.kind)
        assertNull("Lücke in den Daten", parseWeather(body, 10_800))
        assertNull("Stunde fehlt", parseWeather(body, 14_400))
        assertNull(parseWeather("""{"error":true,"reason":"x"}""", 7_200))
    }

    @Test
    fun `gespeichertes Wetter uebersteht Neustart und beschaedigte Zeilen`() {
        val file = folder.root.resolve("wetter/weather.txt")
        val sun = Weather(0, 21.4, isDay = true)
        WeatherStore(file).save("a", sun)
        file.appendText("\nb;61;1")
        WeatherStore(file).save("c", sun)
        val store = WeatherStore(file)
        assertEquals(sun, store.load("a"))
        assertNull(store.load("b"))
        assertEquals(sun, store.load("c"))
    }
}
