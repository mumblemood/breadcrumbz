package de.breadcrumbz.app.data.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripJsonTest {
    @Test
    fun aussehenUeberlebtBackupUndAlteBackupsHabenKeins() {
        val trip = JSONObject("""{"id":"a","title":"Reise","createdAt":1,"updatedAt":2}""").toTrip()
        assertNull(trip.theme)
        assertNull(trip.font)
        assertEquals(trip, JSONObject(trip.toJson().toString()).toTrip())
        val styled = trip.copy(theme = "NACHT", font = "BUCH")
        assertEquals(styled, JSONObject(styled.toJson().toString()).toTrip())
    }
}
