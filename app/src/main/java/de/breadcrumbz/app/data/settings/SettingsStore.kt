package de.breadcrumbz.app.data.settings

import android.content.Context
import de.breadcrumbz.app.domain.model.TripLook
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Kleine, rein lokale App-Einstellungen – ohne Konto und ohne Cloud. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("breadcrumbz", Context.MODE_PRIVATE)

    private val _onlineRouting = MutableStateFlow(
        prefs.getBoolean(KEY_ONLINE_ROUTING, true),
    )
    /** Straßenlinie online holen. Standardmäßig eingeschaltet. */
    val onlineRouting: StateFlow<Boolean> = _onlineRouting.asStateFlow()

    fun setOnlineRouting(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ONLINE_ROUTING, enabled).apply()
        _onlineRouting.value = enabled
    }

    private val _weather = MutableStateFlow(prefs.getBoolean(KEY_WEATHER, true))
    /** Wetter in Tagebucheinträgen zeigen und bei Bedarf laden. */
    val weather: StateFlow<Boolean> = _weather.asStateFlow()

    fun setWeather(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WEATHER, enabled).apply()
        _weather.value = enabled
    }

    private val _look = MutableStateFlow(
        TripLook(prefs.getString(KEY_THEME, null), prefs.getString(KEY_FONT, null)),
    )
    /** Aussehen der App. Reisen können davon abweichen. */
    val look: StateFlow<TripLook> = _look.asStateFlow()

    fun setLook(look: TripLook) {
        prefs.edit().putString(KEY_THEME, look.theme).putString(KEY_FONT, look.font).apply()
        _look.value = look
    }

    /** Name, mit dem verschickte Reisen beim Empfänger angezeigt werden. */
    var senderName: String
        get() = prefs.getString(KEY_SENDER_NAME, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_SENDER_NAME, value.trim()).apply()
        }

    private val _autoUpdateCheck = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_UPDATE_CHECK, true),
    )
    /** Einmal am Tag beim Start nach einer neuen Version sehen. */
    val autoUpdateCheck: StateFlow<Boolean> = _autoUpdateCheck.asStateFlow()

    fun setAutoUpdateCheck(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_UPDATE_CHECK, enabled).apply()
        _autoUpdateCheck.value = enabled
    }

    /** Zeitpunkt der letzten erfolgreichen Suche nach Updates. */
    var lastUpdateCheck: Long
        get() = prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, value).apply()
        }

    /** Merkt sich, dass gerade die Installations-Erlaubnis geholt wird. */
    var updateInstallPending: Boolean
        get() = prefs.getBoolean(KEY_UPDATE_INSTALL_PENDING, false)
        set(value) {
            // commit: Android kann die App direkt danach beenden.
            prefs.edit().putBoolean(KEY_UPDATE_INSTALL_PENDING, value).commit()
        }

    /** Einmalige Datenumstellungen (je Reise), damit sie nie doppelt laufen. */
    fun isDone(key: String): Boolean = prefs.getBoolean("done_$key", false)

    fun markDone(key: String) {
        prefs.edit().putBoolean("done_$key", true).apply()
    }

    private companion object {
        const val KEY_ONLINE_ROUTING = "online_routing"
        const val KEY_WEATHER = "diary_weather"
        const val KEY_THEME = "theme"
        const val KEY_FONT = "font"
        const val KEY_SENDER_NAME = "sender_name"
        const val KEY_AUTO_UPDATE_CHECK = "auto_update_check"
        const val KEY_LAST_UPDATE_CHECK = "last_update_check"
        const val KEY_UPDATE_INSTALL_PENDING = "update_install_pending"
    }
}
