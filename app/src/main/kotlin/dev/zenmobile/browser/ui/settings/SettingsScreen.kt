package dev.zenmobile.browser.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.IconButton
import dev.zenmobile.browser.ui.Icons

/** Zen's list has three parts: its own settings, Firefox's, and the rest at the end. */
internal enum class PanePart { ZEN, FIREFOX, LAST }

/** The sections of the settings, in Zen's order. Only those that have something to set here; a new one needs just a line here and a file with its cards. */
internal enum class SettingsPane(
    private val english: String,
    private val lithuanian: String,
    val icon: ImageVector,
    val part: PanePart = PanePart.ZEN,
    val cards: Cards.(Browser, SettingsNav) -> Unit,
) {
    GENERAL("General", "Bendrieji", Icons.Settings, cards = { browser, nav -> general(browser, nav) }),
    APPEARANCE("Appearance", "Išvaizda", Icons.Palette, cards = { browser, _ -> appearance(browser) }),
    TABS("Tabs", "Skirtukai", Icons.Tabs, cards = { browser, _ -> tabs(browser) }),
    CONTAINERS("Containers", "Konteineriai", Icons.Container, cards = { browser, _ -> containers(browser) }),
    LINKS("Links", "Nuorodos", Icons.Link, cards = { browser, nav -> links(browser, nav) }),
    SEARCH("Search", "Paieška", Icons.Search, cards = { browser, nav -> search(browser, nav) }),
    LANGUAGE("Language", "Kalba", Icons.Language, cards = { browser, nav -> language(browser, nav) }),
    ADVANCED("Advanced", "Papildomi", Icons.Sliders, cards = { browser, _ -> advanced(browser) }),
    PRIVACY("Privacy & security", "Privatumas ir saugumas", Icons.Shield, PanePart.FIREFOX, { browser, nav -> privacy(browser, nav) }),
    PASSWORDS("Passwords", "Slaptažodžiai", Icons.Key, PanePart.FIREFOX, { browser, nav -> passwords(browser, nav) }),
    PERMISSIONS("Permissions", "Leidimai", Icons.Permissions, PanePart.FIREFOX, { browser, nav -> permissions(browser, nav) }),
    ACCESSIBILITY("Accessibility", "Prieinamumas", Icons.Accessibility, PanePart.FIREFOX, { browser, _ -> accessibility(browser) }),
    EXTENSIONS("Extensions", "Plėtiniai", Icons.Puzzle, PanePart.LAST, { browser, nav -> extensions(browser, nav) }),
    ABOUT("About", "Apie", Icons.Info, PanePart.LAST, { browser, nav -> about(browser, nav) });

    val title: String get() = tr(english, lithuanian)
}

/** A page inside a pane, such as Sync. */
internal class SettingsPage(
    val title: String,
    /** Opened with the phone's lock, and closed when the browser is left. */
    val secret: Boolean = false,
    val cards: Cards.() -> Unit,
)

/** Asked before something that can't be taken back. */
internal class Question(
    val title: String,
    val text: String,
    val action: String,
    val onAgree: () -> Unit,
)

/** Where in the settings the user is, and the ways from there. */
@Stable
internal class SettingsNav(private val onClose: () -> Unit) {
    /** Null while nothing is chosen: a narrow screen shows the list then, a wide one the first pane. */
    var pane by mutableStateOf<SettingsPane?>(null)
        private set
    val search = TextFieldState()
    val typed: String get() = search.text.toString()

    /** With what was typed then: typing something else leads away from it. */
    private var opened by mutableStateOf<Pair<SettingsPage, String>?>(null)
    val page: SettingsPage? get() = opened?.takeIf { it.second == typed }?.first

    /** There is a way back to a secret page, if it isn't on screen itself. */
    val unlocked: Boolean get() = opened?.first?.secret == true
    var question by mutableStateOf<Question?>(null)

    /** A window over the settings, which gets the way to close itself. */
    var dialog by mutableStateOf<(@Composable (onClose: () -> Unit) -> Unit)?>(null)

    fun show(pane: SettingsPane) {
        this.pane = pane
        opened = null
        search.clearText()
    }

    fun open(
        title: String,
        secret: Boolean = false,
        cards: Cards.() -> Unit,
    ) {
        opened = SettingsPage(title, secret, cards) to typed
    }

    /** Closes a secret page and what was opened from it. */
    fun lock() {
        opened = null
        dialog = null
    }

    fun back(wide: Boolean) {
        when {
            page != null -> opened = null
            typed.isNotEmpty() -> search.clearText()
            pane != null && !wide -> pane = null
            else -> close()
        }
    }

    /** Back to the browser. */
    fun close() = onClose()
}

