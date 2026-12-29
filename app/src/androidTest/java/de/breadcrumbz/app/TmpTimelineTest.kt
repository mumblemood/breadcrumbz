package de.breadcrumbz.app

import android.content.Intent
import android.graphics.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import de.breadcrumbz.app.domain.model.*
import de.breadcrumbz.app.domain.util.segmentKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.*

@RunWith(AndroidJUnit4::class)
class TmpTimelineTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext.applicationContext as BreadcrumbzApp
    private val dev = UiDevice.getInstance(inst)
    private val dir = app.getExternalFilesDir(null)!!
    private fun shot(n: String, wait: Long = 1200) { Thread.sleep(wait); if (dismiss()) Thread.sleep(1000); dev.takeScreenshot(File(dir, "$n.png")) }
    private fun dismiss() = dev.findObject(By.text("Wait"))?.let { it.click(); true } ?: false
    private fun step(name: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) { android.util.Log.e("TMPSTEP", "$name: $e"); println("STEP $name $e"); shot("FEHLER-$name") }
    }
    private fun tap(sel: BySelector) {
        if (dismiss()) Thread.sleep(1000)
        (dev.wait(Until.findObject(sel), 6000) ?: error("fehlt $sel")).click(); Thread.sleep(1200)
    }
    private fun jpg(w: Int, h: Int, sky: Int, land: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawColor(sky)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFFFE8A0.toInt(); k.drawCircle(w * .7f, h * .3f, w * .08f, p)
        p.color = land; k.drawPath(Path().apply { moveTo(0f, h * .8f); lineTo(w * .3f, h * .4f); lineTo(w * .55f, h * .75f); lineTo(w * .8f, h * .5f); lineTo(w.toFloat(), h * .7f); lineTo(w.toFloat(), h.toFloat()); lineTo(0f, h.toFloat()); close() }, p)
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }
    private fun swipe(dx: Float, y: Float, steps: Int = 12) {
        val w = dev.displayWidth; val yy = (dev.displayHeight * y).toInt()
        dev.swipe((w * (.5f + dx / 2)).toInt(), yy, (w * (.5f - dx / 2)).toInt(), yy, steps)
    }

    @Test fun alles() = runBlocking {
        val repo = app.container.repository
        val h = 3_600_000L; val t = 1750225380000L
        val trip = repo.createTrip("Herbst im Harz")
        val pins = listOf(Triple("Goslar", 51.906 to 10.429, 0L), Triple("Torfhaus", 51.80 to 10.535, 5L), Triple("Brocken", 51.799 to 10.615, 24L),
            Triple("Wernigerode", 51.834 to 10.785, 30L), Triple("Leipzig", 51.34 to 12.37, 50L), Triple("Dresden", 51.05 to 13.74, 54L))
        val stops = pins.map { (n, p, d) -> repo.addStop(trip.id, n, p.first, p.second, t + d * h) }
        val skies = listOf(0xFF7FB0D0, 0xFFE2A46A, 0xFF9DB8A8, 0xFFB7A0C8); val lands = listOf(0xFF3F6B4A, 0xFF6B4A3F, 0xFF46586B, 0xFF7A6A35)
        var n = 0
        suspend fun photo(entry: String?, stop: Int?, time: Long, title: String, wide: Boolean, lat: Double? = null, lng: Double? = null) {
            val f = app.container.photoStore.save(jpg(if (wide) 1600 else 1100, if (wide) 1100 else 1600, skies[n % 4].toInt(), lands[n % 4].toInt()), "image/jpeg")
            repo.insertPhoto(Photo("p${n++}", trip.id, stop?.let { stops[it].id }, entry, f, "image/jpeg", time, lat, lng, title, n, 0L))
        }
        suspend fun entry(stop: Int, off: Long, title: String, body: String, photos: Int) {
            val at = t + pins[stop].third * h + off * h
            val e = repo.addEntry(trip.id, stops[stop].id, title, body); repo.updateEntry(e.copy(entryAt = at))
            repeat(photos) { photo(e.id, null, at + it * 60000L, "", it % 3 != 1) }
        }
        entry(0, 0, "Ankunft in Goslar", "Fachwerk, Kopfsteinpflaster und ein erster Kaffee am Marktplatz. Danach durch die engen Gassen bis zur Kaiserpfalz.", 5)
        photo(null, null, t + 2 * h, "Marktkirche", true, 51.9061, 10.4291)
        photo(null, null, t + 3 * h, "", false)
        val first = repo.observeEntriesForTrip(trip.id).first().first { it.title.startsWith("Ankunft") }
        listOf("Rammelsberg" to 51.89, "Steinberg" to 51.915).forEachIndexed { i, (name, lat) ->
            val s = repo.addStop(trip.id, name, lat, 10.42, t + (i + 1) * 600000L); repo.updateStop(s.copy(entryId = first.id)) }
        entry(2, 0, "Auf dem Brocken", "Nebel, Wind und plötzlich freie Sicht über den ganzen Harz.", 2)
        entry(3, 0, "", "", 1)
        entry(5, 0, "Dresden bei Nacht", "", 0)
        repo.upsertSegmentMode(SegmentMode(segmentKey(stops[3].id, stops[4].id), trip.id, stops[3].id, stops[4].id, TransportMode.TRAIN, t, t, transit = true))
        repo.upsertSegmentMode(SegmentMode(segmentKey(stops[1].id, stops[2].id), trip.id, stops[1].id, stops[2].id, TransportMode.WALK, t, t))
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        dev.wait(Until.findObject(By.text("Später")), 5000)?.click()
        repeat(4) { Thread.sleep(1500); dismiss() }
        step("oeffnen") { tap(By.textContains("Herbst")); Thread.sleep(8000); shot("01-klassisch") }
        fun pick(name: String) { tap(By.desc("Reise-Menü")); tap(By.text("Zeitleiste")); tap(By.text(name)); tap(By.text("Fertig")) }
        step("film") {
            pick("Filmstreifen"); swipe(.8f, .80f, 5); shot("02-schwung", 1500); swipe(-.35f, .80f, 20); shot("03-film", 1500)
            repeat(3) { swipe(.8f, .80f, 5) }; shot("04-film", 1500)
        }
        step("lupe") { pick("Lupe"); shot("05-lupe-gleiche-stelle"); swipe(.6f, .85f); shot("06-lupe") }
        step("klassisch") { pick("Klassisch"); shot("07-klassisch-gleiche-stelle") }
        step("ende") {
            pick("Filmstreifen"); repeat(4) { swipe(.8f, .80f, 5) }; shot("08-ende", 1500)
            swipe(-.5f, .80f, 20); shot("09-ticket")
            (dev.findObject(By.text("Transit")) ?: error("kein Ticket")).click(); shot("10-ticket-getippt"); dev.pressBack(); Thread.sleep(800)
        }
        step("pins") {
            pick("Lupe"); repeat(8) { swipe(-.8f, .85f, 5) }; shot("11-start"); dev.findObject(By.descContains("Pins"))?.click() ?: dev.click(dev.displayWidth * 84 / 100, dev.displayHeight * 85 / 100); shot("12-pins-offen")
            pick("Filmstreifen"); shot("13-film-pins"); dev.drag(dev.displayWidth * 7 / 100, dev.displayHeight * 63 / 100, dev.displayWidth * 70 / 100, dev.displayHeight * 63 / 100, 40); shot("14-regler")
            dev.click(dev.displayWidth / 2, dev.displayHeight * 95 / 100); shot("15-abschnitt")
        }
    }
}
