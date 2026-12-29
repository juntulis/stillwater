package dev.zenmobile.browser.pages

import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.settings.EngineSettings.Autoplay
import dev.zenmobile.browser.settings.EngineSettings.Blocking
import dev.zenmobile.browser.settings.EngineSettings.Cookies
import dev.zenmobile.browser.settings.EngineSettings.Protection
import dev.zenmobile.browser.settings.FakePreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mozilla.geckoview.ContentBlocking.AntiTracking

class EngineTest {
    private val settings = EngineSettings(FakePreferences())

    private fun changed(change: EngineSettings.() -> Unit): Map<String, Any> {
        val before = Engine.preferences(settings)
        return Engine.preferences(settings.apply(change)).filter { (name, value) -> before[name] != value }
    }

    @Test
    fun `by default it is as in Zen`() =
        assertEquals(
            mapOf(
                "privacy.trackingprotection.enabled" to false,
                "network.http.referer.disallowCrossSiteRelaxingDefault.top_navigation" to false,
                "media.geckoview.autoplay.request" to false,
                "media.autoplay.default" to 1,
                "media.eme.require-app-approval" to false,
                "media.eme.enabled" to true,
                "general.smoothScroll" to true,
                "browser.translations.enable" to true,
            ),
            Engine.preferences(settings),
        )

    @Test
    fun `each setting changes its own preference`() {
        assertEquals(
            mapOf("privacy.trackingprotection.enabled" to true, "network.http.referer.disallowCrossSiteRelaxingDefault.top_navigation" to true),
            changed { protection = Protection.STRICT },
        )
        assertEquals(mapOf("media.autoplay.default" to 0), changed { autoplay = Autoplay.ALL })
        assertEquals(mapOf("media.autoplay.default" to 5), changed { autoplay = Autoplay.NONE })
        assertEquals(mapOf("media.eme.enabled" to false), changed { protectedMedia = false })
        assertEquals(mapOf("general.smoothScroll" to false), changed { smoothScroll = false })
        assertEquals(mapOf("browser.translations.enable" to false), changed { translate = false })
        settings.protection = Protection.CUSTOM
        assertEquals(mapOf("privacy.trackingprotection.enabled" to true), changed { blockTrackers = true })
    }

    @Test
    fun `at the standard and strict levels nothing depends on the custom one`() {
        val standard = settings.blocking
        settings.protection = Protection.STRICT
        val strict = settings.blocking
        assertEquals(Blocking(trackers = true, suspectedFingerprinters = true, fixMinor = false), strict)
        settings.blockCookies = Cookies.ALL
        settings.blockMiners = false
        settings.blockKnownFingerprinters = false
        assertEquals(strict, settings.blocking)
        settings.protection = Protection.STANDARD
        assertEquals(standard, settings.blocking)
        settings.protection = Protection.CUSTOM
        assertEquals(Blocking(Cookies.ALL, miners = false, knownFingerprinters = false, fixMinor = false), settings.blocking)
    }

    @Test
    fun `minor problems aren't fixed without the major ones`() {
        settings.protection = Protection.CUSTOM
        settings.fixMinor = true
        assertEquals(true, settings.blocking.fixMinor)
        settings.fixMajor = false
        assertEquals(false, settings.blocking.fixMinor)
    }

    @Test
    fun `Gecko is told what to block`() {
        val always = AntiTracking.DEFAULT or AntiTracking.STP
        assertEquals(always or AntiTracking.CRYPTOMINING or AntiTracking.FINGERPRINTING, Engine.antiTracking(Blocking()))
        assertEquals(always or AntiTracking.EMAIL, Engine.antiTracking(Blocking(trackers = true, miners = false, knownFingerprinters = false)))
        assertEquals(listOf(0, 4, 5, 3, 1, 2), Cookies.entries.map(Engine::cookieBehavior))
    }

    @Test
    fun `the preferences are only of the kinds that are passed on`() = assertEquals(emptyList<Any>(), Engine.preferences(settings).values.filterNot { it is Int || it is Boolean })
}
