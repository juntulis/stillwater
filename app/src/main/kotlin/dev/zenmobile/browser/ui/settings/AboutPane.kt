package dev.zenmobile.browser.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.Icons
import org.mozilla.geckoview.BuildConfig

internal fun Cards.about(
    browser: Browser,
    nav: SettingsNav,
) = card {
    row(tr("Version", "Versija"), words = "zen about stillwater") {
        val context = LocalContext.current
        Line("Stillwater", tr(
            "Unofficial browser based on Zen. Not affiliated with Zen Browser or Mozilla.",
            "Neoficiali naršyklė pagal Zen. Nesusijusi su Zen Browser ir Mozilla.",
        ), start = { Icon(Icons.Info, null, Modifier.size(20.dp), tint = LocalSettingsColors.current.muted) }) {
            Text(remember(context) { versionOf(context) }, color = LocalSettingsColors.current.muted, fontSize = 14.sp)
        }
    }
    fact(tr("Engine", "Variklis"), "Gecko ${BuildConfig.MOZILLA_VERSION}", "firefox geckoview")

    site(browser, nav, tr("Zen news", "Zen naujienos"), tr("What's new in the desktop versions", "Kas keitėsi kompiuterio versijose"), "https://zen-browser.app/release-notes/")
    site(browser, nav, tr("Source code", "Programos kodas"), tr("How the app is made, and where to report a problem", "Kaip programa padaryta ir kur pranešti apie klaidą"), "https://github.com/juntulis/stillwater")
    action(tr("Privacy", "Privatumas"), tr("Read", "Skaityti"), tr("What is kept on the phone and what the app connects to", "Kas saugoma telefone ir su kuo jungiasi programa"), "privacy duomenys") {
        nav.open(tr("Privacy", "Privatumas")) { card { row(tr("Privacy", "Privatumas")) { LegalText(tr("privacy.md", "privacy.lt.md")) } } }
    }
    action(tr("Licenses", "Licencijos"), tr("Read", "Skaityti"), tr("The open source code the app is built on", "Atviras kodas, kuriuo remiasi programa"), "license mpl open source") {
        nav.open(tr("Licenses", "Licencijos")) {
            card {
                site(browser, nav, "Mozilla Public License 2.0", tr("Stillwater is released under it too", "Pagal ją platinama ir Stillwater"), "https://www.mozilla.org/MPL/2.0/")
                site(browser, nav, tr("Gecko components", "Gecko sudėtinės dalys"), tr("Browser engine licenses", "Naršyklės variklio licencijos"), "about:license")
            }
            card { row(tr("Licenses", "Licencijos")) { LegalText("licenses.md") } }
        }
    }
}

private fun versionOf(context: Context): String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

private fun CardRows.site(
    browser: Browser,
    nav: SettingsNav,
    title: String,
    note: String,
    url: String,
) = action(title, tr("Open", "Atidaryti"), note) {
    nav.close()
    browser.open(url)
}
