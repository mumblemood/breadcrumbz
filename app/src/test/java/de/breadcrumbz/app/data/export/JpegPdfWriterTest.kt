package de.breadcrumbz.app.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class JpegPdfWriterTest {
    private fun pdf(pages: Int): String {
        val out = ByteArrayOutputStream()
        JpegPdfWriter(out, "Äpfel").use { pdf ->
            repeat(pages) { pdf.addPage(byteArrayOf(-1, -40, it.toByte(), -39 + 0), 10, 20, 419.53f, 750f) }
            pdf.finish()
        }
        return out.toString(Charsets.ISO_8859_1.name())
    }

    @Test
    fun verzeichnisZeigtAufJedesObjekt() {
        val file = pdf(3)
        val table = file.substringAfterLast("startxref\n").substringBefore("\n").toInt()
        assertTrue(file.startsWith("xref\n", table))
        val rows = file.substring(table).lines().drop(3).takeWhile { it.endsWith("n ") }
        // Katalog, Seitenliste, Titel und je Seite drei Objekte.
        assertEquals(3 + 3 * 3, rows.size)
        rows.forEachIndexed { index, row ->
            assertTrue(file.startsWith("${index + 1} 0 obj\n", row.take(10).toInt()))
        }
    }

    @Test
    fun seitenzahlUndTitelStimmen() {
        val file = pdf(2)
        assertTrue(file.contains("/Count 2 "))
        assertTrue(file.contains("/Title <FEFF00C40070"))
        assertTrue(file.contains("/MediaBox [0 0 419.53 750.00]"))
    }
}
