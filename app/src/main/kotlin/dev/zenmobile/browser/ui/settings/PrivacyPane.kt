package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.container
import dev.zenmobile.browser.pages.DnsServers
import dev.zenmobile.browser.pages.SiteData
import dev.zenmobile.browser.pages.SitePermissions
import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.settings.EngineSettings.Cookies
import dev.zenmobile.browser.settings.EngineSettings.DnsProvider
import dev.zenmobile.browser.settings.EngineSettings.Protection
import dev.zenmobile.browser.settings.EngineSettings.SecureDns
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.IconButton
import dev.zenmobile.browser.ui.Icons
import dev.zenmobile.browser.ui.counted
import dev.zenmobile.browser.ui.timeText
import java.time.ZoneId

internal fun Cards.privacy(
    browser: Browser,
    nav: SettingsNav,
) {
    val engine = browser.settings.engine
    card(tr("Tracking", "Sekimas")) {
        choice(
            tr("Tracking protection", "Apsauga nuo sekimo"),
            listOf(Protection.STANDARD to tr("Standard", "Standartinė"), Protection.STRICT to tr("Strict", "Griežta"), Protection.CUSTOM to tr("Custom", "Pasirinktinė")),
            engine.protection,
            when (engine.protection) {
                Protection.STANDARD -> tr("Blocks tracker cookies, crypto miners, and fingerprinting.", "Blokuojami sekėjų slapukai, kriptovaliutų kasėjai ir įrenginio atpažinimas.")
                Protection.STRICT -> tr(
                    "Blocks more, but some sites may not fully work. A page already open changes once reloaded.",
                    "Blokuojama daugiau, bet kai kurios svetainės gali veikti ne iki galo. Jau atidarytas puslapis pasikeičia įkeltas iš naujo.",
                )
                Protection.CUSTOM -> tr("Choose what to block. A page already open changes once reloaded.", "Pasirink, ką blokuoti. Jau atidarytas puslapis pasikeičia įkeltas iš naujo.")
            },
            "etp tracking reklama sekėjai slapukai",
        ) { engine.protection = it }
        if (engine.protection == Protection.CUSTOM) blocked(engine)
        if (engine.protection != Protection.STANDARD) letThrough(engine)
        action(tr("Exceptions", "Išimtys"), tr("Manage…", "Tvarkyti…"), tr("Sites where you've turned off protection.", "Svetainės, kuriose apsaugą išjungei."), "manage exceptions sekimas") {
            SitePermissions.read(browser.pages.runtime)
            nav.open(tr("Exceptions", "Išimtys")) { exceptions(browser, nav) }
        }
        switch(
            tr("Ask sites not to sell my data", "Prašyti neparduoti mano duomenų"),
            engine.askNotToSell,
            tr("Sends sites a request not to sell or share your data.", "Svetainėms siunčiamas prašymas neparduoti duomenų ir jais nesidalyti."),
            "gpc global privacy control",
        ) { engine.askNotToSell = it }
    }
    card(tr("Security", "Saugumas")) {
        switch(
            tr("Block dangerous sites", "Blokuoti pavojingas svetaines"),
            engine.blockDangerous,
            tr("Those that pretend to be others or spread malware.", "Tas, kurios apsimeta kitomis ar platina kenkėjiškas programas."),
            "safe browsing apgaulingos sukčiavimas virusai",
        ) { engine.blockDangerous = it }
        switch(
            tr("Secure connections only (HTTPS)", "Tik saugus ryšys (HTTPS)"),
            engine.httpsOnly,
            tr(
                "You'll be asked before opening a site without it. When off, it's used wherever it's available.",
                "Prieš atidarant svetainę be jo, bus paklausta. Išjungus jis naudojamas visur, kur yra.",
            ),
            "https only šifravimas",
        ) { engine.httpsOnly = it }
    }
    card(tr("DNS over HTTPS", "DNS per HTTPS"), note = tr(
        "Site addresses are looked up encrypted: the network can't see what you're looking for, but the chosen provider can.",
        "Svetainių adresų klausiama užšifruotai, tad tinklas nemato, ko ieškai, bet mato pasirinktas tiekėjas.",
    )) {
        choice(
            tr("Protection", "Apsauga"),
            listOf(SecureDns.OFF to tr("Off", "Išjungta"), SecureDns.PREFERRED to tr("With fallback", "Su atsarga"), SecureDns.ALWAYS to tr("Strict", "Griežta")),
            engine.secureDns,
            when (engine.secureDns) {
                SecureDns.OFF -> tr("Addresses are looked up the way the phone is set up.", "Adresų klausiama taip, kaip nustatyta telefone.")
                SecureDns.PREFERRED -> tr("If the provider doesn't answer, addresses are looked up the way the phone is set up.", "Jei tiekėjas neatsako, klausiama taip, kaip nustatyta telefone.")
                SecureDns.ALWAYS -> tr("If the provider doesn't answer, sites don't open.", "Jei tiekėjas neatsako, svetainės neatsidaro.")
            },
            "doh trr",
        ) { engine.secureDns = it }
        val on = engine.secureDns != SecureDns.OFF
        choice(
            tr("Provider", "Tiekėjas"),
            listOf(DnsProvider.CLOUDFLARE to "Cloudflare", DnsProvider.NEXT_DNS to "NextDNS", DnsProvider.OWN to tr("Custom", "Savas")),
            engine.dnsProvider,
            words = "dns serveris",
            enabled = on,
        ) { engine.dnsProvider = it }
        if (engine.dnsProvider == DnsProvider.OWN) {
            action(tr("Provider address", "Tiekėjo adresas"), tr("Change…", "Keisti…"), engine.ownDns.ifEmpty { tr("Not set yet, so Cloudflare is used.", "Dar neįrašytas, todėl klausiama Cloudflare.") }, enabled = on) {
                nav.dialog = { close -> OwnDns(engine.ownDns, close) { engine.ownDns = it } }
            }
        }
    }
    card(tr("History", "Istorija")) {
        val search = browser.settings.search
        switch(
            tr("Remember visited pages", "Atsiminti aplankytus puslapius"),
            search.rememberHistory,
            tr(
                "They're suggested and completed as you type an address. They stay on the phone and aren't sent to the computer.",
                "Jie siūlomi ir užbaigiami rašant adresą. Lieka tik telefone, į kompiuterį nesiunčiami.",
            ),
            "history naršymo istorija",
        ) { search.rememberHistory = it }
        val count = browser.history.pages.size
        val pages = counted(count, "page", "pages", "puslapis", "puslapiai", "puslapių")
        val isLeft = browser.history.isLeft
        action(
            tr("Delete history", "Ištrinti istoriją"),
            tr("Delete…", "Ištrinti…"),
            if (isLeft) tr("Couldn't delete. Try again.", "Ištrinti nepavyko. Bandyk dar kartą.") else if (count == 0) tr("There are no visited pages on the phone.", "Telefone aplankytų puslapių nėra.") else tr("On the phone: $pages.", "Telefone: $pages."),
            "išvalyti history",
            enabled = count > 0 || isLeft,
        ) {
            nav.question =
                Question(tr("Delete history?", "Ištrinti istoriją?"), tr(
                    "Pages visited on the phone won't be suggested anymore. The computer's history, tabs and logins stay.",
                    "Telefone aplankyti puslapiai nebebus siūlomi. Kompiuterio istorija, skirtukai ir prisijungimai lieka.",
                ), tr("Delete", "Ištrinti")) { browser.history.clear() }
        }
    }
    card(tr("Site data", "Svetainių duomenys"), note = tr("Tabs, spaces, and Sync stay as they are.", "Skirtukai, erdvės ir Sync lieka, kaip buvo.")) {
        switch(
            tr("Delete when the browser closes", "Ištrinti uždarius naršyklę"),
            browser.settings.clearOnClose,
            tr(
                "Cookies and site data are deleted the next time you open the browser, before pages load: you'll have to sign in again each time.",
                "Slapukai ir svetainių duomenys ištrinami kitą kartą ją atidarant, prieš įkeliant puslapius: kaskart prisijungsi iš naujo.",
            ),
            "išvalyti išeinant slapukai cookies",
        ) { browser.settings.clearOnClose = it }

        fun clear(
            kind: SiteData.Kind,
            title: String,
            note: String,
            words: String,
            question: String,
            warning: String,
        ) {
            val clearing = SiteData.clearing(kind)
            action(title, tr("Delete…", "Ištrinti…"), clearing?.let(::clearingText) ?: note, words, enabled = clearing != SiteData.Clearing.Running) {
                nav.question = Question(question, warning, tr("Delete", "Ištrinti")) { SiteData.clear(browser.pages.runtime, kind) }
            }
        }
        clear(
            SiteData.Kind.COOKIES,
            tr("Delete cookies and site data", "Ištrinti slapukus ir svetainių duomenis"),
            tr("You'll be signed out of all sites.", "Atsijungsi nuo visų svetainių."),
            "išvalyti cookies prisijungimai atsijungti",
            tr("Delete cookies and site data?", "Ištrinti slapukus ir svetainių duomenis?"),
            tr(
                "You'll be signed out of all sites and what they saved on the phone will be gone. Permissions you granted, tabs, spaces, and Sync stay.",
                "Atsijungsi nuo visų svetainių ir dings tai, ką jos išsaugojo telefone. Joms duoti leidimai, skirtukai, erdvės ir Sync lieka.",
            ),
        )
        clear(
            SiteData.Kind.CACHE,
            tr("Clear cache", "Ištrinti talpyklą"),
            tr("Saved images and parts of pages. You stay signed in.", "Išsaugotus paveikslėlius ir puslapių dalis. Prisijungimai lieka."),
            "išvalyti cache vieta laikini failai",
            tr("Clear cache?", "Ištrinti talpyklą?"),
            tr(
                "Sites will open slower the next time, because everything is downloaded again. Tabs and logins stay.",
                "Svetainės kitą kartą atsidarys lėčiau, nes viską parsisiųs iš naujo. Skirtukai ir prisijungimai lieka.",
            ),
        )
    }
}

