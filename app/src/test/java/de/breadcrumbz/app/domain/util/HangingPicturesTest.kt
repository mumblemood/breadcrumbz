package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Test

class HangingPicturesTest {
    @Test
    fun jedesBildHaengtInSeinerMitte() {
        assertEquals(listOf(150f, 238f), pictureCenters(100f, listOf(100f, 60f), 8f))
        assertEquals(emptyList<Float>(), pictureCenters(100f, emptyList(), 8f))
    }

    @Test
    fun symbolWeichtDemFadenZurNaeherenSeiteAus() {
        val threads = listOf(100f, 200f)
        assertEquals(150f, besideThreads(150f, threads, 20f), 0f)
        assertEquals(80f, besideThreads(95f, threads, 20f), 0f)
        assertEquals(220f, besideThreads(200f, threads, 20f), 0f)
        assertEquals(50f, besideThreads(50f, emptyList(), 20f), 0f)
    }
}
