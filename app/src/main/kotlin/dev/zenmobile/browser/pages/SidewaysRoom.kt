package dev.zenmobile.browser.pages

import android.util.Log
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.WebExtension

/** On which sides there is more to see of what a finger has touched in a page: a table, a row of pictures. */
internal data class HiddenSides(
    val left: Boolean,
    val right: Boolean,
)

/**
 * Hears [HiddenSides] from pages at every touch. The built-in extension in `assets/swipes` tells them. Raise
 * the version in its manifest with every change, or Gecko keeps running the old one.
 */
internal class SidewaysRoom(runtime: GeckoRuntime) {
    private val extension: GeckoResult<WebExtension> =
        runtime.webExtensionController.ensureBuiltIn("resource://android/assets/swipes/", EXTENSION)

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
                            sender.environmentType == WebExtension.MessageSender.ENV_TYPE_CONTENT_SCRIPT
                    if (trusted && message is JSONObject) {
                        page.onHiddenSides?.invoke(HiddenSides(message.optBoolean("left"), message.optBoolean("right")))
                    }
                    return null
                }
            }
        extension.accept(
            { if (it != null) page.session.webExtensionController.setMessageDelegate(it, delegate, NATIVE_APP) },
            { Log.w("Swipes", "Swipes may take over what scrolls sideways", it) },
        )
    }

    private companion object {
        const val EXTENSION = "swipes@zenmobile.dev"
        const val NATIVE_APP = "swipes"
    }
}
