package de.breadcrumbz.app.ui.theme

import androidx.compose.ui.graphics.Color
import de.breadcrumbz.app.domain.model.TripLook

/** Alle Farben eines Themes. Die Namen stammen von der alten Reisekarte. */
data class Palette(
    val paper: Color,
    val paperCard: Color,
    val parchment: Color,
    val parchmentEdge: Color,
    val ink: Color,
    val sepia: Color,
    /** Kleine Hinweise. */
    val mutedInk: Color,
    val copper: Color,
    val riverBlue: Color,
    /** Meer auf der Weltkarte. */
    val riverLight: Color,
    val sealRed: Color,
    val sealRedDark: Color,
    val tape: Color,
    /** Einträge in der zl und Detailfenster. */
    val notePaper: Color,
    val noteFrame: Color,
    /** Tagesrahmen mit Lasche in der zl. */
    val dayPaper: Color,
    /** Eingabefeld auf [notePaper]. */
    val field: Color,
)

/** Schriftpaar für Titel und Text. Der Name wird gespeichert: nie umbenennen. */
enum class FontChoice(val label: String) {
    HANDSCHRIFT("Handschrift"),
    NOTIZ("Notizzettel"),
    BUCH("Buch"),
    SCHREIBMASCHINE("Schreibmaschine"),
    SCHLICHT("Schlicht"),
}

/**
 * Aussehen der Oberfläche. Der Name wird in Einstellungen, Datenbank und Backup
 * gespeichert: nie umbenennen. REISEKARTE ist das bisherige Aussehen und bleibt
 * genau so.
 */
