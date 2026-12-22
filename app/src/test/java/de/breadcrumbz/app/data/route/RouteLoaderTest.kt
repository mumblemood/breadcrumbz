package de.breadcrumbz.app.data.route

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.osmdroid.util.GeoPoint

class RouteLoaderTest {
    private fun request(key: String) = RouteRequest(
        key, listOf(GeoPoint(1.0, 1.0), GeoPoint(2.0, 2.0)), RoutingService.Profile.DRIVING,
    )

    private fun route(latitude: Double) = OnlineRoute(
        listOf(RoutePiece(listOf(GeoPoint(latitude, 1.0), GeoPoint(latitude, 2.0)), offroad = false)),
    )

    private class Result(val fetched: List<String>, val published: List<Map<String, OnlineRoute>>)

    private fun load(
        requests: List<String>,
        shown: Map<String, OnlineRoute> = emptyMap(),
        stored: Map<String, StoredRoute> = emptyMap(),
        online: Map<String, OnlineRoute> = emptyMap(),
    ): Result {
        val fetched = mutableListOf<String>()
        val published = mutableListOf<Map<String, OnlineRoute>>()
        runBlocking {
            loadRoutes(
                requests = requests.map(::request),
                shown = shown,
                stored = { stored[it.segmentKey] },
                fetch = { fetched += it.segmentKey; online[it.segmentKey] },
                publish = { published += it },
            )
        }
        return Result(fetched, published)
    }

    @Test
    fun `gespeicherte Abschnitte werden nicht neu geladen`() {
        val saved = mapOf("a" to StoredRoute(route(1.0), true), "b" to StoredRoute(route(2.0), true))
        val result = load(listOf("a", "b"), stored = saved)
        assertEquals(emptyList<String>(), result.fetched)
        assertEquals(listOf(mapOf("a" to route(1.0), "b" to route(2.0))), result.published)
    }

    @Test
    fun `nur der geaenderte Abschnitt laedt und seine alte Linie bleibt solange stehen`() {
        val result = load(
            listOf("a", "b"),
            shown = mapOf("a" to route(1.0), "b" to route(2.0)),
            stored = mapOf("a" to StoredRoute(route(1.0), true)),
            online = mapOf("b" to route(3.0)),
        )
        assertEquals(listOf("b"), result.fetched)
        assertEquals(
            listOf(
                mapOf("a" to route(1.0), "b" to route(2.0)),
                mapOf("a" to route(1.0), "b" to route(3.0)),
            ),
            result.published,
        )
    }

    @Test
    fun `ohne Internet faellt nur der geaenderte Abschnitt zurueck`() {
        val result = load(
            listOf("a", "b"),
            shown = mapOf("a" to route(1.0), "b" to route(2.0)),
            stored = mapOf("a" to StoredRoute(route(1.0), true)),
        )
        assertEquals(mapOf("a" to route(1.0)), result.published.last())
    }

    @Test
    fun `vorlaeufige Route wird neu angefragt und bleibt ohne Internet stehen`() {
        val result = load(listOf("a"), stored = mapOf("a" to StoredRoute(route(1.0), false)))
        assertEquals(listOf("a"), result.fetched)
        assertEquals(mapOf("a" to route(1.0)), result.published.last())
    }

    @Test
    fun `weggefallene Abschnitte verschwinden`() {
        val result = load(listOf("a"), shown = mapOf("weg" to route(9.0)), online = mapOf("a" to route(1.0)))
        assertEquals(mapOf("a" to route(1.0)), result.published.last())
        assertEquals(emptyMap<String, OnlineRoute>(), result.published.first())
    }
}
