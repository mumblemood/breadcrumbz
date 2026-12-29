package de.breadcrumbz.app

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import de.breadcrumbz.app.data.backup.BackupManager
import de.breadcrumbz.app.data.db.BreadcrumbzDatabase
import de.breadcrumbz.app.data.db.MIGRATION_1_2
import de.breadcrumbz.app.data.db.MIGRATION_2_3
import de.breadcrumbz.app.data.db.MIGRATION_3_4
import de.breadcrumbz.app.data.db.MIGRATION_4_5
import de.breadcrumbz.app.data.db.MIGRATION_5_6
import de.breadcrumbz.app.data.db.MIGRATION_6_7
import de.breadcrumbz.app.data.db.MIGRATION_7_8
import de.breadcrumbz.app.data.db.MIGRATION_8_9
import de.breadcrumbz.app.data.db.MIGRATION_9_10
import de.breadcrumbz.app.data.db.MIGRATION_10_11
import de.breadcrumbz.app.data.db.MIGRATION_11_12
import de.breadcrumbz.app.data.db.MIGRATION_12_13
import de.breadcrumbz.app.data.db.MIGRATION_13_14
import de.breadcrumbz.app.data.db.MIGRATION_14_15
import de.breadcrumbz.app.data.db.MIGRATION_15_16
import de.breadcrumbz.app.data.db.MIGRATION_16_17
import de.breadcrumbz.app.data.db.MIGRATION_17_18
import de.breadcrumbz.app.data.db.MIGRATION_18_19
import de.breadcrumbz.app.data.db.MIGRATION_19_20
import de.breadcrumbz.app.data.db.MIGRATION_20_21
import de.breadcrumbz.app.data.db.MIGRATION_21_22
import de.breadcrumbz.app.data.db.MIGRATION_22_23
import de.breadcrumbz.app.data.db.MIGRATION_23_24
import de.breadcrumbz.app.data.photo.InternalPhotoStore
import de.breadcrumbz.app.data.share.TripShareManager
import de.breadcrumbz.app.data.route.RouteStore
import de.breadcrumbz.app.data.route.RoutingService
import de.breadcrumbz.app.data.settings.SettingsStore
import de.breadcrumbz.app.data.update.AppUpdater
import de.breadcrumbz.app.data.place.PlaceNameRefresher
import de.breadcrumbz.app.data.place.PlaceNameResolver
import de.breadcrumbz.app.data.weather.WeatherService
import de.breadcrumbz.app.data.weather.WeatherStore
import de.breadcrumbz.app.data.repository.RoomBreadcrumbzRepository
import de.breadcrumbz.app.data.repository.RoomTripRows
import de.breadcrumbz.app.domain.repository.BreadcrumbzRepository
import de.breadcrumbz.app.domain.undo.TripRows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import java.io.File

