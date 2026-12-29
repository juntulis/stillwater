package dev.zenmobile.browser.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.AddressInput
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.model.Peek
import dev.zenmobile.browser.pages.Page
import dev.zenmobile.browser.theme.ChromePaint
import dev.zenmobile.browser.theme.drawChrome
import dev.zenmobile.browser.tr

/** Zen's own spring for Glance: 400 ms with a bounce of 0.2. */
private val GROW = spring<Float>(dampingRatio = 0.8f, stiffness = 247f)
private const val SHRINK_MS = 270
private const val FADE_MS = 150

/** How much the workspace's background covers the page behind. */
private const val VEIL = 0.7f

/** How far each edge of the page behind draws back, of its size: together 3 %, as in Zen. */
private const val DRAWN_BACK = 0.015f

private val CARD_CORNER = 14.dp

/**
 * A page that isn't a tab yet, on a card over the one behind: Zen's Glance or Little Zen. Pages
 * behind are surfaces under this window, so they can only be covered; the one on the card is drawn in
 * the window itself, as everything else here. The [modifier] puts it where pages are; when there is only
 * room for the page, it is [alone].
 */
@Composable
fun Glance(
    browser: Browser,
    paint: ChromePaint,
    cover: Color,
    alone: Boolean,
    modifier: Modifier,
) {
    val peek = browser.peek
    val veil = remember { Animatable(0f) }
    val veiled by remember { derivedStateOf { veil.value > 0f } }
    LaunchedEffect(peek != null) { if (peek != null) veil.animateTo(1f, GROW) else veil.animateTo(0f, tween(SHRINK_MS)) }
    if (peek == null && !veiled) return

    var area by remember { mutableStateOf(Rect.Zero) }
    var leaving by remember(peek?.tab?.id) { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawVeil(paint, area, veil.value) }
            .then(if (peek == null) Modifier else Modifier.clickable(null, null, onClickLabel = tr("Close", "Uždaryti")) { leaving = true }),
    ) {
        Box(modifier.onPlaced { area = it.boundsInParent() }.fillMaxSize())
    }
    if (peek != null) key(peek.tab.id) { Card(browser, peek, cover, alone, modifier, leaving) { leaving = true } }
}

private fun DrawScope.drawVeil(
    paint: ChromePaint,
    area: Rect,
    strength: Float,
) {
    drawChrome(paint, VEIL * strength.coerceAtMost(1f))
    val x = area.width * DRAWN_BACK * strength
    val y = area.height * DRAWN_BACK * strength
    val left = Path().apply { addRoundRect(RoundRect(area.left + x, area.top + y, area.right - x, area.bottom - y, CornerRadius(PANE_CORNER.toPx()))) }
    clipRect(area.left, area.top, area.right, area.bottom) {
        clipPath(left, ClipOp.Difference) { drawChrome(paint) }
    }
}

@Composable
private fun Card(
    browser: Browser,
    peek: Peek,
    cover: Color,
    alone: Boolean,
    modifier: Modifier,
    leaving: Boolean,
    onLeave: () -> Unit,
) {
    // Not there yet while what sites had kept is being deleted.
    val page = browser.peekPage?.takeIf { it.tabId == peek.tab.id }
    val fullscreen = page?.fullscreen == true || alone
    val grown = remember { Animatable(0f) }
    val seen = remember { Animatable(0f) }
    val focus = remember { FocusRequester() }
    val activity = LocalActivity.current
    LaunchedEffect(Unit) {
        // Else the page behind would go on getting what is typed.
        focus.requestFocus()
        grown.animateTo(1f, GROW)
    }
    LaunchedEffect(leaving) {
        seen.animateTo(if (leaving) 0f else 1f, tween(FADE_MS))
        if (leaving && browser.closePeek(peek.tab.id)) activity?.moveTaskToBack(true)
    }
    // The last enabled one goes first.
    BackHandler(onBack = onLeave)
    BackHandler(page?.canGoBack == true) { page?.goBack() }
    BackHandler(fullscreen) { page?.exitFullscreen() }

    BoxWithConstraints(Modifier.fillMaxSize().then(if (fullscreen) Modifier.background(Color.Black) else modifier), Alignment.Center) {
        val place =
            when {
                fullscreen -> Modifier
                maxWidth >= 600.dp -> Modifier.padding(vertical = 8.dp).fillMaxWidth(0.8f)
                maxHeight < 400.dp -> Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                else -> Modifier.padding(start = 12.dp, top = 24.dp, end = 12.dp, bottom = 16.dp)
            }
        Column(
            place
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = 0.85f + 0.15f * grown.value
                    scaleY = scaleX
                    alpha = seen.value
                    shape = RoundedCornerShape(if (fullscreen) 0.dp else CARD_CORNER)
                    clip = true
                }.background(cover)
                // Missing a button isn't touching what is behind.
                .pointerInput(Unit) { detectTapGestures {} }
                .semantics { paneTitle = if (peek.little) "Little Zen" else "Glance" }
                .focusRequester(focus)
                .focusable(),
        ) {
            if (!fullscreen) Header(browser, peek, page, enabled = !leaving, onLeave)
            if (page != null) PageView(page, Modifier.fillMaxWidth().weight(1f), cover, overlaid = true)
        }
    }
}

