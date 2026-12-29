package dev.zenmobile.browser.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguagesTest {
    @Test
    fun `names fit into a sentence and begin a line`() {
        assertEquals("anglų", languageInText("en"))
        assertEquals("Anglų", languageName("en"))
        assertEquals("norvegų (bukmolo)", languageInText("nb"))
        assertEquals("kinų (tradicinio rašto)", languageInText("zh-Hant"))
    }

    @Test
    fun `they are sorted as in Lithuanian`() = assertEquals(listOf("en", "cs", "lt"), namedLanguages(listOf("lt", "cs", "en")).map { it.first })
}
