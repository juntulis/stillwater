package dev.zenmobile.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.AddressInput
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Side
import dev.zenmobile.browser.model.canSplit
import dev.zenmobile.browser.model.onScreen
import dev.zenmobile.browser.model.opensIn
import dev.zenmobile.browser.model.selectTab
import dev.zenmobile.browser.search.SearchSuggestions
import dev.zenmobile.browser.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** How long nothing has to be typed before the engine is asked for suggestions. */
private const val TYPING_PAUSE_MS = 250L

/** What an address typed in the dialog opens. */
sealed interface AddressMode {
    data object Current : AddressMode

    data object NewTab : AddressMode

    /** On some [side] of a tab that is on screen, in a split with it. */
    data class Beside(
        val tabId: String,
        val side: Side? = null,
    ) : AddressMode
}

/** Zen's floating address field: an address, a search, an open tab to switch to, a page visited before, or what others search for. */
@Composable
fun Omnibox(
    browser: Browser,
    mode: AddressMode,
    modifier: Modifier = Modifier,
    onDone: () -> Unit,
) {
    val colors = LocalChrome.current
    val edited = remember { browser.state.selectedTab.takeIf { mode == AddressMode.Current } }
    val current = edited?.url.orEmpty()
    val field = rememberTextFieldState(current, TextRange(0, current.length))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun open(uri: String) {
        onDone()
        // The page may have closed itself or opened another one meanwhile.
        when {
            mode is AddressMode.Beside && mode.tabId in browser.state.onScreen -> browser.openBeside(uri, mode.tabId, mode.side)
            edited != null && edited.id == browser.state.selectedTab?.id -> browser.go(uri)
            else -> browser.open(uri)
        }
    }

    fun pick(tabId: String) {
        onDone()
        if (mode is AddressMode.Beside && mode.tabId in browser.state.onScreen) browser.split(tabId, mode.tabId, mode.side) else browser.update { selectTab(tabId) }
    }
    val settings = browser.settings.search
    val completion = remember { AddressCompletion(field) }
    val typed = field.text.toString()
    // The address itself, as opened, isn't a search among tabs yet.
    val changed = typed != current
    val meaning = AddressInput.read(typed, settings.engines)
    val keywords = if (changed) settings.engines.offered(typed) else emptyList()

    fun complete(keyword: String) = field.setTextAndPlaceCursorAtEnd("$keyword ")

    fun go() {
        // Read anew: the key may come right after a letter that isn't drawn yet.
        val now = field.text.toString()
        val keyword = if (now == current) null else settings.engines.offered(now).firstOrNull()?.second
        if (keyword != null) complete(keyword) else (completion.current?.url ?: AddressInput.read(now, settings.engines)?.uri)?.let(::open)
    }
    // Beside a tab the open ones are the choice itself, not only a suggestion.
    val tabs =
        when {
            mode is AddressMode.Beside -> browser.state.suggestTabs(if (changed) typed else "").filter { browser.state.canSplit(it.id, mode.tabId) }
            settings.suggestTabs -> browser.state.suggestTabs(if (changed) typed else "")
            else -> emptyList()
        }
    // Until the new ones can be looked through, the last ones stay.
    val latest = browser.savedPages
    LaunchedEffect(latest) {
        withContext(Dispatchers.Default) { latest.prepare() }
        completion.pages = latest
    }
    val saved = completion.pages
    val completed = if (keywords.isEmpty()) completion.current else null
    // Words for an engine called by its keyword aren't meant for anything else.
    val looking = typed.takeIf { changed && keywords.isEmpty() && (meaning?.engine == null || meaning.words == typed.trim()) }
    val offered = tabs.mapTo(mutableSetOf()) { it.url } + listOfNotNull(completed?.url)
    var remembered by remember { mutableStateOf(emptyList<SavedPages.Found>()) }
    LaunchedEffect(looking, saved, offered) { remembered = if (looking == null || saved == null) emptyList() else withContext(Dispatchers.Default) { saved.matching(looking, offered) } }
    val asking = meaning?.takeIf { changed && settings.suggestions && keywords.isEmpty() && SearchSuggestions.addressFor(it) != null }
    val suggestions = remember { SearchSuggestions() }
    var suggested by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(asking) {
        // Until the next ones come, the last ones stay.
        suggested =
            if (asking == null) {
                emptyList()
            } else {
                delay(TYPING_PAUSE_MS)
                suggestions.ask(asking)
            }
    }
    val added = remember(colors) { completion.output(SpanStyle(background = colors.onPopup.copy(alpha = 0.18f))) }
    val shape = RoundedCornerShape(20.dp)
    Column(modifier.shadow(24.dp, shape).background(colors.popup, shape).clip(shape).padding(6.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Search, null, Modifier.size(20.dp), tint = colors.onPopup.copy(alpha = 0.6f))
            Spacer(Modifier.width(12.dp))
            BasicTextField(
                field,
                Modifier.weight(1f).focusRequester(focus).taking(completion).semantics { contentDescription = tr("Address or search", "Adresas arba paieška") },
                inputTransformation = completion.input,
                textStyle = TextStyle(colors.onPopup, 17.sp),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                onKeyboardAction = { go() },
                lineLimits = TextFieldLineLimits.SingleLine,
                onTextLayout = { completion.layout = it },
                cursorBrush = SolidColor(colors.onPopup),
                outputTransformation = added,
                scrollState = completion.scroll,
                decorator = { inner ->
                    if (typed.isEmpty()) Text(if (mode is AddressMode.Beside) tr("What do you want beside it?", "Ką rodyti šalia?") else tr("Search or enter address", "Ieškok arba įvesk adresą"), color = colors.onPopup.copy(alpha = 0.5f), fontSize = 17.sp, maxLines = 1)
                    inner()
                },
            )
            if (typed.isNotEmpty()) IconButton(Icons.Close, tr("Clear", "Išvalyti"), iconSize = 18.dp, tint = colors.onPopup.copy(alpha = 0.6f)) { field.clearText() }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            keywords.forEach { (engine, keyword) -> Hint(tr("Search with ${engine.name}", "Ieškoti su ${engine.name}"), Icons.Search, engine.name, "  $keyword") { complete(keyword) } }
            // What the key opens comes first.
            completed?.let { Hint(tr("Open", "Atidaryti"), Icons.Globe, it.offeredAs(typed.trim()), tr(" – open", " – atidaryti")) { open(it.url) } }
            if (meaning != null && changed && keywords.isEmpty()) {
                val engine = meaning.engine
                if (engine == null) {
                    // Always, unless the completion opens the same.
                    if (completed?.isAll(typed.trim()) != true) Hint(tr("Open", "Atidaryti"), Icons.Globe, typed.trim(), tr(" – open", " – atidaryti")) { open(meaning.uri) }
                } else {
                    Hint(tr("Search", "Ieškoti"), Icons.Search, meaning.words, tr(" – search with ${engine.name}", " – ieškoti su ${engine.name}")) { open(meaning.uri) }
                }
            }
            tabs.forEach { tab ->
                Suggestion(if (mode is AddressMode.Beside) tr("Show side by side", "Rodyti šalia") else tr("Switch to tab", "Pereiti į skirtuką"), { pick(tab.id) }) {
                    SiteIcon(tab, browser.pages.icon(tab.iconUrl), 20.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(tab.name, Modifier.weight(1f), color = colors.onPopup, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val space = browser.state.opensIn(tab.id)
                    if (space.id != browser.state.currentSpaceId) SpaceIcon(space.icon, colors.onPopup.copy(alpha = 0.6f), 16.dp)
                }
            }
            remembered.forEach { page -> Hint(tr("Open", "Atidaryti"), if (page.bookmarked) Icons.Star else Icons.Clock, page.title, " – ${page.address}") { open(page.url) } }
            // Last: they come later than the rest, and nothing may move under the finger then.
            asking?.engine?.let { engine -> suggested.forEach { words -> Hint(tr("Search", "Ieškoti"), Icons.Search, words) { open(engine.search(words)) } } }
        }
    }
}

@Composable
private fun Suggestion(
    action: String,
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) = Row(
    Modifier.fillMaxWidth().height(48.dp).clip(TileShape).clickable(role = Role.Button, onClickLabel = action, onClick = onClick).padding(horizontal = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
    content = content,
)

@Composable
private fun Hint(
    action: String,
    icon: ImageVector,
    text: String,
    note: String = "",
    onClick: () -> Unit,
) = Suggestion(action, onClick) {
    val colors = LocalChrome.current
    Icon(icon, null, Modifier.size(20.dp), tint = colors.onPopup.copy(alpha = 0.6f))
    Spacer(Modifier.width(12.dp))
    Text(text, Modifier.weight(1f, fill = false), color = colors.onPopup, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (note.isNotEmpty()) Text(note, Modifier.widthIn(max = 240.dp), color = colors.onPopup.copy(alpha = 0.6f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
