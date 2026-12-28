package de.breadcrumbz.app.state

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.RouteWaypoint
import de.breadcrumbz.app.domain.model.SegmentMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.repository.BreadcrumbzRepository
import de.breadcrumbz.app.domain.undo.RowChange
import de.breadcrumbz.app.domain.undo.RowKind
import de.breadcrumbz.app.domain.undo.RowRef
import de.breadcrumbz.app.domain.undo.TripRows
import de.breadcrumbz.app.domain.undo.UndoAction
import de.breadcrumbz.app.domain.undo.UndoHistory
import kotlinx.coroutines.flow.first
import kotlin.coroutines.coroutineContext

/**
 * Schreibt mit, was eine Handlung an der Reise ändert, damit sie sich
 * zurücknehmen lässt. Verglichen wird, was wirklich in der Datenbank steht.
 *
 * Nur Änderungen innerhalb von [UndoHistory.record] werden gemerkt;
 * automatische Aufräumarbeiten laufen unbemerkt durch.
 */
class UndoRepository(
    private val delegate: BreadcrumbzRepository,
    private val rows: TripRows,
    private val history: UndoHistory,
    private val tripId: String,
) : BreadcrumbzRepository by delegate {

    private suspend fun <T> tracked(vararg refs: RowRef, write: suspend () -> T): T {
        val action = coroutineContext[UndoAction] ?: return write()
        val before = refs.map { rows.find(it) }
        val result = write()
        history.note(
            action,
            refs.mapIndexed { index, ref -> RowChange(ref, before[index], rows.find(ref)) },
        )
        return result
    }

    /** Neue Zeile: ihre Kennung steht erst nach dem Schreiben fest. */
    private suspend fun noteCreated(ref: RowRef) {
        val action = coroutineContext[UndoAction] ?: return
        history.note(action, listOf(RowChange(ref, null, rows.find(ref))))
    }

    override suspend fun updateTrip(trip: Trip) =
        tracked(RowRef(RowKind.TRIP, trip.id)) { delegate.updateTrip(trip) }

    override suspend fun setCoverPhoto(tripId: String, photoId: String) =
        tracked(RowRef(RowKind.TRIP, tripId)) { delegate.setCoverPhoto(tripId, photoId) }

    override suspend fun clearCoverPhoto(tripId: String) =
        tracked(RowRef(RowKind.TRIP, tripId)) { delegate.clearCoverPhoto(tripId) }

    override suspend fun addStop(
        tripId: String,
        title: String,
        latitude: Double,
        longitude: Double,
        visitedAt: Long?,
        source: StopSource,
    ): Stop = delegate.addStop(tripId, title, latitude, longitude, visitedAt, source)
        .also { noteCreated(RowRef(RowKind.STOP, it.id)) }

    override suspend fun updateStop(stop: Stop) =
        tracked(RowRef(RowKind.STOP, stop.id)) { delegate.updateStop(stop) }

    override suspend fun deleteStop(id: String) {
        // Die Datenbank trennt Einträge und Fotos dabei vom Pin.
        val linked = delegate.observeEntriesForTrip(tripId).first()
            .filter { it.stopId == id }.map { RowRef(RowKind.ENTRY, it.id) } +
            delegate.observePhotos(tripId).first()
                .filter { it.stopId == id }.map { RowRef(RowKind.PHOTO, it.id) }
        tracked(RowRef(RowKind.STOP, id), *linked.toTypedArray()) { delegate.deleteStop(id) }
    }

    override suspend fun addWaypoint(
        tripId: String,
        afterStopId: String?,
        latitude: Double,
        longitude: Double,
    ): RouteWaypoint = delegate.addWaypoint(tripId, afterStopId, latitude, longitude)
        .also { noteCreated(RowRef(RowKind.WAYPOINT, it.id)) }

    override suspend fun updateWaypoint(waypoint: RouteWaypoint) =
        tracked(RowRef(RowKind.WAYPOINT, waypoint.id)) { delegate.updateWaypoint(waypoint) }

    override suspend fun deleteWaypoint(id: String) =
        tracked(RowRef(RowKind.WAYPOINT, id)) { delegate.deleteWaypoint(id) }

    override suspend fun upsertSegmentMode(mode: SegmentMode) =
        tracked(RowRef(RowKind.SEGMENT, mode.id)) { delegate.upsertSegmentMode(mode) }

    override suspend fun deleteSegmentMode(id: String) =
        tracked(RowRef(RowKind.SEGMENT, id)) { delegate.deleteSegmentMode(id) }

    override suspend fun addEntry(
        tripId: String,
        stopId: String?,
        title: String,
        body: String,
    ): Entry = delegate.addEntry(tripId, stopId, title, body)
        .also { noteCreated(RowRef(RowKind.ENTRY, it.id)) }

    override suspend fun updateEntry(entry: Entry) =
        tracked(RowRef(RowKind.ENTRY, entry.id)) { delegate.updateEntry(entry) }

    override suspend fun setPageDecor(entryId: String, decor: String) =
        tracked(RowRef(RowKind.ENTRY, entryId)) { delegate.setPageDecor(entryId, decor) }

    override suspend fun deleteEntry(id: String) {
        // Fotos und Pins des Eintrags stehen danach für sich.
        val linked = delegate.observeStops(tripId).first()
            .filter { it.entryId == id }.map { RowRef(RowKind.STOP, it.id) } +
            delegate.observePhotos(tripId).first()
                .filter { it.entryId == id }.map { RowRef(RowKind.PHOTO, it.id) }
        tracked(RowRef(RowKind.ENTRY, id), *linked.toTypedArray()) { delegate.deleteEntry(id) }
    }

    override suspend fun insertPhoto(photo: Photo) =
        tracked(RowRef(RowKind.PHOTO, photo.id)) { delegate.insertPhoto(photo) }

    override suspend fun updatePhoto(photo: Photo) =
        tracked(RowRef(RowKind.PHOTO, photo.id)) { delegate.updatePhoto(photo) }

    override suspend fun deletePhoto(id: String) =
        tracked(RowRef(RowKind.PHOTO, id)) { delegate.deletePhoto(id) }
}