/** Zentraler Ort, an dem alle Bausteine zusammengesetzt werden. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    init {
        // Karten werden lokal gecacht. Der Test-Schlüssel und die Kacheln
        // bleiben damit vollständig auf dem Gerät.
        val mapBase = File(appContext.filesDir, "osmdroid")
        val tileCache = File(mapBase, "tiles")
        mapBase.mkdirs()
        tileCache.mkdirs()
        Configuration.getInstance().apply {
            userAgentValue = "Breadcrumbz/${BuildConfig.VERSION_NAME} (+https://github.com/mumblemood/breadcrumbz)"
            osmdroidBasePath = mapBase
            osmdroidTileCache = tileCache
        }
    }

    private val database = Room.databaseBuilder(
        appContext,
        BreadcrumbzDatabase::class.java,
        "breadcrumbz.db",
    ).addMigrations(
        MIGRATION_1_2,
        MIGRATION_2_3,
        MIGRATION_3_4,
        MIGRATION_4_5,
        MIGRATION_5_6,
        MIGRATION_6_7,
        MIGRATION_7_8,
        MIGRATION_8_9,
        MIGRATION_9_10,
        MIGRATION_10_11,
        MIGRATION_11_12,
        MIGRATION_12_13,
        MIGRATION_13_14,
        MIGRATION_14_15,
        MIGRATION_15_16,
        MIGRATION_16_17,
        MIGRATION_17_18,
        MIGRATION_18_19,
        MIGRATION_19_20,
        MIGRATION_20_21,
        MIGRATION_21_22,
        MIGRATION_22_23,
        MIGRATION_23_24,
    ).build()

    private val tripDao = database.tripDao()
    private val stopDao = database.stopDao()
    private val entryDao = database.entryDao()
    private val photoDao = database.photoDao()
    private val placeNameDao = database.placeNameDao()
    private val waypointDao = database.waypointDao()
    private val segmentModeDao = database.segmentModeDao()

    val photoStore = InternalPhotoStore(appContext).apply { emptyTrash() }

    val placeNameResolver = PlaceNameResolver(placeNameDao)

    val repository: BreadcrumbzRepository = RoomBreadcrumbzRepository(
        tripDao = tripDao,
        stopDao = stopDao,
        entryDao = entryDao,
        photoDao = photoDao,
        waypointDao = waypointDao,
        segmentModeDao = segmentModeDao,
        photoStore = photoStore,
    )

    /** Einzelne Zeilen einer Reise für „Rückgängig“. */
    val tripRows: TripRows = RoomTripRows(database, photoStore)

    val backupManager = BackupManager(
        context = appContext,
        database = database,
        tripDao = tripDao,
        stopDao = stopDao,
        entryDao = entryDao,
        photoDao = photoDao,
        placeNameDao = placeNameDao,
        waypointDao = waypointDao,
        segmentModeDao = segmentModeDao,
        photoStore = photoStore,
        appVersion = BuildConfig.VERSION_NAME,
    )

    /** Einzelne Reisen als Datei verschicken und empfangen. */
    val shareManager = TripShareManager(
        context = appContext,
        database = database,
        tripDao = tripDao,
        stopDao = stopDao,
        entryDao = entryDao,
        photoDao = photoDao,
        waypointDao = waypointDao,
        segmentModeDao = segmentModeDao,
        photoStore = photoStore,
        appVersion = BuildConfig.VERSION_NAME,
    )

    /** Rein lokale Einstellungen, u. a. der Schalter für Online-Routing. */
    val settingsStore = SettingsStore(appContext)

    /** Sucht, lädt und installiert neue Versionen aus dem GitHub-Release. */
    val updater = AppUpdater(appContext, settingsStore)

    /** Holt Straßenlinien – nur Koordinaten, kein Konto. */
    val routingService = RoutingService(
        // Bleibt nach einem Neustart erhalten, landet aber in keinem Backup.
        RouteStore(File(appContext.noBackupFilesDir, "routes")),
    )

    /** Wetter fürs Tagebuch; gespeichert auf dem Handy, aber in keinem Backup. */
    val weatherService = WeatherService(
        WeatherStore(File(appContext.noBackupFilesDir, "weather.txt")),
    )

    private val placeRefresher = PlaceNameRefresher(stopDao, tripDao, placeNameResolver)
    private val settings: SharedPreferences =
        appContext.getSharedPreferences("breadcrumbz", Context.MODE_PRIVATE)
    private val workScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Beim ersten Start dieser Version alle alten Orte einmalig auffrischen. */
    fun refreshPlaceNamesOnce() {
        if (settings.getBoolean("places_refreshed_v8", false)) return
        workScope.launch {
            placeRefresher.refreshAll(force = true)
            settings.edit().putBoolean("places_refreshed_v8", true).apply()
        }
    }

    /** Manuell aus den Einstellungen: alle Pinnamen neu aus den Koordinaten holen. */
    fun refreshPlaceNamesNow() {
        workScope.launch { placeRefresher.refreshAll(force = true) }
    }
}
