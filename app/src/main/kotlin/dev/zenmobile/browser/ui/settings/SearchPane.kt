package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.search.EngineProblem
import dev.zenmobile.browser.search.SearchEngine
import dev.zenmobile.browser.settings.SearchSettings
import dev.zenmobile.browser.tr
import java.util.UUID

internal fun Cards.search(
    browser: Browser,
    nav: SettingsNav,
) {
    val search = browser.settings.search
    val engines = search.engines
    card(tr("Default search", "Numatytoji paieška")) {
        choice(tr("Search engine", "Paieškos sistema"), engines.shown.map { it.id to it.name }, engines.default.id, tr(
            "Used when you type words in the address bar.",
            "Ja ieškoma, kai adreso lauke įvedi žodžius.",
        ), "numatytoji ieškoti") {
            search.engines = search.engines.withDefault(it)
        }
    }
    card(tr("Address bar suggestions", "Adreso lauko pasiūlymai")) {
        switch(
            tr("Search suggestions", "Paieškos pasiūlymai"),
            search.suggestions,
            when {
                engines.default.suggestions == null -> tr(
                    "“${engines.default.name}” doesn't give suggestions: you'll only get them when searching with another engine by its keyword.",
                    "„${engines.default.name}“ pasiūlymų neteikia: jų bus tik ieškant kita sistema pagal jos raktažodį.",
                )
                search.suggestions -> tr(
                    "What you type is sent right away to the engine you search with. Addresses aren't sent.",
                    "Ką rašai, iškart siunčiama sistemai, kuria ieškai. Adresai nesiunčiami.",
                )
                else -> tr(
                    "When on, what you type would be sent right away to the engine you search with. Addresses wouldn't be sent.",
                    "Įjungus tai, ką rašai, iškart būtų siunčiama sistemai, kuria ieškai. Adresai nebūtų siunčiami.",
                )
            },
            "siūlyti privatumas",
        ) { search.suggestions = it }
        switch(tr("Open tabs", "Atidaryti skirtukai"), search.suggestTabs, tr(
            "Switching to a tab already open is suggested as you type.",
            "Rašant siūloma pereiti į jau atidarytą skirtuką.",
        ), "siūlyti tabai") { search.suggestTabs = it }
        val fromComputer = tr("Comes from the computer: turn it on in General → Sync settings.", "Ateina iš kompiuterio: įjunk Bendrieji → Sync.")
        val bookmarks = browser.sync.bookmarks.wanted
        switch(tr("Bookmarks", "Žymės"), search.suggestBookmarks && bookmarks, if (bookmarks) tr("Pages bookmarked on the computer.", "Kompiuteryje pažymėti puslapiai.") else fromComputer, "siūlyti bookmarks", bookmarks) { search.suggestBookmarks = it }
        switch(
            tr("History", "Istorija"),
            search.suggestHistory,
            tr(
                "Pages visited ${if (browser.sync.history.wanted) "on the phone and the computer" else "on the phone"}. The address of a site you often visit is completed as you type.",
                "${if (browser.sync.history.wanted) "Telefone ir kompiuteryje" else "Telefone"} aplankyti puslapiai. Dažnos svetainės adresas užbaigiamas rašant.",
            ),
            "siūlyti history autocomplete automatinis užbaigimas",
        ) { search.suggestHistory = it }
    }
    card(tr("Search engines", "Paieškos sistemos"), tr(
        "Type a keyword and words in the address bar, for example “@google weather in Vilnius”. An engine that is off isn't suggested anywhere, and its keywords don't work.",
        "Adreso lauke parašyk raktažodį ir žodžius, pavyzdžiui, „@google orai Vilniuje“. Išjungta sistema niekur nesiūloma, o jos raktažodžiai neveikia.",
    )) {
        engines.all.forEach { engine ->
            row(engine.name, words = "raktažodis sistema ${engine.keywords.joinToString(" ")}") { EngineLine(search, engine, engine.id == engines.default.id, nav) }
        }
        button(tr("Restore defaults", "Atkurti numatytąsias"), "grąžinti", engines.all.any { !it.own && it.hidden }) { search.engines = search.engines.restored() }
        button(tr("Add…", "Pridėti…"), "nauja sava paieškos sistema raktažodis") { nav.dialog = { close -> EngineDialog(search, null, close) } }
    }
}

