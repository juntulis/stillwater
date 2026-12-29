package dev.zenmobile.browser.ui.settings

import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.container
import dev.zenmobile.browser.pages.SitePermissions
import dev.zenmobile.browser.pages.Want
import dev.zenmobile.browser.settings.EngineSettings.Autoplay
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.IconButton
import dev.zenmobile.browser.ui.Icons

internal fun Cards.permissions(
    browser: Browser,
    nav: SettingsNav,
) {
    val engine = browser.settings.engine
    card(tr("Permissions", "Leidimai"), tr("What sites can ask for.", "Ko svetainės gali prašyti.")) {
        fun asking(
            title: String,
            on: Boolean,
            words: String,
            onChange: (Boolean) -> Unit,
        ) = switch(title, on, if (on) tr(
            "Sites can ask, and you decide whether to allow it.",
            "Svetainės gali prašyti, o ar leisti, nusprendi tu.",
        ) else tr("Sites can't even ask.", "Svetainės negali net prašyti."), words, onChange = onChange)
        asking(tr("Location", "Vieta"), engine.askLocation, "leidimas location gps geo") { engine.askLocation = it }
        asking(tr("Camera", "Kamera"), engine.askCamera, "leidimas camera vaizdas") { engine.askCamera = it }
        asking(tr("Microphone", "Mikrofonas"), engine.askMicrophone, "leidimas microphone garsas") { engine.askMicrophone = it }
        action(tr("Site permissions", "Svetainių leidimai"), tr("Manage…", "Tvarkyti…"), tr("What you've already allowed or blocked.", "Ką jau leidai ar uždraudei."), "vieta tinklas permissions") {
            SitePermissions.read(browser.pages.runtime)
            nav.open(tr("Site permissions", "Svetainių leidimai")) { sitePermissions(browser, nav) }
        }
    }
    card(tr("Autoplay", "Automatinis grojimas")) {
        choice(
            tr("Autoplay", "Automatinis grojimas"),
            listOf(Autoplay.ALL to tr("Allow all", "Leisti viską"), Autoplay.SILENT to tr("Block audio", "Blokuoti garsą"), Autoplay.NONE to tr("Block all", "Blokuoti viską")),
            engine.autoplay,
            tr("Whether video and audio can start playing on their own.", "Ar vaizdo ir garso įrašai gali pradėti groti patys."),
            "autoplay video muzika medija",
        ) { engine.autoplay = it }
    }
}

/** Kept answers, each with a way to take it back. */
private fun Cards.sitePermissions(
    browser: Browser,
    nav: SettingsNav,
) {
    val all = SitePermissions.all
    if (all.isNullOrEmpty()) {
        return card { nothing(if (all == null) tr("Loading…", "Skaitoma…") else tr("Nothing here yet", "Kol kas nieko nėra"), tr(
            "Here you'll see which sites you've allowed or blocked from knowing your location or connecting to the local network.",
            "Čia matysi, kam leidai ar uždraudei sužinoti tavo vietą arba jungtis prie vietinio tinklo.",
        )) }
    }
    all.groupBy { it.site to it.container }.forEach { (where, given) ->
        val site = listOfNotNull(where.first, where.second?.let { browser.state.container(it).name }).joinToString(" · ")
        card(site) {
            given.forEach { one ->
                val title =
                    when (one.want) {
                        Want.LOCATION -> tr("Location", "Vieta")
                        Want.PHONE -> tr("Apps on this phone", "Šio telefono programos")
                        Want.NETWORK -> tr("Local network", "Vietinis tinklas")
                        Want.COOKIES, Want.CAMERA, Want.MICROPHONE, Want.CAMERA_AND_MICROPHONE -> return@forEach
                    }
                val note = if (one.allowed) tr("Allowed", "Leista") else tr("Blocked", "Uždrausta")
                row(title, note) {
                    Line(title, note) { IconButton(Icons.Close, tr("Forget: $site, $title", "Pamiršti: $site, $title"), iconSize = 18.dp, tint = LocalSettingsColors.current.muted) { SitePermissions.forget(browser.pages.runtime, listOf(one)) } }
                }
            }
        }
    }
    card(note = tr("The site can ask again after you forget it.", "Pamiršus svetainė galės prašyti iš naujo.")) {
        button(tr("Forget all…", "Pamiršti visus…")) {
            nav.question = Question(tr("Forget all site permissions?", "Pamiršti visus svetainių leidimus?"), tr(
                "Both what you've allowed and what you've blocked. Sites will ask again when needed.",
                "Ir tai, ką leidai, ir tai, ką uždraudei. Prireikus svetainės paklaus iš naujo.",
            ), tr("Forget", "Pamiršti")) { SitePermissions.forget(browser.pages.runtime, all) }
        }
    }
}
