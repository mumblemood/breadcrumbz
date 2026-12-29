package de.breadcrumbz.app.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.breadcrumbz.app.data.photo.InternalPhotoStore
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.SegmentMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.Trip
import de.breadcrumbz.app.domain.repository.BreadcrumbzRepository
import de.breadcrumbz.app.domain.util.chronologicalStops
import de.breadcrumbz.app.domain.util.content
import de.breadcrumbz.app.domain.util.legKeys
import de.breadcrumbz.app.domain.util.transitRuns
import de.breadcrumbz.app.domain.util.tripKilometers
import de.breadcrumbz.app.domain.util.routeVisits
import de.breadcrumbz.app.domain.util.tripTimeRange
import de.breadcrumbz.app.domain.util.VisitedPlace
import de.breadcrumbz.app.domain.util.visibleRuns
import de.breadcrumbz.app.domain.util.visitedPlaces
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Eine Reise plus die Werte, die die App aus ihren Inhalten ableitet. */
data class TripOverview(
    val trip: Trip,
    /** Frühester Zeitpunkt aus Fotos, Pins und Einträgen. */
    val startDate: Long?,
    /** Spätester Zeitpunkt aus Fotos, Pins und Einträgen. */
    val endDate: Long?,
    /** Erster bekannter Ortsname der Reise. */
    val place: String?,
    val coverPhoto: Photo?,
    /** Pins der Reise in Reihenfolge (ohne An-/Abreise) – für die Kartenskizze. */
    val routePoints: List<Pair<Double, Double>> = emptyList(),
    /** Luftlinie wie auf dem Kartenbildschirm: ohne An-/Abreise und ohne Transit. */
    val distanceKm: Double = 0.0,
    /** Alle Pins in Reisereihenfolge (mit An-/Abreise) – für die echte Mini-Karte. */
    val routeStops: List<Stop> = emptyList(),
    /** Pins, die den Ausschnitt der Mini-Karte bestimmen: ohne An-/Abreise und Umstiege. */
    val focusStops: List<Stop> = emptyList(),
    /** Dieselben Pins ohne An-/Abreise, an ausgeblendeten Abschnitten getrennt. */
    val routeRuns: List<List<Stop>> = emptyList(),
    /** Pins und Fotos der Reise – daraus entstehen die Länder der Weltkarte. */
    val visitedPlaces: List<VisitedPlace> = emptyList(),
)

class TripsViewModel(
    private val repository: BreadcrumbzRepository,
    private val photoStore: InternalPhotoStore,
) : ViewModel() {

    /**
     * Zeitraum und Ort kommen aus den Inhalten: Foto-Aufnahmezeit, Pin-Besuch,
     * Eintragszeit und dem ersten Ortsnamen. Manuell gesetzte Werte behalten
     * Vorrang, damit nichts verloren geht.
     */
    val overviews = combine(
        repository.observeTrips(),
        repository.observeAllStops(),
        repository.observeAllEntries(),
        repository.observeAllPhotos(),
        repository.observeAllSegmentModes(),
    ) { trips: List<Trip>, stops: List<Stop>, entries: List<Entry>, photos: List<Photo>,
        modes: List<SegmentMode>, ->
        trips.map { trip ->
            val tripStops = stops.filter { it.tripId == trip.id }
                .sortedBy { it.visitedAt ?: it.createdAt }
            val tripEntries = entries.filter { it.tripId == trip.id }
            val tripPhotos = photos.filter { it.tripId == trip.id }

            // An-/Abreise-Pins und ihre Inhalte zählen nicht zur Gesamtreise.
            val range = tripTimeRange(tripStops, tripEntries, tripPhotos)
            val tripModes = modes.filter { it.tripId == trip.id }
            val stored = tripModes.associate { it.id to it.mode }
            // Mit Rückwegen zum Parkplatz, wie auf dem Kartenbildschirm.
            val visits = routeVisits(
                chronologicalStops(tripStops, tripEntries, tripPhotos),
                stored, trip.defaultTransportMode,
            )
            val ordered = visits.filterNot { it.isArrivalDeparture }
            val transit = transitRuns(
                visits, tripModes.filter { it.transit }.mapTo(mutableSetOf()) { it.id },
                tripEntries, tripPhotos,
            )
            val transfers = transit.content.stopIds

            TripOverview(
                trip = trip,
                startDate = trip.startDate ?: range.first,
                endDate = trip.endDate ?: range.second,
                // An-/Abreise gehören nicht zur Gesamtansicht der Reise.
                place = tripStops.firstOrNull {
                    !it.isArrivalDeparture && it.title.isNotBlank()
                }?.title,
                coverPhoto = tripPhotos.firstOrNull { it.id == trip.coverPhotoId },
                routePoints = ordered.map { it.latitude to it.longitude },
                distanceKm = tripKilometers(visits, transit.legKeys),
                routeStops = visits,
                focusStops = ordered.filterNot { it.id in transfers }.ifEmpty { visits },
                routeRuns = visibleRuns(
                    visits, tripModes.filter { it.hidden }.mapTo(mutableSetOf()) { it.id },
                ),
                visitedPlaces = visitedPlaces(tripStops, tripEntries, tripPhotos, transit),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Aussehen aller Reisen. Bleibt auch bei offener Reise aktuell, ohne dafür
     * wie [overviews] alle Pins und Fotos neu zu rechnen.
     */
    val tripLooks = repository.observeTrips()
        .map { trips -> trips.associate { it.id to it.look } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun photoPath(fileName: String): String = photoStore.fileFor(fileName).absolutePath

    /** Neue Reise direkt anlegen und sofort die Karte öffnen – ohne Dialog. */
    fun createTrip(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val trip = repository.createTrip(
                title = "Neue Reise",
                titleIsAuto = true,
            )
            onCreated(trip.id)
        }
    }

    fun saveTrip(
        id: String?,
        title: String,
        description: String,
        startDate: Long?,
        endDate: Long?,
        transportMode: TransportMode,
    ) {
        if (title.isBlank()) return
        viewModelScope.launch {
            if (id == null) {
                repository.createTrip(
                    title = title.trim(),
                    description = description.trim(),
                    startDate = startDate,
                    endDate = endDate,
                    defaultTransportMode = transportMode,
                )
            } else {
                val trip = repository.observeTrips().first().firstOrNull { it.id == id }
                if (trip != null) {
                    repository.updateTrip(
                        trip.copy(
                            title = title.trim(),
                            description = description.trim(),
                            startDate = startDate,
                            endDate = endDate,
                            defaultTransportMode = transportMode,
                            titleIsAuto = title.trim() == trip.title && trip.titleIsAuto,
                        ),
                    )
                }
            }
        }
    }

    fun setCoverPhoto(tripId: String, photoId: String) {
        viewModelScope.launch {
            repository.setCoverPhoto(tripId, photoId)
        }
    }

    fun deleteTrip(id: String) {
        viewModelScope.launch {
            repository.deleteTrip(id)
        }
    }
}
