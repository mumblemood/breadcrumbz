package de.breadcrumbz.app.domain.undo

import de.breadcrumbz.app.domain.model.Entry
import de.breadcrumbz.app.domain.model.Photo
import de.breadcrumbz.app.domain.model.Stop
import de.breadcrumbz.app.domain.model.StopSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.coroutineContext

class UndoHistoryTest {
    /** Kleine Reise im Speicher; schreibt wie die Datenbank, was geplant wurde. */
    private class MemoryRows : TripRows {
        val rows = mutableMapOf<RowRef, Any>()
        var failing = false

        override suspend fun find(ref: RowRef): Any? = rows[ref]

        override suspend fun apply(changes: List<RowChange>): Boolean {
            if (failing) error("Datenbank voll")
            val writes = planWrites(changes, ::find)
            writes.forEach { write ->
                when (write) {
                    is RowWrite.Insert -> rows[write.ref] = write.row
                    is RowWrite.Update -> rows[write.ref] = write.row
                    is RowWrite.Delete -> rows.remove(write.ref)
                }
            }
            return writes.isNotEmpty()
        }
    }

    private val trip = MemoryRows()
    private var clock = 0L
    private val history = UndoHistory(maxSteps = 3, now = { clock })

    private val pin = RowRef(RowKind.STOP, "s")
    private val entry = RowRef(RowKind.ENTRY, "e")
    private val photo = RowRef(RowKind.PHOTO, "p")

    private fun stop(title: String = "Rom", latitude: Double = 1.0, entryId: String? = null) = Stop(
        id = "s", tripId = "t", entryId = entryId, title = title, latitude = latitude,
        longitude = 2.0, sortIndex = 0, visitedAt = null, source = StopSource.MANUAL,
        distanceFromPreviousMeters = null, distanceSource = null, distanceUpdatedAt = null,
        createdAt = 0, updatedAt = clock,
    )

    private fun entry(body: String = "", stopId: String? = null) = Entry(
        id = "e", tripId = "t", stopId = stopId, entryAt = null, title = "", body = body,
        sortIndex = 0, createdAt = 0, updatedAt = clock,
    )

    private fun photo(stopId: String? = null, entryId: String? = null) = Photo(
        id = "p", tripId = "t", stopId = stopId, entryId = entryId, fileName = "p.jpg",
        mimeType = "image/jpeg", capturedAt = null, latitude = null, longitude = null,
        caption = "", sortIndex = 0, createdAt = 0,
    )

    private suspend fun write(ref: RowRef, row: Any?) {
        val before = trip.rows[ref]
        if (row == null) trip.rows.remove(ref) else trip.rows[ref] = row
        coroutineContext[UndoAction]?.let { history.note(it, listOf(RowChange(ref, before, row))) }
    }

    @Test
    fun `geloeschter Pin kommt samt Verknuepfungen zurueck`() = runBlocking {
        trip.rows += mapOf(pin to stop(), entry to entry(stopId = "s"), photo to photo(stopId = "s"))
        history.record("Pin gelöscht") {
            write(entry, entry())
            write(photo, photo())
            write(pin, null)
        }
        assertEquals("Pin gelöscht", history.undo(trip)?.label)
        assertEquals("Rom", (trip.rows[pin] as Stop).title)
        assertEquals("s", (trip.rows[entry] as Entry).stopId)
        assertEquals("s", (trip.rows[photo] as Photo).stopId)

        assertEquals("Pin gelöscht", history.redo(trip)?.label)
        assertNull(trip.rows[pin])
        assertNull((trip.rows[entry] as Entry).stopId)
    }

    @Test
    fun `spaetere Aenderungen an anderen Feldern bleiben stehen`() = runBlocking {
        trip.rows[pin] = stop()
        history.record("Pin verschoben") { write(pin, stop(latitude = 5.0)) }
        // Nicht mitgeschrieben, z. B. ein nachgeladener Ortsname.
        write(pin, stop(title = "Roma", latitude = 5.0))
        history.undo(trip)
        assertEquals(stop(title = "Roma", latitude = 1.0), trip.rows[pin])
    }

    @Test
    fun `verschachtelte Handlungen sind ein Schritt, Text bleibt eigen`() = runBlocking {
        history.record("Fotos eingefügt") {
            history.record("Eintrag angelegt") { write(entry, entry()) }
            history.record("Text geändert", separate = true) { write(entry, entry("Hallo")) }
            write(photo, photo(entryId = "e"))
        }
        assertEquals("Text geändert", history.undo(trip)?.label)
        assertEquals("", (trip.rows[entry] as Entry).body)
        assertEquals("Fotos eingefügt", history.undo(trip)?.label)
        assertTrue(trip.rows.isEmpty())
        assertNull(history.undo(trip))
    }

    @Test
    fun `Tippen wird zusammengefasst, nach einer Pause nicht`() = runBlocking {
        trip.rows[entry] = entry()
        suspend fun type(text: String) =
            history.record("Text geändert", mergeKey = "e") { write(entry, entry(text)) }
        type("a")
        type("ab")
        clock += 61_000
        type("abc")
        history.undo(trip)
        assertEquals("ab", (trip.rows[entry] as Entry).body)
        history.undo(trip)
        assertEquals("", (trip.rows[entry] as Entry).body)
    }

    @Test
    fun `neue Aenderung verwirft Wiederholen, wirkungslose Schritte werden uebersprungen`() = runBlocking {
        trip.rows[pin] = stop()
        history.record("A") { write(pin, stop("A")) }
        history.undo(trip)
        assertEquals(UndoState(undoLabel = null, redoLabel = "A"), history.state.value)
        history.record("B") { write(pin, stop("B")) }
        assertEquals(UndoState(undoLabel = "B", redoLabel = null), history.state.value)
        history.record("Eintrag") { write(entry, entry()) }
        trip.rows.remove(entry)
        assertEquals("B", history.undo(trip)?.label)
    }

    @Test
    fun `verworfener leerer Eintrag und gleicher Stand hinterlassen keinen Schritt`() = runBlocking {
        history.record("Eintrag angelegt") { write(entry, entry()) }
        history.forget(entry)
        trip.rows[pin] = stop()
        clock = 5
        history.record("Nichts") { write(pin, stop()) }
        assertEquals(UndoState(), history.state.value)
    }

    @Test
    fun `fehlgeschlagener Schritt bleibt erhalten und alte fallen heraus`() = runBlocking {
        trip.rows[pin] = stop("0")
        (1..4).forEach { number -> history.record("$number") { write(pin, stop("$number")) } }
        trip.failing = true
        assertTrue(runCatching { history.undo(trip) }.isFailure)
        assertEquals("4", history.state.value.undoLabel)
        trip.failing = false
        repeat(5) { history.undo(trip) }
        assertEquals("1", (trip.rows[pin] as Stop).title)
    }

    @Test
    fun `Verweis auf fehlenden Pin wird leer`() = runBlocking {
        trip.rows += mapOf(photo to photo(stopId = "s"), pin to stop())
        history.record("Foto gelöscht") { write(photo, null) }
        trip.rows.remove(pin)
        history.undo(trip)
        assertNull((trip.rows[photo] as Photo).stopId)
    }
}
