package de.breadcrumbz.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class BookOptionsTest {
    @Test
    fun `Aenderungen am Fotobuch bleiben beim Speichern gleich`() {
        val changed = BookOptions(
            title = "Java „und“ Bali", subtitle = "", coverPhotoId = "p1", map = false, weather = false,
            skipped = setOf(BookOptions.entryKey("e1"), BookOptions.photosKey("p7")),
            format = BookFormat.SQUARE, hiddenPhotos = setOf("p2"), fullPhotos = setOf("p3"),
            crops = mapOf("p3" to PhotoCrop(0.25f, 0.5f, 1.5f)),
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

    @Test
    fun `Fotoausschnitt bleibt im Bild und passt zum Rahmen`() {
        // Querformat auf hoher Seite, ganz nach rechts geschoben.
        val right = photoWindow(4000, 3000, 0.5f, PhotoCrop(x = 1f))
        assertEquals(listOf(2500f, 0f, 1500f, 3000f), listOf(right.left, right.top, right.width, right.height))
        // Ganzes Foto: mittig, oben und unten bleibt Papier.
        val whole = photoWindow(4000, 3000, 0.5f, PhotoCrop(x = 1f, zoom = wholePhotoZoom(4000, 3000, 0.5f)))
        assertEquals(0f, whole.left, 0.5f)
        assertEquals(4000f, whole.width, 0.5f)
        assertEquals(-2500f, whole.top, 0.5f)
    }
}
