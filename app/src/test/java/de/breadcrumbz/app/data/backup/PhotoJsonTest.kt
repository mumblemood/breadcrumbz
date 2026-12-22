package de.breadcrumbz.app.data.backup

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoJsonTest {

    @Test
    fun altesBackupNimmtDieZeitAlsUrsprung() {
        val photo = JSONObject("""{"id":"a","tripId":"t","capturedAt":1000,"latitude":60.0,"longitude":5.0}""")
            .toPhoto()
        assertEquals(1000L, photo.originalCapturedAt)
        // Der Ort kann früher schon geändert worden sein – nicht als Ursprung ausgeben.
        assertNull(photo.originalLatitude)
    }

    @Test
    fun ursprungUeberlebtBackupUndImport() {
        val photo = JSONObject("""{"id":"a","tripId":"t","capturedAt":1000}""").toPhoto()
            .copy(capturedAt = 2000L, originalLatitude = 60.5, originalLongitude = 5.5)
        assertEquals(photo, JSONObject(photo.toJson().toString()).toPhoto())
        val unknown = photo.copy(originalCapturedAt = null)
        assertNull(JSONObject(unknown.toJson().toString()).toPhoto().originalCapturedAt)
    }
}
