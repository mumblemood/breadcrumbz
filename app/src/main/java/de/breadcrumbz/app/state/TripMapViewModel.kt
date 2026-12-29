package de.breadcrumbz.app.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.breadcrumbz.app.data.photo.ImportedPhoto
import de.breadcrumbz.app.data.photo.InternalPhotoStore
import de.breadcrumbz.app.data.photo.PhotoFingerprint
import de.breadcrumbz.app.data.photo.PhotoImporter
import de.breadcrumbz.app.data.place.PlaceHit
import de.breadcrumbz.app.data.place.PlaceNameResolver
import de.breadcrumbz.app.data.settings.SettingsStore
import de.breadcrumbz.app.data.weather.WeatherService
import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.OverlayMode
import de.breadcrumbz.app.domain.model.PageDecor
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.RouteMode
import de.breadcrumbz.app.domain.model.RouteWaypoint
import de.breadcrumbz.app.domain.model.RouteChoice
import de.breadcrumbz.app.domain.model.SegmentMode
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import de.breadcrumbz.app.domain.model.TransportMode
import de.breadcrumbz.app.domain.model.TripLook
import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import de.breadcrumbz.app.domain.repository.BreadcrumbzRepository
import de.breadcrumbz.app.domain.undo.RowKind
import de.breadcrumbz.app.domain.undo.RowRef
import de.breadcrumbz.app.domain.undo.TripRows
import de.breadcrumbz.app.domain.undo.UndoHistory
import de.breadcrumbz.app.domain.undo.UndoState
import de.breadcrumbz.app.domain.util.chronologicalStops
import de.breadcrumbz.app.domain.util.clusterPhotos
import de.breadcrumbz.app.domain.util.haversineMeters
import de.breadcrumbz.app.domain.util.insideTripEnd
import de.breadcrumbz.app.domain.util.outerContent
import de.breadcrumbz.app.domain.util.TransitRun
import de.breadcrumbz.app.domain.util.transitRuns
import de.breadcrumbz.app.domain.util.withTransit
import de.breadcrumbz.app.domain.util.PhotoOriginal
import de.breadcrumbz.app.domain.util.photoMatchesStop
import de.breadcrumbz.app.domain.util.photoOriginal
import de.breadcrumbz.app.domain.util.pinHosts
import de.breadcrumbz.app.domain.util.fittingTimeForNewStop
import de.breadcrumbz.app.domain.util.routeVisits
import de.breadcrumbz.app.domain.util.TripEnd
import de.breadcrumbz.app.domain.util.TripRecap
import de.breadcrumbz.app.domain.util.timeForTripEnd
import de.breadcrumbz.app.domain.util.stopTimes
import de.breadcrumbz.app.domain.util.stopoverPosition
import de.breadcrumbz.app.domain.util.tripEndCandidate
import de.breadcrumbz.app.domain.util.tripEnds
import de.breadcrumbz.app.domain.util.tripRecap
import de.breadcrumbz.app.domain.util.segmentKey
import de.breadcrumbz.app.domain.util.TimedPlace
import de.breadcrumbz.app.domain.util.estimatePlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TEXT_SAVE_DELAY_MS = 400L

/**
 * Pin, dessen Ort gerade auf der Karte gewählt wird: ein vorhandener
 * ([stopId]) oder ein neuer, der erst mit „Hier setzen“ entsteht.
 */
data class PendingPin(
    val stopId: String? = null,
    /** Zeit des neuen Pins; null = passend zum gewählten Ort einsortieren. */
    val time: Long? = null,
    /** Wo die Karte beim Start der Ortsauswahl steht (neuer Pin). */
    val startLatitude: Double? = null,
    val startLongitude: Double? = null,
    /** Neuer Pin wird An- oder Abreise. */
    val tripEnd: TripEnd? = null,
    /** … und zwar als Zwischenstopp statt als Start- oder Zielort. */
    val stopover: Boolean = false,
)

/** Doppelte Fotos einer Reise: welche gelöscht werden können, in wie vielen Gruppen. */
data class DuplicateCleanup(
    val photoIds: List<String>,
    val groups: Int,
)

/** Ergebnis eines Foto-Imports ohne Eintrag (Teilen oder „Bild einfügen“). */
data class LooseImportResult(
    val added: Int = 0,
    /** Davon: Ort aus der Reise geschätzt. */
    val estimated: Int = 0,
    /** Davon: noch ganz ohne Ort. */
    val withoutPlace: Int = 0,
    /** Schon in der Reise vorhanden und deshalb übersprungen. */
    val duplicates: Int = 0,
    /** Nicht lesbar oder nicht speicherbar. */
    val failed: Int = 0,
) {
    operator fun plus(other: LooseImportResult) = LooseImportResult(
        added = added + other.added,
        estimated = estimated + other.estimated,
        withoutPlace = withoutPlace + other.withoutPlace,
        duplicates = duplicates + other.duplicates,
        failed = failed + other.failed,
    )
}

