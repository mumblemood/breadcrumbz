package de.breadcrumbz.app.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val startDate: Long?,
    val endDate: Long?,
    val coverPhotoId: String?,
    val overlayMode: String,
    @ColumnInfo(defaultValue = "CAR")
    val defaultTransportMode: String,
    @ColumnInfo(defaultValue = "AUTO")
    val routeMode: String,
    /** true = Titel wurde noch nicht vom Nutzer gesetzt („neue Reise“). */
    @ColumnInfo(defaultValue = "0")
    val titleIsAuto: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    /** v14: Reise wurde von jemand anderem empfangen – nur ansehen. */
    @ColumnInfo(defaultValue = "0")
    val isReceived: Boolean = false,
    /** v14: Name, den der Absender beim Verschicken angegeben hat. */
    val receivedFrom: String? = null,
    /** v14: Zeitpunkt des Empfangs. */
    val receivedAt: Long? = null,
    /** v20: eigenes Aussehen der Reise, null = wie die App. */
    val theme: String? = null,
    /** v20: eigene Schrift der Reise, null = passend zum Theme. */
    val font: String? = null,
    /** v24: eigene Farben der Reise, null = Farben des Themes. */
    val colors: String? = null,
)

@Entity(
    tableName = "stops",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tripId"), Index("tripId", "sortIndex")],
)
data class StopEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val entryId: String?,
    @ColumnInfo(defaultValue = "0")
    val isArrivalDeparture: Boolean = false,
    /** Häkchen am Pin: erscheint der Pin in der Zeitleiste? */
    @ColumnInfo(defaultValue = "1")
    val showInTimeline: Boolean = true,
    /** v19: Parkplatz – nach einer Wanderung führt die Route hierher zurück. */
    @ColumnInfo(defaultValue = "0")
    val isParking: Boolean = false,
    val title: String,
    val latitude: Double,
    val longitude: Double,
    val sortIndex: Int,
    val visitedAt: Long?,
    val source: String,
    val distanceFromPreviousMeters: Double?,
    val distanceSource: String?,
    val distanceUpdatedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Verkehrsmittel pro Reiseabschnitt. Der Schlüssel besteht aus beiden Pins,
 * damit eine neue Reihenfolge automatisch einen neuen Abschnitt ergibt.
 */
@Entity(
    tableName = "route_segment_modes",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tripId")],
)
data class RouteSegmentModeEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val fromStopId: String,
    val toStopId: String,
    val mode: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** ROADS / ALL_PATHS / DIRECT oder null (automatisch). Seit DB v16. */
    val routing: String? = null,
    /** Linie auf der Karte ausgeblendet. Seit DB v22. */
    @ColumnInfo(defaultValue = "0")
    val hidden: Boolean = false,
    /** Transit: zählt getrennt von der Reise. Seit DB v23. */
    @ColumnInfo(defaultValue = "0")
    val transit: Boolean = false,
)

/**
 * Einträge bleiben auch ohne Stopp erhalten. Deshalb gehören sie direkt zur
 * Reise; der Stopp ist nur eine optionale Verknüpfung.
 */
@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = StopEntity::class,
            parentColumns = ["id"],
            childColumns = ["stopId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("tripId"), Index("stopId"), Index("tripId", "sortIndex")],
)
data class EntryEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val stopId: String?,
    /** v9: eigene Zeit des Eintrags; alte Einträge bleiben ohne Zeit. */
    val entryAt: Long? = null,
    val title: String,
    val body: String,
    val sortIndex: Int,
    val createdAt: Long,
    val updatedAt: Long,
    /** v10: Zeit/Ort stammen aus dem ersten Foto (kursiv mit Hinweis). */
    @ColumnInfo(defaultValue = "0")
    val timeFromPhoto: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val placeFromPhoto: Boolean = false,
    /** v21: Sticker und freie Texte auf der Seite (JSON, siehe PageDecor). */
    @ColumnInfo(defaultValue = "")
    val pageDecor: String = "",
)

@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = StopEntity::class,
            parentColumns = ["id"],
            childColumns = ["stopId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("tripId"), Index("stopId")],
)
data class PhotoEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    val stopId: String?,
    val entryId: String?,
    val fileName: String,
    val mimeType: String,
    val capturedAt: Long?,
    val latitude: Double?,
    val longitude: Double?,
    val caption: String,
    val sortIndex: Int,
    val createdAt: Long,
    /** v17: Ort stammt nicht aus dem Foto, sondern wurde aus der Reise geschätzt. */
    @ColumnInfo(defaultValue = "0")
    val locationEstimated: Boolean = false,
    /** v18: Zeit und Ort beim Import, damit man Änderungen zurücknehmen kann. */
    val originalCapturedAt: Long? = null,
    val originalLatitude: Double? = null,
    val originalLongitude: Double? = null,
)

/**
 * Selbst gesetzter Punkt auf der Reiselinie (Datenbank ab Version 11).
 * Er ist kein Pin: er erscheint nicht als Marker und nicht in der Zeitleiste.
 */
@Entity(
    tableName = "route_waypoints",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tripId"), Index("tripId", "sortIndex")],
)
data class RouteWaypointEntity(
    @PrimaryKey val id: String,
    val tripId: String,
    /** Abschnitt, in dem der Punkt liegt (Ankunfts-Pin). */
    val afterStopId: String?,
    val latitude: Double,
    val longitude: Double,
    val sortIndex: Int,
    val createdAt: Long,
)

/** Lokaler Cache für gefunden Ortsnamen, damit nicht bei jedem Stopp online gefragt wird. */
@Entity(tableName = "place_names")
data class PlaceNameEntity(
    @PrimaryKey val key: String,
    val name: String,
    val createdAt: Long,
)
