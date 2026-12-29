package dev.zenmobile.browser

import dev.zenmobile.browser.ui.counted
import dev.zenmobile.browser.ui.languageName
import dev.zenmobile.browser.ui.settings.SettingsPane
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class TextsTest {
    private fun <T> phoneIn(
        language: String,
        seen: () -> T,
    ): T {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag(language))
        return try {
            seen()
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `the phone's language decides, English being for all but Lithuanian`() {
        assertEquals("Skirtukas", phoneIn("lt-LT") { tr("Tab", "Skirtukas") })
        listOf("en-US", "de-DE", "lv").forEach { assertEquals(it, "Tab", phoneIn(it) { tr("Tab", "Skirtukas") }) }
    }

    @Test
    fun `it may change while the app runs`() {
        fun seen() = listOf(SettingsPane.TABS.title, languageName("lt"), counted(21, "tab", "tabs", "skirtukas", "skirtukai", "skirtukų"))
        assertEquals(listOf("Tabs", "Lithuanian", "21 tabs"), phoneIn("en", ::seen))
        assertEquals(listOf("Skirtukai", "Lietuvių", "21 skirtukas"), phoneIn("lt", ::seen))
        assertEquals("45%" to "45 %", phoneIn("en") { percent(45) } to phoneIn("lt") { percent(45) })
        assertEquals("1 tab", phoneIn("en") { counted(1, "tab", "tabs", "skirtukas", "skirtukai", "skirtukų") })
    }
}
