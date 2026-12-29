package de.breadcrumbz.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BookOptionsTest {
    @Test
    fun `Aenderungen am Fotobuch bleiben beim Speichern gleich`() {
        val changed = BookOptions(
            title = "Java „und“ Bali", subtitle = "", coverPhotoId = "p1", map = false, weather = false,
            skipped = setOf(BookOptions.entryKey("e1"), BookOptions.photosKey("p7")),
        )
        assertEquals(changed, BookOptions.decode(changed.encode()))
        assertEquals(BookOptions(), BookOptions.decode(BookOptions().encode()))
        assertEquals(BookOptions(), BookOptions.decode("kaputt"))
    }

    @Test
    fun `Buch geht auf und die Quellen finden immer Platz`() {
        for (count in 1..6) for (back in listOf(true, false)) for (sources in listOf(true, false)) {
            for (takes in listOf(true, false)) {
                val blanks = closingBlanks(count, back, sources, takes)
                assertEquals(0, (count + blanks + if (back) 1 else 0) % 2)
                if (sources && !takes) assertEquals(true, blanks > 0)
            }
        }
    }
}
