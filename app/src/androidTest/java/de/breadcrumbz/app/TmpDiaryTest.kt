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
        val trip = repo.createTrip("Indonesien 2025")
        val stop = repo.addStop(trip.id, "Bromo, Jawa Timur", -7.94, 112.95, 1750225380000)
        repo.addStop(trip.id, "Malang", -7.98, 112.63, 1750325380000)
        val e1 = repo.addEntry(trip.id, stop.id, "Vulkan", "Früh um drei los, dann stundenlang durch das Sandmeer gelaufen. Oben war es eiskalt, aber der Sonnenaufgang war jeden Schritt wert!")
        repo.updateEntry(e1.copy(entryAt = 1750225380000))
        val colors = listOf(0xFF557799, 0xFF995544, 0xFF448855, 0xFF886699, 0xFFAA8833, 0xFF337777, 0xFF774433)
        suspend fun photo(e: String, i: Int, w: Int, h: Int) {
            val f = app.container.photoStore.save(jpg(w, h, colors[i].toInt()), "image/jpeg")
            repo.insertPhoto(Photo("p$e$i", trip.id, null, e, f, "image/jpeg", 1750225380000 + i, null, null, if (i % 2 == 0) "Foto Nummer $i" else "", i, 0L))
        }
        photo(e1.id, 0, 1600, 1200)
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Indonesien")), 15000); shot("01-liste")
        tap(By.textContains("Indonesien")); Thread.sleep(4000); shot("02-karte")
        tap(By.text("Vulkan")); shot("03-buch")
        tap(By.desc("Seite gestalten: Sticker und Text")); shot("04-gestalten")
        val w = dev.displayWidth; val h = dev.displayHeight
        dev.swipe(w / 2, (h * .88).toInt(), w / 2, (h * .82).toInt(), 60); Thread.sleep(1200); shot("05-eine-reihe")
        repeat(4) { dev.swipe(w / 2, (h * .9).toInt(), w / 2, (h * .77).toInt(), 15); Thread.sleep(700) }
        shot("06-ende"); tap(By.desc("Klebeband gelb"))
        tap(By.text("Weitere"))
        repeat(4) { dev.swipe(w / 2, (h * .77).toInt(), w / 2, (h * .9).toInt(), 15); Thread.sleep(700) }
        tap(By.desc("Emoji hinzufügen")); Thread.sleep(1500); shot("07-emoji-dialog")
        dev.findObject(By.clazz("android.widget.EditText").focused(true)).text = "Oh 🌋❤️👍🏽🇮🇩👨‍👩‍👧1️⃣"; shot("08-emoji-text")
        tap(By.text("Aufkleben")); shot("09-aufgeklebt")
        fun decor() = runBlocking { PageDecor.decode(repo.observeAllEntries().first().single { it.id == e1.id }.pageDecor) }
        assertEquals(listOf("tape_yellow", "emoji:🌋", "emoji:❤️", "emoji:👍🏽", "emoji:🇮🇩", "emoji:👨‍👩‍👧", "emoji:1️⃣"), decor().items.map { it.sticker })
        tap(By.text("Rückgängig")); assertEquals(1, decor().items.size)
        val row = decor().items + listOf("🌋", "❤️", "👍🏽", "🇮🇩", "👨‍👩‍👧", "1️⃣", "😀", "☀️").mapIndexed { i, e ->
            PageItem("q$i", sticker = "emoji:$e", size = 150f, x = .2f + .25f * (i % 3), y = .3f + .2f * (i / 3), rotation = i * 8f - 20f) }
        dev.pressBack(); Thread.sleep(600)
        dev.pressBack(); Thread.sleep(600)
        repo.setPageDecor(e1.id, PageDecor(row, 1150f).encode()); Thread.sleep(600)
        dev.swipe((w * .2).toInt(), (h * .85).toInt(), (w * .75).toInt(), (h * .85).toInt(), 40); Thread.sleep(1200); shot("10-zl")
        dev.findObject(By.text("Vulkan"))?.let { it.click(); shot("11-buch") }
        val pdf = File(dir, "tagebuch.pdf")
        DiaryExporter(app, de.breadcrumbz.app.ui.theme.FontChoice.HANDSCHRIFT, app.container.weatherService) { app.container.photoStore.fileFor(it).path }.write(pdf.outputStream(), repo.observeTrips().first().single { it.id == trip.id },
            repo.observeEntriesForTrip(trip.id).first(), repo.observeStops(trip.id).first(), repo.observePhotos(trip.id).first(), null, true) {}
        File(dir, "info.txt").writeText("PDF ${pdf.length()}")
    }
}