/** What makes up the custom protection. */
private fun CardRows.blocked(engine: EngineSettings) {
    choice(
        tr("Cookies", "Slapukai"),
        listOf(
            Cookies.TRACKERS_ISOLATE to tr("Trackers, isolate others", "Sekėjų, kitus atskirti"),
            Cookies.TRACKERS to tr("Trackers", "Sekėjų"),
            Cookies.UNVISITED to tr("Unvisited sites", "Nelankytų svetainių"),
            Cookies.OTHER_SITES to tr("All other sites", "Visų kitų svetainių"),
            Cookies.ALL to tr("All", "Visi"),
            Cookies.NONE to tr("Don't block", "Neblokuoti"),
        ),
        engine.blockCookies,
        when (engine.blockCookies) {
            Cookies.TRACKERS_ISOLATE -> tr("Other sites get separate cookies on each page.", "Kitos svetainės kiekviename puslapyje turi atskirus slapukus.")
            Cookies.TRACKERS -> tr("Only known trackers are blocked.", "Blokuojami tik žinomų sekėjų.")
            Cookies.UNVISITED, Cookies.OTHER_SITES -> tr("Some sites might not work.", "Kai kurios svetainės gali neveikti.")
            Cookies.ALL -> tr("Many sites won't work, and you won't be able to sign in.", "Daug svetainių neveiks, prisijungti nepavyks.")
            Cookies.NONE -> tr("Trackers can follow what you do across sites.", "Sekėjai gali stebėti, ką veiki skirtingose svetainėse.")
        },
        "cookies",
        part = true,
    ) { engine.blockCookies = it }
    switch(tr("Tracking content", "Sekimo turinys"), engine.blockTrackers, tr(
        "Ads, videos and other content with tracking code.",
        "Reklamos, vaizdo įrašai ir kita su sekimo kodu.",
    ), "trackers", part = true) { engine.blockTrackers = it }
    switch(tr("Crypto miners", "Kriptovaliutų kasėjai"), engine.blockMiners, words = "cryptominers", part = true) { engine.blockMiners = it }
    switch(tr("Known fingerprinters", "Žinomi įrenginio atpažintojai"), engine.blockKnownFingerprinters, words = "fingerprinters", part = true) { engine.blockKnownFingerprinters = it }
    switch(
        tr("Suspected fingerprinters", "Įtariami įrenginio atpažintojai"),
        engine.blockSuspectedFingerprinters,
        tr("Sites learn less about the phone.", "Svetainės mažiau sužino apie telefoną."),
        "fingerprinters",
        part = true,
    ) { engine.blockSuspectedFingerprinters = it }
}

