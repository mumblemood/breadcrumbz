package de.breadcrumbz.app.domain.model

/**
 * Emojis aus der Tastatur als Sticker. Gespeichert werden sie im Sticker-Namen
 * als „emoji:🌋“; dieses Kürzel steht in den Daten und darf sich nie ändern.
 */
private const val EMOJI_PREFIX = "emoji:"

fun emojiStickerName(emoji: String): String = EMOJI_PREFIX + emoji

/** Das Emoji hinter einem Sticker-Namen; null = gezeichneter Sticker. */
fun emojiOfSticker(name: String): String? =
    if (name.startsWith(EMOJI_PREFIX)) name.removePrefix(EMOJI_PREFIX).ifEmpty { null } else null

private const val JOINER = 0x200D
private const val TEXT_STYLE = 0xFE0E
private const val EMOJI_STYLE = 0xFE0F
private const val KEYCAP = 0x20E3
private val SKIN_TONES = 0x1F3FB..0x1F3FF
private val FLAG_LETTERS = 0x1F1E6..0x1F1FF
private val TAGS = 0xE0020..0xE007F

private fun isEmojiBase(code: Int): Boolean =
    code in 0x1F000..0x1FAFF ||
        code in 0x2600..0x27BF ||
        code in 0x2300..0x23FF ||
        code in 0x2B00..0x2BFF ||
        code in 0x2190..0x21FF ||
        code in 0x25A0..0x25FF ||
        code in 0x2934..0x2935 ||
        code in EMOJI_SINGLES

private val EMOJI_SINGLES =
    setOf(0xA9, 0xAE, 0x203C, 0x2049, 0x2122, 0x2139, 0x24C2, 0x3030, 0x303D, 0x3297, 0x3299)

/**
 * Holt die einzelnen Emojis aus [text] und lässt alles andere weg.
 * Zusammengesetzte (Flaggen, Familien, Hauttöne, Ziffern im Kasten) bleiben ganz.
 */
fun emojisIn(text: String): List<String> {
    val codes = text.codePoints().toArray()
    val found = mutableListOf<String>()
    var index = 0

    fun at(position: Int): Int = codes.getOrElse(position) { -1 }

    /** Ende des Emojis ab [start] mit Hautton, Stilzeichen und Regions-Kennung. */
    fun endOfPart(start: Int): Int {
        var end = start + 1
        while (at(end) == EMOJI_STYLE || at(end) == TEXT_STYLE || at(end) == KEYCAP ||
            at(end) in SKIN_TONES || at(end) in TAGS
        ) {
            end++
        }
        return end
    }

    while (index < codes.size) {
        val code = codes[index]
        val start = index
        when {
            code in FLAG_LETTERS -> {
                // Zwei Buchstaben ergeben eine Flagge; ein einzelner ist keine.
                if (at(index + 1) in FLAG_LETTERS) {
                    index += 2
                    found += String(codes, start, 2)
                } else {
                    index++
                }
            }
            isEmojiBase(code) -> {
                index = endOfPart(index)
                while (at(index) == JOINER && isEmojiBase(at(index + 1))) index = endOfPart(index + 1)
                found += String(codes, start, index - start)
            }
            code < 0x80 && (code.toChar().isDigit() || code == '#'.code || code == '*'.code) -> {
                val end = if (at(index + 1) == EMOJI_STYLE) index + 2 else index + 1
                if (at(end) == KEYCAP) {
                    index = end + 1
                    found += String(codes, start, index - start)
                } else {
                    index++
                }
            }
            else -> index++
        }
    }
    return found
}
