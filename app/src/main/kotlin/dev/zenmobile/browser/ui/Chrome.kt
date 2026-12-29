package dev.zenmobile.browser.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.theme.ChromePaint

/** Colours of what lies on a workspace's background. The values are Zen's. */
@Immutable
class ChromeColors(
    val dark: Boolean,
    val text: Color,
    val accent: Color,
) {
    val faint = text.copy(alpha = text.alpha * 0.55f)
    val line = text.copy(alpha = 0.14f)

    /** The accent where it has to be seen: a theme may be nearly black or nearly white. */
    val mark = readable(accent, dark)

    /** Fields, Essentials and other raised parts. */
    val element = text.copy(alpha = if (dark) 0.10f else 0.07f)
    val selected = Color.White.copy(alpha = if (dark) 0.13f else 0.74f)

    /** Menus, sheets and the address dialog: opaque, faintly tinted with the accent. */
    val popup = accent.copy(alpha = 0.05f).compositeOver(if (dark) Color(0xFF1F1E1E) else Color(0xFFF7F6F5))
    val onPopup = if (dark) Color(0xFFEDECEA) else Color(0xFF201F1E)
}

val LocalChrome = staticCompositionLocalOf<ChromeColors> { error("No ChromeTheme") }

val RowShape = RoundedCornerShape(12.dp)
val TileShape = RoundedCornerShape(14.dp)

/** Material's own body text is spaced too widely for tab names and fields. */
private val Tight =
    Typography().run {
        copy(bodyLarge = bodyLarge.copy(letterSpacing = 0.sp), bodyMedium = bodyMedium.copy(letterSpacing = 0.sp), bodySmall = bodySmall.copy(letterSpacing = 0.sp))
    }

/** Puts a workspace's colours in reach, for our own parts and for Material's dialogs and menus. */
@Composable
fun ChromeTheme(
    paint: ChromePaint,
    content: @Composable () -> Unit,
) {
    val colors = remember(paint) { ChromeColors(paint.dark, paint.text, paint.accent) }
    val scheme =
        remember(colors) {
            val base = if (colors.dark) darkColorScheme() else lightColorScheme()
            // Text on the accent has to be readable on any colour the user picks.
            val onAccent = if (colors.accent.luminance() > 0.18f) Color.Black else Color.White
            val accent = colors.mark
            val chosen = accent.copy(alpha = 0.22f).compositeOver(colors.popup)
            base.copy(
                primary = accent,
                onPrimary = if (accent == colors.accent) onAccent else colors.popup,
                secondary = accent,
                tertiary = accent,
                primaryContainer = chosen,
                onPrimaryContainer = colors.onPopup,
                secondaryContainer = chosen,
                onSecondaryContainer = colors.onPopup,
                tertiaryContainer = chosen,
                onTertiaryContainer = colors.onPopup,
                background = colors.popup,
                onBackground = colors.onPopup,
                surface = colors.popup,
                onSurface = colors.onPopup,
                onSurfaceVariant = colors.onPopup.copy(alpha = 0.7f),
                surfaceVariant = colors.onPopup.copy(alpha = 0.08f).compositeOver(colors.popup),
                surfaceContainerLowest = colors.popup,
                surfaceContainerLow = colors.popup,
                surfaceContainer = colors.popup,
                surfaceContainerHigh = colors.popup,
                surfaceContainerHighest = colors.onPopup.copy(alpha = 0.08f).compositeOver(colors.popup),
                outline = colors.onPopup.copy(alpha = 0.35f),
                outlineVariant = colors.onPopup.copy(alpha = 0.14f),
            )
        }
    MaterialTheme(
        colorScheme = scheme,
        typography = Tight,
        shapes = Shapes(extraSmall = RoundedCornerShape(14.dp), extraLarge = RoundedCornerShape(24.dp)),
    ) {
        val text = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified)
        CompositionLocalProvider(LocalChrome provides colors, LocalTextStyle provides text, content = content)
    }
}

private fun readable(
    accent: Color,
    dark: Boolean,
): Color {
    val light = accent.luminance()
    return when {
        dark && light < 0.17f -> Color.White.copy(alpha = 0.55f).compositeOver(accent)
        !dark && light > 0.26f -> Color.Black.copy(alpha = 0.55f).compositeOver(accent)
        else -> accent
    }
}