enum class AppTheme(
    val label: String,
    val description: String,
    val defaultFont: FontChoice,
    val palette: Palette,
    val dark: Boolean = false,
    /** Eckenrundung im Verhältnis zur Reisekarte (0 = eckig). */
    val roundness: Float = 1f,
    /** Dicke der Rahmen im Verhältnis zur Reisekarte. */
    val lineWeight: Float = 1f,
    /** Klebeband an den Pop-ups. */
    val tape: Boolean = true,
) {
    REISEKARTE(
        label = "Reisekarte",
        description = "Altes Papier, Tinte und Siegelrot",
        defaultFont = FontChoice.HANDSCHRIFT,
        palette = Palette(
            paper = Color(0xFFF4E9D2),
            paperCard = Color(0xFFFBF4E4),
            parchment = Color(0xFFE8D9BF),
            parchmentEdge = Color(0xFFCDBB9C),
            ink = Color(0xFF3B2B20),
            sepia = Color(0xFF6B4A35),
            mutedInk = Color(0xFF6B5A48),
            copper = Color(0xFFB8782F),
            riverBlue = Color(0xFF5C8DAA),
            riverLight = Color(0xFFA9C6D6),
            sealRed = Color(0xFF9E3B2E),
            sealRedDark = Color(0xFF7A2A20),
            tape = Color(0xD9D6BE8C),
            notePaper = Color(0xFFF6EFE1),
            noteFrame = Color(0xFFDCCDB4),
            dayPaper = Color(0xFFEFE4CF),
            field = Color(0xB3FFFFFF),
        ),
    ),
    KUESTE(
        label = "Küste",
        description = "Helles Meerblau, runde Formen",
        defaultFont = FontChoice.NOTIZ,
        palette = Palette(
            paper = Color(0xFFE6F0F2),
            paperCard = Color(0xFFF7FBFB),
            parchment = Color(0xFFCFE1E6),
            parchmentEdge = Color(0xFFA9C6CF),
            ink = Color(0xFF17364A),
            sepia = Color(0xFF3E6073),
            mutedInk = Color(0xFF486474),
            copper = Color(0xFF2F7F93),
            riverBlue = Color(0xFF4E9BB5),
            riverLight = Color(0xFFA8CFDC),
            sealRed = Color(0xFFB8432F),
            sealRedDark = Color(0xFF8E3021),
            tape = Color(0xD99CC9D4),
            notePaper = Color(0xFFF1F7F8),
            noteFrame = Color(0xFFBAD2D9),
            dayPaper = Color(0xFFDCEAEE),
            field = Color(0xB3FFFFFF),
        ),
        roundness = 1.4f,
        lineWeight = 0.75f,
    ),
    BERGWALD(
        label = "Bergwald",
        description = "Moosgrün wie eine Wanderkarte",
        defaultFont = FontChoice.BUCH,
        palette = Palette(
            paper = Color(0xFFE9ECDC),
            paperCard = Color(0xFFF6F7EC),
            parchment = Color(0xFFD3DBBF),
            parchmentEdge = Color(0xFFAFBB95),
            ink = Color(0xFF22352A),
            sepia = Color(0xFF4B5F45),
            mutedInk = Color(0xFF52614C),
            copper = Color(0xFF7E7A2C),
            riverBlue = Color(0xFF5B8F9A),
            riverLight = Color(0xFFA9C9CC),
            sealRed = Color(0xFFA3471C),
            sealRedDark = Color(0xFF7D3412),
            tape = Color(0xD9BFC48D),
            notePaper = Color(0xFFF0F2E3),
            noteFrame = Color(0xFFC6CFAF),
            dayPaper = Color(0xFFDFE5CE),
            field = Color(0xB3FFFFFF),
        ),
        roundness = 0.6f,
    ),
    ZEITUNG(
        label = "Zeitung",
        description = "Graues Papier, feine Linien, eckig",
        defaultFont = FontChoice.SCHREIBMASCHINE,
        palette = Palette(
            paper = Color(0xFFECEBE6),
            paperCard = Color(0xFFF8F7F3),
            parchment = Color(0xFFDAD8D0),
            parchmentEdge = Color(0xFFB9B6AB),
            ink = Color(0xFF1E1E1E),
            sepia = Color(0xFF55524C),
            mutedInk = Color(0xFF5C5953),
            copper = Color(0xFF7A7467),
            riverBlue = Color(0xFF7C8F99),
            riverLight = Color(0xFFC9CFD1),
            sealRed = Color(0xFFA32020),
            sealRedDark = Color(0xFF7A1515),
            tape = Color.Transparent,
            notePaper = Color(0xFFF3F2ED),
            noteFrame = Color(0xFFCBC8BF),
            dayPaper = Color(0xFFE3E1DA),
            field = Color(0xB3FFFFFF),
        ),
        roundness = 0f,
        lineWeight = 0.5f,
        tape = false,
    ),
    SCHLICHT(
        label = "Schlicht",
        description = "Weiß und klar, ohne Verzierung",
        defaultFont = FontChoice.SCHLICHT,
        palette = Palette(
            paper = Color(0xFFF4F5F7),
            paperCard = Color(0xFFFFFFFF),
            parchment = Color(0xFFE3E6EB),
            parchmentEdge = Color(0xFFC3C9D2),
            ink = Color(0xFF22262E),
            sepia = Color(0xFF586070),
            mutedInk = Color(0xFF5F6775),
            copper = Color(0xFF3D6FB4),
            riverBlue = Color(0xFF5B8FC9),
            riverLight = Color(0xFFBFD6EE),
            sealRed = Color(0xFFC2392B),
            sealRedDark = Color(0xFF9C2B1F),
            tape = Color.Transparent,
            notePaper = Color(0xFFFFFFFF),
            noteFrame = Color(0xFFD5D9E0),
            dayPaper = Color(0xFFEBEDF1),
            field = Color(0xFFF4F5F7),
        ),
        roundness = 1.2f,
        lineWeight = 0.5f,
        tape = false,
    ),
    NACHT(
        label = "Nacht",
        description = "Dunkel, auch die Karte",
        defaultFont = FontChoice.HANDSCHRIFT,
        palette = Palette(
            paper = Color(0xFF161C2B),
            paperCard = Color(0xFF222A3D),
            parchment = Color(0xFF303A52),
            parchmentEdge = Color(0xFF4A5672),
            ink = Color(0xFFEFE6D2),
            sepia = Color(0xFFBDB29C),
            mutedInk = Color(0xFFADA48F),
            copper = Color(0xFFD9A25C),
            riverBlue = Color(0xFF6FA3C2),
            riverLight = Color(0xFF2C4460),
            sealRed = Color(0xFFE5826B),
            sealRedDark = Color(0xFFB85F4B),
            tape = Color.Transparent,
            notePaper = Color(0xFF1D2436),
            noteFrame = Color(0xFF3C4763),
            dayPaper = Color(0xFF283149),
            field = Color(0xFF161C2B),
        ),
        dark = true,
        lineWeight = 0.75f,
        tape = false,
    ),
}

