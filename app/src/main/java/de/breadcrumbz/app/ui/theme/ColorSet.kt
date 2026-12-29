package de.breadcrumbz.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import java.util.Locale

/**
 * Vier selbst gewählte Farben. Alle anderen Töne der Oberfläche leitet
 * [toPalette] daraus ab.
 */
data class ColorSet(
    val paper: Color,
    val ink: Color,
    /** Knöpfe, Kilometer-Stempel, Warnungen. */
    val accent: Color,
    /** Markierungen und besuchte Länder. */
    val highlight: Color,
) {
    /** So steht es in Datenbank, Backup und Einstellungen: vier Mal #RRGGBB. */
    val code: String
        get() = listOf(paper, ink, accent, highlight).joinToString(",") { it.hex }
}

/** #RRGGBB, ohne Deckkraft. */
val Color.hex: String
    get() = String.format(Locale.ROOT, "#%06X", toArgb() and 0xFFFFFF)

fun colorOfHex(text: String): Color? = text.trim().removePrefix("#")
    .takeIf { it.matches(Regex("[0-9A-Fa-f]{6}")) }
    ?.let { Color(0xFF000000 or it.toLong(16)) }

/** Unlesbarer Text zählt wie „keine eigenen Farben“. */
fun colorSetOf(code: String?): ColorSet? {
    val colors = code?.split(",")?.map { colorOfHex(it) ?: return null } ?: return null
    if (colors.size != 4) return null
    return ColorSet(colors[0], colors[1], colors[2], colors[3])
}

/** Die vier Hauptfarben eines Themes, als Ausgangspunkt zum Mischen. */
fun Palette.toColorSet() = ColorSet(paper, ink, sealRed, copper)

val Palette.isDark: Boolean get() = ink.luminance() > paper.luminance()

/** Helligkeitsabstand nach WCAG: 1 = gleich, 21 = Schwarz auf Weiß. */
fun contrast(a: Color, b: Color): Float {
    val first = a.luminance() + 0.05f
    val second = b.luminance() + 0.05f
    return maxOf(first, second) / minOf(first, second)
}

/**
 * Baut die ganze Palette. Passen Farben nicht zusammen (z. B. Gelb auf Weiß),
 * werden sie so wenig wie möglich abgedunkelt oder aufgehellt, bis alles
 * lesbar ist.
 */
fun ColorSet.toPalette(tape: Boolean): Palette {
    // Helle Schrift auf dunklem Grund oder umgekehrt? Die Wahl des Nutzers gilt,
    // solange der Hintergrund dafür taugt.
    val dark = when {
        paper.luminance() < 0.12f -> true
        paper.luminance() > 0.35f -> false
        else -> ink.luminance() > paper.luminance()
    }
    val inkEnd = if (dark) Color.White else Color.Black
    // Mittlere Töne lassen keiner Schrift genug Abstand.
    val ground = shift(paper, if (dark) Color.Black else Color.White) { contrast(it, inkEnd) >= 9f }

    val card = if (dark) lerp(ground, Color.White, 0.06f) else lerp(ground, Color.White, 0.5f)
    val parchment = lerp(ground, ink.towards(inkEnd, ground), 0.10f)
    val grounds = listOf(ground, card, parchment)
    fun readable(color: Color, least: Float, on: List<Color> = grounds) =
        shift(color, inkEnd) { shade -> on.all { contrast(shade, it) >= least } }

    val text = readable(ink, 5.5f)
    val accentShade = readable(accent, 3f, listOf(ground, card))
    val blue = lerp(Color(0xFF5C8DAA), ground, 0.15f)
    return Palette(
        paper = ground,
        paperCard = card,
        parchment = parchment,
        parchmentEdge = lerp(ground, text, 0.25f),
        ink = text,
        sepia = readable(lerp(text, ground, 0.25f), 4.6f),
        mutedInk = readable(lerp(text, ground, 0.3f), 4.6f),
        copper = highlight,
        riverBlue = blue,
        riverLight = lerp(blue, ground, 0.45f),
        sealRed = accentShade,
        sealRedDark = lerp(accentShade, Color.Black, 0.25f),
        tape = if (tape) lerp(ground, highlight, 0.4f).copy(alpha = 0.85f) else Color.Transparent,
        notePaper = lerp(ground, card, 0.4f),
        noteFrame = lerp(ground, text, 0.18f),
        dayPaper = lerp(ground, parchment, 0.5f),
        field = if (dark) ground else Color.White.copy(alpha = 0.7f),
    )
}

/** Die Tinte selbst, oder ihr Endpunkt, wenn sie dem Hintergrund zu ähnlich ist. */
private fun Color.towards(end: Color, ground: Color): Color =
    if (contrast(this, ground) >= 3f && (luminance() > ground.luminance()) == (end == Color.White)) this else end

/** Schiebt [color] in kleinen Schritten Richtung [end], bis [good] gilt. */
private fun shift(color: Color, end: Color, good: (Color) -> Boolean): Color {
    for (step in 0..19) {
        val shade = lerp(color, end, step / 20f)
        if (good(shade)) return shade
    }
    return end
}
