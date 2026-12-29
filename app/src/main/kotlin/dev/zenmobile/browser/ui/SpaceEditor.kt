package dev.zenmobile.browser.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.BrowserState
import dev.zenmobile.browser.model.Space
import dev.zenmobile.browser.model.addSpace
import dev.zenmobile.browser.model.deleteSpace
import dev.zenmobile.browser.model.editFolder
import dev.zenmobile.browser.model.editSpace
import dev.zenmobile.browser.model.editTab
import dev.zenmobile.browser.pages.Links
import dev.zenmobile.browser.theme.chromePaint
import dev.zenmobile.browser.theme.drawChrome
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.settings.SettingsPane
import java.text.BreakIterator

/** A dialog over the browser. */
internal sealed interface Sheet {
    /** Null makes a new workspace. */
    data class EditSpace(val id: String?) : Sheet

    data class EditFolder(val id: String) : Sheet

    data class Theme(val spaceId: String) : Sheet

    data class RenameTab(val id: String) : Sheet

    data class DeleteSpace(val id: String) : Sheet

    /** Asks before closing [count] tabs, which is what [change] does. */
    class CloseTabs(
        val count: Int,
        val change: BrowserState.() -> BrowserState,
    ) : Sheet

    data object Downloads : Sheet

    /** About the site that is in this tab, or on the card over it. */
    data class Site(val tabId: String) : Sheet

    /** Not a dialog but a window over everything: `SettingsScreen`. */
    data class Settings(val start: SettingsPane? = null) : Sheet
}

