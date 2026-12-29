package dev.zenmobile.browser.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSettingsTest {
    private val store = FakePreferences()

    @Test
    fun `nothing typed is sent anywhere until the user wants it`() {
        val settings = SearchSettings(store)
        assertFalse(settings.suggestions)
        assertTrue(settings.suggestTabs && settings.suggestBookmarks && settings.suggestHistory)
        assertEquals("duckduckgo", settings.engines.default.id)
        assertEquals(emptyMap<String, Any?>(), store.all)
    }

    @Test
    fun `the engines are kept`() {
        val settings = SearchSettings(store)
        settings.engines = settings.engines.with(settings.engines.all[1].copy(keyword = "g")).withDefault("bing")
        listOf(settings, SearchSettings(store)).forEach {
            assertEquals("bing", it.engines.default.id)
            assertEquals("google", it.engines.byKeyword("g")?.id)
        }
    }

    @Test
    fun `broken engines are the usual ones`() {
        store.edit().putString("searchEngines", "{").apply()
        assertEquals(listOf("duckduckgo", "google", "bing"), SearchSettings(store).engines.all.map { it.id })
    }
}
