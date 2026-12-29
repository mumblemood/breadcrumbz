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
        step("reise") { tap(By.textContains("Herbst")); Thread.sleep(6000); tap(By.desc("Reise-Menü")); dev.wait(Until.hasObject(By.text("Route")), 5000); shot("05-reisemenue"); up(); shot("06-reisemenue-unten") }
        step("zu") { dev.pressBack(); Thread.sleep(1200) }
        step("abschnitt") { dev.click(dev.displayWidth / 2, (dev.displayHeight * 0.713).toInt()); Thread.sleep(1500); shot("15-abschnitt"); up(); shot("16-abschnitt-unten"); dev.pressBack(); Thread.sleep(1200) }
        step("liste") { tap(By.desc("Einträge als Liste anzeigen")); shot("12-liste"); dev.findObjects(By.textContains("Deutschland"))[1].click(); Thread.sleep(1500); shot("13-pin-detail"); dev.pressBack(); Thread.sleep(900) }
    }
}
