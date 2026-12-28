package de.breadcrumbz.app.data.route

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.osmdroid.util.GeoPoint

class RailRouteTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val munich = GeoPoint(48.14, 11.56)
    private val augsburg = GeoPoint(48.365, 10.886)
    private val asked = mutableListOf<String>()

    private fun rail(status: Int, body: String): OnlineRoute? = runBlocking {
        RoutingService(RouteStore(folder.root)) { address, _ ->
            asked += address
            status to body
        }.route(listOf(munich, augsburg), RoutingService.Profile.RAIL)
    }

    private fun line(vararg lonLat: String) =
        """{"features":[{"geometry":{"coordinates":[${lonLat.joinToString(",") { "[$it]" }}]}}]}"""

    @Test
    fun `Bahn folgt den Gleisen und haengt den Weg zum Bahnhof als Luftlinie an`() {
        val route = rail(200, line("11.55,48.14,520", "11.2,48.2,530", "10.886,48.365,490"))!!
        assertTrue(asked.single().contains("&profile=rail&"))
        assertEquals(listOf(true, false), route.pieces.map { it.offroad })
        assertEquals(3, route.pieces[1].points.size)
    }

    @Test
    fun `Absage oder nur weit entfernte Gleise ergeben eine Luftlinie`() {
        val refused = rail(400, "from-position not mapped in existing datafile\n")!!
        assertEquals(listOf(true), refused.pieces.map { it.offroad })
        folder.root.listFiles()!!.forEach { it.delete() }
        val farAway = rail(200, line("11.56,48.9", "10.886,48.9"))!!
        assertEquals(listOf(munich, augsburg), farAway.points)
    }

    @Test
    fun `Zeitueberschreitung des Dienstes wird nicht als Luftlinie gespeichert`() {
        assertNull(rail(400, "operation killed by thread-priority-watchdog after 60 seconds"))
        assertEquals(0, folder.root.listFiles()!!.size)
    }
}