/** What is let through all the same, so that sites work. */
private fun CardRows.letThrough(engine: EngineSettings) {
    switch(
        tr("Fix major site issues", "Taisyti dideles svetainių problemas"),
        engine.fixMajor,
        tr("Only what sites can't work without is let through. Recommended.", "Praleidžiama tik tai, be ko svetainės neveikia. Rekomenduojama."),
        "išimtys allow list",
        part = true,
    ) { engine.fixMajor = it }
    switch(
        tr("Fix minor issues too", "Taisyti ir smulkias"),
        engine.fixMinor && engine.fixMajor,
        tr("What sites look or work a bit worse without is let through too.", "Praleidžiama ir tai, be ko svetainės atrodo ar veikia kiek prasčiau."),
        "išimtys allow list problemos",
        enabled = engine.fixMajor,
        part = true,
    ) { engine.fixMinor = it }
}

/** Sites without the protection, each with a way to have it again. */
private fun Cards.exceptions(
    browser: Browser,
    nav: SettingsNav,
) {
    val sites = SitePermissions.unprotected
    if (sites.isNullOrEmpty()) {
        return card { nothing(if (sites == null) tr("Loading…", "Skaitoma…") else tr("No exceptions", "Išimčių nėra"), tr(
            "If a site doesn't work as it should, tap the lock next to its address and turn off tracking protection just for it.",
            "Jei svetainė neveikia, kaip turėtų, paspausk spyną prie jos adreso ir išjunk apsaugą nuo sekimo tik jai.",
        )) }
    }
    card(tr("Sites without tracking protection", "Svetainės be apsaugos nuo sekimo")) {
        sites.forEach { one ->
            val container = one.container?.let { browser.state.container(it).name }
            row(one.site, container) {
                Line(one.site, container) {
                    IconButton(Icons.Close, tr(
                        "Protect again: ${listOfNotNull(one.site, container).joinToString(", ")}",
                        "Vėl saugoti: ${listOfNotNull(one.site, container).joinToString(", ")}",
                    ), iconSize = 18.dp, tint = LocalSettingsColors.current.muted) {
                        SitePermissions.protectAgain(browser.pages.runtime, listOf(one))
                    }
                }
            }
        }
    }
    card(note = tr("The open page changes once reloaded.", "Atidarytas puslapis pasikeičia įkeltas iš naujo.")) {
        button(tr("Protect again on all…", "Vėl saugoti visose…")) {
            nav.question = Question(tr("Protect again on all sites?", "Vėl saugoti visose svetainėse?"), tr(
                "Tracking protection will be turned on for all sites on the list.",
                "Apsauga nuo sekimo bus įjungta visose sąrašo svetainėse.",
            ), tr("Protect", "Saugoti")) { SitePermissions.protectAgain(browser.pages.runtime, sites) }
        }
    }
}

