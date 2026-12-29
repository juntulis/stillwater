package dev.zenmobile.browser.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.zenmobile.browser.model.Container
import dev.zenmobile.browser.tr

/** Firefox's own colours; whatever else a container has is shown in [other]. */
internal fun Container.paint(other: Color): Color =
    when (color) {
        "blue" -> Color(0xFF37ADFF)
        "cyan", "turquoise" -> Color(0xFF00C79A)
        "green" -> Color(0xFF51CD00)
        "yellow" -> Color(0xFFFFCB00)
        "orange" -> Color(0xFFFF9F00)
        "red" -> Color(0xFFFF613D)
        "pink" -> Color(0xFFFF4BDA)
        "purple" -> Color(0xFFAF51F5)
        "violet" -> Color(0xFF764EDD)
        else -> other
    }

/** The icon of ours closest to Firefox's. */
private fun Container.picture(): String =
    when (icon) {
        "briefcase" -> "briefcase"
        "dollar" -> "logo-usd"
        "cart" -> "basket"
        "vacation" -> "airplane"
        "gift" -> "present"
        "food" -> "cutlery"
        "fruit", "tree" -> "leaf"
        "pet" -> "paw"
        "chill" -> "sun"
        else -> "circle"
    }

@Composable
internal fun ContainerIcon(
    container: Container,
    other: Color,
    size: Dp = 20.dp,
) {
    val color = container.paint(other)
    if (container.icon == "fingerprint") {
        Icon(Icons.Fingerprint, null, Modifier.size(size), tint = color)
    } else {
        SpaceIcon(ZenIcons.address(container.picture()), color, size)
    }
}

/** Zen's coloured line at the start of a tab that isn't in its workspace's container. */
internal fun Modifier.marked(
    container: Container?,
    other: Color,
): Modifier {
    if (container == null) return this
    val color = container.paint(other)
    return semantics { stateDescription = tr("Container “${container.name}”", "Konteineris „${container.name}“") }.drawWithContent {
        drawContent()
        val size = Size(3.dp.toPx(), this.size.height * 0.5f)
        drawRoundRect(color, Offset(2.dp.toPx(), (this.size.height - size.height) / 2), size, CornerRadius(size.width / 2))
    }
}
