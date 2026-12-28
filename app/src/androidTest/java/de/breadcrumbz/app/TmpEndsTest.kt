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
    private fun tap(sel: BySelector) { val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); o.click(); Thread.sleep(900) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val trip = repo.createTrip("Indonesien 2025")
        val t = 1750225380000L; val day = 86_400_000L
        repo.addStop(trip.id, "Bromo", -7.94, 112.95, t)
        repo.addStop(trip.id, "Malang", -7.98, 112.63, t + day)
        repo.addStop(trip.id, "Batu", -7.87, 112.52, t + 2 * day)
        fun stops(): List<Stop> = runBlocking { repo.observeStops(trip.id).first().sortedBy { it.visitedAt } }
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Indonesien")), 15000)
        tap(By.textContains("Indonesien")); Thread.sleep(3000); shot("01-karte")
        tap(By.desc("An- und Abreise")); shot("02-menue-leer")
        tap(By.text("Startort auf der Karte wählen")); shot("03-ort")
        tap(By.textContains("Hier setzen")); Thread.sleep(1500); shot("04-anreise")
        assertEquals(4, stops().size); assertTrue(stops().first().isArrivalDeparture)
        val back = dev.wait(Until.findObject(By.textStartsWith("Zurück zum Startort")), 3000)
        if (back == null) { dev.swipe(dev.displayWidth / 2, (dev.displayHeight * .65).toInt(), dev.displayWidth / 2, (dev.displayHeight * .35).toInt(), 20); Thread.sleep(800) }
        tap(By.textStartsWith("Zurück zum Startort")); Thread.sleep(1500); shot("05-abreise")
        assertEquals(5, stops().size); assertTrue(stops().last().isArrivalDeparture)
        assertEquals(2, stops().count { it.isArrivalDeparture })
        tap(By.text("Verkehrsmittel")); shot("06-verkehrsmittel")
        tap(By.text("Fertig")); shot("07-zurueck")
        tap(By.text("Fertig")); shot("08-karte")
        tap(By.descStartsWith("Rückgängig")); Thread.sleep(1200)
        assertEquals(4, stops().size); shot("09-rueckgaengig")
        tap(By.desc("An- und Abreise"))
        dev.swipe(dev.displayWidth / 2, (dev.displayHeight * .65).toInt(), dev.displayWidth / 2, (dev.displayHeight * .3).toInt(), 20); Thread.sleep(800)
        tap(By.textStartsWith("Letzter Pin ist die Abreise")); Thread.sleep(1000)
        assertEquals("Batu", stops().last { it.isArrivalDeparture }.title); assertEquals(4, stops().size)
        shot("10-letzter-pin")
    }
}
