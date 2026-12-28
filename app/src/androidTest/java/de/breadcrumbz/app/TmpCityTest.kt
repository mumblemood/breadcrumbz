package de.breadcrumbz.app

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.breadcrumbz.app.domain.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TmpCityTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String) { dev.takeScreenshot(File(dir, "$n.png")) }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val pins = listOf(52.5251 to 13.3694, 52.5163 to 13.3777, 52.5219 to 13.4132, 52.5075 to 13.3903, 52.5186 to 13.3762,
            52.5169 to 13.4019, 52.5096 to 13.3759, 52.5238 to 13.4023, 52.5050 to 13.4395, 52.5145 to 13.3501,
            52.5225 to 13.4020, 52.5076 to 13.3320, 52.5300 to 13.3850, 52.5130 to 13.3920)
        val t0 = 1750225380000L
        listOf("Zu Fuss" to TransportMode.WALK, "Mit Bahn" to TransportMode.TRAIN).forEach { (name, mode) ->
            val trip = repo.createTrip(name, defaultTransportMode = mode)
            if (mode == TransportMode.TRAIN) repo.addStop(trip.id, "Potsdam", 52.3906, 13.0645, t0 - 3600000)
            pins.forEachIndexed { i, (a, b) -> repo.addStop(trip.id, "Ort $i", a, b, t0 + i * 3600000L) }
            if (mode == TransportMode.TRAIN) repo.addStop(trip.id, "Erkner", 52.4238, 13.7542, t0 + 20 * 3600000L)
        }
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        listOf("Zu Fuss" to "a", "Mit Bahn" to "b").forEach { (name, k) ->
            dev.wait(Until.hasObject(By.textContains(name)), 15000); Thread.sleep(3000); shot("$k-0-liste")
            repeat(3) { if (dev.findObject(By.textContains(name)) == null) { dev.swipe(dev.displayWidth / 2, dev.displayHeight * 3 / 4, dev.displayWidth / 2, dev.displayHeight / 3, 30); Thread.sleep(1500) } }
            dev.findObject(By.textContains(name)).click(); Thread.sleep(6000); shot("$k-1-offen")
            dev.findObject(By.desc("Ganze Reise vollständig anzeigen"))?.click(); Thread.sleep(4000); shot("$k-2-ganz")
            if (k == "a") { dev.click(706, 975); Thread.sleep(4000); shot("a-2b-getippt"); dev.findObject(By.desc("Ganze Reise vollständig anzeigen")).click(); Thread.sleep(2500) }
            val map = dev.findObject(By.clazz("org.osmdroid.views.MapView"))
            val w = dev.displayWidth; val h = dev.displayHeight
            (map ?: dev.findObject(By.pkg("de.breadcrumbz.app"))).pinchOpen(0.35f, 800); Thread.sleep(4000); shot("$k-3-nah")
            (map ?: dev.findObject(By.pkg("de.breadcrumbz.app"))).pinchOpen(0.5f, 800); Thread.sleep(4000); shot("$k-4-naeher")
            dev.pressBack(); Thread.sleep(1500)
        }
    }
}