/** The dialog that is open, if any. */
@Composable
fun Sheets(
    browser: Browser,
    ui: ScreenUi,
    systemDark: Boolean,
) {
    val state = browser.state

    fun close() {
        ui.sheet = null
    }
    when (val sheet = ui.sheet) {
        null, is Sheet.Settings -> Unit
        Sheet.Downloads -> DownloadsSheet(browser, ::close)
        is Sheet.Site -> {
            val page = listOfNotNull(browser.peekPage, browser.page).firstOrNull { it.tabId == sheet.tabId && Links.isWeb(it.address) } ?: return close()
            SiteSheet(browser, page, ::close)
        }
        is Sheet.EditSpace -> {
            val space = sheet.id?.let(state::space)
            // Deleted on the computer meanwhile.
            if (sheet.id != null && space == null) return close()
            NameSheet(if (space == null) tr("New space", "Nauja erdvė") else tr("Space", "Erdvė"), space?.name.orEmpty(), space?.icon, if (space == null) tr("Create", "Sukurti") else tr("Save", "Išsaugoti"), ::close) { name, icon ->
                if (space != null) {
                    browser.update { editSpace(space.id) { it.copy(name = name, icon = icon) } }
                    close()
                } else {
                    val new = Space(BrowserState.newId(), name, icon)
                    browser.update { addSpace(new) }
                    ui.sheet = Sheet.Theme(new.id)
                }
            }
        }
        is Sheet.EditFolder -> {
            val folder = state.folders[sheet.id] ?: return close()
            NameSheet(tr("Folder", "Aplankas"), folder.name, folder.icon, tr("Save", "Išsaugoti"), ::close) { name, icon ->
                browser.update { editFolder(folder.id) { it.copy(name = name, icon = icon) } }
                close()
            }
        }
        is Sheet.Theme -> {
            val space = state.space(sheet.spaceId) ?: return close()
            ThemeSheet(browser, space, systemDark, ::close)
        }
        is Sheet.RenameTab -> {
            val tab = state.tabs[sheet.id] ?: return close()
            RenameDialog(tab.name, tab.title, ::close) { name ->
                // The page's own title stays its own, so that it keeps changing with the page.
                browser.update { editTab(tab.id) { it.copy(label = name.takeIf { new -> new.isNotBlank() && new != tab.title }) } }
                close()
            }
        }
        is Sheet.CloseTabs ->
            AlertDialog(
                ::close,
                title = { Text(tr("Close ", "Uždaryti ") + counted(sheet.count, "tab", "tabs", "skirtuką", "skirtukus", "skirtukų") + "?") },
                confirmButton = {
                    TextButton({
                        browser.update(sheet.change)
                        close()
                    }) { Text(tr("Close", "Uždaryti")) }
                },
                dismissButton = { TextButton(::close) { Text(tr("Cancel", "Atšaukti")) } },
            )
        is Sheet.DeleteSpace -> {
            val space = state.space(sheet.id) ?: return close()
            AlertDialog(
                ::close,
                title = { Text(tr("Delete “${space.name}”?", "Ištrinti „${space.name}“?")) },
                text = { Text(tr("Its tabs (${state.tabsOf(space).size}) will close too. Essentials stay.", "Kartu užsidarys jos skirtukai (${state.tabsOf(space).size}). Essentials lieka.")) },
                confirmButton = {
                    TextButton({
                        browser.update { deleteSpace(space.id) }
                        close()
                    }) { Text(tr("Delete", "Ištrinti")) }
                },
                dismissButton = { TextButton(::close) { Text(tr("Cancel", "Atšaukti")) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSheet(
    browser: Browser,
    space: Space,
    systemDark: Boolean,
    onClose: () -> Unit,
) {
    val paint = remember(space.theme, systemDark) { chromePaint(space.theme, systemDark) }
    ModalBottomSheet(
        onClose,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
        sheetMaxWidth = 420.dp,
        containerColor = Color.Transparent,
        // The status bar's icons take after it.
        contentColor = paint.text,
        // The page and the sidebar behind are the preview.
        scrimColor = Color.Transparent,
        dragHandle = null,
        // The sheet itself is transparent, so a gap left at the bottom would show the page through.
        contentWindowInsets = { BottomSheetDefaults.modalWindowInsets.only(WindowInsetsSides.Top) },
    ) {
        ClearNavigationBar()
        ChromeTheme(paint) {
            Column(Modifier.drawBehind { drawChrome(paint) }.verticalScroll(rememberScrollState()).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.padding(vertical = 12.dp).size(36.dp, 4.dp).background(paint.text.copy(alpha = 0.3f), RowShape))
                ThemePicker(space.theme, systemDark, { theme -> browser.update { editSpace(space.id) { it.copy(theme = theme) } } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/** Without the strip that Android draws under a sheet's navigation bar. */
@Composable
internal fun ClearNavigationBar() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) SideEffect { window.isNavigationBarContrastEnforced = false }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NameSheet(
    title: String,
    startName: String,
    startIcon: String?,
    done: String,
    onClose: () -> Unit,
    onDone: (name: String, icon: String?) -> Unit,
) {
    val colors = LocalChrome.current
    var name by rememberSaveable { mutableStateOf(startName) }
    var icon by rememberSaveable { mutableStateOf(startIcon) }
    ModalBottomSheet(onClose, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        ClearNavigationBar()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding(), Arrangement.spacedBy(14.dp)) {
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).background(colors.onPopup.copy(alpha = 0.08f), TileShape), contentAlignment = Alignment.Center) {
                    SpaceIcon(icon, colors.onPopup, 26.dp)
                }
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(
                    name,
                    { name = it },
                    Modifier.weight(1f),
                    label = { Text(tr("Name", "Pavadinimas")) },
                    singleLine = true,
                    shape = TileShape,
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                )
            }
            IconPicker(icon) { icon = it }
            Button({ onDone(name.trim(), icon) }, Modifier.fillMaxWidth().height(48.dp), enabled = name.isNotBlank()) { Text(done) }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private val EMOJI = listOf("🏠", "💼", "🎮", "🎓", "🛒", "✈️", "🎵", "🎬", "📚", "💡", "🧪", "❤️", "🔥", "⭐", "🌙", "🌿", "🐱", "🚀")

@Composable
private fun IconPicker(
    chosen: String?,
    onChoose: (String?) -> Unit,
) {
    val colors = LocalChrome.current
    val resources = LocalResources.current
    val icons = remember(resources) { listOf(null) + EMOJI + ZenIcons.names(resources).map(ZenIcons::address) }
    var typed by rememberSaveable { mutableStateOf("") }
    LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.heightIn(max = 253.dp)) {
        items(icons) { icon ->
            Box(
                Modifier
                    .size(46.dp)
                    .clip(RowShape)
                    .background(if (icon == chosen) colors.mark.copy(alpha = 0.3f) else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onChoose(icon) }
                    .semantics {
                        selected = icon == chosen
                        contentDescription = icon?.substringAfterLast('/')?.removeSuffix(".svg") ?: tr("No icon", "Be ikonos")
                    },
                contentAlignment = Alignment.Center,
            ) { SpaceIcon(icon, colors.onPopup, 22.dp) }
        }
    }
    OutlinedTextField(
        typed,
        {
            typed = lastEmoji(it)
            if (typed.isNotEmpty()) onChoose(typed)
        },
        Modifier.fillMaxWidth(),
        label = { Text(tr("Another emoji from the keyboard", "Kitas emoji iš klaviatūros")) },
        singleLine = true,
        shape = TileShape,
    )
}

/** The last symbol of [text] when it isn't an ordinary letter or sign. An emoji can be many characters long. */
internal fun lastEmoji(text: String): String {
    val symbols = BreakIterator.getCharacterInstance().apply { setText(text) }
    val end = symbols.last()
    val start = symbols.previous()
    if (start == BreakIterator.DONE) return ""
    val symbol = text.substring(start, end)
    val first = symbol.codePointAt(0)
    return if (first < 0x203C || Character.isLetterOrDigit(first)) "" else symbol
}

@Composable
private fun RenameDialog(
    startName: String,
    ownTitle: String,
    onClose: () -> Unit,
    onDone: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(startName) }
    AlertDialog(
        onClose,
        title = { Text(tr("Rename tab", "Pervadinti skirtuką")) },
        text = {
            OutlinedTextField(
                name,
                { name = it },
                placeholder = { Text(ownTitle, maxLines = 1) },
                supportingText = { Text(tr("Leave empty to use the page title", "Tuščias – puslapio pavadinimas")) },
                singleLine = true,
                shape = TileShape,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions { onDone(name.trim()) },
            )
        },
        confirmButton = { TextButton({ onDone(name.trim()) }) { Text(tr("Save", "Išsaugoti")) } },
        dismissButton = { TextButton(onClose) { Text(tr("Cancel", "Atšaukti")) } },
    )
}
