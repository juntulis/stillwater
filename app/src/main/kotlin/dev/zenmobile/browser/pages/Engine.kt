package dev.zenmobile.browser.pages

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.settings.EngineSettings.Autoplay
import dev.zenmobile.browser.settings.EngineSettings.Blocking
import dev.zenmobile.browser.settings.EngineSettings.Cookies
import dev.zenmobile.browser.settings.EngineSettings.Protection
import dev.zenmobile.browser.settings.EngineSettings.SecureDns
import dev.zenmobile.browser.settings.EngineSettings.SiteColors
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.ContentBlocking.AntiTracking
import org.mozilla.geckoview.ContentBlocking.BounceTrackingProtectionMode
import org.mozilla.geckoview.ContentBlocking.CookieBehavior
import org.mozilla.geckoview.ContentBlocking.EtpCategory
import org.mozilla.geckoview.ContentBlocking.EtpLevel
import org.mozilla.geckoview.ContentBlocking.SafeBrowsing
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoPreferenceController.SetGeckoPreference
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings

/** The one Gecko engine of this process. Must only be created in the main process. */
internal object Engine {
    private var runtime: GeckoRuntime? = null

    /** The preferences Gecko was given last. */
    private var given = emptyMap<String, Any>()

    /** Starts it with the [settings]; from then on it follows them. */
    fun runtime(
        context: Context,
        settings: EngineSettings,
    ): GeckoRuntime =
        runtime ?: GeckoRuntime
            .create(
                context.applicationContext,
                GeckoRuntimeSettings
                    .Builder()
                    .aboutConfigEnabled(false)
                    // Mozilla's store can install from its pages; the user is always asked.
                    .extensionsWebAPIEnabled(true)
                    // One that breaks doesn't take pages with it.
                    .extensionsProcessEnabled(true)
                    .build()
                    .apply { follow(settings) },
            )
            .also {
                runtime = it
                give(preferences(settings))
                settings.onChange = {
                    it.settings.follow(settings)
                    give(preferences(settings))
                }
            }

