package dev.zenmobile.browser.ui.settings

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.pages.Translations
import dev.zenmobile.browser.pages.Translations.Rule
import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.IconButton
import dev.zenmobile.browser.ui.Icons
import dev.zenmobile.browser.ui.languageName
import dev.zenmobile.browser.ui.namedLanguages

private const val WORDS = "vertimas versti translate translation kalbos"

internal fun Cards.translation(
    engine: EngineSettings,
    nav: SettingsNav,
) = card(tr("Translation", "Vertimas"), note = tr("Pages are translated on the phone itself: their text isn't sent anywhere.", "Puslapiai verčiami pačiame telefone, jų tekstas niekur nesiunčiamas.")) {
    switch(tr("Translate pages", "Versti puslapius"), engine.translate, tr(
        "A button appears next to the address when a page is in another language.",
        "Mygtukas prie adreso pasirodo, kai puslapis parašytas kita kalba.",
    ), WORDS) { engine.translate = it }
    switch(tr(
        "Offer to translate pages in other languages",
        "Siūlyti versti puslapius kitomis kalbomis",
    ), engine.offerTranslation, words = WORDS, enabled = engine.translate) { engine.offerTranslation = it }
    action(tr("When to translate", "Kada versti"), tr("Manage…", "Tvarkyti…"), tr(
        "Languages to always or never translate from, and sites to never translate.",
        "Kalbos, iš kurių versti visada ar niekada, ir svetainės, kurių neversti.",
    ), WORDS) {
        Translations.read()
        Translations.readSites()
        nav.open(tr("When to translate", "Kada versti")) { translationRules(nav) }
    }
    action(tr("Offline languages", "Kalbos be interneto"), tr("Manage…", "Tvarkyti…"), tr("Language files stored on your phone.", "Kalbų failai, kuriuos turi telefonas."), "$WORDS offline atsisiųsti modeliai") {
        Translations.readModels()
        nav.open(tr("Offline languages", "Kalbos be interneto")) { translationModels(nav) }
    }
}

private fun Cards.translationRules(nav: SettingsNav) {
    rules(nav, tr("Always translate from", "Visada versti iš"), Rule.ALWAYS)
    rules(nav, tr("Never translate from", "Niekada neversti iš"), Rule.NEVER)
    card(tr("Never translate sites", "Niekada neversti svetainių"), note = tr(
        "Add a site on its page: the translate button next to the address, then the gear.",
        "Svetainę pridėsi jos puslapyje: vertimo mygtukas prie adreso, tada krumpliaratis.",
    )) {
        val sites = Translations.sites
        if (sites.isNullOrEmpty()) nothing(if (sites == null) tr("Loading…", "Skaitoma…") else tr("None yet", "Kol kas nė vienos"))
        sites.orEmpty().forEach { site -> removable(site.name, tr("Translate again: ${site.name}", "Vėl versti: ${site.name}")) { Translations.forget(site) } }
    }
}

private fun Cards.rules(
    nav: SettingsNav,
    title: String,
    rule: Rule,
) = card(title) {
    val all = Translations.languages?.from
    val chosen = Translations.rules.filterValues { it == rule }.keys
    if (chosen.isEmpty()) nothing(tr("None yet", "Kol kas nė vienos"))
    namedLanguages(chosen.toList()).forEach { (tag, name) -> removable(name, tr("Remove: $name", "Pašalinti: $name")) { Translations.setRule(tag, Rule.OFFER) } }
    when {
        all != null -> button(tr("Add a language…", "Pridėti kalbą…")) { nav.addLanguage({ all - chosen }) { Translations.setRule(it, rule) } }
        Translations.failed -> action(tr("Couldn't load the language list", "Nepavyko gauti kalbų sąrašo"), tr("Try again", "Bandyti dar kartą"), onClick = Translations::read)
        else -> button(tr("Add a language…", "Pridėti kalbą…"), enabled = false) {}
    }
}

private fun CardRows.removable(
    title: String,
    description: String,
    onRemove: () -> Unit,
) = row(title) { Line(title, null) { SmallButton(Icons.Close, description, onClick = onRemove) } }

@Composable
private fun SmallButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = IconButton(icon, description, enabled, iconSize = 18.dp, tint = LocalSettingsColors.current.muted, onClick = onClick)

private fun Cards.translationModels(nav: SettingsNav) {
    val models = Translations.models
    if (models == null) {
        return card {
            if (Translations.modelsFailed) action(tr("Couldn't load the language list", "Nepavyko gauti kalbų sąrašo"), tr("Try again", "Bandyti dar kartą"), onClick = Translations::readModels) else nothing(tr("Loading…", "Skaitoma…"))
        }
    }
    val named = namedLanguages(models.map { it.language }).map { (tag, name) -> name to models.first { it.language == tag } }
    val (here, others) = named.partition { it.second.isHere }

    fun CardRows.model(
        name: String,
        model: Translations.Model,
    ) = row(name) {
        val busy = model.language in Translations.busy
        val size = Formatter.formatShortFileSize(LocalContext.current, model.bytes)
        val note =
            when {
                busy -> if (model.isHere) tr("Deleting…", "Trinama…") else tr("Downloading…", "Atsisiunčiama…")
                model.language in Translations.stuck -> if (model.isHere) tr("Couldn't delete.", "Ištrinti nepavyko.") else tr("Couldn't download. Is there internet?", "Atsisiųsti nepavyko. Ar yra internetas?")
                else -> size
            }
        Line(name, note) {
            if (model.isHere) {
                SmallButton(Icons.Trash, tr("Delete: $name", "Ištrinti: $name"), !busy) { Translations.delete(model.language) }
            } else {
                SmallButton(Icons.Download, tr("Download: $name", "Atsisiųsti: $name"), !busy) { Translations.download(model.language) }
            }
        }
    }
    card(tr("On the phone", "Telefone"), note = tr("Pages can be translated from and to these languages without internet too.", "Iš šių kalbų ir į jas verčiama ir be interneto.")) {
        if (here.isEmpty()) nothing(tr("None yet", "Kol kas nė vienos"), tr(
            "Translating a page downloads only the files for that one direction. Here you download all the files of a language.",
            "Verčiant puslapį atsisiunčia tik tos vienos krypties failai. Visus kalbos failus atsisiųsi čia.",
        ))
        here.forEach { (name, model) -> model(name, model) }
        button(tr("Delete all…", "Ištrinti visus…"), "kalbų failus", enabled = Translations.busy.isEmpty()) {
            nav.question = Question(tr("Delete all language files?", "Ištrinti visus kalbų failus?"), tr(
                "Including ones downloaded while translating pages. They'll be downloaded again if needed.",
                "Ir tuos, kurie atsisiuntė verčiant puslapius. Prireikus jie bus atsisiųsti iš naujo.",
            ), tr("Delete", "Ištrinti"), Translations::deleteAll)
        }
    }
    card(tr("Available to download", "Galima atsisiųsti")) { others.forEach { (name, model) -> model(name, model) } }
}
