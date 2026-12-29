package de.breadcrumbz.app.data.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SegmentJsonTest {
    @Test
    fun ausgeblendetUndTransitUeberlebenBackupUndAlteBackupsZeigenAlles() {
        val leg = JSONObject(
            """{"id":"a>b","tripId":"t","fromStopId":"a","toStopId":"b","mode":"CAR","createdAt":1,"updatedAt":2}""",
        ).toSegmentMode()
        assertFalse(leg.hidden)
        assertFalse(leg.transit)
        val marked = leg.copy(hidden = true, transit = true)
        assertEquals(marked, JSONObject(marked.toJson().toString()).toSegmentMode())
    }
}
