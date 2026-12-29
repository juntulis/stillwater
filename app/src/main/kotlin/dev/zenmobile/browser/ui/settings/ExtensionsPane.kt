package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.pages.Extension
import dev.zenmobile.browser.pages.Extensions
import dev.zenmobile.browser.pages.Wants
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.ExtensionIcon
import dev.zenmobile.browser.ui.SCRIPTS_RISK
import dev.zenmobile.browser.ui.dataText
import dev.zenmobile.browser.ui.lockText
import dev.zenmobile.browser.ui.permissionText
import dev.zenmobile.browser.ui.siteText
import dev.zenmobile.browser.ui.texts

private const val AD_BLOCKER_NAME = "uBlock Origin"

/** What Zen has at `about:addons`, and the ad blocker it offers when it is started for the first time. */
internal fun Cards.extensions(
    browser: Browser,
    nav: SettingsNav,
) {
    val extensions = browser.pages.extensions
    val all = extensions.all
    if (extensions.stopped) {
        card {
            action(tr("Extensions stopped", "Plėtiniai sustojo"), tr("Start", "Paleisti"), tr(
                "Their process stopped too often. If it happens again, turn off the newest extension.",
                "Jų procesas per dažnai nutrūko. Jei tai kartojasi, išjunk naujausią plėtinį.",
            ), primary = true, mood = Mood.WARNING, onClick = extensions::startAgain)
        }
    }
    trouble(extensions)
    if (all != null && all.none { it.id == Extensions.AD_BLOCKER }) {
        card(tr("Ad blocking", "Reklamų blokavimas")) {
            val note = tr("Blocks ads and trackers. Zen on the computer offers it on first launch.", "Blokuoja reklamas ir sekiklius. Zen kompiuteryje jį siūlo pirmą kartą paleidus.")
            val words = "ublock adblock reklama plėtinys"
            when (extensions.installing) {
                null -> action(AD_BLOCKER_NAME, tr("Install", "Įdiegti"), note, words, primary = true) { extensions.install(Extensions.AD_BLOCKER_ADDRESS) }
                Extensions.AD_BLOCKER_ADDRESS -> action(AD_BLOCKER_NAME, tr("Cancel", "Atšaukti"), tr("Installing…", "Diegiama…"), words, onClick = extensions::stopInstalling)
                else -> action(AD_BLOCKER_NAME, tr("Install", "Įdiegti"), note, words, enabled = false) {}
            }
        }
    }
    card(tr("Installed extensions", "Įdiegti plėtiniai")) {
        if (all.isNullOrEmpty()) nothing(if (all == null) tr("Loading…", "Skaitoma…") else tr("No extensions yet", "Plėtinių dar nėra"), if (all == null) null else tr("Extensions add features to the browser.", "Plėtiniai prideda naršyklei galimybių."))
        all.orEmpty().forEach { extension ->
            val warning = lockText(extension)
            val note = warning ?: extension.description
            row(extension.name, note, "plėtinys addon extension") {
                Line(
                    extension.name,
                    note,
                    Modifier.clickable(role = Role.Button) { nav.open(extension.name) { extensionPage(browser, nav, extension.id) } },
                    mood = if (warning != null) Mood.WARNING else null,
                    start = { ExtensionIcon(extensions.icon(extension.id), LocalSettingsColors.current.muted) },
                ) {
                    Box(
                        Modifier
                            .toggleable(extension.enabled, extension.canChange, Role.Switch) { extensions.enable(extension, it) }
                            .semantics { contentDescription = tr("Turn on: ${extension.name}", "Įjungti: ${extension.name}") }
                            .padding(vertical = 12.dp),
                    ) { Toggle(extension.enabled) }
                }
            }
        }
    }
    card(tr("More extensions", "Daugiau plėtinių")) {
        action(tr("Mozilla add-on store", "Mozilla plėtinių parduotuvė"), tr("Open", "Atidaryti"), tr("You'll find ones there that work on the phone too.", "Joje matysi tuos, kurie veikia ir telefone."), "addons mozilla store diegti") {
            nav.close()
            browser.open(Extensions.STORE)
        }
        val engine = browser.settings.engine
        switch(tr("Update automatically", "Atnaujinti automatiškai"), engine.updateExtensions, tr("Check for newer versions once a day.", "Kartą per dieną ieškoti naujesnių versijų."), "plėtinių naujiniai") {
            engine.updateExtensions = it
            extensions.keepUpToDate()
        }
    }
}

private val Extension.canChange: Boolean get() = enabled || lock == null