/** Das geltende Aussehen: Theme, Schrift und auf Wunsch eigene Farben. */
data class Look(
    val theme: AppTheme = AppTheme.REISEKARTE,
    val font: FontChoice = theme.defaultFont,
    /** Ersetzt die Farben des Themes; Ecken, Rahmen und Klebeband bleiben. */
    val colors: ColorSet? = null,
) {
    val palette: Palette = colors?.toPalette(tape = theme.tape) ?: theme.palette
    val dark: Boolean = if (colors == null) theme.dark else palette.isDark
}

/** Unbekannte Namen (z. B. aus einer neueren Version) zählen wie „nicht gewählt“. */
fun themeOf(name: String?): AppTheme? = AppTheme.entries.firstOrNull { it.name == name }

fun fontOf(name: String?): FontChoice? = FontChoice.entries.firstOrNull { it.name == name }

/**
 * Was gilt? Die Wahl der Reise geht vor die Wahl der App. Hat die Reise ein
 * eigenes Theme, aber keine eigene Schrift, gilt die Schrift dieses Themes.
 */
fun resolveLook(app: TripLook, trip: TripLook?): Look {
    val tripTheme = themeOf(trip?.theme)
    val theme = tripTheme ?: themeOf(app.theme) ?: AppTheme.REISEKARTE
    val font = fontOf(trip?.font)
        ?: tripTheme?.defaultFont
        ?: fontOf(app.font)
        ?: theme.defaultFont
    // Eigene Farben gehören zu der Ebene, die auch das Theme bestimmt.
    val colors = colorSetOf(if (tripTheme != null) trip?.colors else app.colors)
    return Look(theme, font, colors)
}

/**
 * Farbmatrix für die OSM-Kacheln, passend zum Theme. Die Kacheln selbst bleiben
 * unverändert, es ist nur ein Farbfilter beim Zeichnen.
 */
fun tileMatrix(look: Look): FloatArray = when {
    // Nacht und dunkle eigene Farben: Helligkeit umgekehrt, damit Wege und
    // Namen hell auf dunkel stehen.
    look.dark -> tileMatrix(white = look.palette.paper, black = look.palette.ink, chroma = 0.35f)
    look.colors != null -> tileMatrix(look.palette.paper, Color.Black, chroma = 0.55f)
    // Alte Papierkarte: Sepia-Mischung, Weiß wird zum Papierton #F4E9D2,
    // Schwarz bleibt Schwarz.
    look.theme == AppTheme.REISEKARTE -> floatArrayOf(
        0.534f, 0.339f, 0.083f, 0f, 0f,
        0.158f, 0.680f, 0.076f, 0f, 0f,
        0.128f, 0.250f, 0.445f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
    look.theme == AppTheme.ZEITUNG -> tileMatrix(look.palette.paper, Color.Black, chroma = 0.1f)
    look.theme == AppTheme.SCHLICHT -> tileMatrix(Color.White, Color.Black, chroma = 1f)
    else -> tileMatrix(look.palette.paper, Color.Black, chroma = 0.55f)
}

/**
 * Weiß wird zu [white], Schwarz zu [black], Grau liegt dazwischen. [chroma]
 * sagt, wie viel von den Farben der Karte übrig bleibt (0 = keine).
 */
private fun tileMatrix(white: Color, black: Color, chroma: Float): FloatArray {
    val weights = floatArrayOf(0.299f, 0.587f, 0.114f)
    val whites = floatArrayOf(white.red, white.green, white.blue)
    val blacks = floatArrayOf(black.red, black.green, black.blue)
    return FloatArray(20).also { matrix ->
        for (row in 0..2) {
            for (column in 0..2) {
                val own = if (row == column) 1f else 0f
                matrix[row * 5 + column] =
                    (whites[row] - blacks[row]) * weights[column] + chroma * (own - weights[column])
            }
            matrix[row * 5 + 4] = blacks[row] * 255f
        }
        matrix[18] = 1f
    }
}
