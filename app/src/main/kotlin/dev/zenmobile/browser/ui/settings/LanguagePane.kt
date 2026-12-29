package dev.zenmobile.browser.ui.settings

import android.os.LocaleList
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.IconButton
import dev.zenmobile.browser.ui.Icons
import dev.zenmobile.browser.ui.allIn
import dev.zenmobile.browser.ui.languageInText
import dev.zenmobile.browser.ui.languageName
import dev.zenmobile.browser.ui.namedLanguages
import dev.zenmobile.browser.ui.words
import java.util.Locale

internal fun Cards.language(
    browser: Browser,
    nav: SettingsNav,
) {
    val engine = browser.settings.engine
    val chosen = engine.languages
    card(
        tr("Site languages", "Svetainių kalbos"),
        note = tr(
            "A site that knows several languages is shown in the first one that fits. Pages already open change once reloaded.",
            "Svetainė, mokanti kelias kalbas, rodoma pirma tinkama iš eilės. Jau atidaryti puslapiai pasikeičia įkelti iš naujo.",
        ),
    ) {
        chosen.forEachIndexed { index, tag ->
            val name = languageName(tag)
            row(name, words = "$tag $LANGUAGE_WORDS") {
                Line(name, null) {
                    Row {
                        IconButton(Icons.Up, tr("$name: move up", "$name: aukščiau"), enabled = index > 0, iconSize = 18.dp, tint = LocalSettingsColors.current.text) { engine.languages = chosen.moved(index, index - 1) }
                        IconButton(Icons.Down, tr("$name: move down", "$name: žemiau"), enabled = index < chosen.lastIndex, iconSize = 18.dp, tint = LocalSettingsColors.current.text) {
                            engine.languages = chosen.moved(index, index + 1)
                        }
                        IconButton(Icons.Close, tr("$name: remove", "$name: pašalinti"), iconSize = 16.dp, tint = LocalSettingsColors.current.text) { engine.languages = chosen - tag }
                    }
                }
            }
        }
        val phone = phoneLanguages().joinToString { languageInText(it) }
        if (chosen.isEmpty()) nothing(tr("Same as phone", "Kaip telefono"), tr(
            "Sites are offered the phone's languages: $phone.",
            "Svetainėms siūlomos telefono kalbos: $phone.",
        )) else fact(tr("Then the phone's languages", "Toliau – telefono kalbos"), phone, LANGUAGE_WORDS)
        button(tr("Add a language…", "Pridėti kalbą…"), LANGUAGE_WORDS) { nav.addLanguage({ languageTags(Locale.getAvailableLocales().asList()) - chosen.toSet() }) { engine.languages = chosen + it } }
    }
    translation(engine, nav)
}

private const val LANGUAGE_WORDS = "language accept languages anglų lietuvių"

/** One of [all] the languages, which are only looked up when the user wants to add one. */
internal fun SettingsNav.addLanguage(
    all: () -> List<String>,
    onAdd: (String) -> Unit,
) {
    val named = namedLanguages(all())
    dialog = { close -> LanguageDialog(named, close, onAdd) }
}

@Composable
private fun LanguageDialog(
    named: List<Pair<String, String>>,
    onClose: () -> Unit,
    onAdd: (String) -> Unit,
) {
    val typed = rememberTextFieldState()
    SettingsDialog(tr("Add a language", "Pridėti kalbą"), onClose, { SettingsButton(tr("Cancel", "Atšaukti"), onClick = onClose) }) {
        SettingsField(typed, "", placeholder = tr("Search", "Ieškoti"))
        val words = words(typed.text.toString())
        LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
            items(named.filter { (tag, name) -> words.allIn("$name $tag") }, { it.first }) { (tag, name) ->
                Text(
                    name,
                    Modifier
                        .fillMaxWidth()
                        .clip(PaneShape)
                        .clickable(role = Role.Button) {
                            onClose()
                            onAdd(tag)
                        }.padding(horizontal = 10.dp, vertical = 14.dp),
                    fontSize = 15.sp,
                )
            }
        }
    }
}

/** In the order the phone has them. */
private fun phoneLanguages(): List<String> = LocaleList.getDefault().let { list -> languageTags(List(list.size()) { list[it] }) }

/** What sites can be asked for: languages and their kinds by country, such as `en` and `en-GB`. Gecko tells sites nothing finer than that. */
internal fun languageTags(locales: List<Locale>): List<String> =
    locales
        .filter { it.language.isNotEmpty() && it.country.none(Char::isDigit) }
        .map {
            Locale
                .Builder()
                .setLanguage(it.language)
                .setRegion(it.country)
                .build()
                .toLanguageTag()
        }.distinct()

internal fun <T> List<T>.moved(
    from: Int,
    to: Int,
): List<T> = toMutableList().apply { add(to, removeAt(from)) }
