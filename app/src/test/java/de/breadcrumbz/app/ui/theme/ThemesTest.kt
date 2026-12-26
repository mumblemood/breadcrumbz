package de.breadcrumbz.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import de.breadcrumbz.app.domain.model.TripLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemesTest {
    private val nothing = TripLook()

    @Test
    fun ohneWahlBleibtDasBisherigeAussehen() {
        assertEquals(Look(AppTheme.REISEKARTE, FontChoice.HANDSCHRIFT), resolveLook(nothing, nothing))
        assertEquals(Look(AppTheme.REISEKARTE, FontChoice.HANDSCHRIFT), resolveLook(nothing, null))
    }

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
    fun textIstInJedemThemeLesbar() {
        AppTheme.entries.forEach { theme ->
            val p = theme.palette
            listOf(p.paper, p.paperCard, p.parchment, p.notePaper, p.dayPaper).forEach { ground ->
                listOf(p.ink, p.sepia, p.mutedInk).forEach { text ->
                    assertTrue("$theme $text auf $ground", contrast(text, ground) >= 4.5f)
                }
            }
            assertTrue("$theme Siegel", contrast(p.sealRed, p.paperCard) >= 4.5f)
        }
    }

    @Test
    fun kartenfilterMachtWeissZumPapier() {
        AppTheme.entries.filter { it != AppTheme.SCHLICHT }.forEach { theme ->
            val m = tileMatrix(theme)
            val paper = theme.palette.paper
            listOf(paper.red, paper.green, paper.blue).forEachIndexed { row, wanted ->
                val got = (m[row * 5] + m[row * 5 + 1] + m[row * 5 + 2]) + m[row * 5 + 4] / 255f
                assertEquals("$theme Kanal $row", wanted, got, 0.01f)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }
}
