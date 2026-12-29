package dev.zenmobile.browser.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.zenmobile.browser.ui.LocalChrome

/** The colours of Zen's own settings window on Windows: they don't follow the workspace, except for the accent. */
@Immutable
internal class SettingsColors(
    val dark: Boolean,
    val accent: Color,
) {
    val background = if (dark) Color(0xFF1E1E1E) else Color(0xFFF3F3F4)
    val sidebar = if (dark) Color(0xFF262626) else Color(0xFFE9E9EB)
    val sidebarLine = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.1f)
    val text = if (dark) Color(0xFFF2F2F4) else Color(0xFF1C1C1E)
    val muted = text.copy(alpha = if (dark) 0.55f else 0.6f)
    val card = Color.White.copy(alpha = if (dark) 0.05f else 0.7f)

    /** Around a card and between its rows. Zen's own is nearly invisible on a dark card. */
    val cardLine = if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.058f)
    val line = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val button = if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.07f)
    val onAccent = if (accent.luminance() > 0.4f) Color(0xFF1C1C1E) else Color.White
    val success = if (dark) Color(0xFF4AD466) else Color(0xFF2E9E44)
    val warning = if (dark) Color(0xFFF0B429) else Color(0xFFC47A00)
    val heart = if (dark) Color(0xFFFF5C8A) else Color(0xFFE0245E)
}

internal val LocalSettingsColors = staticCompositionLocalOf<SettingsColors> { error("No SettingsLook") }

internal val CARD_CORNER = 12.dp
internal val CardShape = RoundedCornerShape(CARD_CORNER)
internal val PaneShape = RoundedCornerShape(10.dp)
private val ButtonShape = RoundedCornerShape(8.dp)
private val FieldShape = RoundedCornerShape(6.dp)

/** How much is left of what can't be used now. */
internal const val DISABLED = 0.5f

@Composable
internal fun SettingsLook(content: @Composable () -> Unit) {
    val chrome = LocalChrome.current
    val colors = remember(chrome) { SettingsColors(chrome.dark, chrome.mark) }
    CompositionLocalProvider(LocalSettingsColors provides colors, LocalContentColor provides colors.text, content = content)
}

/** Only shows how it is: the whole row is what is touched. */
@Composable
internal fun Toggle(on: Boolean) {
    val colors = LocalSettingsColors.current
    val track by animateColorAsState(if (on) colors.accent else colors.button)
    val place by animateDpAsState(if (on) 20.dp else 4.dp)
    Box(
        Modifier.size(40.dp, 24.dp).background(track, CircleShape).border(1.dp, if (on) Color.Transparent else colors.line, CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = place).size(16.dp).background(if (on) colors.onAccent else colors.muted, CircleShape))
    }
}

/** The look of a button, for a row that is touched as a whole. */
@Composable
internal fun ButtonFace(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    end: @Composable () -> Unit = {},
) {
    val colors = LocalSettingsColors.current
    Row(
        modifier.heightIn(min = 34.dp).background(if (primary) colors.accent else colors.button, ButtonShape).padding(horizontal = 12.dp, vertical = 6.dp),
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f, fill = false), color = if (primary) colors.onAccent else colors.text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        end()
    }
}

@Composable
internal fun SettingsButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) = ButtonFace(
    text,
    modifier
        .minimumInteractiveComponentSize()
        .alpha(if (enabled) 1f else DISABLED)
        .clip(ButtonShape)
        .clickable(enabled, role = Role.Button, onClick = onClick),
    primary,
)

/** How something goes: a dot of its colour and a few words. */
internal enum class Mood { CALM, SUCCESS, WARNING }

@Composable
internal fun Dot(
    mood: Mood,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSettingsColors.current
    val color =
        when (mood) {
            Mood.CALM -> colors.muted
            Mood.SUCCESS -> colors.success
            Mood.WARNING -> colors.warning
        }
    Box(modifier.size(8.dp).background(color, CircleShape))
}

@Composable
internal fun Status(
    text: String,
    mood: Mood,
) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    // Next to the first line of the text.
    Dot(mood, Modifier.padding(top = 6.dp))
    Text(text, color = LocalSettingsColors.current.muted, fontSize = 13.sp)
}

/** A window over the settings; its [buttons] stand at the end of the last line. */
@Composable
internal fun SettingsDialog(
    title: String,
    onClose: () -> Unit,
    buttons: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    val colors = LocalSettingsColors.current
    CompositionLocalProvider(LocalContentColor provides colors.text) {
        Column(
            Modifier
                .imePadding()
                .padding(20.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.background)
                .border(1.dp, colors.sidebarLine, RoundedCornerShape(16.dp))
                .padding(20.dp),
            Arrangement.spacedBy(16.dp),
        ) {
            Text(title, Modifier.semantics { heading() }, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp), content = content)
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) { buttons() }
        }
    }
}

/** A line to type in, with its [label] above and what is wrong with it, or else a [hint], below. With [onDone] it is the last one. */
@Composable
internal fun SettingsField(
    typed: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    hint: String? = null,
    problem: String? = null,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    onDone: (() -> Unit)? = null,
) {
    val colors = LocalSettingsColors.current
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) Text(label, fontSize = 14.sp)
        BasicTextField(
            typed,
            modifier.fillMaxWidth().semantics {
                contentDescription = label.ifEmpty { placeholder }
                if (problem != null) error(problem)
            },
            textStyle = TextStyle(colors.text, 15.sp),
            keyboardOptions = keyboard.merge(KeyboardOptions(imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done)),
            onKeyboardAction = { next -> if (onDone == null) next() else onDone() },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colors.accent),
            decorator = { field ->
                Box(
                    Modifier
                        .heightIn(min = 44.dp)
                        .background(colors.button, FieldShape)
                        .border(1.dp, if (problem != null) colors.warning else colors.line, FieldShape)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (typed.text.isEmpty()) Text(placeholder, color = colors.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        (problem ?: hint)?.let { Text(it, color = if (problem != null) colors.warning else colors.muted, fontSize = 13.sp) }
    }
}
