package de.breadcrumbz.app

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.breadcrumbz.app.domain.model.Stop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TmpEndsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { Thread.sleep(900); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun tap(sel: BySelector) { val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); try { o.click() } catch (e: StaleObjectException) { dev.wait(Until.findObject(sel), 8000).click() }; Thread.sleep(900) }

    private fun menu() { tap(By.desc("Reise-Einstellungen")); tap(By.textStartsWith("An- und Abreise")) }
    private fun find(sel: BySelector) {
        repeat(4) { if (dev.hasObject(sel)) return
            dev.swipe(dev.displayWidth / 2, (dev.displayHeight * .65).toInt(), dev.displayWidth / 2, (dev.displayHeight * .4).toInt(), 25); Thread.sleep(700) }
    }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val trip = repo.createTrip("Indonesien 2025")
        val t = 1750225380000L; val day = 86_400_000L
        val home = repo.addStop(trip.id, "Surabaya", -7.25, 112.75, t - day)
        repo.updateStop(home.copy(isArrivalDeparture = true))
        repo.addStop(trip.id, "Bromo", -7.94, 112.95, t)
        repo.addStop(trip.id, "Malang", -7.98, 112.63, t + day)
        repo.addStop(trip.id, "Batu", -7.87, 112.52, t + 2 * day)
        repo.addStop(trip.id, "Kediri", -7.82, 112.01, t + 3 * day)
        fun flags(): String = runBlocking { repo.observeStops(trip.id).first().sortedBy { it.visitedAt }.joinToString("") { if (it.isArrivalDeparture) "x" else "-" } }
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Indonesien")), 15000)
        tap(By.textContains("Indonesien")); Thread.sleep(3000)
        assertEquals("x----", flags())
        menu(); shot("01-menue")
        find(By.textContains("Zwischenstopp")); tap(By.textContains("Zwischenstopp"))
        dev.swipe(dev.displayWidth / 2, dev.displayHeight / 3, dev.displayWidth / 2, (dev.displayHeight * .6).toInt(), 40); Thread.sleep(800)
        shot("02-ort"); tap(By.textContains("Hier setzen")); Thread.sleep(2000); shot("03-zwei-strecken")
        assertEquals("xx----", flags())
        find(By.textEndsWith("zählt auch dazu")); tap(By.textEndsWith("zählt auch dazu")); Thread.sleep(1000)
        assertEquals("xxx---", flags()); shot("04-drei-strecken")
        find(By.textEndsWith("ist die Abreise")); tap(By.textEndsWith("ist die Abreise")); Thread.sleep(1000)
        assertEquals("xxx--x", flags())
        shot("05-abreise")
        dev.findObjects(By.textStartsWith("▸")).first().click(); Thread.sleep(800); shot("06-aufgeklappt")
        tap(By.text("Verkehrsmittel")); find(By.text("Zählt zur Anreise")); shot("07-abschnitt")
        tap(By.text("Fertig")); tap(By.text("Fertig")); Thread.sleep(1500); shot("08-karte")
        tap(By.desc("Einträge als Liste anzeigen")); shot("09-liste")
        tap(By.desc("Karte anzeigen"))
        repeat(3) { tap(By.descStartsWith("Rückgängig")); Thread.sleep(1200) }
        assertEquals("x----", flags()); shot("10-rueckgaengig")
    }
}
