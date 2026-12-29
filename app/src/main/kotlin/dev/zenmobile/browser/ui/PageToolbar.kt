package dev.zenmobile.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.tr

/**
 * The toolbar above the page of a wide screen: the buttons for the page, the address and the tab's
 * menu. The button of the sidebar is on the side that is at. A new tab has a button here when the
 * sidebar isn't in view, or when the user doesn't want it among the tabs.
 */
@Composable
internal fun PageToolbar(
    browser: Browser,
    ui: ScreenUi,
    edge: SidebarEdge,
    docked: Boolean,
    modifier: Modifier,
    onSidebar: () -> Unit,
) = BoxWithConstraints(modifier.fillMaxWidth().height(TOOLBAR).padding(horizontal = 6.dp)) {
    val page = browser.page
    // Next to a wide sidebar there may be more buttons than room for the address.
    val roomy = maxWidth >= 440.dp
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        if (edge == SidebarEdge.LEFT) SidebarButton(onSidebar)
        IconButton(Icons.Back, tr("Back", "Atgal"), page?.canGoBack == true) { page?.goBack() }
        if (roomy || page?.canGoForward == true) IconButton(Icons.Forward, tr("Forward", "Pirmyn"), page?.canGoForward == true) { page?.goForward() }
        ReloadButton(page)
        AddressPill(browser, ui, Modifier.weight(1f).padding(horizontal = 4.dp)) { ui.address = AddressMode.Current }
        if (!docked || !browser.settings.newTabButton) NewTabButton(ui)
        TabMenuButton(browser, ui)
        if (edge == SidebarEdge.RIGHT) SidebarButton(onSidebar)
    }
}

/** What is left of a hidden toolbar. Without a mouse to come near it, a tap or a pull down brings it back. */
@Composable
internal fun ToolbarStrip(
    modifier: Modifier,
    onOpen: () -> Unit,
) = Box(
    modifier
        .fillMaxWidth()
        .height(TOOLBAR_STRIP)
        .draggable(rememberDraggableState { if (it > 0) onOpen() }, Orientation.Vertical)
        .clickable(null, null, role = Role.Button, onClick = onOpen)
        .semantics { contentDescription = tr("Show address bar", "Rodyti adreso juostą") },
    contentAlignment = Alignment.Center,
) {
    Box(Modifier.size(44.dp, 4.dp).background(LocalChrome.current.faint, CircleShape))
}