/** Where the page is from and what can be done with it. The line along the bottom is loading progress. */
@Composable
private fun Header(
    browser: Browser,
    peek: Peek,
    page: Page?,
    enabled: Boolean,
    onLeave: () -> Unit,
) {
    val colors = LocalChrome.current
    val id = peek.tab.id
    val address = page?.address ?: peek.tab.url
    val progress = page?.progress ?: 0
    BoxWithConstraints(
        Modifier.fillMaxWidth().background(colors.popup).drawBehind {
            val line = 2.dp.toPx()
            if (progress < 100) drawRect(colors.mark, Offset(0f, size.height - line), Size(size.width * progress / 100f, line))
        },
    ) {
        val wide = maxWidth >= 480.dp
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(Icons.Close, tr("Close", "Uždaryti"), enabled, 48.dp, tint = colors.onPopup, onClick = onLeave)
            ReloadButton(page)
            Row(Modifier.weight(1f).padding(horizontal = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                val icon =
                    when {
                        page?.secure == true -> Icons.Lock
                        // Not known yet, or not from the web at all.
                        progress < 100 || !address.startsWith("http") -> Icons.Globe
                        else -> Icons.Unsafe
                    }
                Icon(icon, if (icon === Icons.Unsafe) tr("Insecure connection", "Nesaugus ryšys") else null, Modifier.size(16.dp), tint = colors.onPopup.copy(alpha = 0.6f))
                Spacer(Modifier.width(6.dp))
                Text(AddressInput.site(address), color = colors.onPopup, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (peek.little) {
                OpenButton(browser, id, enabled, wide)
                if (browser.state.spaces.size > 1) SpacesButton(browser, id, enabled)
            } else {
                if (peek.over?.let(browser::hasRoomBeside) == true) {
                    IconButton(Icons.Split, tr("Open side by side", "Atidaryti greta"), enabled, 48.dp, tint = colors.onPopup) { browser.keepPeek(id, beside = true) }
                }
                IconButton(Icons.Expand, tr("Open as a tab", "Atidaryti skirtuku"), enabled, 48.dp, tint = colors.onPopup) { browser.keepPeek(id) }
            }
        }
    }
}

/** Makes the page a tab of the workspace the user is in. */
@Composable
private fun OpenButton(
    browser: Browser,
    id: String,
    enabled: Boolean,
    wide: Boolean,
) {
    val colors = LocalChrome.current
    val here = tr("Open in the “${browser.state.currentSpace.name}” space", "Atidaryti erdvėje „${browser.state.currentSpace.name}“")
    Box(
        Modifier.height(48.dp).clickable(enabled, role = Role.Button) { browser.keepPeek(id) }.semantics { contentDescription = here },
        Alignment.Center,
    ) {
        Text(
            if (wide) here else tr("Open", "Atidaryti"),
            Modifier.widthIn(max = 260.dp).background(colors.onPopup.copy(alpha = 0.1f), RowShape).padding(horizontal = 12.dp, vertical = 8.dp),
            color = colors.onPopup,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The same for any workspace. */
@Composable
private fun SpacesButton(
    browser: Browser,
    id: String,
    enabled: Boolean,
) {
    val colors = LocalChrome.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(Icons.Unfold, tr("Choose a space", "Pasirinkti erdvę"), enabled, 48.dp, 18.dp, colors.onPopup) { open = true }
        DropdownMenu(open, { open = false }) {
            browser.state.spaces.forEach { space ->
                DropdownMenuItem(
                    { Text(space.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    {
                        open = false
                        browser.keepPeek(id, space.id)
                    },
                    leadingIcon = { SpaceIcon(space.icon, colors.onPopup, 20.dp) },
                    trailingIcon = if (space.id == browser.state.currentSpaceId) ({ Icon(Icons.Check, tr("Current", "Dabartinė"), Modifier.size(20.dp)) }) else null,
                )
            }
        }
    }
}
