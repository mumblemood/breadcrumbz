package de.breadcrumbz.app

import android.content.Intent
import android.graphics.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.breadcrumbz.app.domain.model.*
import de.breadcrumbz.app.ui.trips.DiaryExporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.*

@RunWith(AndroidJUnit4::class)
class TmpDiaryTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { Thread.sleep(900); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun jpg(w: Int, h: Int, c: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawColor(c)
        k.drawCircle(w / 2f, h / 2f, h / 4f, Paint().apply { color = Color.WHITE })
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
    private fun tap(sel: BySelector) { dev.findObject(By.text("Wait"))?.click(); val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); o.click(); Thread.sleep(700) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val trip = repo.createTrip("Java und Bali 2025")
        val day = 86400000L; val t0 = 1750212000000L
        val pins = listOf(Triple("Jakarta", -6.2 to 106.82, 0.1), Triple("Bogor", -6.6 to 106.8, 1.0), Triple("Bandung", -6.92 to 107.61, 1.3), Triple("Tangkuban Perahu", -6.76 to 107.61, 2.2),
            Triple("Pangandaran", -7.69 to 108.65, 3.3), Triple("Yogyakarta", -7.8 to 110.37, 5.2), Triple("Borobudur", -7.61 to 110.2, 6.0), Triple("Prambanan", -7.75 to 110.49, 7.1),
            Triple("Malang", -7.98 to 112.63, 9.2), Triple("Bromo", -7.94 to 112.95, 10.0), Triple("Ijen", -8.06 to 114.24, 12.2), Triple("Ubud", -8.51 to 115.26, 14.1), Triple("Sanur", -8.69 to 115.26, 16.0))
        val stops = pins.map { (n, p, d) -> repo.addStop(trip.id, n, p.first, p.second, t0 + (d * day).toLong()) }
        val colors = listOf(0xFF557799, 0xFF995544, 0xFF448855, 0xFF886699, 0xFFAA8833, 0xFF337777, 0xFF774433)
        var n = 0
        suspend fun entry(stop: Int, title: String, body: String, count: Int, decor: List<PageItem> = emptyList()) {
            val e = repo.addEntry(trip.id, stops[stop].id, title, body)
            repo.updateEntry(e.copy(entryAt = t0 + (pins[stop].third * day).toLong()))
            repeat(count) { i ->
                val f = app.container.photoStore.save(jpg(if (i % 3 == 1) 900 else 1600, if (i % 3 == 1) 1600 else 1100, colors[(n) % 7].toInt()), "image/jpeg")
                repo.insertPhoto(Photo("p${n++}", trip.id, null, e.id, f, "image/jpeg", t0 + (pins[stop].third * day).toLong() + i, null, null, if (i % 2 == 0) "Foto $n" else "", i, 0L))
            }
            if (decor.isNotEmpty()) repo.setPageDecor(e.id, PageDecor(decor, 1150f).encode())
        }
        entry(0, "Ankunft", "Heiß, laut und voller Garküchen. Wir sind gleich los und haben uns durch die Altstadt treiben lassen.", 1)
        entry(5, "Yogyakarta", (1..60).joinToString(" ") { "Satz Nummer $it erzählt etwas." }, 5, listOf(PageItem("s", sticker = "sun", size = 170f, x = .8f, y = .2f, rotation = 15f)))
        entry(9, "Vulkan", "Früh um drei los, dann stundenlang durch das Sandmeer gelaufen. Oben war es eiskalt!", 1, listOf(PageItem("e", sticker = "emoji:🌋", size = 150f, x = .75f, y = .45f), PageItem("t", text = "geschafft!", color = PageColor.RED, size = 80f, rotation = -10f, x = .7f, y = .6f)))
        entry(12, "Letzter Abend", "Füße im Sand, Bintang in der Hand.", 2)
        // Prambanan > Malang: durchgefahren.
        repo.upsertSegmentMode(SegmentMode(de.breadcrumbz.app.domain.util.segmentKey(stops[7].id, stops[8].id), trip.id, stops[7].id, stops[8].id, TransportMode.CAR, t0, t0, transit = true))
        repo.setCoverPhoto(trip.id, "p0")
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.findObject(By.text("Später")), 6000)?.click(); Thread.sleep(800)
        tap(By.textContains("Java und Bali")); Thread.sleep(25000); shot("02-karte")
        tap(By.desc("Reise-Einstellungen")); shot("03-menue"); tap(By.text("Tagebuch als PDF …")); shot("04-dialog")
        val begin = System.currentTimeMillis()
        tap(By.text("Teilen"))
        val share = File(app.cacheDir, "share")
        var size = -1L
        for (i in 0..60) { Thread.sleep(1500); val f = share.listFiles()?.firstOrNull(); if (f != null && f.length() > 0 && f.length() == size) break; size = f?.length() ?: -1 }
        Thread.sleep(2500); shot("05-teilen")
        share.listFiles()!!.first().copyTo(File(dir, "tagebuch.pdf"), true)
        File(dir, "info.txt").writeText("Dauer ${System.currentTimeMillis() - begin} ms")
    }
}
