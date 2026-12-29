package dev.zenmobile.browser.pages

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission

/** What the user has allowed sites or refused them, as Gecko remembers it. */
internal object SitePermissions {
    class Given(
        val site: String,
        /** Each container has its own. */
        val container: String?,
        val want: Want,
        val allowed: Boolean,
        internal val permission: ContentPermission,
    )

    /** Where the user has turned off the protection from trackers. */
    class Unprotected(
        val site: String,
        val container: String?,
        internal val permission: ContentPermission,
    )

    /** Null until they are read. Observable by Compose. */
    var all by mutableStateOf<List<Given>?>(null)
        private set

    /** Null until they are read. Observable by Compose. */
    var unprotected by mutableStateOf<List<Unprotected>?>(null)
        private set

    fun read(runtime: GeckoRuntime) {
        runtime.storageController.allPermissions.accept(
            {
                all = it.orEmpty().mapNotNull(::given).sortedWith(compareBy({ given -> given.site }, { given -> given.container }, { given -> given.want }))
                unprotected = it.orEmpty().mapNotNull(::unprotected).sortedWith(compareBy({ open -> open.site }, { open -> open.container }))
            },
            {
                Log.w("SitePermissions", "Can't read them", it)
                all = emptyList()
                unprotected = emptyList()
            },
        )
    }

    /** What the site at the [address] was told. Each container has its own answers. */
    fun at(
        address: String,
        container: String?,
    ): List<Given> {
        val origin = Links.origin(address) ?: return emptyList()
        return all.orEmpty().filter { it.container == container && Links.origin(it.permission.uri) == origin }
    }

    fun protect(
        runtime: GeckoRuntime,
        site: ContentPermission,
        on: Boolean,
    ) = runtime.storageController.setPermission(site, if (on) ContentPermission.VALUE_DENY else ContentPermission.VALUE_ALLOW)

    fun protectAgain(
        runtime: GeckoRuntime,
        sites: List<Unprotected>,
    ) {
        sites.forEach { protect(runtime, it.permission, on = true) }
        unprotected = unprotected.orEmpty() - sites.toSet()
    }

    /** The site will have to ask again. */
    fun forget(
        runtime: GeckoRuntime,
        given: List<Given>,
    ) {
        given.forEach { runtime.storageController.setPermission(it.permission, ContentPermission.VALUE_PROMPT) }
        all = all.orEmpty() - given.toSet()
    }

    private fun given(permission: ContentPermission): Given? {
        val want = Want.of(permission.permission)?.takeIf { it.isRemembered } ?: return null
        if (permission.value == ContentPermission.VALUE_PROMPT) return null
        return Given(name(permission) ?: return null, permission.contextId, want, permission.value == ContentPermission.VALUE_ALLOW, permission)
    }

    private fun unprotected(permission: ContentPermission): Unprotected? {
        if (permission.permission != PermissionDelegate.PERMISSION_TRACKING || permission.value != ContentPermission.VALUE_ALLOW) return null
        return Unprotected(name(permission) ?: return null, permission.contextId, permission)
    }

    /** The same site without encryption is another one. */
    private fun name(permission: ContentPermission): String? = Links.site(permission.uri)?.let { if (Links.scheme(permission.uri) == "https") it else "http://$it" }
}
