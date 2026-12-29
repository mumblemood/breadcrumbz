package de.breadcrumbz.app.domain.undo

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.RouteWaypoint
import de.breadcrumbz.app.domain.model.SegmentMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.Trip

/**
 * Bestandteile einer Reise, die sich zurücknehmen lassen. Die Reihenfolge ist
 * die zum Einfügen: Pins vor Einträgen und Fotos, die auf sie verweisen.
 */
enum class RowKind { TRIP, STOP, ENTRY, PHOTO, WAYPOINT, SEGMENT }

data class RowRef(val kind: RowKind, val id: String)

/**
 * Eine Zeile vor und nach einer Änderung. [before] null = neu angelegt,
 * [after] null = gelöscht. Der Typ passt immer zu [RowRef.kind].
 */
data class RowChange(val ref: RowRef, val before: Any?, val after: Any?) {
    fun reversed() = RowChange(ref, before = after, after = before)

    val isEmpty: Boolean get() = withoutStamp(before) == withoutStamp(after)
}

/** Was in der Datenbank zu tun ist. */
sealed interface RowWrite {
    val ref: RowRef

    data class Insert(override val ref: RowRef, val row: Any) : RowWrite
    data class Update(override val ref: RowRef, val row: Any) : RowWrite
    data class Delete(override val ref: RowRef) : RowWrite
}

/** Zugriff auf einzelne Zeilen einer Reise. */
interface TripRows {
    suspend fun find(ref: RowRef): Any?

    /** Führt die Änderungen ganz oder gar nicht aus. false = es gab nichts zu tun. */
    suspend fun apply(changes: List<RowChange>): Boolean
}

/** Die Änderungszeit allein zählt nicht als Änderung. */
private fun withoutStamp(row: Any?): Any? = when (row) {
    is Trip -> row.copy(updatedAt = 0)
    is Stop -> row.copy(updatedAt = 0)
    is Entry -> row.copy(updatedAt = 0)
    is SegmentMode -> row.copy(updatedAt = 0)
    else -> row
}

/**
 * Plant, wie [changes] auf den jetzigen Stand angewendet werden.
 *
 * Bei geänderten Zeilen werden nur die Felder angefasst, die sich in diesem
 * Schritt geändert haben. Alles andere behält seinen heutigen Wert, z. B. ein
 * Text, der inzwischen geschrieben wurde. Verweise auf Pins, Einträge oder
 * Fotos, die es nicht mehr gibt, werden leer statt ungültig.
 */
suspend fun planWrites(
    changes: List<RowChange>,
    find: suspend (RowRef) -> Any?,
): List<RowWrite> {
    val deletes = mutableListOf<RowWrite.Delete>()
    val upserts = mutableListOf<RowWrite>()
    for (change in changes) {
        val from = change.before
        val to = change.after
        val current = find(change.ref)
        when {
            // Eine Reise selbst wird hier nie angelegt oder gelöscht.
            change.ref.kind == RowKind.TRIP && (from == null || to == null || current == null) -> Unit
            to == null -> if (current != null) deletes.add(RowWrite.Delete(change.ref))
            from == null -> if (current == null) upserts.add(RowWrite.Insert(change.ref, to))
            current != null -> {
                val merged = mergeRow(from, to, current)
                if (merged != current) upserts.add(RowWrite.Update(change.ref, merged))
            }
        }
    }
    val deleted = deletes.map { it.ref }.toSet()
    val inserted = upserts.filterIsInstance<RowWrite.Insert>().map { it.ref }.toSet()
    suspend fun link(kind: RowKind, id: String?): String? {
        val ref = RowRef(kind, id ?: return null)
        return id.takeIf { ref in inserted || (ref !in deleted && find(ref) != null) }
    }
    suspend fun linked(row: Any): Any = when (row) {
        is Trip -> row.copy(coverPhotoId = link(RowKind.PHOTO, row.coverPhotoId))
        is Stop -> row.copy(entryId = link(RowKind.ENTRY, row.entryId))
        is Entry -> row.copy(stopId = link(RowKind.STOP, row.stopId))
        is Photo -> row.copy(
            stopId = link(RowKind.STOP, row.stopId),
            entryId = link(RowKind.ENTRY, row.entryId),
        )
        else -> row
    }
    return upserts.sortedBy { it.ref.kind }.map { write ->
        when (write) {
            is RowWrite.Insert -> write.copy(row = linked(write.row))
            is RowWrite.Update -> write.copy(row = linked(write.row))
            is RowWrite.Delete -> write
        }
    } + deletes.sortedByDescending { it.ref.kind }
}

