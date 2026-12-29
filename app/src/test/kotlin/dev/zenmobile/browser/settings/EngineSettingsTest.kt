package dev.zenmobile.browser.settings

import dev.zenmobile.browser.settings.EngineSettings.Autoplay
import dev.zenmobile.browser.settings.EngineSettings.DnsProvider
import dev.zenmobile.browser.settings.EngineSettings.Protection
import dev.zenmobile.browser.settings.EngineSettings.SecureDns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineSettingsTest {
    private val store = FakePreferences()

    @Test
    fun `what isn't set is as in Zen`() {
        val engine = EngineSettings(store)
        assertEquals(Protection.STANDARD, engine.protection)
        assertEquals(Autoplay.SILENT, engine.autoplay)
        assertEquals(SecureDns.OFF, engine.secureDns)
        assertEquals(DnsProvider.CLOUDFLARE, engine.dnsProvider)
        assertTrue(engine.askNotToSell && engine.blockDangerous && engine.smoothScroll && engine.protectedMedia)
        assertTrue(engine.askLocation && engine.askCamera && engine.askMicrophone)
        assertTrue(engine.translate && engine.offerTranslation)
        assertFalse(engine.httpsOnly || engine.alwaysZoom)
        assertEquals("", engine.ownDns)
        assertEquals(EngineSettings.AS_PHONE, engine.textSize)
        assertEquals(emptyList<String>(), engine.languages)
        assertEquals(emptyMap<String, Any?>(), store.all)
    }

    @Test
    fun `languages are kept in their order`() {
        EngineSettings(store).languages = listOf("lt", "en-GB")
        assertEquals(listOf("lt", "en-GB"), EngineSettings(store).languages)
        EngineSettings(store).languages = emptyList()
        assertEquals(emptyList<String>(), EngineSettings(store).languages)
    }

    @Test
    fun `a change of the languages is told once`() {
        val engine = EngineSettings(store)
        var told = 0
        engine.onChange = { told++ }
        engine.languages = listOf("lt")
        engine.languages = listOf("lt")
        assertEquals(1, told)
    }
}
