package de.breadcrumbz.app

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.breadcrumbz.app.domain.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TmpTransitTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { Thread.sleep(900); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun tap(sel: BySelector) { val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); try { o.click() } catch (e: StaleObjectException) { dev.wait(Until.findObject(sel), 8000).click() }; Thread.sleep(1200) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val t = 1750225380000L; val h = 3_600_000L
        val trip = repo.createTrip("Italien")
        val orte = listOf(Triple("Florenz", 43.77 to 11.25, 0), Triple("Siena", 43.32 to 11.33, 4),
            Triple("Neapel", 40.85 to 14.27, 24), Triple("Palermo", 38.12 to 13.36, 48), Triple("Cefalu", 38.04 to 14.02, 53))
        val s = orte.map { (n, p, at) -> repo.addStop(trip.id, n, p.first, p.second, t + at * h) }
        listOf(1 to TransportMode.TRAIN, 2 to TransportMode.PLANE).forEach { (i, m) ->
            repo.upsertSegmentMode(SegmentMode(id = s[i].id + ">" + s[i + 1].id, tripId = trip.id, fromStopId = s[i].id,
                toStopId = s[i + 1].id, mode = m, createdAt = t, updatedAt = t, transit = i == 1))
        }
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Italien")), 15000)
        shot("01-reiseliste")
        tap(By.textContains("Italien")); Thread.sleep(6000); shot("02-eine-strecke")
        // Ohne Umstieg öffnet das Ticket den Abschnitt.
        tap(By.text("Transit")); shot("03-popup")
        dev.pressBack(); Thread.sleep(800)
        repo.upsertSegmentMode(SegmentMode(id = s[2].id + ">" + s[3].id, tripId = trip.id, fromStopId = s[2].id,
            toStopId = s[3].id, mode = TransportMode.PLANE, createdAt = t, updatedAt = t, transit = true))
        Thread.sleep(2500); shot("04-zwei-strecken")
        tap(By.textContains("Umstieg")); shot("05-ausgeklappt"); dev.swipe(dev.displayWidth * 7 / 10, dev.displayHeight * 9 / 10, dev.displayWidth * 3 / 10, dev.displayHeight * 9 / 10, 40); Thread.sleep(3500); shot("05b-gewischt")
        tap(By.desc("Einträge als Liste anzeigen")); shot("06-liste")
        tap(By.textContains("Umstieg")); shot("07-liste-zu")
        tap(By.desc("Karte anzeigen"))
        repeat(3) { dev.swipe(dev.displayWidth * 9 / 10, dev.displayHeight * 9 / 10, dev.displayWidth / 10, dev.displayHeight * 9 / 10, 25) }
        Thread.sleep(2500); shot("08-schild")
        dev.findObject(By.desc("Reise-Einstellungen"))?.click() ?: shot("MENUE")
        Thread.sleep(900); shot("09-menue")
        dev.findObject(By.textContains("ückblick"))?.click(); Thread.sleep(3000); shot("10-rueckblick")
    }
}
