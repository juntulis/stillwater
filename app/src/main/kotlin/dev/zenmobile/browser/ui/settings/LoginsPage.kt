package dev.zenmobile.browser.ui.settings

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.allIn
import dev.zenmobile.browser.ui.words
import dev.zenmobile.sync.SavedLogin

/** The way to the saved logins, for whoever can open the phone's lock. */
internal fun CardRows.savedLogins(
    browser: Browser,
    nav: SettingsNav,
) {
    val title = tr("Saved passwords", "Išsaugoti slaptažodžiai")
    val note = tr("Sites, usernames and passwords. You need to unlock the phone to see them.", "Svetainės, vardai ir slaptažodžiai. Prieš parodant reikia atrakinti telefoną.")
    row(title, note, "peržiūrėti rodyti kopijuoti prisijungimai logins passwords") {
        val lock =
            screenLock(tr("Unlock your passwords", "Atrakink slaptažodžius")) {
                val typed = TextFieldState()
                nav.open(title, secret = true) { logins(browser, nav, typed) }
            }
        Line(title, if (lock.exists) note else tr("To see them, the phone must have a screen lock.", "Kad juos galėtum matyti, telefone turi būti įjungtas ekrano užraktas.")) {
            SettingsButton(tr("Show…", "Rodyti…"), enabled = lock.exists, onClick = lock.ask)
        }
    }
}

private fun Cards.logins(
    browser: Browser,
    nav: SettingsNav,
    typed: TextFieldState,
) {
    val all = browser.sync.logins.saved?.items?.values.orEmpty()
    val found = all.matching(typed.text.toString())
    card(note = tr("You can add, change, or delete them on the computer.", "Pridėti, pakeisti ar ištrinti juos galima kompiuteryje.")) {
        row(tr("Search", "Ieškoti")) {
            SettingsField(typed, "", Modifier.padding(horizontal = 16.dp, vertical = 10.dp), tr("Search for a site or username", "Ieškoti svetainės ar vardo"), keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri), onDone = {})
        }
    }
    card {
        found.forEach { login -> action(login.site, tr("Show", "Rodyti"), login.name) { nav.dialog = { onClose -> LoginWindow(login, onClose) { open(browser, nav, login) } } } }
        if (found.isEmpty()) nothing(if (all.isEmpty()) tr("No saved passwords.", "Išsaugotų slaptažodžių nėra.") else tr("No such login.", "Tokio prisijungimo nėra."))
    }
}

/** Those whose site or name has every typed word, by site. */
internal fun Collection<SavedLogin>.matching(typed: String): List<SavedLogin> {
    val words = words(typed)
    return filter { words.allIn("${it.site} ${it.username}") }.sortedWith(compareBy({ it.origin.substringAfter("://").removePrefix("www.") }, { it.username }))
}

/** An unencrypted one is told apart. */
private val SavedLogin.site: String get() = origin.removePrefix("https://")
private val SavedLogin.name: String get() = username.ifEmpty { tr("No username", "Be vardo") }

private fun open(
    browser: Browser,
    nav: SettingsNav,
    login: SavedLogin,
) {
    nav.close()
    browser.open(login.origin)
}

@Composable
private fun LoginWindow(
    login: SavedLogin,
    onClose: () -> Unit,
    onOpen: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    SettingsDialog(
        login.site,
        onClose,
        {
            SettingsButton(tr("Open site", "Atidaryti svetainę"), onClick = onOpen)
            SettingsButton(tr("Close", "Uždaryti"), primary = true, onClick = onClose)
        },
    ) {
        Value(tr("Username", "Vartotojo vardas"), login.name, login.username, secret = false)
        Value(tr("Password", "Slaptažodis"), if (shown) login.password else HIDDEN, login.password, secret = true, Modifier.semantics { if (!shown) contentDescription = tr("Password hidden", "Slaptažodis paslėptas") }) {
            SettingsButton(if (shown) tr("Hide", "Slėpti") else tr("Show", "Rodyti")) { shown = !shown }
        }
    }
}

/** As many for every password: how long it is, is told only with it. */
private const val HIDDEN = "••••••••"

/** Something that can be copied: [value] is, and [text] stands for it. */
@Composable
private fun Value(
    label: String,
    text: String,
    value: String,
    secret: Boolean,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit = {},
) = Column {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Text(label, color = LocalSettingsColors.current.muted, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        // All of its characters look different in it.
        Text(text, modifier.weight(1f), fontSize = 16.sp, fontFamily = if (secret) FontFamily.Monospace else null)
        end()
        if (value.isNotEmpty()) {
            SettingsButton(if (copied) tr("Copied", "Nukopijuota") else tr("Copy", "Kopijuoti")) {
                copy(context, label, value, secret)
                copied = true
            }
        }
    }
}

private fun copy(
    context: Context,
    label: String,
    value: String,
    secret: Boolean,
) {
    val clip = ClipData.newPlainText(label, value)
    if (secret) {
        // Android and keyboards don't show it then.
        val key = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE"
        clip.description.extras = PersistableBundle().apply { putBoolean(key, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
