package de.breadcrumbz.app.data.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.osmdroid.util.GeoPoint
import java.io.File

class RouteStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val route = OnlineRoute(
        listOf(
            RoutePiece(listOf(GeoPoint(47.1, 11.2), GeoPoint(47.10001, 11.25)), offroad = true),
            RoutePiece(listOf(GeoPoint(47.10001, 11.25), GeoPoint(-3.5, -70.123456)), offroad = false),
        ),
    )

    @Test
    fun `gespeicherte Route kommt nach einem Neustart unveraendert zurueck`() {
        RouteStore(folder.root).save("DRIVING:a", StoredRoute(route, complete = true))
        assertEquals(StoredRoute(route, complete = true), RouteStore(folder.root).load("DRIVING:a"))
    }

    @Test
    fun `Route vom Ersatzdienst bleibt als vorlaeufig markiert`() {
        val store = RouteStore(folder.root)
        store.save("WALKING:a", StoredRoute(route, complete = false))
        assertEquals(false, store.load("WALKING:a")?.complete)
    }

    @Test
    fun `anderer Schluessel findet nichts`() {
        val store = RouteStore(folder.root)
        store.save("DRIVING:a", StoredRoute(route, complete = true))
        assertNull(store.load("WALKING:a"))
    }

    @Test
    fun `beschaedigte Datei wird entfernt`() {
        val store = RouteStore(folder.root)
        store.save("DRIVING:a", StoredRoute(route, complete = true))
        val file = folder.root.listFiles()!!.single()
        file.writeText(file.readText().dropLast(12))
        file.appendText(",x")
        assertNull(store.load("DRIVING:a"))
        assertEquals(0, folder.root.listFiles()!!.size)
    }

    @Test
    fun `Speicher bleibt unter der Grenze und behaelt neue Routen`() {
        val store = RouteStore(folder.root, maxBytes = 400)
        repeat(10) { index ->
            store.save("DRIVING:$index", StoredRoute(route, complete = true))
            folder.root.listFiles()!!.forEach { file: File ->
                file.setLastModified(file.lastModified() - 10_000)
            }
        }
        assertEquals(true, folder.root.listFiles()!!.sumOf { it.length() } <= 400)
        assertEquals(route, store.load("DRIVING:9")?.route)
        assertNull(store.load("DRIVING:0"))
    }
}
