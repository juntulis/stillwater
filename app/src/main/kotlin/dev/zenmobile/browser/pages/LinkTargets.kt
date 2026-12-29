package dev.zenmobile.browser.pages

import android.util.Log
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension

/**
 * Opens links from pinned tabs to other sites in new windows. The built-in extension in `assets/links`
 * does it; it only asks whether the tab is one of those. Raise the version in its manifest with every
 * change, or Gecko keeps running the old one.
 */
internal class LinkTargets(
    runtime: GeckoRuntime,
    private val owner: Pages.Owner,
) {
    private val extension: GeckoResult<WebExtension> =
        runtime.webExtensionController.ensureBuiltIn("resource://android/assets/links/", EXTENSION)

    fun listen(page: Page) {
        val delegate =
            object : WebExtension.MessageDelegate {
                override fun onMessage(
                    nativeApp: String,
                    message: Any,
                    sender: WebExtension.MessageSender,
                ): GeckoResult<Any>? {
                    val trusted =
                        sender.webExtension.id == EXTENSION &&
                            sender.environmentType == WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT &&
                            sender.isTopLevel
                    return if (trusted) GeckoResult.fromValue(owner.staysOnSite(page.tabId)) else null
                }
            }
        extension.accept(
            { if (it != null) page.session.webExtensionController.setMessageDelegate(it, delegate, NATIVE_APP) },
            { Log.w("Links", "Links of pinned tabs open in them", it) },
        )
    }

    private companion object {
        const val EXTENSION = "links@zenmobile.dev"
        const val NATIVE_APP = "links"
    }
}
