package dev.zenmobile.browser.ui

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.ui.text.TextRange
import dev.zenmobile.sync.SavedPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressCompletionTest {
    private val field = TextFieldState()
    private val completion =
        AddressCompletion(field).apply { pages = SavedPages(emptyList(), listOf(SavedPage("1", "https://www.delfi.lt/", "Delfi", listOf(1)), SavedPage("2", "https://www.delfi.lt/sportas/", "", listOf(1)))) }

    /** What the keyboard does. */
    private fun edit(change: TextFieldBuffer.() -> Unit) =
        field.edit {
            change()
            with(completion.input) { transformInput() }
        }

    private fun type(text: String) =
        edit {
            val start = selection.min
            replace(start, selection.max, text)
            selection = TextRange(start + text.length)
        }

    private fun backspace() = edit { if (selection.collapsed) delete(length - 1, length) else delete(selection.min, selection.max) }

    private val typed get() = field.text.toString()

    @Test
    fun `it is offered while typing and goes on with what is typed`() {
        assertNull(completion.current)
        "del".forEach { type("$it") }
        assertEquals("del", typed)
        assertEquals("delfi.lt/", completion.current?.text)
        type("x")
        assertNull(completion.current)
    }

    @Test
    fun `the first deletion takes away only what wasn't typed`() {
        type("del")
        backspace()
        assertEquals("del", typed)
        assertNull(completion.current)
        backspace()
        assertEquals("de", typed)
        assertNull(completion.current)
        type("l")
        assertEquals("https://www.delfi.lt/", completion.current?.url)
    }

    @Test
    fun `taken, it can be added to`() {
        type("del")
        assertTrue(completion.take())
        assertEquals("delfi.lt/", typed)
        assertFalse(completion.take())
        type("s")
        assertEquals("delfi.lt/sportas/", completion.current?.text)
    }

    @Test
    fun `an address that is only there to be replaced isn't completed`() {
        field.edit {
            append("delfi.lt/s")
            selection = TextRange(0, length)
        }
        assertNull(completion.current)
        type("d")
        assertEquals("delfi.lt/", completion.current?.text)
    }

    @Test
    fun `it isn't offered in the middle of a text`() {
        type("del")
        field.edit { selection = TextRange(1) }
        assertNull(completion.current)
    }

    @Test
    fun `an address that is pasted stays as it is`() {
        type("https://www.delfi.lt/spo")
        assertNull(completion.current)
        // Whatever is typed after it is typing again.
        type("r")
        assertEquals("https://www.delfi.lt/sportas/", completion.current?.url)
        // Only the last letter differs.
        field.edit { selection = TextRange(0, length) }
        type("https://www.delfi.lt/spo")
        assertNull(completion.current)
    }

    @Test
    fun `a part of an address that is pasted stays as it is`() {
        "delfi.lt/".forEach { type("$it") }
        type("spo")
        assertNull(completion.current)
    }

    @Test
    fun `a word from the keyboard is completed`() {
        type("delfi")
        assertEquals("https://www.delfi.lt/", completion.current?.url)
        ".lt/s".forEach { type("$it") }
        // Some keyboards write all of it anew with each letter.
        edit { replace(0, length, "delfi.lt/sp") }
        assertEquals("https://www.delfi.lt/sportas/", completion.current?.url)
    }

    @Test
    fun `replacing isn't deleting`() {
        assertTrue(AddressCompletion.isDeletion("delf", TextRange(4), "del"))
        assertFalse(AddressCompletion.isDeletion("del", TextRange(3), "delf"))
        assertFalse(AddressCompletion.isDeletion("https://one.example", TextRange(0, 19), "h"))
        assertTrue(AddressCompletion.isDeletion("https://one.example", TextRange(19, 5), "https"))
        assertTrue(AddressCompletion.isDeletion("abc", TextRange(0, 3), ""))
    }
}
