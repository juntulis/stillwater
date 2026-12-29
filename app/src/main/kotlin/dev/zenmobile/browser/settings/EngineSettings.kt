package dev.zenmobile.browser.settings

import android.content.SharedPreferences

/**
 * What Gecko itself is told; see `Engine`. The defaults are Zen's, which are Firefox's where Zen
 * doesn't change them. The preference a setting stands for is told next to it.
 */
class EngineSettings(store: SharedPreferences) : SettingsGroup(store) {
    enum class SiteColors { SYSTEM, LIGHT, DARK }

    enum class Protection {
        STANDARD,
        STRICT,

        /** What [blocking] is made of is chosen one by one. */
        CUSTOM,
    }

    /** Which cookies sites can't keep. */
    enum class Cookies {
        NONE,

        /** Those of known trackers in other sites. */
        TRACKERS,

        /** The same, and other sites get their own ones for each site they are in. */
        TRACKERS_ISOLATE,

        /** Those of sites the user hasn't been to. */
        UNVISITED,
        OTHER_SITES,
        ALL,
    }

    /** What is blocked at a level of protection. The defaults are of the standard one. */
    data class Blocking(
        val cookies: Cookies = Cookies.TRACKERS_ISOLATE,
        /** Not only their cookies, but the trackers themselves. */
        val trackers: Boolean = false,
        val miners: Boolean = true,
        val knownFingerprinters: Boolean = true,
        val suspectedFingerprinters: Boolean = false,
        /** What sites don't work without isn't blocked. */
        val fixMajor: Boolean = true,
        /** Neither is that without which they look or work a bit worse. */
        val fixMinor: Boolean = true,
    )

    enum class SecureDns {
        OFF,

        /** The phone's own DNS answers when the chosen server doesn't. */
        PREFERRED,
        ALWAYS,
    }

    enum class DnsProvider { CLOUDFLARE, NEXT_DNS, OWN }

    enum class Autoplay {
        ALL,

        /** Only what makes no sound. */
        SILENT,
        NONE,
    }

    /** Whether sites are asked to be light or dark: `layout.css.prefers-color-scheme.content-override`. */
    var siteColors by choice("siteColors", SiteColors.SYSTEM)

    // Privacy and security

    /** `browser.contentblocking.category` */
    var protection by choice("protection", Protection.STANDARD)

    /** `network.cookie.cookieBehavior`; this and what follows is for [Protection.CUSTOM]. */
    var blockCookies by choice("blockCookies", Cookies.TRACKERS_ISOLATE)

    /** `privacy.trackingprotection.enabled` */
    var blockTrackers by flag("blockTrackers", false)

    /** `privacy.trackingprotection.cryptomining.enabled` */
    var blockMiners by flag("blockMiners", true)

    /** `privacy.trackingprotection.fingerprinting.enabled` */
    var blockKnownFingerprinters by flag("blockKnownFingerprinters", true)

    /** `privacy.fingerprintingProtection` */
    var blockSuspectedFingerprinters by flag("blockSuspectedFingerprinters", false)

    /** `privacy.trackingprotection.allow_list.baseline.enabled`; this and the next one also for [Protection.STRICT]. */
    var fixMajor by flag("fixMajor", true)

    /** `privacy.trackingprotection.allow_list.convenience.enabled` */
    var fixMinor by flag("fixMinor", false)

    /** What is blocked now. */
    val blocking: Blocking
        get() =
            when (protection) {
                Protection.STANDARD -> Blocking()
                Protection.STRICT -> Blocking(trackers = true, suspectedFingerprinters = true, fixMajor = fixMajor, fixMinor = fixMajor && fixMinor)
                Protection.CUSTOM ->
                    Blocking(blockCookies, blockTrackers, blockMiners, blockKnownFingerprinters, blockSuspectedFingerprinters, fixMajor, fixMajor && fixMinor)
            }

    /** `privacy.globalprivacycontrol.enabled` */
    var askNotToSell by flag("askNotToSell", true)

    /** `media.autoplay.default` */
    var autoplay by choice("autoplay", Autoplay.SILENT)

    /** Whether sites may ask for it; those already allowed keep it: `permissions.default.geo` */
    var askLocation by flag("askLocation", true)

    /** `permissions.default.camera` */
    var askCamera by flag("askCamera", true)

    /** `permissions.default.microphone` */
    var askMicrophone by flag("askMicrophone", true)

    /** `browser.safebrowsing.malware.enabled` and `browser.safebrowsing.phishing.enabled` */
    var blockDangerous by flag("blockDangerous", true)

    /** `dom.security.https_only_mode` */
    var httpsOnly by flag("httpsOnly", false)

    /** `network.trr.mode` */
    var secureDns by choice("secureDns", SecureDns.OFF)

    /** `network.trr.uri` */
    var dnsProvider by choice("dnsProvider", DnsProvider.CLOUDFLARE)

    /** `network.trr.custom_uri`; empty: none yet. */
    var ownDns by text("ownDns", "")

    /** Whether saved logins are filled in before the user picks one: `signon.autofillForms` */
    var fillLogins by flag("fillLogins", true)

    // Language

    private var languageList by text("languages", "")

    /** What sites are asked for before the phone's own languages, as tags such as `en-GB`: `intl.accept_languages`. */
    var languages: List<String>
        get() = languageList.split(',').filter(String::isNotEmpty)
        set(value) {
            languageList = value.joinToString(",")
        }

    /** `browser.translations.enable` */
    var translate by flag("translate", true)

    /** Whether translating is offered before the user asks for it: `browser.translations.automaticallyPopup` */
    var offerTranslation by flag("offerTranslation", true)

    // Accessibility

    /** How many times bigger the text of sites is; [AS_PHONE]: as much as the phone's own text. */
    var textSize by number("textSize", AS_PHONE)

    /** `browser.ui.zoom.force-user-scalable` */
    var alwaysZoom by flag("alwaysZoom", false)

    // Advanced

    /** `general.smoothScroll` */
    var smoothScroll by flag("smoothScroll", true)

    /** `media.eme.enabled` */
    var protectedMedia by flag("protectedMedia", true)

    // Extensions

    /** `extensions.update.autoUpdateDefault` */
    var updateExtensions by flag("updateExtensions", true)

    /** The day that was done last, counted from 1970. */
    var extensionsUpdated by number("extensionsUpdated", 0f)

    companion object {
        const val AS_PHONE = 0f
    }
}
