package de.breadcrumbz.app.ui.theme

import androidx.compose.ui.graphics.Color
import de.breadcrumbz.app.domain.model.TripLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemesTest {
    private val nothing = TripLook()

    @Test
    fun reiseGehtVorAppUndBringtIhreSchriftMit() {
        val app = TripLook(AppTheme.SCHLICHT.name, FontChoice.BUCH.name)
        assertEquals(Look(AppTheme.SCHLICHT, FontChoice.BUCH), resolveLook(app, nothing))
        assertEquals(
            Look(AppTheme.ZEITUNG, FontChoice.SCHREIBMASCHINE),
            resolveLook(app, TripLook(theme = AppTheme.ZEITUNG.name)),
        )
        assertEquals(
            Look(AppTheme.SCHLICHT, FontChoice.NOTIZ),
            resolveLook(app, TripLook(font = FontChoice.NOTIZ.name)),
        )
    }

    @Test
    fun unbekannteNamenZaehlenAlsNichtGewaehlt() {
        assertEquals(Look(), resolveLook(TripLook("WELTRAUM", "RUNEN"), TripLook("X", "Y")))
    }

    @Test
    fun eigeneFarbenGeltenNurMitIhremThemeUndKaputteGarNicht() {
        val own = ColorSet(Color(0xFF102030), Color.White, Color.Red, Color.Green)
        assertEquals(own, colorSetOf(own.code))
        val app = TripLook(AppTheme.SCHLICHT.name, colors = own.code)
        assertEquals(own, resolveLook(app, nothing).colors)
        assertEquals(null, resolveLook(app, TripLook(AppTheme.NACHT.name)).colors)
        assertEquals(null, resolveLook(TripLook(AppTheme.NACHT.name, colors = "#12,rot"), null).colors)
    }

    /** Auch unglückliche Mischungen, z. B. Gelb auf Weiß oder Grau auf Grau. */
    @Test
    fun eigeneFarbenBleibenImmerLesbar() {
        val steps = listOf(0f, 0.35f, 0.7f, 1f)
        val samples = steps.flatMap { r -> steps.flatMap { g -> steps.map { b -> Color(r, g, b) } } }
        samples.forEach { paper ->
            samples.forEach { ink ->
                assertReadable("$paper $ink", ColorSet(paper, ink, ink, ink).toPalette(tape = true))
            }
        }
    }

    @Test
    fun textIstInJedemThemeLesbar() {
        AppTheme.entries.forEach { assertReadable(it.name, it.palette) }
    }

    private fun assertReadable(name: String, p: Palette) {
        listOf(p.paper, p.paperCard, p.parchment, p.notePaper, p.dayPaper).forEach { ground ->
            listOf(p.ink, p.sepia, p.mutedInk).forEach { text ->
                assertTrue("$name: $text auf $ground", contrast(text, ground) >= 4.5f)
            }
        }
        assertTrue("$name: Siegel", contrast(p.sealRed, p.paperCard) >= 3f)
    }
}
