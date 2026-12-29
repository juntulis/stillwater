package dev.zenmobile.browser.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LanguagePaneTest {
    private fun tags(vararg locales: String) = languageTags(locales.map(Locale::forLanguageTag))

    @Test
    fun `languages are told as finely as Gecko tells them`() = assertEquals(listOf("lt", "en-GB", "zh-TW"), tags("lt", "en-GB", "zh-Hant-TW"))

    @Test
    fun `the same language is there once`() = assertEquals(listOf("sr-RS", "ca-ES"), tags("sr-Cyrl-RS", "sr-Latn-RS", "ca-ES", "ca-ES-valencia"))

    @Test
    fun `what isn't a language or its country is left out`() = assertEquals(listOf("en"), languageTags(listOf(Locale.ROOT, Locale.forLanguageTag("en-001"), Locale.forLanguageTag("en"))))

    @Test
    fun `old names of languages are written the new way`() = assertEquals(listOf("he-IL", "id"), languageTags(listOf(Locale.forLanguageTag("iw-IL"), Locale.forLanguageTag("in"))))

    @Test
    fun `a language is moved up and down`() {
        assertEquals(listOf("b", "a", "c"), listOf("a", "b", "c").moved(1, 0))
        assertEquals(listOf("a", "c", "b"), listOf("a", "b", "c").moved(1, 2))
    }
}
