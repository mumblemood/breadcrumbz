package de.breadcrumbz.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import de.breadcrumbz.app.data.model.EntryEntity
import de.breadcrumbz.app.data.model.PhotoEntity
import de.breadcrumbz.app.data.model.PlaceNameEntity
import de.breadcrumbz.app.data.model.RouteSegmentModeEntity
import de.breadcrumbz.app.data.model.RouteWaypointEntity
import de.breadcrumbz.app.data.model.StopEntity
import de.breadcrumbz.app.data.model.TripEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {
    /** Backup-Import: nur einfügen, wenn es die Zeile noch nicht gibt (-1 = schon da). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(row: TripEntity): Long

    @Query("SELECT updatedAt FROM trips WHERE id = :id")
    suspend fun updatedAtOf(id: String): Long?

    @Query("SELECT * FROM trips ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :id")
    fun observeById(id: String): Flow<TripEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(trip: TripEntity)

    /** Nur die Reise selbst ändern – ohne REPLACE bleiben alle Kinder erhalten. */
    @Update
    suspend fun update(trip: TripEntity)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun deleteById(id: String)

    /** null = Reise gibt es nicht. */
    @Query("SELECT isReceived FROM trips WHERE id = :id")
    suspend fun isReceived(id: String): Boolean?

    @Query("SELECT id FROM trips WHERE isReceived = 1")
    suspend fun receivedIds(): List<String>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun findById(id: String): TripEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(trip: TripEntity)
}

@Dao
interface StopDao {
    @Query("SELECT * FROM stops WHERE id = :id")
    suspend fun findById(id: String): StopEntity?

    /** Backup-Import: nur einfügen, wenn es die Zeile noch nicht gibt (-1 = schon da). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(row: StopEntity): Long

    @Query("SELECT updatedAt FROM stops WHERE id = :id")
    suspend fun updatedAtOf(id: String): Long?

    @Query("SELECT * FROM stops WHERE tripId = :tripId ORDER BY sortIndex ASC")
    fun observeForTrip(tripId: String): Flow<List<StopEntity>>

    @Query("SELECT * FROM stops ORDER BY tripId, sortIndex ASC")
    fun observeAll(): Flow<List<StopEntity>>

    /** Neue Pins einfügen – nicht für Änderungen an bestehenden Pins benutzen. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(stop: StopEntity)

    /** Nur die Pin-Zeile ändern – ON DELETE der Kinder darf nicht auslösen. */
    @Update
    suspend fun update(stop: StopEntity)

    @Query("DELETE FROM stops WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COALESCE(MAX(sortIndex), -1) + 1 FROM stops WHERE tripId = :tripId")
    suspend fun nextSortIndex(tripId: String): Int
}

@Dao
interface WaypointDao {
    @Query("SELECT * FROM route_waypoints WHERE id = :id")
    suspend fun findById(id: String): RouteWaypointEntity?

    /** Backup-Import: nur einfügen, wenn es die Zeile noch nicht gibt (-1 = schon da). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(row: RouteWaypointEntity): Long

    @Query("SELECT * FROM route_waypoints WHERE tripId = :tripId ORDER BY sortIndex ASC")
    fun observeForTrip(tripId: String): Flow<List<RouteWaypointEntity>>

    @Query("SELECT * FROM route_waypoints ORDER BY tripId, sortIndex ASC")
    fun observeAll(): Flow<List<RouteWaypointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(waypoint: RouteWaypointEntity)

    @Query("DELETE FROM route_waypoints WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COALESCE(MAX(sortIndex), -1) + 1 FROM route_waypoints WHERE tripId = :tripId")
    suspend fun nextSortIndex(tripId: String): Int
}

@Dao
interface SegmentModeDao {
    @Query("SELECT * FROM route_segment_modes WHERE id = :id")
    suspend fun findById(id: String): RouteSegmentModeEntity?

    /** Backup-Import: nur einfügen, wenn es die Zeile noch nicht gibt (-1 = schon da). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(row: RouteSegmentModeEntity): Long

    @Query("SELECT updatedAt FROM route_segment_modes WHERE id = :id")
    suspend fun updatedAtOf(id: String): Long?

    @Update
    suspend fun update(mode: RouteSegmentModeEntity)

    @Query("SELECT * FROM route_segment_modes WHERE tripId = :tripId")
    fun observeForTrip(tripId: String): Flow<List<RouteSegmentModeEntity>>

    @Query("SELECT * FROM route_segment_modes ORDER BY tripId, id")
    fun observeAll(): Flow<List<RouteSegmentModeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mode: RouteSegmentModeEntity)

    @Query("DELETE FROM route_segment_modes WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun findById(id: String): EntryEntity?

    /** Backup-Import: nur einfügen, wenn es die Zeile noch nicht gibt (-1 = schon da). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(row: EntryEntity): Long

    @Query("SELECT updatedAt FROM entries WHERE id = :id")
    suspend fun updatedAtOf(id: String): Long?

    /** Nur diese Zeile ändern – für den Backup-Import ohne REPLACE. */
    @Update
    suspend fun update(entry: EntryEntity)