/** Zustand für die Kartenansicht einer Reise. */
class TripMapViewModel(
    storedTrip: BreadcrumbzRepository,
    private val tripRows: TripRows,
    private val photoStore: InternalPhotoStore,
    private val placeNameResolver: PlaceNameResolver,
    private val settingsStore: SettingsStore,
    val weatherService: WeatherService,
    private val tripId: String,
) : ViewModel() {

    private val undoHistory = UndoHistory()
    private val repository: BreadcrumbzRepository =
        UndoRepository(storedTrip, tripRows, undoHistory, tripId)

    /** Letzter Schritt, der sich zurücknehmen bzw. wiederholen lässt. */
    val undoState: StateFlow<UndoState> = undoHistory.state

    /** Schnelles Tippen: ein Schritt nach dem anderen. */
    private val undoLock = Mutex()

    /** Nimmt die letzte Änderung zurück und nennt sie. null = nichts zu tun. */
    suspend fun undo(): String? = withContext(Dispatchers.IO) {
        undoLock.withLock {
            // Gerade getippter Text ist die jüngste Änderung.
            savePendingTexts()
            undoHistory.undo(tripRows)?.label
        }
    }

    /** Stellt die zuletzt zurückgenommene Änderung wieder her. */
    suspend fun redo(): String? = withContext(Dispatchers.IO) {
        undoLock.withLock { undoHistory.redo(tripRows)?.label }
    }

    /** Wie [change], aber mit Ergebnis für den Aufrufer. */
    private suspend fun <T> recorded(label: String, block: suspend () -> T): T =
        withContext(Dispatchers.IO) { undoHistory.record(label, block = block) }

    /** Eine Änderung des Nutzers: läuft im Hintergrund und lässt sich zurücknehmen. */
    private fun change(label: String, block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { undoHistory.record(label, block = block) }
    }

    /** Eigener Bereich fürs Speichern von Text – läuft auch nach dem Schließen weiter. */
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val textWriteLock = Mutex()
    private val textSaveJobs = mutableMapOf<String, Job>()
    private val pendingEntryTexts = ConcurrentHashMap<String, Pair<String, String>>()
    private val pendingCaptions = ConcurrentHashMap<String, String>()
    private val pendingDecor = ConcurrentHashMap<String, String>()

    /** Teile der Reise, aus denen die Route entsteht. */
    private enum class RoutePart { TRIP, STOPS, PHOTOS, ENTRIES, WAYPOINTS, MODES }

    private val loadedParts = MutableStateFlow<Set<RoutePart>>(emptySet())

    /** Erst den Wert weitergeben, dann melden – nie umgekehrt. */
    private fun <T> Flow<T>.markLoaded(part: RoutePart): Flow<T> = transform { value ->
        emit(value)
        loadedParts.update { it + part }
    }

    /**
     * Ist alles da, was Reihenfolge und Verlauf der Route bestimmt? Vorher wäre
     * die Reihenfolge der Pins falsch und die Linie spränge beim Öffnen.
     */
    val routeReady: StateFlow<Boolean> = loadedParts
        .map { it.size == RoutePart.entries.size }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val trip = repository.observeTrips()
        .map { trips -> trips.firstOrNull { it.id == tripId } }
        .markLoaded(RoutePart.TRIP)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val stops = repository.observeStops(tripId)
        .markLoaded(RoutePart.STOPS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val photos = repository.observePhotos(tripId)
        .markLoaded(RoutePart.PHOTOS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Selbst gesetzte Punkte auf der Reiselinie. */
    val waypoints = repository.observeWaypoints(tripId)
        .markLoaded(RoutePart.WAYPOINTS)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Verkehrsmittel pro Abschnitt – getrennt von den Pins gespeichert. */
    val segmentModes: StateFlow<List<SegmentMode>> = repository.observeSegmentModes(tripId)
        .markLoaded(RoutePart.MODES)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Online-Routing ist Standard, lässt sich aber in den Einstellungen ausstellen. */
    val onlineRouting: StateFlow<Boolean> = settingsStore.onlineRouting

    /** Wetter im Tagebuch ist Standard, lässt sich aber in den Einstellungen ausstellen. */
    val weatherEnabled: StateFlow<Boolean> = settingsStore.weather

    private val _selectedStopId = MutableStateFlow<String?>(null)
    val selectedStopId: StateFlow<String?> = _selectedStopId.asStateFlow()

    /** Einträge des gerade ausgewählten Stopps. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val entries = _selectedStopId.flatMapLatest { stopId ->
        if (stopId != null) repository.observeEntries(stopId) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Alle Einträge der Reise – für die Zettel auf der Karte. */
    val allEntries = repository.observeEntriesForTrip(tripId)
        .markLoaded(RoutePart.ENTRIES)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Transit-Fahrten innerhalb der Reise. */
    val transit: StateFlow<List<TransitRun>> = combine(
        stops, allEntries, photos, segmentModes, trip,
    ) { list, entries, photoList, modes, currentTrip ->
        val keys = modes.filter { it.transit }.mapTo(mutableSetOf()) { it.id }
        if (keys.isEmpty()) return@combine emptyList()
        val visits = routeVisits(
            chronologicalStops(list, entries, photoList),
            modes.associate { it.id to it.mode },
            currentTrip?.defaultTransportMode ?: TransportMode.CAR,
        )
        transitRuns(visits, keys, entries, photoList)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Stationen, Einträge und Fotos gemeinsam nach Zeit sortiert, dazu die Transit-Tickets. */
    val timeline = combine(
        stops,
        repository.observeEntriesForTrip(tripId),
        photos,
        transit,
    ) { allStops, allEntries, allPhotos, transitRuns ->
        // Alles, was an An-/Abreise-Pins hängt, bleibt auf der Karte sichtbar,
        // gehört aber nicht zur eigentlichen Reise in der Zeitleiste.
        val outer = outerContent(allStops, allEntries, allPhotos)
        // Die Reihenfolge kommt aus den Foto-Daten: Einträge mit automatisch
        // übernommener Zeit richten sich nach dem frühesten Bild des Eintrags.
        // Manuell gesetzte Zeiten bleiben davon unberührt.
        fun entrySortTime(entry: Entry): Long {
            val fromPhoto = allPhotos.filter { it.entryId == entry.id }
                .mapNotNull { it.capturedAt }.minOrNull()
            return if (entry.timeFromPhoto || entry.entryAt == null) {
                fromPhoto ?: entry.entryAt ?: entry.createdAt
            } else {
                entry.entryAt ?: entry.createdAt
            }
        }
        val innerEntries = allEntries.filterNot { it.id in outer.entryIds }
        val hosts = pinHosts(allStops, innerEntries, allPhotos)
        buildList {
            // Pins in Einträgen erscheinen nur im Eintrag, nicht noch einmal allein.
            // Ausgeblendete Pins (Häkchen aus) bleiben auf der Karte, fehlen aber hier.
            allStops.filter {
                it.entryId == null && it.id !in outer.stopIds && it.showInTimeline
            }.forEach { stop ->
                add(
                    TimelineItem(
                        id = "stop-${stop.id}",
                        time = stop.visitedAt ?: stop.createdAt,
                        kind = TimelineKind.STOP,
                        title = stop.title,
                        subtitle = "Station",
                        stopId = stop.id,
                        entryId = null,
                        photoId = null,
                        hasLocation = true,
                        hostEntryId = hosts[stop.id],
                    ),
                )
            }
            innerEntries.forEach { entry ->
                add(
                    TimelineItem(
                        id = "entry-${entry.id}",
                        time = entrySortTime(entry),
                        kind = TimelineKind.ENTRY,
                        // Ein leerer Titel bleibt leer – er ist ein optionales Feld.
                        title = entry.title,
                        subtitle = if (entry.stopId == null) "Ohne Ort" else entry.body,
                        stopId = entry.stopId,
                        entryId = entry.id,
                        photoId = null,
                        hasLocation = entry.stopId != null,
                        photoCount = allPhotos.count { it.entryId == entry.id },
                        pinCount = allStops.count { it.entryId == entry.id },
                    ),
                )
            }
            // Dem Eintrag zugeordnete Pins, die nicht sein Ort sind: nur zu
            // sehen, wenn seine Pins ausgeklappt sind.
            val entriesById = innerEntries.associateBy { it.id }
            allStops.filter { it.entryId != null && it.id in hosts }.forEach { stop ->
                val entry = entriesById[stop.entryId] ?: return@forEach
                add(
                    TimelineItem(
                        id = "stop-${stop.id}",
                        time = stop.visitedAt ?: entrySortTime(entry),
                        kind = TimelineKind.STOP,
                        title = stop.title,
                        subtitle = "Station",
                        stopId = stop.id,
                        entryId = null,
                        photoId = null,
                        hasLocation = true,
                        hostEntryId = entry.id,
                    ),
                )
            }
            // Fotos mit Eintrag erscheinen aufgeklappt im Eintrag, nicht doppelt.
            allPhotos.filter { photo ->
                photo.entryId == null && photo.id !in outer.photoIds
            }.forEach { photo ->
                add(
                    TimelineItem(
                        id = "photo-${photo.id}",
                        time = photo.capturedAt ?: photo.createdAt,
                        kind = TimelineKind.PHOTO,
                        // Ein leerer Foto-Titel wird nirgends als "Foto" ersetzt.
                        title = photo.caption,
                        subtitle = "Foto",
                        stopId = photo.stopId,
                        entryId = null,
                        photoId = photo.id,
                        hasLocation = photo.latitude != null && photo.longitude != null,
                    ),
                )
            }
        }.sortedBy { it.time }.let { withTransit(it, transitRuns) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Zahlen für die Rückblick-Seite am Ende des Tagebuchs. */
    val recap: StateFlow<TripRecap?> = combine(
        stops, allEntries, photos, segmentModes, trip,
    ) { stopList, entryList, photoList, modes, currentTrip ->
        currentTrip?.let {
            tripRecap(
                it, stopList, entryList, photoList,
                storedModes = modes.associate { mode -> mode.id to mode.mode },
                transit = modes.filter { mode -> mode.transit }.mapTo(mutableSetOf()) { mode -> mode.id },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _pendingPhotoId = MutableStateFlow<String?>(null)
    val pendingPhotoId: StateFlow<String?> = _pendingPhotoId.asStateFlow()

    private val _pendingEntryId = MutableStateFlow<String?>(null)
    val pendingEntryId: StateFlow<String?> = _pendingEntryId.asStateFlow()

    private val _pendingPin = MutableStateFlow<PendingPin?>(null)
    val pendingPin: StateFlow<PendingPin?> = _pendingPin.asStateFlow()

    /** Gerade über „Pin setzen“ entstandener Pin – sein Fenster geht einmal auf. */
    private val _createdStopId = MutableStateFlow<String?>(null)
    val createdStopId: StateFlow<String?> = _createdStopId.asStateFlow()

    fun photoPath(fileName: String): String = photoStore.fileFor(fileName).absolutePath

    fun selectStop(stopId: String?) {
        _selectedStopId.value = stopId
    }

    /** Solange der Titel automatisch ist, übernimmt er den ersten bekannten Ort. */
    private suspend fun autoNameTripFrom(place: String?) {
        if (place.isNullOrBlank()) return
        val current = repository.observeTrips().first().firstOrNull { it.id == tripId }
            ?: return
        if (current.titleIsAuto) {
            repository.updateTrip(current.copy(title = place.trim()))
        }
    }

    /** Titel direkt in der Kopfleiste ändern – danach bleibt er fest. */
    fun setTripTitle(title: String) {
        if (title.isBlank()) return
        change("Reisetitel geändert") {
            val current = repository.observeTrips().first().firstOrNull { it.id == tripId }
                ?: return@change
            repository.updateTrip(current.copy(title = title.trim(), titleIsAuto = false))
        }
    }

    /**
     * Neuer Eintrag: ohne Ort über „+", oder direkt an einem ausgewählten Pin.
     * Die Zeit bleibt leer, damit das erste Foto sie übernehmen kann. Hat der
     * Pin eine Zeit, wird sie vom Pin übernommen.
     */
    suspend fun createEntry(stopId: String? = null): Entry = recorded("Eintrag angelegt") {
        val stop = stopId?.let { id ->
            repository.observeStops(tripId).first().firstOrNull { it.id == id }
        }
        val created = repository.addEntry(tripId, stopId, "", "")
        // Rückverlinkung: der Pin gilt jetzt als tbe-Pin und steht nicht mehr
        // zusätzlich als alleinstehender Pin in der Zeitleiste.
        if (stop != null && stop.entryId == null) {
            repository.updateStop(stop.copy(entryId = created.id))
        }
        val stopTime = stop?.visitedAt
        if (stopTime != null) {
            val timed = created.copy(entryAt = stopTime, timeFromPhoto = false)
            repository.updateEntry(timed)
            timed
        } else {
            created
        }
    }

    /**
     * Langes Drücken auf ein loses Foto in der zl: neuer tbe mit genau diesem
     * Foto. Hat das Foto einen Pin, bekommt der tbe diesen Ort; die Zeit
     * kommt aus dem Foto, damit der tbe an derselben Stelle der zl steht.
     */
    suspend fun createEntryFromPhoto(photoId: String): Entry? = recorded("Eintrag angelegt") {
        val photo = repository.observePhotos(tripId).first()
            .firstOrNull { it.id == photoId } ?: return@recorded null
        // Auch ein Foto aus einem Eintrag darf einen eigenen Eintrag bekommen;
        // der alte Eintrag bleibt mit seinen übrigen Fotos bestehen.
        var entry = createEntry(photo.stopId)
        val photoTime = photo.capturedAt
        if (photoTime != null) {
            entry = entry.copy(entryAt = photoTime, timeFromPhoto = true)
        }
        if (photo.stopId != null) entry = entry.copy(placeFromPhoto = true)
        repository.updateEntry(entry)
        repository.updatePhoto(photo.copy(entryId = entry.id))
        entry
    }

    /** Über „+“ angelegter Eintrag, der nur mit Inhalt bestehen bleibt. */
    @Volatile
    private var draftEntryId: String? = null

    val currentDraftEntryId: String? get() = draftEntryId

    /**
     * Neuer Eintrag über „+“: Er wird sofort angelegt, damit Fotos und Ort
     * wie gewohnt funktionieren. Bleibt er leer, wird er beim Schließen
     * wieder entfernt (siehe [finishDraftEntry]).
     */
    suspend fun createDraftEntry(): Entry {
        finishDraftEntry()
        val created = createEntry(null)
        draftEntryId = created.id
        return created
    }

    /** Der „+“-Eintrag ist geschlossen: leer → löschen, sonst behalten. */
    fun finishDraftEntry() {
        val id = draftEntryId ?: return
        draftEntryId = null
        saveScope.launch { discardEntryIfEmpty(id) }
    }

    private suspend fun discardEntryIfEmpty(entryId: String) {
        // Erst den zuletzt getippten Text schreiben, dann prüfen.
        flushEntryText(entryId)
        flushPageDecor(entryId)
        val entry = repository.observeEntriesForTrip(tripId).first()
            .firstOrNull { it.id == entryId } ?: return
        val hasPhotos = repository.observePhotos(tripId).first().any { it.entryId == entryId }
        val hasPins = repository.observeStops(tripId).first().any { it.entryId == entryId }
        val isEmpty = entry.title.isBlank() && entry.body.isBlank() &&
            entry.stopId == null && entry.entryAt == null && !hasPhotos && !hasPins &&
            entry.pageDecor.isBlank()
        if (isEmpty) {
            repository.deleteEntry(entryId)
            undoHistory.forget(RowRef(RowKind.ENTRY, entryId))
        }
    }

    /** Direkte Bearbeitung im geöffneten Eintrag – kein Dialog mehr. */
    fun updateEntryText(entryId: String, title: String, body: String) {
        // Nicht mehr pro Tastendruck parallel speichern: der jeweils neueste
        // Text wird gemerkt und kurz nach der letzten Eingabe geschrieben.
        // So kann ein älterer Speichervorgang nie den neueren überholen.
        pendingEntryTexts[entryId] = title to body
        scheduleTextSave("entry-$entryId") { flushEntryText(entryId) }
    }

    /** Sticker und freie Texte einer Seite speichern; der neueste Stand gewinnt. */
    fun setPageDecor(entryId: String, decor: PageDecor) {
        pendingDecor[entryId] = decor.encode()
        saveScope.launch { flushPageDecor(entryId) }
    }

    private suspend fun flushPageDecor(entryId: String): Unit = textWriteLock.withLock {
        pendingDecor.remove(entryId)?.let { decor ->
            undoHistory.record("Seite gestaltet", mergeKey = "decor-$entryId", separate = true) {
                repository.setPageDecor(entryId, decor)
            }
        }
        Unit
    }

    /** Wartende Texte sofort speichern, z. B. beim Schließen des Detailfensters. */
    fun flushPendingTexts() {
        saveScope.launch { savePendingTexts() }
    }

    private suspend fun savePendingTexts() {
        pendingEntryTexts.keys.toList().forEach { flushEntryText(it) }
        pendingCaptions.keys.toList().forEach { flushCaption(it) }
        pendingDecor.keys.toList().forEach { flushPageDecor(it) }
    }

    private fun scheduleTextSave(key: String, save: suspend () -> Unit) {
        synchronized(textSaveJobs) {
            textSaveJobs[key]?.cancel()
            textSaveJobs[key] = saveScope.launch {
                delay(TEXT_SAVE_DELAY_MS)
                // Einmal begonnen, wird das Speichern nicht mehr abgebrochen.
                withContext(NonCancellable) { save() }
            }
        }
    }

    private suspend fun flushEntryText(entryId: String): Unit = textWriteLock.withLock {
        val (title, body) = pendingEntryTexts.remove(entryId) ?: return@withLock
        val entry = repository.observeEntriesForTrip(tripId)
            .first().firstOrNull { it.id == entryId } ?: return@withLock
        if (entry.title != title || entry.body != body) {
            undoHistory.record("Text geändert", mergeKey = "entry-$entryId", separate = true) {
                repository.updateEntry(entry.copy(title = title, body = body))
            }
        }
        Unit
    }

    private suspend fun flushCaption(photoId: String): Unit = textWriteLock.withLock {
        val caption = pendingCaptions.remove(photoId) ?: return@withLock
        val photo = repository.observePhotos(tripId).first()
            .firstOrNull { it.id == photoId } ?: return@withLock
        if (photo.caption != caption) {
            undoHistory.record("Fototitel geändert", mergeKey = "photo-$photoId", separate = true) {
                repository.updatePhoto(photo.copy(caption = caption))
            }
        }
        Unit
    }

    override fun onCleared() {
        // Die Ansicht wird geschlossen: noch nicht gespeicherten Text sofort
        // schreiben. saveScope läuft unabhängig vom viewModelScope weiter.
        flushPendingTexts()
        // Reise verlassen, während der neue „+“-Eintrag noch leer offen war.
        finishDraftEntry()
        super.onCleared()
    }

    fun setEntryTime(entryId: String, time: Long?) {
        change("Zeit geändert") {
            // Erst den getippten Text sichern, sonst würde die Zeitänderung
            // den alten Text zurückschreiben.
            flushEntryText(entryId)
            val entry = repository.observeEntriesForTrip(tripId)
                .first().firstOrNull { it.id == entryId } ?: return@change
            repository.updateEntry(entry.copy(entryAt = time, timeFromPhoto = false))
            // Der verlinkte Pin übernimmt dieselbe Zeit. Damit wandert der
            // Abschnitt in der Route, sobald der Zeitpunkt geändert wird.
            repository.observeStops(tripId).first()
                .filter { stop -> stop.entryId == entryId || stop.id == entry.stopId }
                .forEach { stop ->
                    if (stop.visitedAt != time) {
                        repository.updateStop(stop.copy(visitedAt = time))
                    }
                }
        }
    }

    /** Lesbarer Ort „Stadt, Staat" für Foto-Details – lokal gecacht. */
    suspend fun placeName(latitude: Double, longitude: Double): String? =
        placeNameResolver.resolve(latitude, longitude)

    /**
     * Bearbeitbare Zeit eines Pins; null löscht sie wieder. Steht der Pin für
     * den Ort eines Eintrags, bekommt der Eintrag dieselbe Zeit – sonst würde
     * er in der Zeitleiste an der alten Stelle stehen bleiben.
     */
    fun setStopVisitedAt(stopId: String, time: Long?) {
        change("Zeit geändert") { setStopTimeNow(stopId, time) }
    }

    private suspend fun setStopTimeNow(stopId: String, time: Long?) {
        val stop = repository.observeStops(tripId).first()
            .firstOrNull { it.id == stopId } ?: return
        repository.updateStop(stop.copy(visitedAt = time))
        val linkedId = repository.observeEntriesForTrip(tripId).first()
            .firstOrNull { it.stopId == stopId }?.id ?: return
        // Erst den getippten Text sichern, dann den frischen Eintrag ändern.
        flushEntryText(linkedId)
        repository.observeEntriesForTrip(tripId).first()
            .firstOrNull { it.id == linkedId }
            ?.let { repository.updateEntry(it.copy(entryAt = time, timeFromPhoto = false)) }
    }

    /** Häkchen am Pin: in der Zeitleiste anzeigen oder ausblenden. */
    fun setStopShowInTimeline(stopId: String, show: Boolean) {
        change("Pin-Häkchen geändert") {
            val stop = repository.observeStops(tripId).first()
                .firstOrNull { it.id == stopId } ?: return@change
            repository.updateStop(stop.copy(showInTimeline = show))
        }
    }

    /** Häkchen am Pin: Parkplatz, zu dem Wanderungen von selbst zurückführen. */
    fun setStopParking(stopId: String, parking: Boolean) {
        change("Parkplatz geändert") {
            val stop = repository.observeStops(tripId).first()
                .firstOrNull { it.id == stopId } ?: return@change
            repository.updateStop(stop.copy(isParking = parking))
        }
    }

    fun deleteEntry(entryId: String) {
        change("Eintrag gelöscht") {
            repository.deleteEntry(entryId)
        }
    }

    fun beginPlacement(photoId: String) {
        _pendingEntryId.value = null
        _pendingPin.value = null
        _pendingPhotoId.value = photoId
    }

    /** Ort eines vorhandenen Pins ändern – wie bei Fotos auf der Vollbild-Karte. */
    fun beginStopPlacement(stopId: String) {
        _pendingPhotoId.value = null
        _pendingEntryId.value = null
        _pendingPin.value = PendingPin(stopId = stopId)
    }

    /** Neuer Pin: Zeit steht (aus der Zeitleiste) fest, der Ort wird gewählt. */
    fun beginNewStop(
        time: Long? = null,
        startLatitude: Double? = null,
        startLongitude: Double? = null,
    ) {
        _pendingPhotoId.value = null
        _pendingEntryId.value = null
        _pendingPin.value = PendingPin(
            time = time,
            startLatitude = startLatitude,
            startLongitude = startLongitude,
        )
    }

    /** An- oder Abreise neu anlegen: Der Ort wird auf der Karte gewählt. */
    fun beginTripEnd(end: TripEnd, stopover: Boolean = false) {
        _pendingPhotoId.value = null
        _pendingEntryId.value = null
        _pendingPin.value = PendingPin(tripEnd = end, stopover = stopover)
    }

    /** Das Fenster des neuen Pins ist offen. */
    fun createdStopShown() {
        _createdStopId.value = null
    }

    fun beginEntryPlacement(entryId: String) {
        _pendingPhotoId.value = null
        _pendingPin.value = null
        _pendingEntryId.value = entryId
    }

    fun cancelPlacement() {
        _pendingPin.value = null
        _pendingPhotoId.value = null
        _pendingEntryId.value = null
    }

    /** Adresse oder Ort suchen (für „Ort setzen/ändern“). */
    suspend fun searchPlaces(query: String): List<PlaceHit> = placeNameResolver.search(query)

    /**
     * „Hier setzen“ im Ort-Modus: Das wartende Foto, der wartende Eintrag oder
     * Pin bekommt genau diesen Ort.
     */
    fun confirmPlacement(latitude: Double, longitude: Double) {
        val entryId = _pendingEntryId.value
        val photoId = _pendingPhotoId.value
        val pin = _pendingPin.value
        when {
            pin?.stopId != null -> relocateStop(pin.stopId, latitude, longitude)
            pin?.tripEnd != null -> createTripEnd(pin.tripEnd, latitude, longitude, pin.stopover)
            pin != null -> createPin(latitude, longitude, pin.time)
            entryId != null -> relocateEntry(entryId, latitude, longitude)
            photoId != null -> placePhotoAt(photoId, latitude, longitude)
        }
        cancelPlacement()
    }

    /**
     * Neuer Pin aus der Zeitleiste, über „+“ oder von der Karte. Er wird sofort
     * gespeichert; der Ortsname kommt nach, sobald er bekannt ist.
     */
    private fun createPin(
        latitude: Double,
        longitude: Double,
        time: Long?,
        openWindow: Boolean = true,
    ) {
        change("Pin gesetzt") {
            val stopsNow = repository.observeStops(tripId).first()
            val stop = repository.addStop(
                tripId = tripId,
                title = "Wegpunkt ${stopsNow.size + 1}",
                latitude = latitude,
                longitude = longitude,
                visitedAt = time ?: fittingTimeForNewStop(
                    latitude = latitude,
                    longitude = longitude,
                    stops = stopsNow,
                    entries = repository.observeEntriesForTrip(tripId).first(),
                    photos = repository.observePhotos(tripId).first(),
                ),
                source = StopSource.MANUAL,
            )
            if (openWindow) _createdStopId.value = stop.id
            autoNameTripFrom(renameStopFromPlace(stop.id, latitude, longitude))
        }
    }

    /**
     * Ort eines Pins ändern. Wie beim Ziehen auf der Karte: Gehört er zu einem
     * Eintrag, ziehen Eintrag und Fotos mit; sonst wandert nur der Pin.
     */
    private fun relocateStop(stopId: String, latitude: Double, longitude: Double) {
        change("Pin verschoben") {
            val stop = repository.observeStops(tripId).first()
                .firstOrNull { it.id == stopId } ?: return@change
            val entry = repository.observeEntriesForTrip(tripId).first()
                .firstOrNull { it.stopId == stopId }
            if (entry != null) {
                relocateEntry(entry.id, latitude, longitude)
                return@change
            }
            moveStopNow(stopId, latitude, longitude, moveLinkedContent = stop.entryId != null)
            renameStopFromPlace(stopId, latitude, longitude)
        }
    }

    /** Pin nach dem Ort benennen; ohne Verbindung bleibt der alte Name. */
    private suspend fun renameStopFromPlace(
        stopId: String,
        latitude: Double,
        longitude: Double,
    ): String? {
        val name = runCatching { placeNameResolver.resolve(latitude, longitude) }.getOrNull()
        if (name.isNullOrBlank()) return null
        repository.observeStops(tripId).first().firstOrNull { it.id == stopId }
            ?.let { repository.updateStop(it.copy(title = name)) }
        return name
    }

    /**
     * Ort eines Eintrags setzen oder ändern: Hat er schon einen Pin, zieht der
     * Pin samt Fotos um und bekommt den neuen Ortsnamen; sonst entsteht ein Pin.
     */
    fun relocateEntry(entryId: String, latitude: Double, longitude: Double) {
        change("Ort des Eintrags geändert") {
            val entry = repository.observeEntriesForTrip(tripId).first()
                .firstOrNull { it.id == entryId } ?: return@change
            val stop = entry.stopId?.let { id ->
                repository.observeStops(tripId).first().firstOrNull { it.id == id }
            }
            if (stop == null) {
                placeEntryAt(entryId, latitude, longitude)
                return@change
            }
            moveStopNow(stop.id, latitude, longitude)
            repository.observeEntriesForTrip(tripId).first().firstOrNull { it.id == entryId }
                ?.let { repository.updateEntry(it.copy(placeFromPhoto = false)) }
            renameStopFromPlace(stop.id, latitude, longitude)
        }
    }

    /**
     * Langes Drücken im Ort-Modus: Foto, Eintrag oder Pin kommt genau dorthin.
     * false = es wartet nichts; dann fragt die Karte erst nach, bevor ein neuer
     * Pin entsteht (siehe [addPinFromMap]).
     */
    fun onMapLongPress(latitude: Double, longitude: Double): Boolean {
        when {
            _pendingPin.value != null -> confirmPlacement(latitude, longitude)
            _pendingEntryId.value != null -> placeEntry(_pendingEntryId.value!!, latitude, longitude)
            _pendingPhotoId.value != null -> placePhoto(_pendingPhotoId.value!!, latitude, longitude)
            else -> return false
        }
        return true
    }

    /** Bestätigter neuer Pin nach langem Halten auf der Karte. */
    fun addPinFromMap(latitude: Double, longitude: Double) =
        createPin(latitude, longitude, time = null, openWindow = false)

    /**
     * Fotos werden einem geöffneten Eintrag hinzugefügt. Zeit und Ort kommen
     * aus EXIF, aber nur in noch leere Felder: vorhandene Werte bleiben stehen.
     */
    suspend fun addPhotosToEntry(entryId: String, images: List<ImportedPhoto>) =
        recorded("Fotos eingefügt") {
            if (images.isEmpty()) return@recorded
            flushEntryText(entryId)
            val entry = repository.observeEntriesForTrip(tripId).first()
                .firstOrNull { it.id == entryId } ?: return@recorded
            val now = System.currentTimeMillis()
            val startIndex = repository.observePhotos(tripId).first().size
            val created = mutableListOf<Photo>()

            images.forEachIndexed { index, item ->
                // Ein einzelnes schlechtes Foto darf den ganzen Import nicht umbringen.
                val metadata = try {
                    PhotoImporter.read(item.file)
                } catch (_: Throwable) {
                    null
                }
                // MediaStore-Werte greifen, wenn die Datei selbst keine GPS-Daten hat.
                val capturedAt = item.capturedAt ?: metadata?.capturedAt
                val latitude = item.latitude ?: metadata?.latitude
                val longitude = item.longitude ?: metadata?.longitude
                val fileName = try {
                    photoStore.saveFrom(item.file, item.mimeType)
                } catch (_: Throwable) {
                    return@forEachIndexed
                }
                val photo = Photo(
                    id = UUID.randomUUID().toString(),
                    tripId = tripId,
                    stopId = null,
                    entryId = entryId,
                    fileName = fileName,
                    mimeType = item.mimeType,
                    capturedAt = capturedAt,
                    latitude = latitude,
                    longitude = longitude,
                    caption = "",
                    sortIndex = startIndex + index,
                    createdAt = now + index,
                    originalCapturedAt = capturedAt,
                    originalLatitude = latitude,
                    originalLongitude = longitude,
                )
                try {
                    repository.insertPhoto(photo)
                    created.add(photo)
                } catch (_: Throwable) {
                    // Dieses Bild überspringen, den Rest trotzdem übernehmen.
                }
            }
            // Vorläufige Kopien sind jetzt im Foto-Ordner – aufräumen.
            images.forEach { runCatching { it.file.delete() } }
            if (created.isEmpty()) return@recorded

            // Zeit und Ort dürfen aus verschiedenen Bildern kommen: hat das
            // erste nur eine Zeit und das nächste GPS, übernehmen wir beides.
            val timeSource = created.firstOrNull { it.capturedAt != null }?.capturedAt
            val placeSource = created.firstOrNull {
                it.latitude != null && it.longitude != null
            }

            var updated = entry
            if (timeSource != null &&
                (updated.entryAt == null || updated.timeFromPhoto)
            ) {
                updated = updated.copy(entryAt = timeSource, timeFromPhoto = true)
            }

            val photoLatitude = placeSource?.latitude
            val photoLongitude = placeSource?.longitude
            var targetStopId = updated.stopId
            var targetStop: Stop? = null
            if ((targetStopId == null || updated.placeFromPhoto) &&
                photoLatitude != null && photoLongitude != null
            ) {
                val photoTime = placeSource?.capturedAt ?: timeSource
                targetStop = repository.observeStops(tripId).first()
                    .firstOrNull { stop ->
                        photoMatchesStop(
                            photoLatitude, photoLongitude, photoTime,
                            stop.latitude, stop.longitude, stop.visitedAt,
                        )
                    }
                if (targetStop == null) {
                    val place = runCatching {
                        placeNameResolver.resolve(photoLatitude, photoLongitude)
                    }.getOrNull()
                    val name = place ?: run {
                        val stamp = photoTime?.let {
                            SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(it))
                        } ?: "Foto"
                        "Foto · $stamp"
                    }
                    targetStop = addPhotoStop(name, photoLatitude, photoLongitude, photoTime)
                    if (!targetStop.isArrivalDeparture) autoNameTripFrom(place)
                }
                targetStopId = targetStop.id
                updated = updated.copy(stopId = targetStopId, placeFromPhoto = true)
            } else if (targetStopId != null) {
                targetStop = repository.observeStops(tripId).first()
                    .firstOrNull { it.id == targetStopId }
            }

            repository.updateEntry(updated)
            if (targetStopId != null) {
                targetStop?.copy(entryId = entryId)?.let { repository.updateStop(it) }
            }
            created.forEach { photo ->
                repository.updatePhoto(
                    photo.copy(
                        stopId = targetStopId ?: photo.stopId,
                        latitude = photo.latitude ?: targetStop?.latitude,
                        longitude = photo.longitude ?: targetStop?.longitude,
                    ),
                )
            }
        }

    /**
     * Geteilte Fotos (z. B. aus Google Fotos) kommen ohne Tagebucheintrag in
     * die Reise: Jedes steht einzeln in der zl und lässt sich später per
     * Drag & Drop einem tbe zuordnen. Fotos mit Ort landen wie gewohnt an
     * einem passenden Foto-Pin oder bekommen einen neuen. Fotos ohne Ort
     * bekommen – wenn möglich – einen aus der Reise geschätzten Ort.
     */
    suspend fun addLoosePhotos(images: List<ImportedPhoto>): LooseImportResult =
        recorded("Fotos eingefügt") {
            if (images.isEmpty()) return@recorded LooseImportResult()
            val now = System.currentTimeMillis()
            val existingPhotos = repository.observePhotos(tripId).first()
            val startIndex = existingPhotos.size
            // Fingerabdrücke aller Fotos der Reise – plus die dieses Imports,
            // damit auch doppelte Fotos innerhalb einer Auswahl auffallen.
            val known = existingPhotos.mapNotNull { photo ->
                fingerprintOf(photo)?.let { photo to it }
            }.toMutableList()
            val addedIds = mutableListOf<String>()
            var duplicates = 0
            var completed = 0
            images.forEachIndexed { index, item ->
                // Ein einzelnes schlechtes Foto darf den ganzen Import nicht umbringen.
                val metadata = try {
                    PhotoImporter.read(item.file)
                } catch (_: Throwable) {
                    null
                }
                val capturedAt = item.capturedAt ?: metadata?.capturedAt
                val latitude = item.latitude ?: metadata?.latitude
                val longitude = item.longitude ?: metadata?.longitude

                // Schon in der Reise? Dann nicht noch einmal kopieren – höchstens
                // fehlende Zeit oder einen echten Ort beim vorhandenen Foto ergänzen.
                val fingerprint = PhotoFingerprint.of(item.file, capturedAt)
                val twin = fingerprint?.let { fp ->
                    known.firstOrNull { (_, other) -> fp.sameAs(other) }?.first
                }
                if (twin != null) {
                    duplicates++
                    if (completeTwin(twin, capturedAt, latitude, longitude)) completed++
                    return@forEachIndexed
                }

                val fileName = try {
                    photoStore.saveFrom(item.file, item.mimeType)
                } catch (_: Throwable) {
                    return@forEachIndexed
                }
                val photo = Photo(
                    id = UUID.randomUUID().toString(),
                    tripId = tripId,
                    stopId = null,
                    entryId = null,
                    fileName = fileName,
                    mimeType = item.mimeType,
                    capturedAt = capturedAt,
                    latitude = latitude,
                    longitude = longitude,
                    caption = "",
                    sortIndex = startIndex + index,
                    createdAt = now + index,
                    originalCapturedAt = capturedAt,
                    originalLatitude = latitude,
                    originalLongitude = longitude,
                )
                try {
                    repository.insertPhoto(photo)
                    addedIds.add(photo.id)
                    if (fingerprint != null) {
                        fingerprints[fileName] = fingerprint
                        known.add(photo to fingerprint)
                    }
                } catch (_: Throwable) {
                    // Dieses Bild überspringen, den Rest trotzdem übernehmen.
                }
            }
            // Vorläufige Kopien sind jetzt im Foto-Ordner – aufräumen.
            images.forEach { runCatching { it.file.delete() } }
            if (addedIds.isEmpty() && completed == 0) {
                return@recorded LooseImportResult(
                    duplicates = duplicates,
                    failed = images.size - duplicates,
                )
            }
            // Fotos mit Ort an Foto-Pins hängen (bestehende oder neue).
            runCatching { clusterUnassigned() }
            // Danach erst schätzen: so zählen auch die neuen Fotos mit GPS mit.
            val estimated = runCatching { estimateMissingPlaces(addedIds.toSet()) }
                .getOrDefault(0)
            val withoutPlace = repository.observePhotos(tripId).first().count {
                it.id in addedIds && (it.latitude == null || it.longitude == null)
            }
            LooseImportResult(
                added = addedIds.size,
                estimated = estimated,
                withoutPlace = withoutPlace,
                duplicates = duplicates,
                failed = images.size - addedIds.size - duplicates,
            )
        }

    /**
     * Sucht Fotos, die mehrfach in der Reise sind. Pro Gruppe bleibt das
     * „beste“ Foto (im Eintrag, mit Titel, Titelbild, echtem Ort, größte
     * Datei). Zum Löschen vorgeschlagen werden nur lose Fotos ohne Titel –
     * Fotos in Einträgen oder mit Titel bleiben immer.
     */
    suspend fun findDuplicates(): DuplicateCleanup = withContext(Dispatchers.IO) {
        val all = repository.observePhotos(tripId).first()
        val coverId = repository.observeTrips().first().firstOrNull { it.id == tripId }?.coverPhotoId
        val withPrints = all.mapNotNull { photo -> fingerprintOf(photo)?.let { photo to it } }
        val group = IntArray(withPrints.size) { it }
        fun root(i: Int): Int {
            var r = i
            while (group[r] != r) r = group[r]
            return r
        }
        for (i in withPrints.indices) {
            for (j in i + 1 until withPrints.size) {
                if (withPrints[i].second.sameAs(withPrints[j].second)) {
                    group[root(j)] = root(i)
                }
            }
        }
        fun score(photo: Photo): Long {
            var points = 0L
            if (photo.id == coverId) points += 16
            if (photo.entryId != null) points += 8
            if (photo.caption.isNotBlank()) points += 4
            if (photo.latitude != null && !photo.locationEstimated) points += 2
            if (photo.capturedAt != null) points += 1
            // Bei Gleichstand gewinnt die größere (meist bessere) Datei.
            return points * 1_000_000_000L +
                photoStore.fileFor(photo.fileName).length().coerceAtMost(999_999_999L)
        }
        val removable = mutableListOf<String>()
        var groups = 0
        withPrints.indices.groupBy { root(it) }.values
            .filter { it.size > 1 }
            .forEach { members ->
                val photos = members.map { withPrints[it].first }
                val keeper = photos.maxByOrNull { score(it) } ?: return@forEach
                val extra = photos.filter {
                    it.id != keeper.id && it.entryId == null && it.caption.isBlank() &&
                        it.id != coverId
                }
                if (extra.isNotEmpty()) {
                    groups++
                    removable += extra.map { it.id }
                }
            }
        DuplicateCleanup(photoIds = removable, groups = groups)
    }

    /** Löscht die gefundenen Doppelten und danach leer gewordene Foto-Pins. */
    suspend fun removeDuplicates(cleanup: DuplicateCleanup): Int = recorded("Doppelte Fotos gelöscht") {
        var removed = 0
        val photosNow = repository.observePhotos(tripId).first()
        cleanup.photoIds.forEach { id ->
            val photo = photosNow.firstOrNull { it.id == id } ?: return@forEach
            // Sicherheitsnetz: nur lose Fotos ohne Titel.
            if (photo.entryId != null || photo.caption.isNotBlank()) return@forEach
            runCatching { repository.deletePhoto(id) }.onSuccess {
                fingerprints.remove(photo.fileName)
                removed++
            }
        }
        val remaining = repository.observePhotos(tripId).first()
        val entries = repository.observeEntriesForTrip(tripId).first()
        repository.observeStops(tripId).first()
            .filter { stop ->
                stop.source == StopSource.PHOTO && stop.entryId == null &&
                    remaining.none { it.stopId == stop.id } &&
                    entries.none { it.stopId == stop.id }
            }
            .forEach { runCatching { repository.deleteStop(it.id) } }
        removed
    }

    /** Fingerabdrücke gespeicherter Fotos – einmal berechnet, dann gemerkt. */
    private val fingerprints = ConcurrentHashMap<String, PhotoFingerprint>()

    private fun fingerprintOf(photo: Photo): PhotoFingerprint? {
        // Doppelte erkennt man an der Aufnahmezeit, auch wenn sie geändert wurde.
        val capturedAt = photo.originalCapturedAt ?: photo.capturedAt
        fingerprints[photo.fileName]?.let { return it.copy(capturedAt = capturedAt) }
        val file = photoStore.fileFor(photo.fileName)
        if (!file.exists()) return null
        val fingerprint = PhotoFingerprint.of(file, capturedAt) ?: return null
        fingerprints[photo.fileName] = fingerprint
        return fingerprint
    }

    /**
     * Ein doppelt importiertes Foto kann mehr wissen als das vorhandene (z. B.
     * GPS aus dem Original statt einer Google-Fotos-Kopie ohne Ort). Dann
     * übernimmt das vorhandene lose Foto diese Angaben. true = ergänzt.
     */
    private suspend fun completeTwin(
        twin: Photo,
        capturedAt: Long?,
        latitude: Double?,
        longitude: Double?,
    ): Boolean {
        val current = repository.observePhotos(tripId).first().firstOrNull { it.id == twin.id }
            ?: return false
        var updated = current
        if (updated.capturedAt == null && capturedAt != null) {
            updated = updated.copy(capturedAt = capturedAt)
        }
        val needsPlace = updated.latitude == null || updated.longitude == null ||
            updated.locationEstimated
        // Fotos in Einträgen folgen dem Ort ihres Eintrags – die bleiben, wie sie sind.
        if (needsPlace && updated.entryId == null && latitude != null && longitude != null) {
            updated = updated.copy(
                latitude = latitude,
                longitude = longitude,
                locationEstimated = false,
                stopId = null,
            )
        }
        val completed = updated != current
        // Ursprüngliche Werte still nachtragen, falls sie noch fehlen.
        if (updated.originalCapturedAt == null) {
            updated = updated.copy(originalCapturedAt = capturedAt)
        }
        if (updated.originalLatitude == null || updated.originalLongitude == null) {
            updated = updated.copy(originalLatitude = latitude, originalLongitude = longitude)
        }
        if (updated != current) repository.updatePhoto(updated)
        return completed
    }

    /**
     * Fotos ohne GPS, aber mit Zeit: Ort vom zeitlich nächsten bekannten
     * Punkt der Reise (Pin, Eintrag oder Foto mit GPS), höchstens 3 Stunden
     * entfernt. Das Foto hängt dann an genau diesem Pin und ist als
     * „geschätzt“ markiert. Gibt die Zahl der geschätzten Fotos zurück.
     */
    private suspend fun estimateMissingPlaces(photoIds: Set<String>): Int {
        val allPhotos = repository.observePhotos(tripId).first()
        val targets = allPhotos.filter {
            it.id in photoIds && it.capturedAt != null &&
                (it.latitude == null || it.longitude == null)
        }
        if (targets.isEmpty()) return 0
        val allStops = repository.observeStops(tripId).first()
        val stopsById = allStops.associateBy { it.id }
        val known = buildList {
            allStops.forEach { stop ->
                val time = stop.visitedAt ?: return@forEach
                add(TimedPlace(time, stop.latitude, stop.longitude, stop.id))
            }
            repository.observeEntriesForTrip(tripId).first().forEach { entry ->
                val time = entry.entryAt ?: return@forEach
                val stop = entry.stopId?.let { stopsById[it] } ?: return@forEach
                add(TimedPlace(time, stop.latitude, stop.longitude, stop.id))
            }
            allPhotos.forEach { photo ->
                if (photo.locationEstimated) return@forEach
                val time = photo.capturedAt ?: return@forEach
                val stop = photo.stopId?.let { stopsById[it] } ?: return@forEach
                add(TimedPlace(time, stop.latitude, stop.longitude, stop.id))
            }
        }
        var count = 0
        targets.forEach { photo ->
            val place = estimatePlace(photo.capturedAt, known) ?: return@forEach
            repository.updatePhoto(
                photo.copy(
                    latitude = place.latitude,
                    longitude = place.longitude,
                    stopId = place.stopId,
                    locationEstimated = true,
                ),
            )
            count++
        }
        return count
    }

    /** Fotos ohne offenen Eintrag landen in einem neuen Eintrag. */
    fun importPhotos(items: List<ImportedPhoto>) {
        if (items.isEmpty()) return
        change("Fotos eingefügt") {
            val entry = createEntry()
            addPhotosToEntry(entry.id, items)
        }
    }

    /**
     * Ordnet ein Element per Drag & Drop einem Eintrag zu oder löst es wieder.
     * Schlüssel: "photo-<id>" oder "stop-<id>". Hat der Eintrag einen Ort, zieht
     * ein zugeordnetes Bild dorthin.
     */
    fun assignElementToEntry(elementKey: String, entryId: String?) {
        change(if (entryId == null) "Aus Eintrag gelöst" else "Eintrag zugeordnet") {
            val stopsNow = repository.observeStops(tripId).first()
            val entry = entryId?.let { id ->
                repository.observeEntriesForTrip(tripId).first().firstOrNull { it.id == id }
            }
            val targetStop = entry?.stopId?.let { id -> stopsNow.firstOrNull { it.id == id } }
            autoNameTripFrom(targetStop?.takeIf { !it.isArrivalDeparture }?.title)
            if (targetStop != null && entryId != null) {
                repository.updateStop(targetStop.copy(entryId = entryId))
            }

            when {
                elementKey.startsWith("photo-") -> {
                    val id = elementKey.removePrefix("photo-")
                    val photo = repository.observePhotos(tripId).first()
                        .firstOrNull { it.id == id } ?: return@change
                    // Ein Bild kann in jeden anderen Eintrag wandern. Der
                    // bisherige Eintrag bleibt dabei unverändert bestehen.
                    repository.updatePhoto(
                        photo.copy(
                            entryId = entryId,
                            stopId = targetStop?.id ?: photo.stopId,
                            // Eigener Ort bleibt: Fotos liegen auf der Karte
                            // unabhängig vom Eintrag dort, wo sie entstanden.
                            latitude = ownOr(photo, targetStop?.latitude) { it.latitude },
                            longitude = ownOr(photo, targetStop?.longitude) { it.longitude },
                            locationEstimated = photo.locationEstimated &&
                                (targetStop == null || hasOwnPlace(photo)),
                        ),
                    )
                }
                elementKey.startsWith("stop-") -> {
                    val id = elementKey.removePrefix("stop-")
                    val stop = stopsNow.firstOrNull { it.id == id } ?: return@change
                    repository.updateStop(stop.copy(entryId = entryId))
                    if (entryId != null && entry?.stopId == null) {
                        entry?.copy(stopId = stop.id, placeFromPhoto = false)
                            ?.let { repository.updateEntry(it) }
                    }
                    if (entryId != null) {
                        repository.observePhotos(tripId).first()
                            .filter { it.stopId == stop.id }
                            .forEach { photo -> repository.updatePhoto(photo.copy(entryId = entryId)) }
                    }
                }
            }
        }
    }

    fun deletePhoto(photoId: String) {
        change("Foto gelöscht") {
            val cover = repository.observeTrips().first()
                .firstOrNull { it.id == tripId }?.coverPhotoId
            if (cover == photoId) repository.clearCoverPhoto(tripId)
            // Die Zuordnung zum Eintrag verschwindet mit dem Foto; der Eintrag
            // selbst bleibt unverändert erhalten.
            repository.deletePhoto(photoId)
        }
    }

    /** Foto-Titel, leer bedeutet „optionales Feld noch nicht ausgefüllt“. */
    fun updatePhotoCaption(photoId: String, caption: String) {
        pendingCaptions[photoId] = caption
        scheduleTextSave("photo-$photoId") { flushCaption(photoId) }
    }

    fun setCoverPhoto(photoId: String) {
        change("Titelbild geändert") {
            repository.setCoverPhoto(tripId, photoId)
        }
    }

    fun clearCoverPhoto() {
        change("Titelbild geändert") {
            repository.clearCoverPhoto(tripId)
        }
    }

    /**
     * Der Ort eines Fotos wird in dessen Eintrag übernommen: Der Eintrag
     * bekommt genau diesen Pin, und alle Bilder des Eintrags wandern dorthin.
     */
    fun adoptPhotoLocation(photoId: String) {
        change("Ort des Eintrags geändert") {
            val photo = repository.observePhotos(tripId).first()
                .firstOrNull { it.id == photoId } ?: return@change
            val latitude = photo.latitude ?: return@change
            val longitude = photo.longitude ?: return@change
            val entry = repository.observeEntriesForTrip(tripId).first()
                .firstOrNull { it.id == photo.entryId } ?: return@change

            val stop = repository.observeStops(tripId).first().firstOrNull { candidate ->
                photoMatchesStop(
                    photo.latitude, photo.longitude, photo.capturedAt,
                    candidate.latitude, candidate.longitude, candidate.visitedAt,
                )
            } ?: addPhotoStop(
                title = placeNameResolver.resolve(latitude, longitude) ?: run {
                    val stamp = photo.capturedAt?.let {
                        SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(it))
                    } ?: "Foto"
                    "Foto · $stamp"
                },
                latitude = latitude,
                longitude = longitude,
                time = photo.capturedAt,
            )

            if (!stop.isArrivalDeparture) autoNameTripFrom(stop.title)
            repository.updateStop(stop.copy(entryId = entry.id))
            repository.updateEntry(
                entry.copy(
                    stopId = stop.id,
                    entryAt = entry.entryAt ?: photo.capturedAt,
                    placeFromPhoto = true,
                    timeFromPhoto = entry.entryAt == null && photo.capturedAt != null,
                ),
            )
            repository.observePhotos(tripId).first()
                .filter { it.entryId == entry.id }
                .forEach { child ->
                    repository.updatePhoto(keepOwnPlace(child, stop.id, latitude, longitude))
                }
        }
    }

    /** Kartenstil aus dem Reise-Menü. */
    fun setOverlayMode(mode: OverlayMode) {
        change("Kartenstil geändert") {
            val current = repository.observeTrips().first().firstOrNull { it.id == tripId }
                ?: return@change
            repository.updateTrip(current.copy(overlayMode = mode))
        }
    }

    /** Eigenes Aussehen dieser Reise; leer = wie die App. */
    fun setLook(look: TripLook) {
        change("Aussehen geändert") {
            val current = repository.observeTrips().first().firstOrNull { it.id == tripId }
                ?: return@change
            repository.updateTrip(current.copy(look = look))
        }
    }

    /** Standard-Verkehrsmittel der Reise aus dem Reise-Menü. */
    fun setDefaultTransportMode(mode: TransportMode) {
        change("Verkehrsmittel geändert") {
            val current = repository.observeTrips().first().firstOrNull { it.id == tripId }
                ?: return@change
            repository.updateTrip(current.copy(defaultTransportMode = mode))
        }
    }

    /** Umschalter zwischen automatischem Linien-Stil und glattem Direkt-Spline. */
    fun setRouteMode(routeMode: RouteMode) {
        change("Linie geändert") {
            val current = repository.observeTrips().first().firstOrNull { it.id == tripId }
                ?: return@change
            repository.updateTrip(current.copy(routeMode = routeMode))
        }
    }

    /**
     * Verkehrsmittel nur für den Abschnitt zwischen zwei Pins wählen.
     * [automatic] gilt dort ohne eigene Wahl: wer es wählt, folgt wieder dem
     * Standard der Reise und braucht keinen eigenen Eintrag.
     */
    fun chooseSegmentMode(
        fromStopId: String,
        toStopId: String,
        mode: TransportMode,
        automatic: TransportMode,
    ) {
        change("Verkehrsmittel geändert") {
            segmentLock.withLock {
                val id = segmentKey(fromStopId, toStopId)
                val existing = repository.observeSegmentModes(tripId).first()
                    .firstOrNull { it.id == id }
                if (mode == automatic && existing?.routing == null &&
                    existing?.hidden != true && existing?.transit != true
                ) {
                    repository.deleteSegmentMode(id)
                    return@withLock
                }
                val now = System.currentTimeMillis()
                repository.upsertSegmentMode(
                    SegmentMode(
                        id = id,
                        tripId = tripId,
                        fromStopId = fromStopId,
                        toStopId = toStopId,
                        mode = mode,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        // Eine selbst gewählte Routenführung bleibt erhalten.
                        routing = existing?.routing,
                        hidden = existing?.hidden ?: false,
                        transit = existing?.transit ?: false,
                    ),
                )
            }
        }
    }

    /**
     * Routenführung eines Abschnitts setzen (null = automatisch).
     * [currentMode] ist das gerade gezeigte Verkehrsmittel: es wird mit
     * gespeichert, falls der Abschnitt noch keinen eigenen Eintrag hat.
     */
    fun setSegmentRouting(
        fromStopId: String,
        toStopId: String,
        routing: RouteChoice?,
        currentMode: TransportMode,
    ) {
        change("Routenführung geändert") {
            segmentLock.withLock {
                val id = segmentKey(fromStopId, toStopId)
                val existing = repository.observeSegmentModes(tripId).first()
                    .firstOrNull { it.id == id }
                val now = System.currentTimeMillis()
                repository.upsertSegmentMode(
                    SegmentMode(
                        id = id,
                        tripId = tripId,
                        fromStopId = fromStopId,
                        toStopId = toStopId,
                        mode = existing?.mode ?: currentMode,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        routing = routing,
                        hidden = existing?.hidden ?: false,
                        transit = existing?.transit ?: false,
                    ),
                )
            }
        }
    }

    /**
     * Linie eines Abschnitts auf der Karte aus- oder einblenden. Pins, Fotos und
     * Kilometer bleiben. [currentMode] und [automatic] wie oben: Braucht der
     * Abschnitt nach dem Einblenden keinen eigenen Eintrag mehr, fällt er weg.
     */
    fun setSegmentHidden(
        fromStopId: String,
        toStopId: String,
        hidden: Boolean,
        currentMode: TransportMode,
        automatic: TransportMode,
    ) {
        change(if (hidden) "Abschnitt ausgeblendet" else "Abschnitt eingeblendet") {
            markSegment(fromStopId, toStopId, currentMode, automatic) { it.copy(hidden = hidden) }
        }
    }

    /** Abschnitt als Transit zählen oder wieder als Teil der Reise. */
    fun setSegmentTransit(
        fromStopId: String,
        toStopId: String,
        transit: Boolean,
        currentMode: TransportMode,
        automatic: TransportMode,
    ) {
        change(if (transit) "Als Transit markiert" else "Transit aufgehoben") {
            markSegment(fromStopId, toStopId, currentMode, automatic) { it.copy(transit = transit) }
        }
    }

    private suspend fun markSegment(
        fromStopId: String,
        toStopId: String,
        currentMode: TransportMode,
        automatic: TransportMode,
        edit: (SegmentMode) -> SegmentMode,
    ) = segmentLock.withLock {
        val id = segmentKey(fromStopId, toStopId)
        val existing = repository.observeSegmentModes(tripId).first().firstOrNull { it.id == id }
        val now = System.currentTimeMillis()
        val before = existing ?: SegmentMode(
            id = id,
            tripId = tripId,
            fromStopId = fromStopId,
            toStopId = toStopId,
            mode = currentMode,
            createdAt = now,
            updatedAt = now,
        )
        val after = edit(before)
        when {
            after == before -> Unit
            after.mode == automatic && after.routing == null && !after.hidden && !after.transit ->
                repository.deleteSegmentMode(id)
            else -> repository.upsertSegmentMode(after)
        }
    }

    private val segmentLock = Mutex()

    /**
     * Alle Pins der An- und Abreise gemeinsam setzen. Jedes andere Häkchen wird
     * entfernt, damit ein alter Endpin nicht irgendwo in der Mitte aus Datum und
     * Kilometern fällt. Die Änderungen laufen nacheinander in einer Coroutine –
     * ein gleichzeitiges Setzen und Löschen desselben Pins kann nicht gewinnen.
     */
    fun setOuterStops(stopIds: Set<String>) {
        change("An-/Abreise geändert") {
            // Schnelles Umschalten: jede Änderung wartet, bis die vorige fertig
            // geschrieben ist. Sonst könnte ein älterer Stand gewinnen.
            boundaryLock.withLock {
                val changes = repository.observeStops(tripId).first()
                    .filter { it.isArrivalDeparture != (it.id in stopIds) }
                    .map { it.copy(isArrivalDeparture = it.id in stopIds) }
                changes.filterNot { it.isArrivalDeparture }.forEach { repository.updateStop(it) }
                changes.filter { it.isArrivalDeparture }.forEach { repository.updateStop(it) }
            }
        }
    }

    private val boundaryLock = Mutex()

    private suspend fun orderedStopsNow(): List<Stop> = chronologicalStops(
        repository.observeStops(tripId).first(),
        repository.observeEntriesForTrip(tripId).first(),
        repository.observePhotos(tripId).first(),
    )

    /** Zeit ganz außen: vor (Anreise) bzw. nach (Abreise) allem anderen. */
    private suspend fun outermostTime(end: TripEnd, exceptStopId: String? = null): Long =
        timeForTripEnd(
            end,
            repository.observeStops(tripId).first().filter { it.id != exceptStopId },
            repository.observeEntriesForTrip(tripId).first(),
            repository.observePhotos(tripId).first(),
        )

    /** Zeit genau zwischen den beiden Pins, zwischen denen ein Zwischenstopp liegt. */
    private suspend fun timeBefore(position: Int, ordered: List<Stop>): Long {
        val times = stopTimes(
            ordered,
            repository.observeEntriesForTrip(tripId).first(),
            repository.observePhotos(tripId).first(),
        )
        val before = times.getValue(ordered[position - 1].id)
        val after = times.getValue(ordered[position].id)
        return before + (after - before) / 2L
    }

    /**
     * Neuer Pin als An- oder Abreise. Gibt es sie noch nicht, liegt seine Zeit
     * vor bzw. nach allem anderen, damit er sicher am Anfang oder Ende steht.
     * Mit [stopover] wird er ein Zwischenstopp: Die Strecke, in der er liegt,
     * teilt sich in zwei, und beide behalten ihr Verkehrsmittel.
     */
    fun createTripEnd(
        end: TripEnd,
        latitude: Double,
        longitude: Double,
        stopover: Boolean = false,
    ) {
        change(if (end == TripEnd.ARRIVAL) "Anreise angelegt" else "Abreise angelegt") {
            val stop = boundaryLock.withLock {
                val ordered = orderedStopsNow()
                val position = if (stopover) {
                    stopoverPosition(end, latitude, longitude, ordered) ?: return@change
                } else {
                    // Schon belegt (Doppeltipp): nichts tun.
                    if (tripEnds(ordered).at(end).isNotEmpty()) return@change
                    null
                }
                val added = repository.addStop(
                    tripId = tripId,
                    title = when {
                        stopover -> "Zwischenstopp"
                        end == TripEnd.ARRIVAL -> "Startort"
                        else -> "Zielort"
                    },
                    latitude = latitude,
                    longitude = longitude,
                    visitedAt = position?.let { timeBefore(it, ordered) } ?: outermostTime(end),
                    source = StopSource.MANUAL,
                )
                repository.updateStop(added.copy(isArrivalDeparture = true))
                if (position != null) {
                    splitSegmentMode(ordered[position - 1].id, added.id, ordered[position].id)
                }
                added
            }
            // Die Reise selbst heißt nicht nach dem Ort der An- oder Abreise.
            renameStopFromPlace(stop.id, latitude, longitude)
        }
    }

    /** Beide Hälften einer geteilten Strecke fahren so weiter wie die ganze. */
    private suspend fun splitSegmentMode(fromId: String, middleId: String, toId: String) {
        val whole = repository.observeSegmentModes(tripId).first()
            .firstOrNull { it.id == segmentKey(fromId, toId) } ?: return
        listOf(fromId to middleId, middleId to toId).forEach { (from, to) ->
            repository.upsertSegmentMode(
                whole.copy(id = segmentKey(from, to), fromStopId = from, toStopId = to),
            )
        }
    }

    /**
     * Vorhandenen Pin zur An- oder Abreise dazunehmen. Schließt er noch nicht
     * an sie an, bekommt er eine passende Zeit am Anfang bzw. Ende der Reise.
     */
    fun markTripEnd(end: TripEnd, stopId: String) {
        change("An-/Abreise geändert") {
            boundaryLock.withLock {
                val ordered = orderedStopsNow()
                val stop = ordered.firstOrNull { it.id == stopId } ?: return@withLock
                if (stop in tripEnds(ordered).at(end)) return@withLock
                setArrivalDeparture(stopId, true)
                if (tripEndCandidate(end, ordered)?.id == stopId) return@withLock
                val others = ordered.filter { it.id != stopId }
                val position = stopoverPosition(end, stop.latitude, stop.longitude, others)
                setStopTimeNow(
                    stopId,
                    position?.let { timeBefore(it, others) } ?: outermostTime(end, stopId),
                )
            }
        }
    }

    /**
     * Neuer Foto-Pin. Wurde das Foto unterwegs auf der An- oder Abreise
     * aufgenommen, gehört er dazu; sonst risse er ihre Strecken auseinander.
     */
    private suspend fun addPhotoStop(
        title: String,
        latitude: Double,
        longitude: Double,
        time: Long?,
    ): Stop = boundaryLock.withLock {
        val underway = insideTripEnd(
            time,
            repository.observeStops(tripId).first(),
            repository.observeEntriesForTrip(tripId).first(),
            repository.observePhotos(tripId).first(),
        )
        val stop = repository.addStop(
            tripId = tripId,
            title = title,
            latitude = latitude,
            longitude = longitude,
            visitedAt = time,
            source = StopSource.PHOTO,
        )
        if (!underway) return@withLock stop
        stop.copy(isArrivalDeparture = true).also { repository.updateStop(it) }
    }

    /** Markierung weg: Der Pin zählt wieder ganz normal zur Reise. */
    fun unmarkTripEnd(stopId: String) {
        change("An-/Abreise geändert") {
            boundaryLock.withLock { setArrivalDeparture(stopId, false) }
        }
    }

    private suspend fun setArrivalDeparture(stopId: String, value: Boolean) {
        repository.observeStops(tripId).first().firstOrNull { it.id == stopId }
            ?.let { repository.updateStop(it.copy(isArrivalDeparture = value)) }
    }

    /**
     * Löscht einen Pin. Einträge und Fotos werden automatisch vom Pin getrennt
     * (Datenbank-Regel ON DELETE SET NULL) und bleiben erhalten.
     */
    fun deleteStop(stopId: String) {
        change("Pin gelöscht") {
            repository.deleteStop(stopId)
        }
    }

    /**
     * Beim Ziehen eines Pins ziehen Eintrag und Bilder mit. Bei Pins ohne tbe
     * bleiben die Bilder ortsfest – nur der Pin wandert.
     */
    fun moveStop(
        stopId: String,
        latitude: Double,
        longitude: Double,
        moveLinkedContent: Boolean = true,
    ) {
        change("Pin verschoben") {
            moveStopNow(stopId, latitude, longitude, moveLinkedContent)
        }
    }

    /** Wie [moveStop], aber wartet, bis alles gespeichert ist. */
    private suspend fun moveStopNow(
        stopId: String,
        latitude: Double,
        longitude: Double,
        moveLinkedContent: Boolean = true,
    ) {
        run {
            val stopsNow = repository.observeStops(tripId).first()
            val stop = stopsNow.firstOrNull { it.id == stopId } ?: return
            repository.updateStop(stop.copy(latitude = latitude, longitude = longitude))
            if (!moveLinkedContent) return
            val oldLatitude = stop.latitude
            val oldLongitude = stop.longitude

            val entriesNow = repository.observeEntriesForTrip(tripId).first()
            val entryIds = entriesNow
                .filter { it.stopId == stopId || stop.entryId == it.id }
                .map { it.id }
                .toSet()
            if (stop.entryId != null) {
                entriesNow.firstOrNull { it.id == stop.entryId }
                    ?.takeIf { it.stopId != stopId }
                    ?.let { repository.updateEntry(it.copy(stopId = stopId)) }
            }
            // Fotos mit eigenem Ort bleiben, wo sie aufgenommen wurden. Nur
            // Fotos, die auf dem Pin saßen oder keinen eigenen Ort haben, ziehen mit.
            repository.observePhotos(tripId).first()
                .filter { it.stopId == stopId || it.entryId in entryIds }
                .forEach { photo ->
                    val follows = !hasOwnPlace(photo) ||
                        haversineMeters(
                            photo.latitude!!, photo.longitude!!, oldLatitude, oldLongitude,
                        ) < SAME_PLACE_METERS
                    repository.updatePhoto(
                        if (follows) {
                            photo.copy(
                                stopId = stopId,
                                latitude = latitude,
                                longitude = longitude,
                                locationEstimated = false,
                            )
                        } else {
                            photo.copy(stopId = stopId)
                        },
                    )
                }
        }
    }

    /** Standalone-Pin: nur der Pin zieht um, Fotos behalten ihre GPS-Daten. */
    fun moveStopOnly(stopId: String, latitude: Double, longitude: Double) =
        moveStop(stopId, latitude, longitude, moveLinkedContent = false)

    private fun placePhoto(photoId: String, latitude: Double, longitude: Double) =
        placePhotoAt(photoId, latitude, longitude)

    /**
     * Foto bekommt seinen Ort von Hand (lange auf die Karte drücken oder aus
     * der zl auf die Karte ziehen). Ein geschätzter Ort gilt danach als echt.
     */
    fun placePhotoAt(photoId: String, latitude: Double, longitude: Double) {
        change("Ort des Fotos geändert") {
            val photo = repository.observePhotos(tripId).first().firstOrNull { it.id == photoId }
            if (photo?.entryId != null) {
                // Foto im Eintrag: nur sein eigener Platz auf der Karte ändert
                // sich, Eintrag und Pin bleiben, wo sie sind.
                repository.updatePhoto(
                    photo.copy(latitude = latitude, longitude = longitude, locationEstimated = false),
                )
            } else {
                placePhotoNow(photoId, latitude, longitude)
            }
            _pendingPhotoId.value = null
        }
    }

    /** Loses Foto an einen Ort setzen; null = ohne Ort. */
    private suspend fun placePhotoNow(photoId: String, latitude: Double?, longitude: Double?) {
        val photo = repository.observePhotos(tripId).first().firstOrNull { it.id == photoId }
            ?: return
        val oldStopId = photo.stopId
        repository.updatePhoto(
            photo.copy(
                latitude = latitude,
                longitude = longitude,
                stopId = null,
                locationEstimated = false,
            ),
        )
        if (oldStopId != null) {
            // Nur leere Foto-Pins verschwinden – eigene Pins und Pins von
            // Einträgen bleiben immer stehen.
            val oldStop = repository.observeStops(tripId).first()
                .firstOrNull { it.id == oldStopId }
            val stillUsed = repository.observePhotos(tripId).first().any { it.stopId == oldStopId }
            if (!stillUsed && oldStop != null && oldStop.source == StopSource.PHOTO &&
                oldStop.entryId == null
            ) {
                repository.deleteStop(oldStopId)
            }
        }
        clusterUnassigned()
    }

    /** Hat das Foto einen eigenen (nicht geschätzten) Ort? */
    private fun hasOwnPlace(photo: Photo): Boolean =
        photo.latitude != null && photo.longitude != null && !photo.locationEstimated

    private inline fun ownOr(photo: Photo, fallback: Double?, value: (Photo) -> Double?): Double? =
        if (hasOwnPlace(photo)) value(photo) else fallback ?: value(photo)

    /**
     * Foto gehört zu einem Pin/Eintrag. Seinen eigenen Ort behält es – auf der
     * Karte liegt es unabhängig vom Eintrag dort, wo es aufgenommen wurde, und
     * stapelt sich nur, wenn es sich beim aktuellen Zoom mit anderen überdeckt.
     * Nur ein Foto ohne eigenen Ort bekommt den Ort des Pins.
     */
    private fun keepOwnPlace(photo: Photo, stopId: String, latitude: Double, longitude: Double): Photo =
        if (hasOwnPlace(photo)) {
            photo.copy(stopId = stopId)
        } else {
            photo.copy(stopId = stopId, latitude = latitude, longitude = longitude, locationEstimated = false)
        }

    /**
     * Einmal je Reise: Fotos in Einträgen, die früher auf den Pin des Eintrags
     * gesetzt wurden, kehren an ihren Aufnahmeort zurück (aus dem Import bzw.
     * dem EXIF der Datei). Fotos ohne Aufnahmeort bleiben auf dem Pin.
     * Nichts wird gelöscht; der Eintrag und seine Zuordnung bleiben.
     */
    private suspend fun releaseEntryPhotosOnce() {
        val key = "entry_photos_own_place_$tripId"
        if (settingsStore.isDone(key)) return
        val stopsById = repository.observeStops(tripId).first().associateBy { it.id }
        val entries = repository.observeEntriesForTrip(tripId).first().associateBy { it.id }
        repository.observePhotos(tripId).first()
            .filter { it.entryId != null && it.latitude != null && it.longitude != null }
            .forEach { photo ->
                val stop = (photo.stopId ?: entries[photo.entryId]?.stopId)
                    ?.let { stopsById[it] } ?: return@forEach
                val onPin = haversineMeters(
                    photo.latitude!!, photo.longitude!!, stop.latitude, stop.longitude,
                ) < SAME_PLACE_METERS
                if (!onPin) return@forEach
                val original = runCatching { originalOf(photo) }.getOrNull() ?: return@forEach
                if (!original.hasPlace) return@forEach
                val away = haversineMeters(
                    original.latitude!!, original.longitude!!, stop.latitude, stop.longitude,
                ) >= SAME_PLACE_METERS
                if (away) {
                    repository.updatePhoto(
                        photo.copy(
                            latitude = original.latitude,
                            longitude = original.longitude,
                            locationEstimated = false,
                        ),
                    )
                }
            }
        settingsStore.markDone(key)
    }

    /** Zeit und Ort, wie sie beim Import aus der Aufnahme kamen. */
    suspend fun originalOf(photo: Photo): PhotoOriginal = withContext(Dispatchers.IO) {
        val file = runCatching { PhotoImporter.read(photoStore.fileFor(photo.fileName)) }.getOrNull()
        photoOriginal(photo, file?.capturedAt, file?.latitude, file?.longitude)
    }

    /** Zeit eines Fotos ändern; es wandert in der Zeitleiste an die neue Stelle. */
    fun setPhotoTime(photoId: String, time: Long?) {
        change("Zeit des Fotos geändert") { setPhotoTimeNow(photoId, time) }
    }

    /** Zeit des Fotos wieder wie bei der Aufnahme. */
    fun resetPhotoTime(photoId: String) {
        change("Zeit des Fotos geändert") {
            val photo = repository.observePhotos(tripId).first()
                .firstOrNull { it.id == photoId } ?: return@change
            setPhotoTimeNow(photoId, originalOf(photo).capturedAt)
        }
    }

    /**
     * Ort des Fotos wieder wie bei der Aufnahme. Ein Foto im Eintrag bleibt
     * dort; nur sein Platz auf der Karte ändert sich. Hat die Aufnahme keinen
     * Ort, wird er wie beim Import aus der Reise geschätzt.
     */
    fun resetPhotoPlace(photoId: String) {
        change("Ort des Fotos geändert") {
            val photo = repository.observePhotos(tripId).first()
                .firstOrNull { it.id == photoId } ?: return@change
            val original = originalOf(photo)
            when {
                photo.entryId == null -> {
                    placePhotoNow(photoId, original.latitude, original.longitude)
                    if (!original.hasPlace) estimateMissingPlaces(setOf(photoId))
                }
                original.hasPlace -> repository.updatePhoto(
                    photo.copy(
                        latitude = original.latitude,
                        longitude = original.longitude,
                        locationEstimated = false,
                    ),
                )
            }
        }
    }

    private suspend fun setPhotoTimeNow(photoId: String, time: Long?) {
        val photo = repository.observePhotos(tripId).first().firstOrNull { it.id == photoId }
            ?: return
        val oldTime = photo.capturedAt
        if (oldTime == time) return
        repository.updatePhoto(photo.copy(capturedAt = time))
        if (photo.entryId != null) {
            followPhotoTime(photo.entryId, oldTime)
            return
        }
        if (photo.locationEstimated) {
            // Der Ort war nach der alten Zeit geschätzt: neu schätzen. Findet
            // sich nichts Passendes, bleibt der bisherige stehen.
            val moved = photo.copy(capturedAt = time)
            repository.updatePhoto(moved.copy(latitude = null, longitude = null, stopId = null))
            if (estimateMissingPlaces(setOf(photoId)) == 0) repository.updatePhoto(moved)
            return
        }
        val stop = photo.stopId?.let { id ->
            repository.observeStops(tripId).first().firstOrNull { it.id == id }
        } ?: return
        if (stop.source != StopSource.PHOTO || stop.entryId != null) return
        val shared = repository.observePhotos(tripId).first()
            .any { it.stopId == stop.id && it.id != photoId }
        if (!shared) {
            // Der Foto-Pin gehört nur zu diesem Foto und geht mit, solange
            // seine Zeit nicht von Hand geändert wurde.
            if (stop.visitedAt == oldTime) repository.updateStop(stop.copy(visitedAt = time))
        } else if (time != null && !photoMatchesStop(
                photo.latitude, photo.longitude, time,
                stop.latitude, stop.longitude, stop.visitedAt,
            )
        ) {
            // Passt zeitlich nicht mehr zur Gruppe: eigener oder anderer Foto-Pin.
            placePhotoNow(photoId, photo.latitude, photo.longitude)
        }
    }

    /**
     * Kommt die Zeit eines Eintrags aus seinen Fotos, richtet sie sich nach dem
     * jetzt frühesten Foto. Sein Pin geht mit, damit die Route dazu passt.
     */
    private suspend fun followPhotoTime(entryId: String, oldPhotoTime: Long?) {
        flushEntryText(entryId)
        val entry = repository.observeEntriesForTrip(tripId).first()
            .firstOrNull { it.id == entryId } ?: return
        if (!entry.timeFromPhoto) return
        val earliest = repository.observePhotos(tripId).first()
            .filter { it.entryId == entryId }.mapNotNull { it.capturedAt }.minOrNull() ?: return
        repository.updateEntry(entry.copy(entryAt = earliest))
        val stop = repository.observeStops(tripId).first()
            .firstOrNull { it.id == entry.stopId } ?: return
        if (stop.visitedAt == entry.entryAt || stop.visitedAt == oldPhotoTime) {
            repository.updateStop(stop.copy(visitedAt = earliest))
        }
    }

    /** Foto aus der zl auf einen vorhandenen Pin gezogen. */
    fun assignPhotoToStop(photoId: String, stopId: String) {
        change("Ort des Fotos geändert") {
            val photo = repository.observePhotos(tripId).first().firstOrNull { it.id == photoId }
                ?: return@change
            val stop = repository.observeStops(tripId).first().firstOrNull { it.id == stopId }
                ?: return@change
            repository.updatePhoto(
                photo.copy(
                    latitude = stop.latitude,
                    longitude = stop.longitude,
                    stopId = stop.id,
                    locationEstimated = false,
                ),
            )
        }
    }

    /** Gibt einem Eintrag ohne Ort einen neuen Pin – auch per Drag & Drop. */
    fun placeEntryAt(entryId: String, latitude: Double, longitude: Double) {
        change("Ort des Eintrags geändert") {
            val entry = repository.observeEntriesForTrip(tripId)
                .first().firstOrNull { it.id == entryId }
                ?: return@change
            val number = stops.value.size + 1
            val name = placeNameResolver.resolve(latitude, longitude)
            val stop = repository.addStop(tripId, name ?: "Wegpunkt $number", latitude, longitude)
            autoNameTripFrom(name)
            repository.updateEntry(entry.copy(stopId = stop.id, placeFromPhoto = false))
            repository.updateStop(stop.copy(entryId = entryId))
            repository.observePhotos(tripId).first()
                .filter { it.entryId == entryId }
                .forEach { photo -> repository.updatePhoto(keepOwnPlace(photo, stop.id, latitude, longitude)) }
            _pendingEntryId.value = null
        }
    }

    /** Eintrag aus der Timeline auf einen vorhandenen Pin ablegen. */
    fun assignEntryToStop(entryId: String, stopId: String) {
        change("Ort des Eintrags geändert") {
            val entry = repository.observeEntriesForTrip(tripId)
                .first().firstOrNull { it.id == entryId } ?: return@change
            val stop = repository.observeStops(tripId).first()
                .firstOrNull { it.id == stopId } ?: return@change
            autoNameTripFrom(stop.title)
            repository.updateEntry(entry.copy(stopId = stop.id, placeFromPhoto = false))
            repository.updateStop(stop.copy(entryId = entryId))
            repository.observePhotos(tripId).first()
                .filter { it.entryId == entryId }
                .forEach { photo ->
                    repository.updatePhoto(keepOwnPlace(photo, stop.id, stop.latitude, stop.longitude))
                }
        }
    }

    /** alter Name für den „Ort setzen"-Knopf aus dem Vollbild. */
    private fun placeEntry(entryId: String, latitude: Double, longitude: Double) {
        placeEntryAt(entryId, latitude, longitude)
    }

    /**
     * Fotos mit Ort werden gruppiert. Wichtig: neue Fotos werden auch in einen
     * schon vorhandenen Foto-Stopp einsortiert – sonst entstand pro Import ein
     * eigener Stopp. Das war der Gruppierungs-Bug.
     */
    private suspend fun clusterUnassigned() {
        val all = repository.observePhotos(tripId).first()
        val entries = repository.observeEntriesForTrip(tripId).first()
        val loose = all.filter {
            it.stopId == null && it.latitude != null && it.longitude != null
        }
        if (loose.isEmpty()) return

        val photoStops = repository.observeStops(tripId).first()
            .filter { it.source == StopSource.PHOTO }
        val remaining = mutableListOf<Photo>()

        withContext(Dispatchers.Default) {
            loose.forEach { photo ->
                val target = photoStops.firstOrNull { stop ->
                    photoMatchesStop(
                        photo.latitude,
                        photo.longitude,
                        photo.capturedAt,
                        stop.latitude,
                        stop.longitude,
                        stop.visitedAt,
                    )
                }
                if (target != null) {
                    repository.updatePhoto(photo.copy(stopId = target.id))
                } else {
                    remaining.add(photo)
                }
            }

            clusterPhotos(remaining).forEach { cluster ->
                val latitude = cluster.mapNotNull { it.latitude }.average()
                val longitude = cluster.mapNotNull { it.longitude }.average()
                val capturedAt = cluster.first().capturedAt
                val formatted = capturedAt?.let {
                    SimpleDateFormat("dd.MM. HH:mm", Locale.GERMANY).format(Date(it))
                } ?: "Ohne Zeit"
                val place = placeNameResolver.resolve(latitude, longitude)
                val title = if (place != null) "$place · Fotos" else "Fotos · $formatted"
                val stop = addPhotoStop(title, latitude, longitude, capturedAt)
                if (!stop.isArrivalDeparture) autoNameTripFrom(place)
                cluster.forEach { photo -> repository.updatePhoto(photo.copy(stopId = stop.id)) }
                cluster.mapNotNull { it.entryId }.toSet().forEach { id ->
                    entries.firstOrNull { it.id == id && it.stopId == null }
                        ?.let { repository.updateEntry(it.copy(stopId = stop.id)) }
                }
            }
        }
    }

    fun addWaypoint(
        afterStopId: String?,
        latitude: Double,
        longitude: Double,
    ) {
        change("Linie verbogen") {
            repository.addWaypoint(tripId, afterStopId, latitude, longitude)
        }
    }

    fun moveWaypoint(waypoint: RouteWaypoint, latitude: Double, longitude: Double) {
        change("Linie verbogen") {
            repository.updateWaypoint(
                waypoint.copy(
                    latitude = latitude,
                    longitude = longitude,
                ),
            )
        }
    }

    fun deleteWaypoint(id: String) {
        change("Linienpunkt gelöscht") { repository.deleteWaypoint(id) }
    }

    // Ganz am Ende: alle Felder sind gesetzt, bevor die Umstellung startet.
    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Frühere Versionen ließen Fotos gelöschter Einträge unsichtbar zurück.
            runCatching { repository.releaseLostEntryLinks(tripId) }
            runCatching { releaseEntryPhotosOnce() }
        }
    }

    private companion object {
        /** Bis zu diesem Abstand gilt ein Foto als „auf dem Pin“. */
        const val SAME_PLACE_METERS = 5.0
    }
}
