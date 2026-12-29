package dev.zenmobile.browser.pages

import android.util.Log
import androidx.compose.runtime.mutableStateMapOf
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.StorageController.ClearFlags

/** What sites keep on the phone. Tabs, their history and the Mozilla account are the app's own and stay when this is cleared. */
internal object SiteData {
    enum class Kind(val flags: Long) {
        /** Being signed in to a site is kept there too. */
        COOKIES(ClearFlags.COOKIES or ClearFlags.DOM_STORAGES or ClearFlags.AUTH_SESSIONS),
        CACHE(ClearFlags.ALL_CACHES),
    }

    sealed interface Clearing {
        data object Running : Clearing

        data class Done(val at: Long) : Clearing

        data object Failed : Clearing
    }

    private val clearings = mutableStateMapOf<Kind, Clearing>()

    /** The last clearing since the app was started. Observable by Compose. */
    fun clearing(kind: Kind): Clearing? = clearings[kind]

    /** What comes [then] is done even when it can't be cleared. */
    fun clear(
        runtime: GeckoRuntime,
        kind: Kind,
        then: () -> Unit = {},
    ) {
        clearings[kind] = Clearing.Running
        runtime.storageController.clearData(kind.flags).accept(
            {
                clearings[kind] = Clearing.Done(System.currentTimeMillis())
                then()
            },
            {
                Log.w("SiteData", "Can't clear $kind", it)
                clearings[kind] = Clearing.Failed
                then()
            },
        )
    }
}