private fun clearingText(clearing: SiteData.Clearing): String =
    when (clearing) {
        SiteData.Clearing.Running -> tr("Deleting…", "Trinama…")
        is SiteData.Clearing.Done -> tr(
            "Deleted: ${timeText(clearing.at, System.currentTimeMillis(), ZoneId.systemDefault())}.",
            "Ištrinta ${timeText(clearing.at, System.currentTimeMillis(), ZoneId.systemDefault())}.",
        )
        SiteData.Clearing.Failed -> tr("Couldn't delete. Try again.", "Ištrinti nepavyko. Bandyk dar kartą.")
    }

@Composable
private fun OwnDns(
    address: String,
    onClose: () -> Unit,
    onSave: (String) -> Unit,
) {
    val typed = rememberTextFieldState(address)
    // What was refused; typing goes on from there.
    var refused by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    val save = {
        val text = typed.text.toString()
        val read = if (text.isBlank()) "" else DnsServers.read(text)
        if (read == null) {
            refused = text
        } else {
            onSave(read)
            onClose()
        }
    }
    SettingsDialog(
        tr("Provider address", "Tiekėjo adresas"),
        onClose,
        {
            SettingsButton(tr("Cancel", "Atšaukti"), onClick = onClose)
            SettingsButton(tr("Save", "Išsaugoti"), primary = true, onClick = save)
        },
    ) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        SettingsField(
            typed,
            tr("DNS over HTTPS address", "DNS over HTTPS adresas"),
            Modifier.focusRequester(focus),
            "https://…/dns-query",
            tr("You'll find it on your DNS provider's page.", "Jį rasi savo DNS paslaugos puslapyje."),
            if (refused == typed.text.toString()) tr("That's not an https:// address.", "Tai ne https:// adresas.") else null,
            KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            save,
        )
    }
}
