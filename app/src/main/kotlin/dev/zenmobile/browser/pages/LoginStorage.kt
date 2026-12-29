package dev.zenmobile.browser.pages

import dev.zenmobile.browser.sync.SavedData
import dev.zenmobile.sync.SavedLogin
import dev.zenmobile.sync.at
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.Autocomplete.LoginEntry
import org.mozilla.geckoview.GeckoResult

/**
 * Gives Gecko the logins that are saved on the computer. It asks by domain when a page there has a
 * login form, and picks those for that very form itself. Nothing typed on the phone is saved.
 */
internal class LoginStorage(private val logins: SavedData<SavedLogin>) : Autocomplete.StorageDelegate {
    override fun onLoginFetch(domain: String): GeckoResult<Array<LoginEntry>> {
        val result = GeckoResult<Array<LoginEntry>>()
        logins.whenReady { saved ->
            result.complete(saved?.items?.values.orEmpty().at(domain).map(::entry).toTypedArray())
        }
        return result
    }

    private fun entry(login: SavedLogin): LoginEntry =
        LoginEntry
            .Builder()
            .guid(login.id)
            .origin(login.origin)
            .formActionOrigin(login.formActionOrigin)
            .httpRealm(login.httpRealm)
            .username(login.username)
            .password(login.password)
            .build()
}
