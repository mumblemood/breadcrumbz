package de.breadcrumbz.app.data.model

import de.breadcrumbz.app.domain.model.DistanceSource
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.OverlayMode
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.RouteChoice
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.RouteWaypoint
import de.breadcrumbz.app.domain.model.SegmentMode
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.model.TripLook

private inline fun <reified T : Enum<T>> enumValue(name: String?, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: fallback

fun TripEntity.toDomain() = Trip(
    id = id,
    title = title,
    description = description,
    startDate = startDate,
    endDate = endDate,
    coverPhotoId = coverPhotoId,
    overlayMode = enumValue(overlayMode, OverlayMode.STANDARD),
    defaultTransportMode = enumValue(defaultTransportMode, TransportMode.CAR),
    routeMode = enumValue(routeMode, RouteMode.AUTO),
    titleIsAuto = titleIsAuto,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isReceived = isReceived,
    receivedFrom = receivedFrom,
    receivedAt = receivedAt,
    look = TripLook(theme = theme, font = font, colors = colors),
)

fun Trip.toEntity() = TripEntity(
    id = id,
    title = title,
    description = description,
    startDate = startDate,
    endDate = endDate,
    coverPhotoId = coverPhotoId,
    overlayMode = overlayMode.name,
    defaultTransportMode = defaultTransportMode.name,
    routeMode = routeMode.name,
    titleIsAuto = titleIsAuto,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isReceived = isReceived,
    receivedFrom = receivedFrom,
    receivedAt = receivedAt,
    theme = look.theme,
    font = look.font,
    colors = look.colors,
)

fun StopEntity.toDomain() = Stop(
    id = id,
    tripId = tripId,
    entryId = entryId,
    isArrivalDeparture = isArrivalDeparture,
    showInTimeline = showInTimeline,
    isParking = isParking,
    title = title,
    latitude = latitude,
    longitude = longitude,
    sortIndex = sortIndex,
    visitedAt = visitedAt,
    source = enumValue(source, StopSource.MANUAL),
    distanceFromPreviousMeters = distanceFromPreviousMeters,
    distanceSource = distanceSource?.let { enumValue<DistanceSource>(it, DistanceSource.STRAIGHT) },
    distanceUpdatedAt = distanceUpdatedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun Stop.toEntity() = StopEntity(
    id = id,
    tripId = tripId,
    entryId = entryId,
    isArrivalDeparture = isArrivalDeparture,
    showInTimeline = showInTimeline,
    isParking = isParking,
    title = title,
    latitude = latitude,
    longitude = longitude,
    sortIndex = sortIndex,
    visitedAt = visitedAt,
    source = source.name,
    distanceFromPreviousMeters = distanceFromPreviousMeters,
    distanceSource = distanceSource?.name,
    distanceUpdatedAt = distanceUpdatedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun RouteWaypointEntity.toDomain() = RouteWaypoint(
    id = id,
    tripId = tripId,
    afterStopId = afterStopId,
    latitude = latitude,
    longitude = longitude,
    sortIndex = sortIndex,
    createdAt = createdAt,
)

fun RouteWaypoint.toEntity() = RouteWaypointEntity(
    id = id,
    tripId = tripId,
    afterStopId = afterStopId,
    latitude = latitude,
    longitude = longitude,
    sortIndex = sortIndex,
    createdAt = createdAt,
)

fun EntryEntity.toDomain() = Entry(
    id = id,
    tripId = tripId,
    stopId = stopId,
    entryAt = entryAt,
    title = title,
    body = body,
    sortIndex = sortIndex,
    createdAt = createdAt,
    updatedAt = updatedAt,
    timeFromPhoto = timeFromPhoto,
    placeFromPhoto = placeFromPhoto,
    pageDecor = pageDecor,
)

fun Entry.toEntity() = EntryEntity(
    id = id,
    tripId = tripId,
    stopId = stopId,
    entryAt = entryAt,
    title = title,
    body = body,
    sortIndex = sortIndex,
    createdAt = createdAt,
    updatedAt = updatedAt,
    timeFromPhoto = timeFromPhoto,
    placeFromPhoto = placeFromPhoto,
    pageDecor = pageDecor,
)

fun PhotoEntity.toDomain() = Photo(
    id = id,
    tripId = tripId,
    stopId = stopId,
    entryId = entryId,
    fileName = fileName,
    mimeType = mimeType,
    capturedAt = capturedAt,
    latitude = latitude,
    longitude = longitude,
    caption = caption,
    sortIndex = sortIndex,
    createdAt = createdAt,
    locationEstimated = locationEstimated,
    originalCapturedAt = originalCapturedAt,
    originalLatitude = originalLatitude,
    originalLongitude = originalLongitude,
)

fun Photo.toEntity() = PhotoEntity(
    id = id,
    tripId = tripId,
    stopId = stopId,
    entryId = entryId,
    fileName = fileName,
    mimeType = mimeType,
    capturedAt = capturedAt,
    latitude = latitude,
    longitude = longitude,
    caption = caption,
    sortIndex = sortIndex,
    createdAt = createdAt,
    locationEstimated = locationEstimated,
    originalCapturedAt = originalCapturedAt,
    originalLatitude = originalLatitude,
    originalLongitude = originalLongitude,
)

fun RouteSegmentModeEntity.toDomain() = SegmentMode(
    id = id,
    tripId = tripId,
    fromStopId = fromStopId,
    toStopId = toStopId,
    mode = enumValue(mode, TransportMode.CAR),
    createdAt = createdAt,
    updatedAt = updatedAt,
    routing = routing?.let { name -> RouteChoice.entries.firstOrNull { it.name == name } },
    hidden = hidden,
    transit = transit,
)

fun SegmentMode.toEntity() = RouteSegmentModeEntity(
    id = id,
    tripId = tripId,
    fromStopId = fromStopId,
    toStopId = toStopId,
    mode = mode.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    routing = routing?.name,
    hidden = hidden,
    transit = transit,
)