private fun Cards.trouble(extensions: Extensions) {
    val problem = extensions.problem ?: return
    card { row(tr("Failed", "Nepavyko"), problem) { Line(tr("Failed", "Nepavyko"), problem, mood = Mood.WARNING) } }
}

private fun Cards.extensionPage(
    browser: Browser,
    nav: SettingsNav,
    id: String,
) {
    val extensions = browser.pages.extensions
    val extension = extensions.find(id) ?: return card { nothing(tr("This extension is gone", "Šio plėtinio nebėra")) }
    trouble(extensions)
    card(note = extension.description) {
        switch(tr("Turned on", "Įjungtas"), extension.enabled, lockText(extension), enabled = extension.canChange) { extensions.enable(extension, it) }
        val options = extension.optionsUrl
        if (options != null) {
            action(tr("Extension settings", "Plėtinio nustatymai"), tr("Open", "Atidaryti"), if (extension.enabled) null else tr("Turn it on first.", "Pirma jį įjunk."), enabled = extension.enabled) {
                nav.close()
                browser.onExtensionOpens(options, inFront = true)
            }
        }
    }
    card(tr("Permissions", "Leidimai")) {
        texts(extension.required).forEach { row(it) { Line(it, null) } }
        choices(nav, extensions, extension)
        if (made.isEmpty()) nothing(tr("No special permissions needed", "Ypatingų leidimų jam nereikia"))
    }
    card(tr("What data the developer receives", "Kokius duomenis gauna kūrėjas"), tr("As stated by the developer.", "Taip teigia pats kūrėjas.")) {
        extension.required.data.mapNotNull(::dataText).forEach { row(it) { Line(it, null) } }
        // These may be refused.
        (extension.optional.data + extension.granted.data).distinct().forEach { name ->
            val text = dataText(name) ?: return@forEach
            switch(text, name in extension.granted.data) { extensions.allow(extension, Wants(data = listOf(name)), it) }
        }
        if (made.isEmpty()) nothing(if ("none" in extension.required.data) tr("None", "Jokių") else tr("The developer didn't say", "Kūrėjas to nenurodė"))
    }
    card(tr("About this extension", "Apie plėtinį")) {
        val update = extensions.updateOf(id)
        action(
            tr("Version ${extension.version}", "Versija ${extension.version}"),
            tr("Check for updates", "Ieškoti naujos"),
            when (update) {
                null -> null
                Extensions.Update.LOOKING -> tr("Checking…", "Ieškoma…")
                Extensions.Update.NONE -> tr("No newer version", "Naujesnės nėra")
                Extensions.Update.DONE -> tr("Updated", "Atnaujintas")
                Extensions.Update.FAILED -> tr("Couldn't check", "Patikrinti nepavyko")
            },
            enabled = update != Extensions.Update.LOOKING,
        ) { extensions.update(extension) }
        extension.author?.let { fact(tr("Developer", "Kūrėjas"), it) }
        extension.storeUrl?.let { store ->
            action(tr("Store page", "Puslapis parduotuvėje"), tr("Open", "Atidaryti"), tr("Description and reviews.", "Aprašymas ir atsiliepimai.")) {
                nav.close()
                browser.open(store)
            }
        }
        button(tr("Remove…", "Pašalinti…")) {
            nav.question =
                Question(tr("Remove “${extension.name}”?", "Pašalinti „${extension.name}“?"), tr("Its settings and data will be gone too.", "Dings ir jo nustatymai bei duomenys."), tr("Remove", "Pašalinti")) {
                    extensions.uninstall(extension)
                    nav.show(SettingsPane.EXTENSIONS)
                }
        }
    }
}

/** What it can do without, but may have: the user can change their mind about each. */
private fun CardRows.choices(
    nav: SettingsNav,
    extensions: Extensions,
    extension: Extension,
) {
    val granted = extension.granted
    (extension.optional.origins + granted.origins).distinct().forEach { origin ->
        val text = siteText(origin) ?: return@forEach
        switch(text, origin in granted.origins) { extensions.allow(extension, Wants(origins = listOf(origin)), it) }
    }
    (extension.optional.permissions + granted.permissions).distinct().forEach { name ->
        val text = permissionText(name) ?: return@forEach
        val what = Wants(permissions = listOf(name))
        switch(text, name in granted.permissions) { on ->
            if (on && name == "userScripts") {
                nav.question = Question(tr("Allow unverified scripts?", "Leisti nepatikrintus scenarijus?"), SCRIPTS_RISK, tr("Allow", "Leisti")) { extensions.allow(extension, what, true) }
            } else {
                extensions.allow(extension, what, on)
            }
        }
    }
}
