package de.breadcrumbz.app

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import de.breadcrumbz.app.domain.model.TripLook
import java.io.File

@RunWith(AndroidJUnit4::class)
class TmpMenuTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { Thread.sleep(900); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun step(name: String, block: () -> Unit) {
        if (name !in listOf("haupt", "einst", "bearb", "reise") && dev.hasObject(By.desc("Weltkarte aller Reisen"))) { dev.findObject(By.textContains("Herbst")).click(); Thread.sleep(5000) }
        try { block() } catch (e: Throwable) { println("STEP $name: $e"); android.util.Log.e("TMPSTEP", "$name: $e"); shot("FEHLER-$name") }
    }
    private fun tap(sel: BySelector) {
        val o = dev.wait(Until.findObject(sel), 6000) ?: error("fehlt $sel")
        try { o.click() } catch (e: StaleObjectException) { dev.wait(Until.findObject(sel), 6000).click() }
        Thread.sleep(1200)
    }
    private fun up() { val x = dev.displayWidth / 2; dev.swipe(x, dev.displayHeight * 3 / 4, x, dev.displayHeight / 3, 30); Thread.sleep(700) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val t = 1750225380000L; val h = 3_600_000L
        val trip = repo.createTrip("Herbst im Harz")
        listOf(Triple("Goslar", 51.906, 10.429), Triple("Torfhaus", 51.80, 10.535), Triple("Wernigerode", 51.834, 10.785))
            .forEachIndexed { i, p -> repo.addStop(trip.id, p.first, p.second, p.third, t + i * 12 * h) }
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Herbst")), 15000)
        step("haupt") { tap(By.desc("Menü")); shot("01-hauptmenue") }
        step("einst") { tap(By.text("Einstellungen")); dev.wait(Until.hasObject(By.text("Online-Routing")), 5000); shot("02-einstellungen"); tap(By.text("Wetter im Tagebuch")); shot("03-wetter-aus"); tap(By.text("Wetter im Tagebuch")); dev.pressBack(); Thread.sleep(800) }
        step("bearb") { dev.findObject(By.textContains("Herbst")).longClick(); Thread.sleep(900); shot("04-reise-bearbeiten"); dev.pressBack(); Thread.sleep(800) }
        step("reise") { tap(By.textContains("Herbst")); Thread.sleep(6000); tap(By.desc("Reise-Menü")); dev.wait(Until.hasObject(By.text("Route")), 5000); shot("05-reisemenue"); up(); shot("06-reisemenue-unten") }
        step("titel") { tap(By.text("Titel ändern")); Thread.sleep(1200); inst.sendStringSync("2025"); shot("07-titel"); dev.click(dev.displayWidth / 3, dev.displayHeight / 3); Thread.sleep(1500); shot("07b-titel-fertig") }
        step("plus") { tap(By.desc("Hinzufügen")); shot("08-plus"); tap(By.text("Pin setzen")); shot("09-pin-setzen"); dev.pressBack(); Thread.sleep(1200) }
        step("undo") { tap(By.desc("Reise-Menü")); up(); tap(By.text("Karte in kräftigen Farben")); shot("10-schalter"); dev.pressBack(); Thread.sleep(800); tap(By.desc("Reise-Menü")); shot("11-mit-rueckgaengig"); tap(By.text("Rückgängig")); shot("11b-nach-rueckgaengig") }
        step("liste") { tap(By.desc("Einträge als Liste anzeigen")); shot("12-liste"); dev.findObjects(By.textContains("Deutschland"))[1].click(); Thread.sleep(1500); shot("13-pin-detail"); dev.pressBack(); Thread.sleep(900) }
        step("nacht") { app.container.settingsStore.setLook(TripLook("NACHT", null)); Thread.sleep(1500); tap(By.desc("Reise-Menü")); dev.wait(Until.hasObject(By.text("Route")), 5000); shot("14-nacht"); dev.pressBack(); Thread.sleep(900) }
        step("abschnitt") { app.container.settingsStore.setLook(TripLook(null, null)); if (dev.hasObject(By.desc("Karte anzeigen"))) tap(By.desc("Karte anzeigen")); dev.swipe(dev.displayWidth / 4, dev.displayHeight * 8 / 10, dev.displayWidth * 9 / 10, dev.displayHeight * 8 / 10, 20); Thread.sleep(2000); dev.click(dev.displayWidth / 2, (dev.displayHeight * 0.713).toInt()); Thread.sleep(1500); shot("15-abschnitt") }
    }
}
