package dev.zenmobile.browser.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.pages.Translation
import dev.zenmobile.browser.pages.Translation.Stage
import dev.zenmobile.browser.pages.Translations
import dev.zenmobile.browser.pages.Translations.Rule
import dev.zenmobile.browser.settings.EngineSettings
import dev.zenmobile.browser.tr

/** What Firefox has under its translation button: from what to what, and when to do so by itself. It doesn't keep the user from the page. */
@Composable
internal fun TranslationCard(
    translation: Translation,
    settings: EngineSettings,
    modifier: Modifier,
    onSettings: () -> Unit,
) {
    val colors = LocalChrome.current
    val faint = colors.onPopup.copy(alpha = 0.7f)
    val shape = RoundedCornerShape(20.dp)
    val now = translation.now
    val languages = Translations.languages
    LaunchedEffect(translation) {
        Translations.read()
        translation.readSite()
    }
    BackHandler { translation.close() }
    // It opens by itself: a screen reader says so.
    Column(modifier.semantics { paneTitle = titleOf(now) }.shadow(16.dp, shape).background(colors.popup, shape).clip(shape).verticalScroll(rememberScrollState()).padding(6.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(titleOf(now), Modifier.weight(1f).semantics { heading() }, color = colors.onPopup, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton(Icons.Settings, tr("When to translate", "Kada versti"), iconSize = 18.dp, tint = faint) { menu = true }
                RulesMenu(translation, settings, menu, onSettings) { menu = false }
            }
            IconButton(Icons.Close, tr("Close", "Uždaryti"), iconSize = 18.dp, tint = faint) { translation.close() }
        }
        if (languages == null) {
            Text(
                if (Translations.failed) tr("Couldn't load the language list. Is there internet?", "Nepavyko gauti kalbų sąrašo. Ar yra internetas?") else tr("Preparing…", "Ruošiama…"),
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                color = faint,
                fontSize = 14.sp,
            )
            if (Translations.failed) TextButton(Translations::read, Modifier.align(Alignment.End)) { Text(tr("Try again", "Bandyti dar kartą")) }
            return@Column
        }
        // What the page says, until the user picks something else.
        var from by remember(translation, now.from, languages) { mutableStateOf(now.from?.takeIf { it in languages.from }) }
        var to by remember(translation, now.to, now.from, languages) { mutableStateOf(now.to?.takeIf { it in languages.to } ?: languages.targetFor(now.from)) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
            LanguageChoice(tr("From", "Iš"), from, languages.from, Modifier.weight(1f)) { from = it }
            LanguageChoice(tr("To", "Į"), to, languages.to, Modifier.weight(1f)) { to = it }
        }
        val pair = from?.let { from -> to?.let { from to it } }?.takeIf { it.first != it.second }
        val isShown = translation.isTranslated && pair == now.from to now.to
        Text(noteOf(translation, pair.takeUnless { isShown }), Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = faint, fontSize = 13.sp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
            if (translation.isTranslated) TextButton(translation::restore) { Text(if (now.stage == Stage.LOADING) tr("Stop", "Stabdyti") else tr("Show original", "Rodyti originalą")) }
            if (!isShown) Button({ if (pair != null) translation.translate(pair.first, pair.second) }, enabled = pair != null) { Text(if (now.stage == Stage.FAILED) tr("Try again", "Bandyti dar kartą") else tr("Translate", "Versti")) }
        }
    }
}

private fun titleOf(now: Translation.Now): String =
    when (now.stage) {
        Stage.NONE, Stage.READY -> tr("Translate this page?", "Versti šį puslapį?")
        Stage.LOADING -> tr("Translating…", "Verčiama…")
        Stage.DONE -> translatedText(now)
        Stage.FAILED -> tr("Couldn't translate", "Nepavyko išversti")
    }

internal fun translatedText(now: Translation.Now): String = if (now.from == null || now.to == null) tr("Translated", "Išversta") else tr(
    "Translated from ${languageInText(now.from)} to ${languageInText(now.to)}",
    "Išversta iš ${languageInText(now.from)} kalbos į ${languageInText(now.to)}",
)

