package de.breadcrumbz.app.data.repository

import androidx.room.withTransaction
import de.breadcrumbz.app.data.db.BreadcrumbzDatabase
import de.breadcrumbz.app.data.model.toDomain
import de.breadcrumbz.app.data.model.toEntity
import de.breadcrumbz.app.data.photo.InternalPhotoStore
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.RouteWaypoint
import de.breadcrumbz.app.domain.model.SegmentMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.undo.RowChange
import de.breadcrumbz.app.domain.undo.RowKind
import de.breadcrumbz.app.domain.undo.RowRef
import de.breadcrumbz.app.domain.undo.RowWrite
import de.breadcrumbz.app.domain.undo.TripRows
import de.breadcrumbz.app.domain.undo.planWrites

/** Zurücknehmen und Wiederherstellen in der Datenbank, samt Bilddateien. */
class RoomTripRows(
    private val database: BreadcrumbzDatabase,
    private val photoStore: InternalPhotoStore,
) : TripRows {
    private val tripDao = database.tripDao()
    private val stopDao = database.stopDao()
    private val entryDao = database.entryDao()
    private val photoDao = database.photoDao()
    private val waypointDao = database.waypointDao()
    private val segmentModeDao = database.segmentModeDao()

    override suspend fun find(ref: RowRef): Any? = when (ref.kind) {
        RowKind.TRIP -> tripDao.findById(ref.id)?.toDomain()
        RowKind.STOP -> stopDao.findById(ref.id)?.toDomain()
        RowKind.ENTRY -> entryDao.findById(ref.id)?.toDomain()
        RowKind.PHOTO -> photoDao.findById(ref.id)?.toDomain()
        RowKind.WAYPOINT -> waypointDao.findById(ref.id)?.toDomain()
        RowKind.SEGMENT -> segmentModeDao.findById(ref.id)?.toDomain()
    }

    override suspend fun apply(changes: List<RowChange>): Boolean {
        val removedFiles = mutableListOf<String>()
        val changed = database.withTransaction {
            val now = System.currentTimeMillis()
            val writes = planWrites(changes, ::find)
            writes.forEach { write ->
                when (write) {
                    is RowWrite.Insert -> insert(write.row, now)
                    is RowWrite.Update -> update(write.row, now)
                    is RowWrite.Delete -> {
                        if (write.ref.kind == RowKind.PHOTO) {
                            photoDao.findById(write.ref.id)?.let { removedFiles += it.fileName }
                        }
                        delete(write.ref)
                    }
                }
            }
            writes.isNotEmpty()
        }
        // Bilder erst weglegen, wenn die Datenbank fertig geschrieben ist.
        removedFiles.forEach { photoStore.delete(it) }
        return changed
    }

    private suspend fun insert(row: Any, now: Long) {
        when (row) {
            is Stop -> stopDao.insertIfMissing(row.copy(updatedAt = now).toEntity())
            is Entry -> entryDao.insertIfMissing(row.copy(updatedAt = now).toEntity())
            is Photo -> {
                photoStore.restore(row.fileName)
                // Ohne Bilddatei bliebe nur ein leerer Rahmen zurück.
                if (photoStore.fileFor(row.fileName).exists()) {
                    photoDao.insertIfMissing(row.toEntity())
                }
            }
            is RouteWaypoint -> waypointDao.insertIfMissing(row.toEntity())
            is SegmentMode -> segmentModeDao.insertIfMissing(row.copy(updatedAt = now).toEntity())
        }
    }

    private suspend fun update(row: Any, now: Long) {
        when (row) {
            is Trip -> tripDao.update(row.copy(updatedAt = now).toEntity())
            is Stop -> stopDao.update(row.copy(updatedAt = now).toEntity())
            is Entry -> entryDao.update(row.copy(updatedAt = now).toEntity())
            is Photo -> photoDao.upsert(row.toEntity())
            is RouteWaypoint -> waypointDao.upsert(row.toEntity())
            is SegmentMode -> segmentModeDao.update(row.copy(updatedAt = now).toEntity())
        }
    }

    private suspend fun delete(ref: RowRef) {
        when (ref.kind) {
            RowKind.TRIP -> Unit
            RowKind.STOP -> stopDao.deleteById(ref.id)
            RowKind.ENTRY -> entryDao.deleteAndRelease(ref.id)
            RowKind.PHOTO -> photoDao.deleteById(ref.id)
            RowKind.WAYPOINT -> waypointDao.deleteById(ref.id)
            RowKind.SEGMENT -> segmentModeDao.deleteById(ref.id)
        }
    }
}
