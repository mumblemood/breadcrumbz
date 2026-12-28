package de.breadcrumbz.app.domain.model

import de.breadcrumbz.app.data.backup.toEntry
import de.breadcrumbz.app.data.backup.toJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageDecorTest {
    private val sticker = PageItem(id = "a", sticker = "sun", x = 0.25f, y = 0.75f, size = 200f, rotation = 45f)
    private val text = PageItem(
        id = "b", text = "Zeile 1\n„Zwei“ 🌋", font = PageFont.SCRIPT, color = PageColor.RED, size = 64f,
    )

    @Test
    fun speichernUndLesenErgibtDasselbe() {
        val decor = PageDecor(listOf(sticker, text), pageHeight = 1187.5f)
        assertEquals(decor, PageDecor.decode(decor.encode()))
    }

    @Test
    fun leereSeiteBleibtLeererText() {
        assertEquals("", PageDecor().encode())
        assertEquals(PageDecor(), PageDecor.decode(""))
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
    fun trefferBeachtetDieDrehung() {
        // Breites, flaches Element in der Mitte, um 90° gedreht: steht senkrecht.
        val tape = PageItem(id = "t", sticker = "tape_red", size = 240f, rotation = 90f)
        val cx = PAGE_UNITS / 2f
        assertTrue(tape.contains(cx, 600f + 100f, 1200f, 240f, 58f))
        assertFalse(tape.contains(cx + 100f, 600f, 1200f, 240f, 58f))
    }

    @Test
    fun verschiebenBleibtAufDerSeite() {
        val moved = sticker.moved(dx = 5f, dy = -5f, zoom = 0.01f)
        assertEquals(0.98f, moved.x)
        assertEquals(0.02f, moved.y)
        assertEquals(PageItem.STICKER_SIZES.start, moved.size)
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

    @Test
    fun emojiStickerWirdGespeichert() {
        val decor = PageDecor(listOf(PageItem(id = "e", sticker = emojiStickerName("🌋"), size = 120f)), 1000f)
        val read = PageDecor.decode(decor.encode())
        assertEquals(decor, read)
        assertEquals("🌋", emojiOfSticker(read.items[0].sticker!!))
        assertEquals(null, emojiOfSticker("sun"))
    }
}
