package de.breadcrumbz.app.data.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StopJsonTest {
    @Test
    fun parkplatzUeberlebtBackupUndAlteBackupsHabenKeinen() {
        val stop = JSONObject("""{"id":"a","tripId":"t","latitude":60.0,"longitude":5.0}""").toStop()
        assertFalse(stop.isParking)
        val parking = stop.copy(isParking = true)
        assertEquals(parking, JSONObject(parking.toJson().toString()).toStop())
    }
}
