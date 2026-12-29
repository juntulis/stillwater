package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val cards =
        cards {
            card("Išdėstymas") {
                switch("Šoninė juosta dešinėje", false, words = "sidebar") {}
                choice("Adreso juosta", listOf(1 to "Apačioje", 2 to "Viršuje"), 1, "Kai šoninės juostos nėra.") {}
            }
            card("Svetainės", note = "Po kortele.") {
                action("Išvalyti", "Ištrinti…") {}
                button("Atkurti") {}
            }
            card("Nieko") {}
        }

    private fun found(typed: String) = cards.matching(typed, "Išvaizda").map { card -> card.title to card.rows.map { it.title } }

    @Test
    fun `a card without rows isn't there`() {
        assertEquals(listOf("Išdėstymas", "Svetainės"), cards.map { it.title })
    }

    @Test
    fun `finds rows by any of their texts, without accents and capitals`() {
        val layout = "Išvaizda · Išdėstymas"
        assertEquals(listOf(layout to listOf("Šoninė juosta dešinėje")), found("DESINEJE"))
        assertEquals(listOf(layout to listOf("Šoninė juosta dešinėje")), found("sidebar"))
        assertEquals(listOf(layout to listOf("Adreso juosta")), found("virsuje"))
        assertEquals(listOf(layout to listOf("Šoninė juosta dešinėje", "Adreso juosta")), found("juosta šonin"))
        assertEquals(emptyList<Any>(), found("juosta slaptažodžiai"))
    }

    @Test
    fun `the name of a card or a pane finds all of it`() {
        assertEquals(listOf("Išvaizda · Svetainės" to listOf("Išvalyti")), found("svetain"))
        assertEquals("Po kortele.", cards.matching("svetain", "Išvaizda").single().note)
        assertEquals(3, found("išvaizda").sumOf { it.second.size })
        assertEquals(listOf("Atkurti"), cards.matching("svetain", "Išvaizda").single().buttons.map { it.title })
    }

    @Test
    fun `finds what is written on buttons`() {
        assertEquals(listOf("Išvaizda · Svetainės" to listOf("Išvalyti")), found("istrinti"))
        val (card) = cards.matching("atkurti", "Išvaizda")
        assertEquals(emptyList<Any>(), card.rows)
        assertEquals("Atkurti", card.buttons.single().title)
    }

    @Test
    fun `going back takes one step at a time`() {
        var closed = false
        val nav = SettingsNav { closed = true }
        nav.show(SettingsPane.TABS)
        nav.open("Sync") {}
        assertEquals("Sync", nav.page?.title)
        nav.back(wide = false)
        assertNull(nav.page)
        assertEquals(SettingsPane.TABS, nav.pane)
        nav.back(wide = false)
        assertNull(nav.pane)
        assertFalse(closed)
        nav.back(wide = false)
        assertTrue(closed)
    }

    @Test
    fun `on a wide screen the sections are always there to go back from`() {
        var closed = false
        val nav = SettingsNav { closed = true }
        nav.show(SettingsPane.TABS)
        nav.back(wide = true)
        assertTrue(closed)
    }

    @Test
    fun `typing leads away from a page, and back to what was found`() {
        val nav = SettingsNav { error("Not yet") }
        nav.search.setTextAndPlaceCursorAtEnd("sync")
        nav.open("Sync") {}
        nav.search.setTextAndPlaceCursorAtEnd("syn")
        assertNull(nav.page)
        nav.search.setTextAndPlaceCursorAtEnd("sync")
        nav.back(wide = true)
        assertNull(nav.page)
        assertEquals("sync", nav.typed)
        nav.back(wide = true)
        assertEquals("", nav.typed)
        nav.search.setTextAndPlaceCursorAtEnd("x")
        nav.show(SettingsPane.GENERAL)
        assertEquals("", nav.typed)
    }
}
