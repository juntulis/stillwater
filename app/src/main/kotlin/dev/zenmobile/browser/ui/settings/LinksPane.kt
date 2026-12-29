package dev.zenmobile.browser.ui.settings

import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Routing
import dev.zenmobile.browser.tr

internal fun Cards.links(
    browser: Browser,
    nav: SettingsNav,
) {
    val settings = browser.settings
    val routing = settings.routing
    card("Little Zen", tr(
        "A smaller, simpler window for links from other apps and ones you don't want among your tabs.",
        "Mažesnis, paprastesnis langas nuorodoms iš kitų programų ir toms, kurių nenori tarp savo skirtukų.",
    )) {
        switch(tr("Links from other apps open in Little Zen", "Nuorodos iš kitų programų atsidaro Little Zen"), routing.external == Routing.LITTLE, words = "išorinės external") {
            settings.routing = routing.copy(external = if (it) Routing.LITTLE else Routing.RECENT)
        }
    }
    card("Glance", tr("Shows a link over the current page. Handy when you just want a quick look.", "Parodo nuorodą virš dabartinio puslapio. Patogu, kai nori tik žvilgtelėti.")) {
        switch(
            tr("Offer in the link menu", "Siūlyti nuorodos meniu"),
            settings.glanceInMenu,
            tr("Long-press a link and choose “Peek (Glance)”.", "Palaikyk nuorodą ir pasirink „Peržiūrėti (Glance)“."),
            "peržiūra ilgas paspaudimas",
        ) { settings.glanceInMenu = it }
        switch(
            tr("Open links to other sites", "Atidaryti nuorodas į kitas svetaines"),
            settings.glanceOtherSites,
            tr("Only for Essentials and pinned tabs. When off, such links open in a new tab.", "Galioja tik Essentials ir prisegtiems skirtukams. Išjungus tokios nuorodos atsidaro naujame skirtuke."),
            "peržiūra",
        ) { settings.glanceOtherSites = it }
    }
    card("Space Routing", tr("Choose which space links open in.", "Pasirink, kurioje erdvėje atsidaro nuorodos.")) {
        val count = routing.routes.size
        action(tr("Space by address", "Erdvė pagal adresą"), tr("Rules…", "Taisyklės…"), if (count == 0) tr("No rules yet", "Taisyklių dar nėra") else tr("Rules: $count", "Taisyklių: $count"), "erdvių nukreipimas maršrutai") {
            nav.open("Space Routing") { routing(browser, nav) }
        }
    }
    card(tr("Links from other apps", "Nuorodos iš kitų programų")) {
        switch(
            tr("Open next to the active tab", "Atidaryti šalia aktyvaus skirtuko"),
            settings.outsideAfterActive,
            tr("When off, a new tab appears at the top of the list.", "Išjungus naujas skirtukas atsiranda sąrašo viršuje."),
            "išorinės external naujas skirtukas",
        ) { settings.outsideAfterActive = it }
    }
}
