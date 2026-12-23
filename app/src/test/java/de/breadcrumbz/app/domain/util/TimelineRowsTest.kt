package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.TimelineItem
import de.breadcrumbz.app.domain.model.TimelineKind
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineRowsTest {
    private fun at(day: Int, hour: Int): Long = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.AUGUST, day, hour, 0)
    }.timeInMillis

    private fun item(id: String, time: Long) = TimelineItem(
        id = id, time = time, kind = TimelineKind.ENTRY, title = "", subtitle = "",
        stopId = null, entryId = null, photoId = null, hasLocation = false,
    )

    @Test
    fun tageBekommenUeberschriftUndLeereTageZaehlenNicht() {
        val rows = timelineRows(
            listOf(item("c", at(5, 9)), item("a", at(1, 8)), item("b", at(1, 23))),
        )
        assertEquals(
            listOf("day-2026-08-01", "a", "b", "day-2026-08-05", "c"),
            rows.map { it.key },
        )
        assertEquals(listOf(1, 2), rows.filterIsInstance<TimelineRow.Day>().map { it.number })
    }

    @Test
    fun fotoImEintragFuehrtZumEintrag() {
        val rows = timelineRows(listOf(item("entry-e1", at(1, 8)), item("photo-p9", at(1, 9))))
        val photos = mapOf("e1" to listOf("p1"))
        assertEquals(1, rowIndexFor(rows, "entryphoto-p1", photos))
        assertEquals(2, rowIndexFor(rows, "photo-p9", photos))
        assertEquals(-1, rowIndexFor(rows, "entryphoto-weg", photos))
        assertEquals(-1, rowIndexFor(rows, null, photos))
    }

    @Test
    fun keinBildBleibtAlleinInDerLetztenReihe() {
        assertEquals(emptyList<List<Int>>(), pairRows(emptyList<Int>()))
        assertEquals(listOf(listOf(1)), pairRows(listOf(1)))
        assertEquals(listOf(listOf(1, 2, 3)), pairRows(listOf(1, 2, 3)))
        assertEquals(listOf(listOf(1, 2), listOf(3, 4, 5)), pairRows(listOf(1, 2, 3, 4, 5)))
    }

    @Test
    fun stelleInDerListeIstDasObersteSichtbareElement() {
        // Zeilen: 0 Tag 1, 1 a, 2 b, 3 Tag 2, 4 c
        val rows = timelineRows(
            listOf(item("a", at(1, 8)), item("b", at(1, 9)), item("c", at(2, 8))),
        )
        val visible = listOf(VisibleRow(0, 48), VisibleRow(1, 40), VisibleRow(2, 200), VisibleRow(4, 400))
        assertEquals("b", currentListKey(rows, visible, topPx = 56, atEnd = false))
        assertEquals("c", currentListKey(rows, visible, topPx = 56, atEnd = true))
        assertEquals("c", currentListKey(rows, listOf(VisibleRow(3, 48), VisibleRow(4, 400)), 56, false))
        assertEquals(null, currentListKey(rows, emptyList(), 56, false))
    }

    @Test
    fun eingeklapptePinsAendernDieTagesnummernNicht() {
        val all = listOf(item("a", at(1, 8)), item("pin", at(2, 8)), item("c", at(3, 8)))
        val rows = timelineRows(all.filter { it.id != "pin" }, all)
        assertEquals(listOf(1, 3), rows.filterIsInstance<TimelineRow.Day>().map { it.number })
    }
}
