package de.breadcrumbz.app.ui.theme

import androidx.annotation.FontRes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import de.breadcrumbz.app.R
import kotlin.reflect.KProperty

/** Handschrift für Titel (Caveat, SIL Open Font License). */
@OptIn(ExperimentalTextApi::class)
private val Caveat = FontFamily(
    Font(
        R.font.caveat,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        R.font.caveat,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

/**
 * Verbundene Schreibschrift für Tagebuch-Titel wie in Markus' Vorlage
 * (Montez, Apache License 2.0).
 */
private val Montez = FontFamily(Font(R.font.montez, weight = FontWeight.Normal))

/** Gut lesbare Schrift für alles Kleine (Nunito, SIL Open Font License). */
@OptIn(ExperimentalTextApi::class)
private val Nunito = FontFamily(
    Font(
        R.font.nunito,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        R.font.nunito,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        R.font.nunito,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        R.font.nunito,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

/** Buchschrift mit Serifen (Lora, SIL Open Font License). */
@OptIn(ExperimentalTextApi::class)
private val Lora = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map {
        Font(
            R.font.lora,
            weight = it,
            variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)),
        )
    },
)

/** Schreibmaschine (Courier Prime, SIL Open Font License). */
private val CourierPrime = FontFamily(
    Font(R.font.courier_prime, weight = FontWeight.Normal),
    Font(R.font.courier_prime_bold, weight = FontWeight.Bold),
)

/** Druckbuchstaben von Hand (Patrick Hand, SIL Open Font License). */
private val PatrickHand = FontFamily(Font(R.font.patrick_hand, weight = FontWeight.Normal))

/**
 * Schriften für Titel und Text. Die Maße der App sind für Caveat, Montez und
 * Nunito gemacht; die anderen Schriften laufen breiter und werden angepasst.
 */
class FontSet(
    val title: FontFamily,
    val titleScale: Float,
    val body: FontFamily,
    val bodyScale: Float,
    /** Überschriften auf den Tagebuchseiten. */
    val diaryTitle: FontFamily,
    val diaryTitleScale: Float,
    /** Höhe über der Grundlinie (aus der Schriftdatei), damit der Titel auf seiner Linie sitzt. */
    val diaryTitleAscent: Float,
    /** Titelschrift für die Polaroids auf der Karte. */
    @FontRes val captionRes: Int,
    /** Strichstärke dazu; Nunito wäre ohne Angabe hauchdünn. */
    val captionVariation: String? = null,
)

private val fontSets: Map<FontChoice, FontSet> = FontChoice.entries.associateWith { choice ->
    when (choice) {
        // Schrift A: Caveat für Titel, Nunito für Text, Zahlen und Knöpfe.
        // Tagebuch-Titel in Montez wie in Markus' Vorlage.
        FontChoice.HANDSCHRIFT -> FontSet(Caveat, 1f, Nunito, 1f, Montez, 1f, 0.894f, R.font.caveat)
        FontChoice.NOTIZ ->
            FontSet(PatrickHand, 0.86f, PatrickHand, 1.08f, PatrickHand, 0.86f, 1.042f, R.font.patrick_hand)
        FontChoice.BUCH -> FontSet(Lora, 0.74f, Lora, 0.96f, Lora, 0.72f, 1.006f, R.font.lora)
        FontChoice.SCHREIBMASCHINE ->
            FontSet(
                CourierPrime, 0.72f, CourierPrime, 0.92f, CourierPrime, 0.7f, 0.781f,
                R.font.courier_prime_bold,
            )
        FontChoice.SCHLICHT -> FontSet(
            Nunito, 0.76f, Nunito, 1f, Nunito, 0.74f, 1.011f,
            R.font.nunito, "'wght' 600",
        )
    }
}

fun fontSetOf(choice: FontChoice): FontSet = fontSets.getValue(choice)

/** Schriften des geltenden Aussehens; beim Wechsel zeichnet sich alles neu. */
val ActiveFonts: FontSet get() = fontSetOf(ActiveLook.current.font)

val HandFont: FontFamily get() = ActiveFonts.title
val BodyFont: FontFamily get() = ActiveFonts.body
val TitleScriptFont: FontFamily get() = ActiveFonts.diaryTitle

/**
 * Textstil, der sich nach der gewählten Schrift richtet:
 * `private val RowTitle by perFont { TextStyle(fontFamily = it.title, …) }`.
 * Je Schrift wird er nur einmal gebaut (nur aus der Oberfläche benutzen).
 */
fun <T : Any> perFont(build: (FontSet) -> T) = PerFont(build)

class PerFont<T : Any>(private val build: (FontSet) -> T) {
    private val built = HashMap<FontChoice, T>()

    operator fun getValue(thisRef: Any?, property: KProperty<*>): T {
        val choice = ActiveLook.current.font
        return built.getOrPut(choice) { build(fontSetOf(choice)) }
    }
}

private val base = Typography()

fun typographyOf(fonts: FontSet): Typography {
    fun TextStyle.body() = copy(
        fontFamily = fonts.body,
        fontSize = fontSize * fonts.bodyScale,
    )
    fun TextStyle.hand(size: Int) = copy(
        fontFamily = fonts.title,
        fontWeight = FontWeight.Bold,
        fontSize = (size * fonts.titleScale).sp,
        lineHeight = (size + 4).sp,
    )
    return Typography(
        displayLarge = base.displayLarge.hand(52),
        displayMedium = base.displayMedium.hand(44),
        displaySmall = base.displaySmall.hand(38),
        headlineLarge = base.headlineLarge.hand(36),
        headlineMedium = base.headlineMedium.hand(32),
        headlineSmall = base.headlineSmall.hand(29),
        titleLarge = base.titleLarge.hand(28),
        titleMedium = base.titleMedium.body().copy(fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.body().copy(fontWeight = FontWeight.Bold),
        bodyLarge = base.bodyLarge.body(),
        bodyMedium = base.bodyMedium.body(),
        bodySmall = base.bodySmall.body(),
        labelLarge = base.labelLarge.body().copy(fontWeight = FontWeight.Bold),
        labelMedium = base.labelMedium.body().copy(fontWeight = FontWeight.Bold),
        labelSmall = base.labelSmall.body().copy(fontWeight = FontWeight.Bold),
    )
}
