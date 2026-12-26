package de.breadcrumbz.app.ui.trips

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import de.breadcrumbz.app.R
import de.breadcrumbz.app.data.weather.Weather
import de.breadcrumbz.app.data.weather.WeatherKind
import de.breadcrumbz.app.ui.theme.PaperAlertDialog

@DrawableRes
internal fun weatherIcon(weather: Weather): Int = when (weather.kind) {
    WeatherKind.CLEAR -> if (weather.isDay) R.drawable.ic_weather_sun else R.drawable.ic_weather_moon
    WeatherKind.PARTLY_CLOUDY ->
        if (weather.isDay) R.drawable.ic_weather_partly_day else R.drawable.ic_weather_partly_night
    WeatherKind.CLOUDY -> R.drawable.ic_weather_cloud
    WeatherKind.FOG -> R.drawable.ic_weather_fog
    WeatherKind.RAIN -> R.drawable.ic_weather_rain
    WeatherKind.SNOW -> R.drawable.ic_weather_snow
    WeatherKind.STORM -> R.drawable.ic_weather_storm
}

/** Wetter in Worten. Die Lizenz der Daten verlangt Quelle und Link. */
@Composable
internal fun WeatherDialog(weather: Weather, onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    PaperAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wetter") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${weather.description}, ${weather.temperatureText}")
                Text(
                    "Automatisch nach Ort und Zeit des Eintrags. In den Einstellungen " +
                        "lässt sich das Wetter ausschalten.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { runCatching { uriHandler.openUri("https://open-meteo.com/") } }) {
                    Text("Wetterdaten: Open-Meteo.com (CC BY 4.0)")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
