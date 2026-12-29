package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.settings.Settings.Layout
import dev.zenmobile.browser.tr

internal val Layout.title: String
    get() =
        when (this) {
            Layout.SINGLE -> tr("Single toolbar", "Viena juosta")
            Layout.MULTIPLE -> tr("Multiple toolbars", "Kelios juostos")
            Layout.COLLAPSED -> tr("Collapsed toolbar", "Suskleista juosta")
        }

/** A little picture of the browser for each layout, as in Zen; the sidebar is where the user has it. */
@Composable
internal fun LayoutPicker(
    chosen: Layout,
    sidebarOnRight: Boolean,
    modifier: Modifier = Modifier,
    onChoose: (Layout) -> Unit,
) = Row(modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
    val colors = LocalSettingsColors.current
    Layout.entries.forEach { layout ->
        val selected = layout == chosen
        Column(
            Modifier
                .weight(1f, fill = false)
                .widthIn(max = 150.dp)
                .clip(PaneShape)
                .selectable(selected, role = Role.RadioButton) { onChoose(layout) }
                .padding(4.dp),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterHorizontally,
        ) {
            Canvas(
                Modifier
                    .border(2.dp, if (selected) colors.accent else Color.Transparent, RoundedCornerShape(10.dp))
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .fillMaxWidth()
                    .aspectRatio(WIDTH / HEIGHT),
            ) { drawLayout(layout, sidebarOnRight, colors) }
            Text(layout.title, color = if (selected) colors.text else colors.muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}

// The picture's own units

private const val WIDTH = 100f
private const val HEIGHT = 70f
private const val EDGE = 5f

/** Only the address is in the accent: where it is, is what tells the layouts apart. */
private fun DrawScope.drawLayout(
    layout: Layout,
    sidebarOnRight: Boolean,
    colors: SettingsColors,
) {
    val unit = size.width / WIDTH
    val part = colors.text.copy(alpha = 0.16f)
    val tab = colors.text.copy(alpha = 0.4f)

    fun block(
        color: Color,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        corner: Float = 2f,
    ) = drawRoundRect(color, Offset(x * unit, y * unit), Size(width * unit, height * unit), CornerRadius(corner * unit))

    drawRect(colors.sidebar)
    val collapsed = layout == Layout.COLLAPSED
    val single = layout == Layout.SINGLE
    val sidebar = if (collapsed) 9f else 27f
    val sidebarX = if (sidebarOnRight) WIDTH - EDGE - sidebar else EDGE
    val pageX = if (sidebarOnRight) EDGE else 2 * EDGE + sidebar
    val pageWidth = WIDTH - 3 * EDGE - sidebar
    if (single) {
        block(colors.accent, sidebarX, EDGE, sidebar, 7f)
    } else {
        val from = if (collapsed) EDGE else pageX
        val width = if (collapsed) WIDTH - 2 * EDGE else pageWidth
        repeat(3) { block(tab, from + it * 6f, EDGE + 1.75f, 3.5f, 3.5f) }
        block(colors.accent, from + 19f, EDGE, width - 19f, 7f)
    }
    val upper = if (single) EDGE else 2 * EDGE + 7f
    block(if (colors.dark) Color(0xFF4A4A4C) else Color.White, pageX, upper, pageWidth, HEIGHT - EDGE - upper, 4f)

    // Two Essentials, then the tabs; the second one is on screen.
    val tiles = if (layout == Layout.MULTIPLE) EDGE else 2 * EDGE + 7f
    if (collapsed) {
        block(part, sidebarX, tiles, sidebar, 9f, 3f)
        block(part, sidebarX, tiles + 11f, sidebar, 9f, 3f)
        repeat(2) { block(if (it == 1) tab else part, sidebarX, tiles + 26f + it * 11f, sidebar, 9f, 3f) }
    } else {
        block(part, sidebarX, tiles, 12.5f, 9f, 3f)
        block(part, sidebarX + 14.5f, tiles, 12.5f, 9f, 3f)
        repeat(3) { block(if (it == 1) tab else part, sidebarX, tiles + 14f + it * 9f, sidebar, 6.5f) }
    }
    drawRoundRect(colors.sidebarLine, cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
}
