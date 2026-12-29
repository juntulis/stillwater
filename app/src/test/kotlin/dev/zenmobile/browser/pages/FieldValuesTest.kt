package dev.zenmobile.browser.pages

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.GeckoSession.PromptDelegate.DateTimePrompt.Type
import java.time.LocalDate
import java.time.LocalTime

class FieldValuesTest {
    private val day = LocalDate.of(2026, 12, 31)
    private val time = LocalTime.of(9, 5)

    @Test
    fun `a value is read and written the same`() {
        mapOf(
            Type.DATE to "2026-12-31",
            Type.MONTH to "2026-12",
            Type.WEEK to "2026-W53",
            Type.TIME to "09:05",
            Type.DATETIME_LOCAL to "2026-12-31T09:05",
        ).forEach { (type, text) ->
            assertEquals(text, FieldValues.format(type, day, time))
            assertEquals(text, FieldValues.format(type, FieldValues.date(type, text) ?: day, FieldValues.time(type, text) ?: time))
        }
    }

    @Test
    fun `a week belongs to the year of its Thursday`() {
        assertEquals("2026-W53", FieldValues.format(Type.WEEK, LocalDate.of(2027, 1, 1), time))
        assertEquals(LocalDate.of(2026, 12, 28), FieldValues.date(Type.WEEK, "2026-W53"))
    }

    @Test
    fun `nonsense is no value`() {
        listOf(null, "", "x", "2026-13-01").forEach {
            assertNull(FieldValues.date(Type.DATE, it))
            assertNull(FieldValues.time(Type.TIME, it))
        }
    }

    @Test
    fun `limits count whole months and weeks`() {
        val first = LocalDate.of(2026, 12, 1)
        assertTrue(FieldValues.allows(Type.MONTH, day, first, first))
        assertFalse(FieldValues.allows(Type.DATE, day, first, first))
        assertTrue(FieldValues.allows(Type.WEEK, day, LocalDate.of(2026, 12, 28), null))
        assertFalse(FieldValues.allows(Type.DATE, day, day.plusDays(1), null))
        assertTrue(FieldValues.allows(Type.DATE, day, null, null))
    }

    @Test
    fun `colours are six digits`() {
        assertEquals(0xf76f53, FieldValues.color("#F76f53"))
        assertEquals("#f76f53", FieldValues.hex(0xfff76f53.toInt()))
        assertEquals("#000001", FieldValues.hex(1))
        listOf(null, "", "red", "#fff", "#-12345x").forEach { assertEquals(0, FieldValues.color(it)) }
    }

    @Test
    fun `the picker shows what the page accepts, or everything`() {
        val byExtension = mapOf("pdf" to "application/pdf")::get
        assertEquals(listOf("image/*", "application/pdf"), FieldValues.mimeTypes(listOf("image/*", " .PDF", "application/pdf"), byExtension))
        assertEquals(listOf("*/*"), FieldValues.mimeTypes(emptyList(), byExtension))
        assertEquals(listOf("*/*"), FieldValues.mimeTypes(listOf("image/*", ".unknown"), byExtension))
    }
}
