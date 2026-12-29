package dev.zenmobile.browser.ui

import dev.zenmobile.browser.pages.Extension
import dev.zenmobile.browser.pages.Wants
import dev.zenmobile.browser.tr

private const val MOST_SITES = 4

/** What an extension may do, the most telling first. What Firefox doesn't tell about either is left out. */
internal fun texts(wants: Wants): List<String> = (siteTexts(wants.origins) + wants.permissions.mapNotNull(::permissionText)).distinct()

/** The same when the user is asked about nothing else: then what there is no text for is told by its name. */
internal fun askedTexts(wants: Wants): List<String> = texts(wants).ifEmpty { wants.permissions.map { tr("Use “$it”", "Naudoti „$it“") } }

internal fun permissionText(name: String): String? =
    when (name) {
        "bookmarks" -> tr("Read and change bookmarks", "Skaityti ir keisti žymes")
        "browserSettings" -> tr("Read and change browser settings", "Skaityti ir keisti naršyklės nustatymus")
        "browsingData" -> tr("Delete recent browsing history, cookies, and related data", "Ištrinti naujausią naršymo istoriją, slapukus ir susijusius duomenis")
        "clipboardRead" -> tr("Get data from the clipboard", "Gauti duomenis iš iškarpinės")
        "clipboardWrite" -> tr("Write data to the clipboard", "Įrašyti duomenis į iškarpinę")
        "declarativeNetRequest" -> tr("Block content on any page", "Blokuoti turinį bet kuriame puslapyje")
        "declarativeNetRequestFeedback" -> tr("Read browsing history", "Skaityti naršymo istoriją")
        "devtools" -> tr("Extend developer tools and access your data in open tabs", "Papildyti kūrėjo įrankius ir taip pasiekti tavo duomenis atviruose skirtukuose")
        "downloads" -> tr("Download files and read and modify download history", "Atsisiųsti failus, skaityti ir keisti atsisiuntimų istoriją")
        "downloads.open" -> tr("Open downloaded files", "Atidaryti atsisiųstus failus")
        "find" -> tr("Read the text of all open tabs", "Skaityti visų atvirų skirtukų tekstą")
        "geolocation" -> tr("Find your location", "Sužinoti tavo vietą")
        "history", "topSites" -> tr("Access browsing history", "Pasiekti naršymo istoriją")
        "management" -> tr("Monitor extension usage and manage themes", "Stebėti, kaip naudojami plėtiniai, ir tvarkyti temas")
        "nativeMessaging" -> tr("Exchange messages with other programs", "Keistis žinutėmis su kitomis programomis")
        "notifications" -> tr("Show notifications", "Rodyti pranešimus")
        "pkcs11" -> tr("Provide cryptographic token services", "Teikti kriptografinio tapatybės patvirtinimo paslaugas")
        "privacy" -> tr("Read and change privacy settings", "Skaityti ir keisti privatumo nustatymus")
        "proxy" -> tr("Manage the browser's proxy settings", "Valdyti naršyklės įgaliotojo serverio nustatymus")
        "sessions" -> tr("Access recently closed tabs", "Pasiekti neseniai uždarytus skirtukus")
        "tabs" -> tr("Access browser tabs", "Pasiekti naršyklės skirtukus")
        "tabHide" -> tr("Hide and show tabs", "Slėpti ir rodyti skirtukus")
        "trialML" -> tr("Download and run AI models on your phone", "Atsisiųsti ir paleisti telefone DI modelius")
        "userScripts" -> tr("Allow unverified third-party scripts to access your data", "Leisti nepatikrintiems trečiųjų šalių scenarijams pasiekti tavo duomenis")
        "webNavigation" -> tr("See what the browser is doing as you move from page to page", "Matyti, ką naršyklė veikia einant iš puslapio į puslapį")
        else -> null
    }

private val EVERYWHERE: String
    get() = tr("Access your data for all sites", "Pasiekti tavo duomenis visose svetainėse")

/** The host in what stands for many addresses, with a star in place of any part. */
private val pattern = Regex("^[a-z*]+://([^/]*)/|^about:")

/** The sites it can see and change, at [most] so many of them by name. */
internal fun siteTexts(
    origins: List<String>,
    most: Int = MOST_SITES,
): List<String> {
    val all = origins.mapNotNull(::siteText).distinct()
    if (EVERYWHERE in all) return listOf(EVERYWHERE)
    // Telling that there is one more takes as much room as telling which.
    return if (all.size <= most + 1) all else all.take(most) + tr(
        "Access your data for other sites too (${all.size - most} more)",
        "Pasiekti tavo duomenis ir kitose svetainėse (dar ${all.size - most})",
    )
}

/** Null for what isn't a site, as Firefox does it too. */
internal fun siteText(origin: String): String? {
    if (origin == "<all_urls>") return EVERYWHERE
    val found = pattern.find(origin) ?: return null
    val host = found.groupValues[1]
    return when {
        host.isEmpty() || host == "*" -> EVERYWHERE
        host.startsWith("*.") -> tr("Access your data for sites in the ${host.drop(2)} domain", "Pasiekti tavo duomenis svetainėse, priklausančiose ${host.drop(2)}")
        else -> tr("Access your data for $host", "Pasiekti tavo duomenis svetainėje $host")
    }
}

/** Data that whoever made the extension gets. */
internal fun dataText(name: String): String? =
    when (name) {
        "authenticationInfo" -> tr("Authentication info", "Prisijungimo informacija")
        "bookmarksInfo" -> tr("Bookmarks", "Žymės")
        "browsingActivity" -> tr("Browsing activity", "Naršymo veikla")
        "financialAndPaymentInfo" -> tr("Financial and payment info", "Finansų ir mokėjimų informacija")
        "healthInfo" -> tr("Health info", "Sveikatos informacija")
        "locationInfo" -> tr("Location", "Vieta")
        "personalCommunications" -> tr("Personal communications", "Asmeninis susirašinėjimas")
        "personallyIdentifyingInfo" -> tr("Personally identifying info", "Asmens tapatybės informacija")
        "searchTerms" -> tr("Search terms", "Paieškos žodžiai")
        "technicalAndInteraction" -> tr("Technical and interaction data", "Techniniai ir naudojimo duomenys")
        "websiteActivity" -> tr("Activity on sites", "Veikla svetainėse")
        "websiteContent" -> tr("Site content", "Svetainių turinys")
        else -> null
    }

/** Why it can't be turned on, or why it had better not be. */
internal fun lockText(extension: Extension): String? =
    when (extension.lock) {
        Extension.Lock.BLOCKED -> tr("Mozilla blocked it for violating its policies", "Mozilla jį užblokavo, nes jis pažeidžia jos taisykles")
        Extension.Lock.UNSIGNED -> tr("Mozilla hasn't verified it, so it's off", "Mozilla jo nepatikrino, todėl jis išjungtas")
        Extension.Lock.UNFIT -> tr("It doesn't work in this version of the browser", "Šioje naršyklės versijoje jis neveikia")
        Extension.Lock.APP -> tr("The browser disabled it", "Jį išjungė naršyklė")
        null -> if (extension.isRisky) tr("Mozilla recommends not using it", "Mozilla pataria jo nenaudoti") else null
    }