    @Query("SELECT * FROM entries WHERE stopId = :stopId ORDER BY sortIndex ASC")
    fun observeForStop(stopId: String): Flow<List<EntryEntity>>

    /** Alle Einträge der Reise – auch die ohne Stopp. */
    @Query("SELECT * FROM entries WHERE tripId = :tripId ORDER BY createdAt ASC")
    fun observeForTrip(tripId: String): Flow<List<EntryEntity>>

    @Query("SELECT * FROM entries ORDER BY tripId, sortIndex ASC")
    fun observeAll(): Flow<List<EntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: EntryEntity)

    @Query("SELECT pageDecor FROM entries WHERE id = :id")
    suspend fun pageDecorOf(id: String): String?

    @Query("UPDATE entries SET pageDecor = :decor, updatedAt = :now WHERE id = :id")
    suspend fun setPageDecor(id: String, decor: String, now: Long)

    /**
     * Speichert Titel, Text, Zeit und Ort. Die Sticker bleiben, wie sie gerade
     * in der Datenbank stehen: Ein paralleler, älterer Stand des Eintrags kann
     * frisch geklebte Sticker so nie überschreiben.
     */
    @Transaction
    suspend fun upsertKeepingDecor(entry: EntryEntity) {
        upsert(entry.copy(pageDecor = pageDecorOf(entry.id) ?: entry.pageDecor))
    }

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE photos SET entryId = NULL WHERE entryId = :id")
    suspend fun releasePhotos(id: String)

    @Query("UPDATE stops SET entryId = NULL WHERE entryId = :id")
    suspend fun releaseStops(id: String)

    /** Fotos und Pins gehören danach zu keinem Eintrag mehr und bleiben sichtbar. */
    @Transaction
    suspend fun deleteAndRelease(id: String) {
        releasePhotos(id)
        releaseStops(id)
        deleteById(id)
    }

    @Query(
        "UPDATE photos SET entryId = NULL WHERE tripId = :tripId AND entryId IS NOT NULL " +
            "AND entryId NOT IN (SELECT id FROM entries)",
    )
    suspend fun releaseLostPhotos(tripId: String)

    @Query(
        "UPDATE stops SET entryId = NULL WHERE tripId = :tripId AND entryId IS NOT NULL " +
            "AND entryId NOT IN (SELECT id FROM entries)",
    )
    suspend fun releaseLostStops(tripId: String)

    @Query("SELECT COALESCE(MAX(sortIndex), -1) + 1 FROM entries WHERE tripId = :tripId")
    suspend fun nextSortIndex(tripId: String): Int
}

@Dao
interface PhotoDao {
    /** Backup-Import: nur einfügen, wenn es die Zeile noch nicht gibt (-1 = schon da). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(row: PhotoEntity): Long

    @Query("SELECT * FROM photos WHERE tripId = :tripId ORDER BY sortIndex ASC")
    fun observeForTrip(tripId: String): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos ORDER BY tripId, sortIndex ASC")
    fun observeAll(): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun findById(id: String): PhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(photo: PhotoEntity)

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT fileName FROM photos WHERE tripId = :tripId")
    suspend fun fileNamesForTrip(tripId: String): List<String>

    @Query("SELECT COALESCE(MAX(sortIndex), -1) + 1 FROM photos WHERE tripId = :tripId")
    suspend fun nextSortIndex(tripId: String): Int
}

@Dao
interface PlaceNameDao {
    @Query("SELECT * FROM place_names ORDER BY `key` ASC")
    fun observeAll(): Flow<List<PlaceNameEntity>>

    @Query("SELECT * FROM place_names WHERE `key` = :key")
    suspend fun find(key: String): PlaceNameEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(place: PlaceNameEntity)
}
