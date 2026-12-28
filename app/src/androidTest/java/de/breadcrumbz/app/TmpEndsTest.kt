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
class TmpEndsTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { Thread.sleep(900); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun tap(sel: BySelector) { val o = dev.wait(Until.findObject(sel), 8000); if (o == null) shot("FEHLT"); assertNotNull("$sel", o); try { o.click() } catch (e: StaleObjectException) { dev.wait(Until.findObject(sel), 8000).click() }; Thread.sleep(900) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val t = 1750225380000L; val h = 3_600_000L
        suspend fun reise(name: String, orte: List<Triple<String, Pair<Double, Double>, Boolean>>, flug: Set<Int>) {
            val trip = repo.createTrip(name)
            val stops = orte.mapIndexed { i, (n, p, outer) ->
                val s = repo.addStop(trip.id, n, p.first, p.second, t + i * 12 * h)
                if (outer) repo.updateStop(s.copy(isArrivalDeparture = true)); s
            }
            flug.forEach { i ->
                repo.upsertSegmentMode(SegmentMode(id = stops[i].id + ">" + stops[i + 1].id, tripId = trip.id,
                    fromStopId = stops[i].id, toStopId = stops[i + 1].id, mode = TransportMode.PLANE, createdAt = t, updatedAt = t))
            }
        }
        val bonn = 50.73 to 7.1; val fra = 50.03 to 8.56; val vlc = 39.47 to -0.38
        reise("Reise Eins", listOf(Triple("Bonn", bonn, true), Triple("Frankfurt", fra, true), Triple("Valencia", vlc, false),
            Triple("Xativa", 38.99 to -0.52, false), Triple("Frankfurt", fra, true), Triple("Bonn", bonn, true)), setOf(1, 3))
        reise("Reise Zwei", listOf(Triple("Frankfurt", fra, true), Triple("Valencia", vlc, false), Triple("Bordeaux", 44.84 to -0.58, false),
            Triple("Palma", 39.57 to 2.65, false), Triple("Frankfurt", fra, true)), setOf(0, 1, 2, 3))
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.hasObject(By.textContains("Reise Eins")), 15000)
        shot("01-reiseliste")
        tap(By.textContains("Reise Eins")); Thread.sleep(6000); shot("02-eins-geoeffnet")
        tap(By.desc("Einträge als Liste anzeigen")); shot("03-eins-liste"); tap(By.desc("Karte anzeigen"))
        dev.swipe(dev.displayWidth / 2, dev.displayHeight / 3, dev.displayWidth / 2, dev.displayHeight / 2, 30)
        tap(By.desc("Ganze Reise vollständig anzeigen")); Thread.sleep(2500); shot("04-eins-knopf")
        dev.pressBack(); tap(By.textContains("Reise Zwei")); Thread.sleep(6000); shot("05-zwei-geoeffnet")
    }
}
