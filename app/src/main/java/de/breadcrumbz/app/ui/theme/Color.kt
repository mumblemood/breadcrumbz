package de.breadcrumbz.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Das gerade geltende Aussehen. Nur [BreadcrumbzTheme] setzt es. Es ist
 * Compose-Zustand: Wer unten eine Farbe liest, zeichnet sich beim Wechsel von
 * selbst neu. In `remember` und für Kartenebenen muss es als Schlüssel stehen.
 */
object ActiveLook {
    var current: Look by mutableStateOf(Look())
        internal set
}

private val palette: Palette get() = ActiveLook.current.palette

// Farben des geltenden Themes; dieselben für Zeitleiste, Notizbuch und Karte.
// Nicht in einem `val` ablegen, sonst bleibt dort die alte Farbe stehen.
val Paper: Color get() = palette.paper
val PaperCard: Color get() = palette.paperCard
val Parchment: Color get() = palette.parchment
val ParchmentEdge: Color get() = palette.parchmentEdge
val Ink: Color get() = palette.ink
val Sepia: Color get() = palette.sepia
val MutedInk: Color get() = palette.mutedInk
val Copper: Color get() = palette.copper
val RiverBlue: Color get() = palette.riverBlue
val RiverLight: Color get() = palette.riverLight
val SealRed: Color get() = palette.sealRed
val SealRedDark: Color get() = palette.sealRedDark
val Tape: Color get() = palette.tape
val NotePaper: Color get() = palette.notePaper
val NoteFrame: Color get() = palette.noteFrame
val DayPaper: Color get() = palette.dayPaper
val FieldPaper: Color get() = palette.field

// Fotoabzüge sind in jedem Theme gleich: heller Rand, dunkle Schrift.
val PolaroidWhite = Color(0xFFFFFDF7)
val PhotoPaper = Color(0xFFFBF4E4)
val PhotoInk = Color(0xFF3B2B20)
val PhotoFrame = Color(0xFFDCCDB4)
val PhotoEmpty = Color(0xFFE7DAC2)

/**
 * Mehrfarbige Symbole mit dunkler Tinte: auf dunklem Papier wären sie
 * unsichtbar, dort werden sie einfarbig hell.
 */
val InkIconTint: Color
    get() = ActiveLook.current.inkIconTint

/** Dasselbe für ein bestimmtes Aussehen, z. B. auf der Kachel einer Reise. */
val Look.inkIconTint: Color
    get() = if (dark) palette.ink else Color.Unspecified
