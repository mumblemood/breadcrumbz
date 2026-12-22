package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewFitTest {
    private fun fit(box: WorldBox) = fitPreview(box, 1280.0, 800.0, 520.0, 512.0, 1_000_000.0)

    /** Lage eines Weltpunkts in der Ansicht, von oben gemessen. */
    private fun PreviewFit.screenY(y: Double) = 400.0 + (y - centerY) * worldSize
    private fun PreviewFit.screenX(x: Double) = 640.0 + (x - centerX) * worldSize

    @Test
    fun hoheRouteLiegtGanzUeberDemEtikett() {
        val fit = fit(WorldBox(0.50, 0.25, 0.52, 0.35))
        assertEquals(0.0, fit.screenY(0.25), 0.01)
        assertEquals(520.0, fit.screenY(0.35), 0.01)
    }

    @Test
    fun breiteRouteStehtMittigUeberDemEtikett() {
        val fit = fit(WorldBox(0.50, 0.30, 0.60, 0.31))
        assertEquals(0.0, fit.screenX(0.50), 0.01)
        assertEquals(1280.0, fit.screenX(0.60), 0.01)
        assertEquals(260.0, fit.screenY(0.305), 0.01)
    }

    @Test
    fun karteFuelltDieKachelAuchBeiWeltreisenUndAmPol() {
        listOf(
            WorldBox(0.0, 0.05, 1.0, 0.95),
            WorldBox(0.2, 0.97, 0.3, 0.99),
            WorldBox(0.2, 0.01, 0.3, 0.02),
        ).forEach { box ->
            val fit = fit(box)
            assertTrue(fit.screenY(0.0) <= 0.01)
            assertTrue(fit.screenY(1.0) >= 799.99)
        }
    }

    @Test
    fun einzelnerOrtNimmtDenGroesstenMassstab() {
        val fit = fit(WorldBox(0.5, 0.3, 0.5, 0.3))
        assertEquals(1_000_000.0, fit.worldSize, 0.01)
        assertEquals(260.0, fit.screenY(0.3), 0.01)
    }
}