/** In diesem Schritt geändert → neuer Wert, sonst bleibt der heutige. */
private fun <T> pick(from: T, to: T, current: T): T = if (from == to) current else to

private fun mergeRow(from: Any, to: Any, current: Any): Any = when {
    from is Trip && to is Trip && current is Trip -> current.copy(
        title = pick(from.title, to.title, current.title),
        titleIsAuto = pick(from.titleIsAuto, to.titleIsAuto, current.titleIsAuto),
        description = pick(from.description, to.description, current.description),
        startDate = pick(from.startDate, to.startDate, current.startDate),
        endDate = pick(from.endDate, to.endDate, current.endDate),
        coverPhotoId = pick(from.coverPhotoId, to.coverPhotoId, current.coverPhotoId),
        overlayMode = pick(from.overlayMode, to.overlayMode, current.overlayMode),
        defaultTransportMode = pick(
            from.defaultTransportMode, to.defaultTransportMode, current.defaultTransportMode,
        ),
        routeMode = pick(from.routeMode, to.routeMode, current.routeMode),
        look = pick(from.look, to.look, current.look),
    )
    from is Stop && to is Stop && current is Stop -> current.copy(
        entryId = pick(from.entryId, to.entryId, current.entryId),
        isArrivalDeparture = pick(
            from.isArrivalDeparture, to.isArrivalDeparture, current.isArrivalDeparture,
        ),
        showInTimeline = pick(from.showInTimeline, to.showInTimeline, current.showInTimeline),
        isParking = pick(from.isParking, to.isParking, current.isParking),
        title = pick(from.title, to.title, current.title),
        latitude = pick(from.latitude, to.latitude, current.latitude),
        longitude = pick(from.longitude, to.longitude, current.longitude),
        sortIndex = pick(from.sortIndex, to.sortIndex, current.sortIndex),
        visitedAt = pick(from.visitedAt, to.visitedAt, current.visitedAt),
    )
    from is Entry && to is Entry && current is Entry -> current.copy(
        stopId = pick(from.stopId, to.stopId, current.stopId),
        entryAt = pick(from.entryAt, to.entryAt, current.entryAt),
        title = pick(from.title, to.title, current.title),
        body = pick(from.body, to.body, current.body),
        sortIndex = pick(from.sortIndex, to.sortIndex, current.sortIndex),
        timeFromPhoto = pick(from.timeFromPhoto, to.timeFromPhoto, current.timeFromPhoto),
        placeFromPhoto = pick(from.placeFromPhoto, to.placeFromPhoto, current.placeFromPhoto),
        pageDecor = pick(from.pageDecor, to.pageDecor, current.pageDecor),
    )
    from is Photo && to is Photo && current is Photo -> current.copy(
        stopId = pick(from.stopId, to.stopId, current.stopId),
        entryId = pick(from.entryId, to.entryId, current.entryId),
        capturedAt = pick(from.capturedAt, to.capturedAt, current.capturedAt),
        latitude = pick(from.latitude, to.latitude, current.latitude),
        longitude = pick(from.longitude, to.longitude, current.longitude),
        caption = pick(from.caption, to.caption, current.caption),
        sortIndex = pick(from.sortIndex, to.sortIndex, current.sortIndex),
        locationEstimated = pick(
            from.locationEstimated, to.locationEstimated, current.locationEstimated,
        ),
    )
    from is RouteWaypoint && to is RouteWaypoint && current is RouteWaypoint -> current.copy(
        afterStopId = pick(from.afterStopId, to.afterStopId, current.afterStopId),
        latitude = pick(from.latitude, to.latitude, current.latitude),
        longitude = pick(from.longitude, to.longitude, current.longitude),
        sortIndex = pick(from.sortIndex, to.sortIndex, current.sortIndex),
    )
    from is SegmentMode && to is SegmentMode && current is SegmentMode -> current.copy(
        mode = pick(from.mode, to.mode, current.mode),
        routing = pick(from.routing, to.routing, current.routing),
        hidden = pick(from.hidden, to.hidden, current.hidden),
        transit = pick(from.transit, to.transit, current.transit),
    )
    else -> current
}