    /** Setting what is already so costs nothing. */
    private fun GeckoRuntimeSettings.follow(settings: EngineSettings) {
        preferredColorScheme =
            when (settings.siteColors) {
                SiteColors.SYSTEM -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
                SiteColors.LIGHT -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                SiteColors.DARK -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
            }
        contentBlocking.follow(settings)
        setFingerprintingProtection(settings.blocking.suspectedFingerprinters)
        setGlobalPrivacyControl(settings.askNotToSell)
        setAllowInsecureConnections(if (settings.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
        // The address first, so that no other server is asked in between.
        if (settings.secureDns != SecureDns.OFF) setTrustedRecursiveResolverUri(DnsServers.address(settings.dnsProvider, settings.ownDns))
        setTrustedRecursiveResolverMode(
            when (settings.secureDns) {
                SecureDns.OFF -> GeckoRuntimeSettings.TRR_MODE_OFF
                SecureDns.PREFERRED -> GeckoRuntimeSettings.TRR_MODE_FIRST
                SecureDns.ALWAYS -> GeckoRuntimeSettings.TRR_MODE_ONLY
            },
        )
        // An empty list, unlike none at all, also makes Gecko forget the last one.
        val languages = settings.languages.toTypedArray()
        if (!languages.contentEquals(locales)) locales = languages
        // Gecko refuses a size of our own while it follows the phone's.
        automaticFontSizeAdjustment = settings.textSize == EngineSettings.AS_PHONE
        if (settings.textSize != EngineSettings.AS_PHONE) fontSizeFactor = settings.textSize
        setForceUserScalableEnabled(settings.alwaysZoom)
        setLoginAutofillEnabled(settings.fillLogins)
        setTranslationsOfferPopup(settings.offerTranslation)
    }

    /** The same as Firefox does for its levels of protection. */
    private fun ContentBlocking.Settings.follow(settings: EngineSettings) {
        val strict = settings.protection == Protection.STRICT
        val blocking = settings.blocking
        setEnhancedTrackingProtectionCategory(
            when (settings.protection) {
                Protection.STANDARD -> EtpCategory.STANDARD
                Protection.STRICT -> EtpCategory.STRICT
                Protection.CUSTOM -> EtpCategory.CUSTOM
            },
        )
        setEnhancedTrackingProtectionLevel(if (strict) EtpLevel.STRICT else EtpLevel.DEFAULT)
        setAntiTracking(antiTracking(blocking))
        setCookieBehavior(cookieBehavior(blocking.cookies))
        setStrictSocialTrackingProtection(strict)
        setCookiePurging(true)
        setBounceTrackingProtectionMode(
            if (strict) {
                BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED
            } else {
                BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED_DRY_RUN
            },
        )
        setAllowListBaselineTrackingProtection(blocking.fixMajor)
        setAllowListConvenienceTrackingProtection(blocking.fixMinor)
        setQueryParameterStrippingEnabled(strict)
        setSafeBrowsing(if (settings.blockDangerous) SafeBrowsing.DEFAULT else SafeBrowsing.NONE)
    }

    fun antiTracking(blocking: Blocking): Int {
        var kinds = AntiTracking.DEFAULT or AntiTracking.STP
        if (blocking.trackers) kinds = kinds or AntiTracking.EMAIL
        if (blocking.miners) kinds = kinds or AntiTracking.CRYPTOMINING
        if (blocking.knownFingerprinters) kinds = kinds or AntiTracking.FINGERPRINTING
        return kinds
    }

    fun cookieBehavior(blocked: Cookies): Int =
        when (blocked) {
            Cookies.NONE -> CookieBehavior.ACCEPT_ALL
            Cookies.TRACKERS -> CookieBehavior.ACCEPT_NON_TRACKERS
            Cookies.TRACKERS_ISOLATE -> CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            Cookies.UNVISITED -> CookieBehavior.ACCEPT_VISITED
            Cookies.OTHER_SITES -> CookieBehavior.ACCEPT_FIRST_PARTY
            Cookies.ALL -> CookieBehavior.ACCEPT_NONE
        }

    /** Gecko's own preferences for what GeckoView has no setting for. */
    fun preferences(settings: EngineSettings): Map<String, Any> =
        mapOf(
            // Not only cookies of known trackers are blocked then, but the trackers themselves.
            "privacy.trackingprotection.enabled" to settings.blocking.trackers,
            // A site can't make links from it tell the whole address they were on.
            "network.http.referer.disallowCrossSiteRelaxingDefault.top_navigation" to (settings.protection == Protection.STRICT),
            // GeckoView would ask the app about every page instead of following the next one.
            "media.geckoview.autoplay.request" to false,
            // The numbers are of nsIAutoplay.
            "media.autoplay.default" to
                when (settings.autoplay) {
                    Autoplay.ALL -> 0
                    Autoplay.SILENT -> 1
                    Autoplay.NONE -> 5
                },
            // The same here: the next one decides for all sites, as in Zen.
            "media.eme.require-app-approval" to false,
            "media.eme.enabled" to settings.protectedMedia,
            "general.smoothScroll" to settings.smoothScroll,
            "browser.translations.enable" to settings.translate,
        )

    /** They last as long as the process, like all that GeckoView sets. */
    @OptIn(ExperimentalGeckoViewApi::class)
    private fun give(preferences: Map<String, Any>) {
        val changed = preferences.filter { (name, value) -> given[name] != value }
        if (changed.isEmpty()) return
        given = preferences
        val branch = GeckoPreferenceController.PREF_BRANCH_DEFAULT
        GeckoPreferenceController
            .setGeckoPrefs(
                changed.map { (name, value) ->
                    if (value is Int) SetGeckoPreference.setIntPref(name, value, branch) else SetGeckoPreference.setBoolPref(name, value as Boolean, branch)
                },
            ).accept(
                { done -> done?.filterValues { !it }?.keys?.ifEmpty { null }?.let { Log.w(TAG, "Gecko didn't take $it") } },
                { Log.w(TAG, "Can't set Gecko's preferences", it) },
            )
    }

    private const val TAG = "Engine"
}
