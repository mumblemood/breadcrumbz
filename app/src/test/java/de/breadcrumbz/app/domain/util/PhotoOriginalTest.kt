package de.breadcrumbz.app.domain.util

import de.breadcrumbz.app.domain.model.Photo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoOriginalTest {

    private val photo = Photo(
        id = "a", tripId = "t", stopId = null, entryId = null, fileName = "a.jpg",
        mimeType = "image/jpeg", capturedAt = 1000L, latitude = 60.0, longitude = 5.0,
        caption = "", sortIndex = 0, createdAt = 0L,
        originalCapturedAt = 1000L, originalLatitude = 60.0, originalLongitude = 5.0,
    )

    @Test
    fun gemerkteWerteGehenVorDatei() {
        assertEquals(PhotoOriginal(1000L, 60.0, 5.0), photoOriginal(photo, 7L, 1.0, 2.0))
    }

    @Test
    fun aeltereFotosNehmenDieDatei() {
        val old = photo.copy(originalLatitude = null, originalLongitude = null, latitude = 61.0)
        val original = photoOriginal(old, 7L, 60.0, 5.0)
        assertEquals(PhotoOriginal(1000L, 60.0, 5.0), original)
        assertTrue(original.placeChanged(old))
    }

    @Test
    fun nurEchteAenderungenZaehlen() {
        val original = photoOriginal(photo, null, null, null)
        assertFalse(original.timeChanged(photo))
        assertFalse(original.placeChanged(photo.copy(latitude = 60.00001)))
        assertTrue(original.timeChanged(photo.copy(capturedAt = 2000L)))
        assertTrue(original.placeChanged(photo.copy(latitude = 60.01)))
    }

    @Test
    fun ohneUrsprungsortZaehltNurDerSelbstGesetzte() {
        val none = PhotoOriginal(1000L, null, null)
        assertTrue(none.placeChanged(photo))
        assertFalse(none.placeChanged(photo.copy(locationEstimated = true)))
        assertFalse(none.placeChanged(photo.copy(entryId = "e")))
        assertFalse(none.placeChanged(photo.copy(latitude = null, longitude = null)))
    }
}
