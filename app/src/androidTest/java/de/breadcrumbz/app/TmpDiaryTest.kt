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
    private fun tap(sel: BySelector) { val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); o.click(); Thread.sleep(700) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        // Aus v0.67 übernommen (Migration 19 -> 20)?
        val old = repo.observeAllEntries().first()
        assertEquals("Alt-Eintrag", old.single { it.id == "altE" }.title)
        assertEquals("", old.single { it.id == "altE" }.pageDecor)
        val trip = repo.createTrip("Indonesien 2025")
        val stop = repo.addStop(trip.id, "Bromo, Jawa Timur", -7.94, 112.95, 1750225380000)
        repo.addStop(trip.id, "Malang", -7.98, 112.63, 1750325380000)
        val e1 = repo.addEntry(trip.id, stop.id, "Vulkan", "Früh um drei los, dann stundenlang durch das Sandmeer gelaufen. Oben war es eiskalt, aber der Sonnenaufgang war jeden Schritt wert!")
        repo.updateEntry(e1.copy(entryAt = 1750225380000))
        val e2 = repo.addEntry(trip.id, null, "Ein ziemlich langer Titel für einen Tag", (1..60).joinToString(" ") { "Satz Nummer $it erzählt etwas." })
        repo.updateEntry(e2.copy(entryAt = 1750325380000))
        repo.setPageDecor(e1.id, PageDecor(listOf(PageItem("z", text = "geschafft!", color = PageColor.RED, size = 70f, rotation = -10f, x=.6f, y = .5f))).encode()); repo.setPageDecor(e1.id, "")
        val colors = listOf(0xFF557799, 0xFF995544, 0xFF448855, 0xFF886699, 0xFFAA8833, 0xFF337777, 0xFF774433)
        suspend fun photo(e: String, i: Int, w: Int, h: Int) {
            val f = app.container.photoStore.save(jpg(w, h, colors[i].toInt()), "image/jpeg")
            repo.insertPhoto(Photo("p$e$i", trip.id, null, e, f, "image/jpeg", 1750225380000 + i, null, null, if (i % 2 == 0) "Foto Nummer $i" else "", i, 0L))
        }
        photo(e1.id, 0, 1600, 1200)
        for (i in 0..6) photo(e2.id, i, if (i % 3 == 1) 900 else 1600, if (i % 3 == 1) 1600 else 1000)

        repo.setPageDecor(e2.id, PageDecor(listOf(PageItem("s", sticker = "sun", size = 170f, x = .8f, y = .2f, rotation = 15f), PageItem("m", sticker = "mountain", x = .2f, y = .55f)) + PageItem("t", text = "Hallo\nWelt", font = PageFont.SCRIPT, color = PageColor.BLUE, size = 90f, rotation = -12f, y = .6f) +
            PageItem("k", sticker = "tape_red", size = 260f, y = .3f, x = .8f, rotation = 30f), 1150f).encode())
        val pdf = File(dir, "tagebuch.pdf")
        val t0 = System.currentTimeMillis()
        val n = DiaryExporter(app, de.breadcrumbz.app.ui.theme.FontChoice.HANDSCHRIFT, app.container.weatherService) { app.container.photoStore.fileFor(it).path }.write(pdf.outputStream(), repo.observeTrips().first().single { it.id == trip.id },
            repo.observeEntriesForTrip(trip.id).first(), repo.observeStops(trip.id).first(), repo.observePhotos(trip.id).first(),
            de.breadcrumbz.app.domain.util.tripRecap(repo.observeTrips().first().single { it.id == trip.id }, repo.observeStops(trip.id).first(), repo.observeEntriesForTrip(trip.id).first(), repo.observePhotos(trip.id).first(), emptyMap()), true) {}
        File(dir, "info.txt").writeText("Seiten $n, ${pdf.length()} Bytes, ${System.currentTimeMillis() - t0} ms, Höhe ${1150f}")
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Indonesien")), 15000); shot("01-liste")
        tap(By.textContains("Indonesien")); Thread.sleep(4000); shot("02-karte")
        tap(By.text("Vulkan")); shot("03-buch")
        tap(By.desc("Seite gestalten: Sticker und Text")); shot("04-gestalten")
        tap(By.desc("Sonne")); shot("05-sonne")
        val w = dev.displayWidth; val h = dev.displayHeight
suspend fun sun() = PageDecor.decode(repo.observeAllEntries().first().single { it.id == e1.id }.pageDecor).items.first { it.sticker == "sun" }
        val s0 = sun()
        dev.swipe((w * .4).toInt(), (h * .267).toInt(), (w * .7).toInt(), (h * .4).toInt(), 30); Thread.sleep(600)
        val s1 = sun(); assertTrue("ziehen $s0 $s1", s1.x > s0.x + .2f && s1.y > s0.y + .1f)
        fun p(x: Double, y: Double) = Point((w * x).toInt(), (h * y).toInt())
        // Zwei Finger daneben: wirkt auf das Ausgewählte.
        dev.findObject(UiSelector().text("Vulkan")).performTwoPointerGesture(p(.3, .3), p(.5, .3), p(.25, .27), p(.6, .36), 30); Thread.sleep(600)
        val s2 = sun(); assertTrue("zwei Finger $s1 $s2", s2.size > s1.size * 1.3f && s2.rotation > s1.rotation + 5f)
        shot("06-geschoben")
        tap(By.text("Weitere")); tap(By.desc("Berge")); tap(By.desc("Größer")); tap(By.desc("Größer"))
        tap(By.text("Weitere")); tap(By.desc("Text hinzufügen"))
        dev.findObject(By.clazz("android.widget.EditText").focusable(true).enabled(true).text(""))?.let { it.click() }
        Thread.sleep(500); dev.executeShellCommand("input text Was%sfuer%sein%sTag!"); shot("07-textdialog")
        tap(By.desc("Rot")); tap(By.text("Aufkleben")); shot("08-text")
        tap(By.text("Rückgängig")); tap(By.text("Rückgängig"));  shot("09-rueckgaengig")
        val mid = PageDecor.decode(repo.observeAllEntries().first().single { it.id == e1.id }.pageDecor)
        assertEquals(listOf("sun", "mountain"), mid.items.map { it.sticker })
        dev.pressBack(); shot("10-fertig")
        // Buch noch offen, Blättern geht wieder.
        dev.swipe((w * .85).toInt(), (h * .3).toInt(), (w * .1).toInt(), (h * .3).toInt(), 15); Thread.sleep(800); shot("11-naechste")
        // Text darf Sticker nicht überschreiben (alter Stand).
        repo.updateEntry(e1.copy(entryAt = 1750225380000, body = e1.body + " Neu."))
        assertEquals(mid, PageDecor.decode(repo.observeAllEntries().first().single { it.id == e1.id }.pageDecor))
        dev.pressBack(); Thread.sleep(500)
        tap(By.desc("Reise-Einstellungen")); shot("12-menue"); tap(By.text("Tagebuch als PDF …")); shot("13-pdf")

        tap(By.text("Teilen")); Thread.sleep(5000); shot("14-teilen")
    }
}
