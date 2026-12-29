package de.breadcrumbz.app.data.export

import java.io.Closeable
import java.io.OutputStream
import java.util.Locale

/**
 * Schreibt ein PDF, bei dem jede Seite ein JPEG ist. Seite für Seite direkt in
 * die Datei: Auch ein Tagebuch mit hunderten Fotos braucht so nur den Speicher
 * einer Seite. (Androids PdfDocument hielte alle Bilder bis zum Schluss im
 * Speicher und legte sie unkomprimiert ab.)
 */
class JpegPdfWriter(output: OutputStream, private val title: String) : Closeable {
    private val out = output.buffered()
    private var position = 0L
    /** Dateiposition je Objekt; Objektnummer = Index + 1. */
    private val offsets = mutableListOf(0L, 0L, 0L)
    private val pageObjects = mutableListOf<Int>()

    init {
        write("%PDF-1.4\n")
        // Kommentar mit Bytes über 127: So erkennen Programme die Datei als binär.
        write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), 10))
    }

    /** [width] × [height] in Punkt (1/72 Zoll), [pixelWidth] × [pixelHeight] wie im JPEG. */
    fun addPage(jpeg: ByteArray, pixelWidth: Int, pixelHeight: Int, width: Float, height: Float) {
        val image = newObject()
        write(
            "$image 0 obj\n<< /Type /XObject /Subtype /Image /Width $pixelWidth /Height $pixelHeight " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n",
        )
        write(jpeg)
        write("\nendstream\nendobj\n")

        val w = number(width)
        val h = number(height)
        val content = "q $w 0 0 $h 0 0 cm /Im0 Do Q"
        val contentObject = newObject()
        write("$contentObject 0 obj\n<< /Length ${content.length} >>\nstream\n$content\nendstream\nendobj\n")

        val page = newObject()
        write(
            "$page 0 obj\n<< /Type /Page /Parent $PAGES 0 R /MediaBox [0 0 $w $h] " +
                "/Resources << /XObject << /Im0 $image 0 R >> >> /Contents $contentObject 0 R >>\nendobj\n",
        )
        pageObjects += page
    }

    /**
     * Schreibt Inhaltsverzeichnis und Abschluss. PDF-Programme mit Doppelseiten
     * zeigen die Titelseite allein rechts, wie im gebundenen Buch. Ohne
     * diesen Aufruf ist die Datei unlesbar.
     */
    fun finish() {
        beginFixed(CATALOG)
        write("<< /Type /Catalog /Pages $PAGES 0 R /PageLayout /TwoPageRight >>\nendobj\n")
        beginFixed(PAGES)
        write("<< /Type /Pages /Count ${pageObjects.size} /Kids [${pageObjects.joinToString(" ") { "$it 0 R" }}] >>\nendobj\n")
        beginFixed(INFO)
        val hexTitle = title.toByteArray(Charsets.UTF_16BE).joinToString("") { "%02X".format(it.toInt() and 0xFF) }
        write("<< /Title <FEFF$hexTitle> /Producer (Breadcrumbz) >>\nendobj\n")

        val table = position
        write("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { write(String.format(Locale.ROOT, "%010d 00000 n \n", it)) }
        write("trailer\n<< /Size ${offsets.size + 1} /Root $CATALOG 0 R /Info $INFO 0 R >>\nstartxref\n$table\n%%EOF\n")
        out.flush()
    }

    override fun close() = out.close()

    private fun newObject(): Int {
        offsets += position
        return offsets.size
    }

    private fun beginFixed(id: Int) {
        offsets[id - 1] = position
        write("$id 0 obj\n")
    }

    private fun number(value: Float): String = String.format(Locale.ROOT, "%.2f", value)

    private fun write(text: String) = write(text.toByteArray(Charsets.ISO_8859_1))

    private fun write(bytes: ByteArray) {
        out.write(bytes)
        position += bytes.size
    }

    private companion object {
        const val CATALOG = 1
        const val PAGES = 2
        const val INFO = 3
    }
}
