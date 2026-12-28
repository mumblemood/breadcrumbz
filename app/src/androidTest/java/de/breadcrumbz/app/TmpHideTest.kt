package de.breadcrumbz.app

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.breadcrumbz.app.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TmpHideTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { Thread.sleep(900); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun tap(sel: BySelector) { val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); try { o.click() } catch (e: RuntimeException) { dev.wait(Until.findObject(sel), 8000).click() }; Thread.sleep(900) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val t = 1750225380000L; val h = 3_600_000L
        val trip = repo.createTrip("Reise Eins")
        val stops = listOf("Berlin" to (52.52 to 13.40), "Leipzig" to (51.34 to 12.37), "Erfurt" to (50.98 to 11.03),
            "Kassel" to (51.31 to 9.49), "Hannover" to (52.37 to 9.73)).mapIndexed { i, (n, p) ->
            repo.addStop(trip.id, n, p.first, p.second, t + i * 12 * h)
        }
        suspend fun leg(i: Int, m: TransportMode, hide: Boolean) = repo.upsertSegmentMode(SegmentMode(
            id = stops[i].id + ">" + stops[i + 1].id, tripId = trip.id, fromStopId = stops[i].id, toStopId = stops[i + 1].id,
            mode = m, createdAt = t, updatedAt = t, hidden = hide))
        leg(1, TransportMode.TRAIN, true); leg(2, TransportMode.TRAIN, false); leg(3, TransportMode.WALK, false)
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.findObject(By.text("Wait")), 5000)?.click()
        dev.wait(Until.hasObject(By.textContains("Reise Eins")), 15000); Thread.sleep(4000)
        shot("01-reiseliste")
        tap(By.textContains("Reise Eins")); Thread.sleep(8000); shot("02-karte")
        tap(By.desc("Reise-Einstellungen")); shot("03-menue")
        tap(By.textContains("Ausgeblendete Abschnitte (")); shot("04-dialog")
        tap(By.text("Einblenden")); shot("05-dialog-leer")
        assertFalse(repo.observeSegmentModes(trip.id).first().any { it.hidden })
        tap(By.text("Fertig")); Thread.sleep(2000); shot("06-karte-alles")
        leg(1, TransportMode.TRAIN, true)
        tap(By.desc("Einträge als Liste anzeigen")); shot("07-liste")
        tap(By.desc("Ausgeblendeter Abschnitt")); shot("08-abschnitt")
        fun lastBox() = dev.findObjects(By.checkable(true)).last()
        assertTrue(lastBox().isChecked)
        lastBox().click(); Thread.sleep(1500); shot("09-eingeblendet")
        assertFalse(repo.observeSegmentModes(trip.id).first().any { it.hidden })
        lastBox().click(); Thread.sleep(1500)
        assertTrue(repo.observeSegmentModes(trip.id).first().single { it.hidden }.mode == TransportMode.TRAIN)
        tap(By.text("Fertig")); tap(By.desc("Karte anzeigen")); Thread.sleep(2500); shot("10-karte-wieder")
    }
}
