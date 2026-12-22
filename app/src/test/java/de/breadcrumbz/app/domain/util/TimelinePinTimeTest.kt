package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class TimelinePinTimeTest {

    private val minute = 60_000L

    private fun at(day: Int, hour: Int, minutes: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.JULY, day, hour, minutes)
        }.timeInMillis

    @Test
    fun zwischenZweiElementenZaehltDieLage() {
        val time = timeForTimelineSpot(at(8, 10), at(8, 14), part = 0.25f, dayTime = at(8, 10))
        assertEquals(at(8, 11), time)
    }

    @Test
    fun pinBleibtImAngetipptenTag() {
        val before = at(8, 20)
        val after = at(9, 9)
        val evening = timeForTimelineSpot(before, after, 0.9f, dayTime = before)!!
        assertTrue(evening > before && evening < at(9, 0))
        val morning = timeForTimelineSpot(before, after, 0.1f, dayTime = after)!!
        assertTrue(morning >= at(9, 0) && morning < after)
    }

    @Test
    fun amRandEineHalbeStundeDaneben() {
        assertEquals(at(8, 9, 30), timeForTimelineSpot(null, at(8, 10), 0f))
        assertEquals(at(8, 10, 30), timeForTimelineSpot(at(8, 10), null, 0f))
    }

    @Test
    fun anUndAbreiseBleibenAussen() {
        val first = at(8, 10)
        val early = timeForTimelineSpot(null, first, 0f, notBefore = first - 10 * minute)!!
        assertTrue(early > first - 10 * minute && early < first)
        val late = timeForTimelineSpot(first, null, 0f, notAfter = first + 10 * minute)!!
        assertTrue(late > first && late < first + 10 * minute)
    }

    @Test
    fun gleicheZeitenUndLeereZeitleiste() {
        assertEquals(at(8, 10), timeForTimelineSpot(at(8, 10), at(8, 10), 0.5f))
        assertNull(timeForTimelineSpot(null, null, 0.5f))
    }
}
