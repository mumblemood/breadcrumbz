package de.breadcrumbz.app.domain.util

import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewFitTest {
    private fun fit(box: WorldBox) = fitPreview(box, 1280.0, 800.0, 520.0, 512.0, 1_000_000.0)

    /** Lage eines Weltpunkts in der Ansicht, von oben gemessen. */
    private fun PreviewFit.screenY(y: Double) = 400.0 + (y - centerY) * worldSize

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
}