/** Also tells how much translating this [pair] would download, if anything. */
@Composable
private fun noteOf(
    translation: Translation,
    pair: Pair<String, String>?,
): String {
    var bytes by remember(pair) { mutableLongStateOf(0L) }
    LaunchedEffect(pair) { if (pair != null) Translations.sizeOf(pair.first, pair.second) { bytes = it } }
    val size = if (bytes > 0) Formatter.formatShortFileSize(LocalContext.current, bytes) else null
    return when {
        translation.now.stage == Stage.FAILED && size != null -> tr("$size of language files must be downloaded. Is there internet?", "Reikia atsisiųsti $size kalbos failų. Ar yra internetas?")
        translation.now.stage == Stage.FAILED -> tr("Try again or pick different languages.", "Bandyk dar kartą arba pasirink kitas kalbas.")
        translation.now.stage == Stage.LOADING -> tr("Preparing language files. The first time takes longer.", "Ruošiami kalbos failai. Pirmą kartą tai užtrunka ilgiau.")
        size != null -> tr(
            "Translated on the phone itself: the page's text isn't sent anywhere. First, $size of language files will be downloaded.",
            "Verčiama pačiame telefone, puslapio tekstas niekur nesiunčiamas. Pirma bus atsisiųsta $size kalbos failų.",
        )
        else -> tr("Translated on the phone itself: the page's text isn't sent anywhere.", "Verčiama pačiame telefone, puslapio tekstas niekur nesiunčiamas.")
    }
}

@Composable
private fun LanguageChoice(
    title: String,
    chosen: String?,
    all: List<String>,
    modifier: Modifier,
    onChoose: (String) -> Unit,
) {
    val colors = LocalChrome.current
    val named = remember(all) { namedLanguages(all) }
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(TileShape)
                .background(colors.onPopup.copy(alpha = 0.06f))
                .clickable(role = Role.DropdownList) { open = true }
                .heightIn(min = 56.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.onPopup.copy(alpha = 0.7f), fontSize = 12.sp)
                Text(chosen?.let(::languageName) ?: tr("Select", "Pasirink"), color = colors.onPopup, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Unfold, null, Modifier.size(18.dp), tint = colors.onPopup.copy(alpha = 0.6f))
        }
        val scroll = remember(open) { ScrollState(0) }
        val row = with(LocalDensity.current) { 48.dp.roundToPx() }
        DropdownMenu(open, { open = false }, Modifier.heightIn(max = 360.dp), scrollState = scroll) {
            LaunchedEffect(scroll) { scroll.scrollTo((named.indexOfFirst { it.first == chosen } - 2).coerceAtLeast(0) * row) }
            named.forEach { (tag, name) ->
                DropdownMenuItem(
                    { Text(name) },
                    {
                        open = false
                        onChoose(tag)
                    },
                    trailingIcon = if (tag == chosen) ({ Icon(Icons.Check, tr("Selected", "Pasirinkta"), Modifier.size(20.dp)) }) else null,
                )
            }
        }
    }
}

/** When to translate without being asked, or not to offer it at all. */
@Composable
private fun RulesMenu(
    translation: Translation,
    settings: EngineSettings,
    open: Boolean,
    onSettings: () -> Unit,
    onDismiss: () -> Unit,
) = DropdownMenu(open, onDismiss) {
    @Composable
    fun Choice(
        text: String,
        on: Boolean,
        onChange: (Boolean) -> Unit,
    ) = DropdownMenuItem(
        { Text(text) },
        {
            onDismiss()
            onChange(!on)
        },
        Modifier.semantics { toggleableState = ToggleableState(on) },
        trailingIcon = { if (on) Icon(Icons.Check, null, Modifier.size(20.dp)) },
    )
    Choice(tr("Always offer to translate", "Visada siūlyti versti"), settings.offerTranslation) { settings.offerTranslation = it }
    HorizontalDivider()
    val language = translation.language
    if (language != null) {
        val rule = Translations.ruleOf(language)
        val name = languageInText(language)
        Choice(tr("Always translate from $name", "Visada versti iš $name kalbos"), rule == Rule.ALWAYS) { translation.setRule(if (it) Rule.ALWAYS else Rule.OFFER) }
        Choice(tr("Never translate from $name", "Niekada neversti iš $name kalbos"), rule == Rule.NEVER) { translation.setRule(if (it) Rule.NEVER else Rule.OFFER) }
    }
    Choice(tr("Never translate this site", "Niekada neversti šios svetainės"), translation.neverHere, translation::skipHere)
    HorizontalDivider()
    DropdownMenuItem(
        { Text(tr("Translation settings", "Vertimo nustatymai")) },
        {
            onDismiss()
            onSettings()
        },
    )
}