/** Zen's settings over the whole browser: sections on the left and their cards on the right; on a narrow screen first the one, then the other. It may [start] at one of them. While not [open] it is only fading out. */
@Composable
internal fun SettingsScreen(
    browser: Browser,
    open: Boolean,
    start: SettingsPane?,
    onClose: () -> Unit,
) = SettingsLook {
    val nav = remember { SettingsNav(onClose).apply { start?.let(::show) } }
    val colors = LocalSettingsColors.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Else the page behind would go on getting what is typed.
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.hide()
    }
    Surface(Modifier.fillMaxSize().focusRequester(focus).focusTarget(), color = colors.background, contentColor = colors.text) {
        BoxWithConstraints {
            val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
            val wide = maxWidth >= 600.dp
            val listWidth = if (maxWidth < 760.dp) 216.dp else 256.dp
            BackHandler(open) { nav.back(wide) }
            val under = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 24.dp
            val holder = rememberSaveableStateHolder()

            @Composable
            fun Content(modifier: Modifier) {
                val page = nav.page
                val pane = nav.pane ?: SettingsPane.GENERAL
                val cards =
                    when {
                        page != null -> cards(page.cards)
                        nav.typed.isNotBlank() -> SettingsPane.entries.flatMap { cards { it.cards(this, browser, nav) }.matching(nav.typed, it.title) }
                        else -> cards { pane.cards(this, browser, nav) }
                    }
                val side = if (wide) 24.dp else 16.dp
                // Each place remembers how far it was scrolled.
                holder.SaveableStateProvider(page?.title ?: nav.typed.ifBlank { pane.title }) {
                    if (cards.isEmpty()) {
                        Note(tr("No such setting.", "Tokio nustatymo nėra."), modifier.padding(horizontal = side, vertical = 12.dp))
                    } else {
                        CardList(cards, modifier, PaddingValues(start = side, end = side, top = 4.dp, bottom = under))
                    }
                }
            }
            val title = nav.page?.title ?: if (nav.typed.isNotBlank()) tr("Search results", "Paieškos rezultatai") else (nav.pane ?: SettingsPane.GENERAL).title
            if (wide) {
                Row(Modifier.fillMaxSize()) {
                    // The list's colour reaches the edges of the screen, its contents don't.
                    Row(Modifier.fillMaxHeight().background(colors.sidebar).windowInsetsPadding(sides.only(WindowInsetsSides.Start + WindowInsetsSides.Top))) {
                        Column(Modifier.width(listWidth).fillMaxHeight()) {
                            Row(Modifier.fillMaxWidth().padding(8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                                IconButton(Icons.Back, tr("Close settings", "Uždaryti nustatymus"), iconSize = 20.dp, tint = colors.text, onClick = nav::close)
                                SearchField(nav, Modifier.weight(1f))
                            }
                            PaneList(nav, chosen = (nav.pane ?: SettingsPane.GENERAL).takeIf { nav.typed.isBlank() }, Modifier.weight(1f), 8.dp, under)
                        }
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(colors.sidebarLine))
                    Column(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(sides.only(WindowInsetsSides.End + WindowInsetsSides.Top)), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.widthIn(max = 720.dp)) {
                            TitleRow(title, wide = true, if (nav.page != null) ({ nav.back(wide = true) }) else null)
                            Content(Modifier.fillMaxWidth().weight(1f))
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().windowInsetsPadding(sides)) {
                    val listed = nav.page == null && nav.pane == null
                    if (listed) TitleRow(tr("Settings", "Nustatymai"), wide = false, nav::close, tr("Close settings", "Uždaryti nustatymus")) else TitleRow(title, wide = false, { nav.back(wide = false) })
                    if (listed) SearchField(nav, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                    if (listed && nav.typed.isBlank()) PaneList(nav, null, Modifier.weight(1f), 16.dp, under) else Content(Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        if (nav.unlocked) OnlyForOwner(nav::lock)
        nav.question?.let { question ->
            SettingsDialog(
                question.title,
                { nav.question = null },
                {
                    SettingsButton(tr("Cancel", "Atšaukti")) { nav.question = null }
                    SettingsButton(question.action, primary = true) {
                        nav.question = null
                        question.onAgree()
                    }
                },
            ) { Text(question.text, fontSize = 15.sp) }
        }
        nav.dialog?.invoke { nav.dialog = null }
        SyncQuestions(browser.sync)
    }
}

@Composable
private fun TitleRow(
    title: String,
    wide: Boolean,
    onBack: (() -> Unit)?,
    back: String = tr("Back", "Atgal"),
) = Row(
    Modifier.fillMaxWidth().padding(start = if (onBack != null) 6.dp else 26.dp, end = 16.dp, top = if (wide) 20.dp else 8.dp, bottom = 12.dp).heightIn(min = 48.dp),
    Arrangement.spacedBy(4.dp),
    Alignment.CenterVertically,
) {
    if (onBack != null) IconButton(Icons.Back, back, tint = LocalSettingsColors.current.text, onClick = onBack)
    Text(title, Modifier.semantics { heading() }, fontSize = if (wide) 28.sp else 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun PaneList(
    nav: SettingsNav,
    chosen: SettingsPane?,
    modifier: Modifier,
    side: Dp,
    under: Dp,
) = Column(modifier.verticalScroll(rememberScrollState()).padding(start = side, end = side, bottom = under), Arrangement.spacedBy(2.dp)) {
    val colors = LocalSettingsColors.current
    SettingsPane.entries.groupBy { it.part }.forEach { (part, panes) ->
        if (part != PanePart.ZEN) Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(colors.line))
        panes.forEach { pane ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(PaneShape)
                    .background(if (pane == chosen) colors.button else Color.Transparent)
                    .clickable(role = Role.Tab) { nav.show(pane) }
                    .semantics { selected = pane == chosen }
                    .padding(horizontal = 12.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Icon(pane.icon, null, Modifier.size(20.dp), tint = colors.text)
                Text(pane.title, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SearchField(
    nav: SettingsNav,
    modifier: Modifier,
) {
    val colors = LocalSettingsColors.current
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().height(40.dp).background(colors.button, PaneShape).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Search, null, Modifier.size(18.dp), tint = colors.muted)
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            nav.search,
            Modifier.weight(1f).semantics { contentDescription = tr("Search settings", "Ieškoti nustatymų") },
            textStyle = TextStyle(colors.text, 15.sp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { focus.clearFocus() },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colors.accent),
            decorator = { field ->
                if (nav.typed.isEmpty()) Text(tr("Search", "Ieškoti"), color = colors.muted, fontSize = 15.sp)
                field()
            },
        )
        if (nav.typed.isNotEmpty()) IconButton(Icons.Close, tr("Clear", "Išvalyti"), iconSize = 16.dp, tint = colors.muted) { nav.search.clearText() }
    }
}