@Composable
private fun EngineLine(
    search: SearchSettings,
    engine: SearchEngine,
    default: Boolean,
    nav: SettingsNav,
) {
    val note = listOfNotNull(tr("Default", "Numatytoji").takeIf { default }) + engine.keywords
    Line(
        engine.name,
        note.joinToString(" · ").ifEmpty { tr("No keyword", "Be raktažodžio") },
        Modifier.clickable(role = Role.Button, onClickLabel = tr("Change", "Keisti")) { nav.dialog = { close -> EngineDialog(search, engine, close) } },
    ) {
        Box(
            Modifier
                // The touch area is wider than the switch, which stays in line with those of other rows.
                .offset(x = 4.dp)
                .minimumInteractiveComponentSize()
                .toggleable(!engine.hidden, !default, Role.Switch) { search.engines = search.engines.with(engine.copy(hidden = !it)) }
                .semantics { contentDescription = tr("Show “${engine.name}”", "Rodyti „${engine.name}“") }
                .alpha(if (default) DISABLED else 1f),
        ) { Toggle(!engine.hidden) }
    }
}

/** Adds an engine or changes an [old] one. One that came with the browser can only get a keyword. */
@Composable
private fun EngineDialog(
    search: SearchSettings,
    old: SearchEngine?,
    onClose: () -> Unit,
) {
    val id = remember { old?.id ?: UUID.randomUUID().toString() }
    val own = old == null || old.own
    val name = rememberTextFieldState(old?.name.orEmpty())
    val address = rememberTextFieldState(old?.address.orEmpty())
    val keyword = rememberTextFieldState(old?.keyword.orEmpty())
    // Nothing is wrong before the user says it's done.
    var tried by remember { mutableStateOf(false) }
    val made = (old ?: SearchEngine(id, "", "")).copy(name = name.text.toString(), address = address.text.toString(), keyword = keyword.text.toString()).tidy()
    val problems = if (tried) search.engines.problems(made) else emptySet()

    fun done() {
        if (search.engines.problems(made).isNotEmpty()) {
            tried = true
            return
        }
        search.engines = search.engines.with(made)
        onClose()
    }
    SettingsDialog(
        if (old == null) tr("New search engine", "Nauja paieškos sistema") else if (own) tr("Search engine", "Paieškos sistema") else old.name,
        onClose,
        {
            if (old != null && own) {
                SettingsButton(tr("Remove", "Pašalinti")) {
                    onClose()
                    search.engines = search.engines.without(id)
                }
            }
            SettingsButton(tr("Cancel", "Atšaukti"), onClick = onClose)
            SettingsButton(if (old == null) tr("Add", "Pridėti") else tr("Save", "Išsaugoti"), primary = true, onClick = ::done)
        },
    ) {
        if (own) {
            EngineField(name, tr("Name", "Pavadinimas"), null, problems.text(EngineProblem.NO_NAME, EngineProblem.SAME_NAME))
            EngineField(
                address,
                tr("Search address", "Paieškos adresas"),
                tr("Write ${SearchEngine.PLACE} where the search words go", "Kur turi būti ieškomi žodžiai, rašyk ${SearchEngine.PLACE}"),
                problems.text(EngineProblem.NO_PLACE, EngineProblem.NOT_ON_WEB),
                KeyboardType.Uri,
            )
        } else {
            Note(tr("Built-in keywords: ${old.given.joinToString(", ")}", "Įtaisyti raktažodžiai: ${old.given.joinToString(", ")}"))
        }
        EngineField(
            keyword,
            if (own) tr("Keyword", "Raktažodis") else tr("Your own keyword", "Savas raktažodis"),
            tr("Optional. For example, “v”: then “v cats” searches for cats here.", "Nebūtinas. Pavyzdžiui, „v“: tada „v katės“ ieškos kačių čia."),
            problems.text(EngineProblem.SPACE_IN_KEYWORD, EngineProblem.SAME_KEYWORD),
            onDone = ::done,
        )
    }
}

@Composable
private fun EngineField(
    typed: TextFieldState,
    label: String,
    hint: String?,
    problem: String?,
    keyboard: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null,
) = SettingsField(typed, label, hint = hint, problem = problem, keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard), onDone = onDone)

/** What to say about the first of [those] that is among these. */
private fun Set<EngineProblem>.text(vararg those: EngineProblem): String? =
    when (those.firstOrNull(::contains)) {
        EngineProblem.NO_NAME -> tr("Enter a name.", "Įrašyk pavadinimą.")
        EngineProblem.SAME_NAME -> tr("That engine already exists.", "Tokia sistema jau yra.")
        EngineProblem.NO_PLACE -> tr("The address must contain ${SearchEngine.PLACE}: that's where the search words go.", "Adrese turi būti ${SearchEngine.PLACE}: ten bus ieškomi žodžiai.")
        EngineProblem.NOT_ON_WEB -> tr("This isn't a site address.", "Čia ne svetainės adresas.")
        EngineProblem.SPACE_IN_KEYWORD -> tr("Keywords can't contain spaces.", "Raktažodyje negali būti tarpų.")
        EngineProblem.SAME_KEYWORD -> tr("Another engine already uses that keyword.", "Tokį raktažodį jau turi kita sistema.")
        null -> null
    }
