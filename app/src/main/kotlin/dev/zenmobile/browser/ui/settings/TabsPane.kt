package dev.zenmobile.browser.ui.settings

import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.keepEssentialsSeparate
import dev.zenmobile.browser.tr

internal fun Cards.tabs(browser: Browser) {
    val settings = browser.settings
    card(tr("Behavior", "Elgsena")) {
        switch(tr("Show a new tab right away", "Iškart rodyti naują skirtuką"), settings.showNewTabs, tr("When a link opens in a new tab.", "Kai nuoroda atidaroma naujame skirtuke."), "fone pereiti") { settings.showNewTabs = it }
        switch(
            tr("Return to the last used tab after closing", "Uždarius grįžti į paskutinį naudotą"),
            settings.lastUsedAfterClosing,
            tr("When off, the neighboring tab is shown.", "Išjungus rodomas gretimas skirtukas."),
            "uždaryti skirtuką",
        ) { settings.lastUsedAfterClosing = it }
        switch(
            tr("Close a tab with the Back button", "Mygtuku „Atgal“ uždaryti skirtuką"),
            settings.closeOnBack,
            tr("When it was opened by another page or app and there's nowhere to go back to.", "Kai jį atidarė kitas puslapis ar kita programa ir atgal eiti nebėra kur."),
            "grįžti istorija",
        ) { settings.closeOnBack = it }
        switch(tr("Ask before closing multiple tabs", "Klausti prieš uždarant kelis skirtukus"), settings.askBeforeClosing, words = "patvirtinti įspėti išvalyti") { settings.askBeforeClosing = it }
    }
    card(tr("Pinned tabs", "Prisegti skirtukai")) {
        switch(
            tr("Return to the pinned address at startup", "Paleidus grąžinti į prisegtą adresą"),
            settings.pinnedStartAtHome,
            tr(
                "The next time you open the browser, pinned tabs and Essentials will be where you pinned them.",
                "Kitą kartą atidarius naršyklę prisegti skirtukai ir Essentials bus ten, kur prisegti.",
            ),
            "atkurti paleidimas",
        ) { settings.pinnedStartAtHome = it }
        switch(
            tr("Separate Essentials for each container", "Atskiri Essentials kiekvienam konteineriui"),
            browser.state.separateEssentials,
            tr("A space shows only the Essentials of its container. When off, every space shows all of them.", "Erdvė rodo tik savo konteinerio Essentials. Išjungus visos erdvės rodo visus."),
            "būtiniausi",
        ) { on -> browser.update { keepEssentialsSeparate(on) } }
    }
    card(tr("Spaces", "Erdvės")) {
        switch(
            tr("Open a container tab in its space", "Konteinerio skirtuką atidaryti jo erdvėje"),
            settings.containersInOwnSpace,
            tr(
                "When only one space has that container, the browser switches to it. Doesn't apply to links from other apps.",
                "Kai tą konteinerį turi viena erdvė, naršyklė į ją pereina. Nuorodoms iš kitų programų negalioja.",
            ),
            "workspace container",
        ) { settings.containersInOwnSpace = it }
        switch(
            tr("Hide the mark of the space's container", "Slėpti erdvės konteinerio ženklą"),
            settings.hideSpaceContainer,
            tr("The mark stays only on tabs whose container differs from the space's.", "Ženklas lieka tik skirtukams, kurių konteineris kitas nei erdvės."),
            "workspace container indikatorius spalva",
        ) { settings.hideSpaceContainer = it }
    }
}
