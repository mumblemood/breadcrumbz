package de.breadcrumbz.app.domain.model

import de.breadcrumbz.app.data.backup.toEntry
import de.breadcrumbz.app.data.backup.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class PageDecorTest {
    private val sticker = PageItem(id = "a", sticker = "sun", x = 0.25f, y = 0.75f, size = 200f, rotation = 45f)
    private val text = PageItem(
        id = "b", text = "Zeile 1\n„Zwei“ 🌋", font = PageFont.SCRIPT, color = PageColor.RED, size = 64f,
    )

    @Test
    fun speichernUndLesenErgibtDasselbe() {
        val emoji = PageItem(id = "c", sticker = emojiStickerName("🌋"), size = 120f)
        val decor = PageDecor(listOf(sticker, text, emoji), pageHeight = 1187.5f)
        val read = PageDecor.decode(decor.encode())
        assertEquals(decor, read)
        assertEquals("🌋", emojiOfSticker(read.items[2].sticker!!))
    }

    @Test
    fun kaputteDatenWerdenUebersprungen() {
        assertEquals(PageDecor(), PageDecor.decode("kein json"))
        val decor = PageDecor.decode(
            """{"items":[7,{"id":"x"},{"id":"y","sticker":"sun","x":9,"size":99999},{"text":"da","font":"NEU"}]}""",
        )
        assertEquals(listOf("y", "item-3"), decor.items.map { it.id })
        assertEquals(0.98f, decor.items[0].x)
        assertEquals(PageItem.STICKER_SIZES.endInclusive, decor.items[0].size)
        assertEquals(PageFont.HAND, decor.items[1].font)
    }

    @Test
    fun stickerUeberlebenBackupUndAlteBackupsHabenKeine() {
        val old = JSONObject("""{"id":"e","tripId":"t","title":"Tag 1"}""").toEntry()
        assertEquals("", old.pageDecor)
        val decorated = old.copy(pageDecor = PageDecor(listOf(sticker)).encode())
        assertEquals(decorated, JSONObject(decorated.toJson().toString()).toEntry())
    }

    @Test
    fun emojisWerdenEinzelnUndGanzErkannt() {
        val family = "👨‍👩‍👧"
        assertEquals(
            listOf("🌋", "❤️", "👍🏽", family, "🇩🇪", "🇮🇩", "1️⃣", "🏴󠁧󠁢󠁳󠁣󠁴󠁿"),
            emojisIn("Hallo 🌋❤️ 12👍🏽$family🇩🇪🇮🇩 1️⃣ ok🏴󠁧󠁢󠁳󠁣󠁴󠁿!"),
        )
        assertEquals(emptyList<String>(), emojisIn("Nur Text, Ä 100 % #1"))
    }
}
