package dev.zenmobile.browser.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.zenmobile.browser.tr
import dev.zenmobile.browser.ui.Icons
import dev.zenmobile.browser.ui.allIn
import dev.zenmobile.browser.ui.words
import kotlin.math.max
import kotlin.math.roundToInt

/** One line of a card. Its texts are known apart from how it looks, so that it can be searched for. */
internal class SettingRow(
    val title: String,
    val note: String? = null,
    /** What else it could be called; only the search sees it. */
    val words: String = "",
    val content: @Composable () -> Unit,
)

/** A button under a card. */
internal class CardButton(
    val title: String,
    val words: String,
    val enabled: Boolean,
    val onClick: () -> Unit,
)

internal class SettingCard(
    val title: String?,
    val rows: List<SettingRow>,
    /** Said between the title and the card. */
    val note: String? = null,
    val buttons: List<CardButton> = emptyList(),
)

/** Builds the cards of a pane or of a page inside it. What they read is observed, so they are always up to date. */
internal class Cards {
    val made = mutableListOf<SettingCard>()

    /** A card without rows and buttons isn't shown. */
    fun card(
        title: String? = null,
        note: String? = null,
        rows: CardRows.() -> Unit,
    ) {
        val card = CardRows().apply(rows)
        if (card.made.isNotEmpty() || card.buttons.isNotEmpty()) made += SettingCard(title, card.made, note, card.buttons)
    }
}

internal class CardRows {
    val made = mutableListOf<SettingRow>()
    val buttons = mutableListOf<CardButton>()

    /** A line that looks its own way. */
    fun row(
        title: String,
        note: String? = null,
        words: String = "",
        content: @Composable () -> Unit,
    ) {
        made += SettingRow(title, note, words, content)
    }

    /** One that refines the one above it is a [part] of that. */
    fun switch(
        title: String,
        on: Boolean,
        note: String? = null,
        words: String = "",
        enabled: Boolean = true,
        part: Boolean = false,
        onChange: (Boolean) -> Unit,
    ) = row(title, note, words) {
        Line(title, note, Modifier.toggleable(on, enabled, Role.Switch, onValueChange = onChange), enabled, part) { Toggle(on) }
    }

    /** One of several: a menu opens with all of them. */
    fun <T> choice(
        title: String,
        options: List<Pair<T, String>>,
        chosen: T,
        note: String? = null,
        words: String = "",
        enabled: Boolean = true,
        part: Boolean = false,
        onChoose: (T) -> Unit,
    ) = row(title, note, words + options.joinToString("") { " ${it.second}" }) {
        var open by remember { mutableStateOf(false) }
        Line(title, note, Modifier.clickable(enabled, role = Role.DropdownList) { open = true }, enabled, part) {
            Box {
                ButtonFace(options.firstOrNull { it.first == chosen }?.second.orEmpty(), AT_END) {
                    Icon(Icons.Unfold, null, Modifier.size(16.dp), tint = LocalSettingsColors.current.muted)
                }
                DropdownMenu(open, { open = false }, shape = CardShape, containerColor = LocalSettingsColors.current.sidebar) {
                    options.forEach { (value, name) ->
                        DropdownMenuItem(
                            { Text(name) },
                            {
                                open = false
                                onChoose(value)
                            },
                            trailingIcon = if (value == chosen) ({ Icon(Icons.Check, tr("Selected", "Pasirinkta"), Modifier.size(18.dp)) }) else null,
                        )
                    }
                }
            }
        }
    }

    /** Leads somewhere or does something: what, is told on its [button]. */
    fun action(
        title: String,
        button: String,
        note: String? = null,
        words: String = "",
        enabled: Boolean = true,
        primary: Boolean = false,
        mood: Mood? = null,
        onClick: () -> Unit,
    ) = row(title, note, "$words $button") {
        Line(title, note, Modifier.clickable(enabled, role = Role.Button, onClick = onClick), enabled, mood = mood) { ButtonFace(button, AT_END, primary) }
    }

    /** Only tells something. */
    fun fact(
        title: String,
        value: String,
        words: String = "",
    ) = row(title, words = "$words $value") {
        Line(title, null, Modifier.semantics(mergeDescendants = true) {}) { Text(value, color = LocalSettingsColors.current.muted, fontSize = 14.sp) }
    }

    /** Said in place of the rows that aren't there. */
    fun nothing(
        title: String,
        note: String? = null,
    ) = row(title, note) { Line(title, note, Modifier.semantics(mergeDescendants = true) {}, enabled = false) }

    /** For the whole card, under it. */
    fun button(
        title: String,
        words: String = "",
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) {
        buttons += CardButton(title, words, enabled, onClick)
    }
}

internal fun cards(build: Cards.() -> Unit): List<SettingCard> = Cards().apply(build).made

/** The rows and buttons that have every typed word in their texts or in the title of their card or [pane]; accents don't matter. */
internal fun List<SettingCard>.matching(
    typed: String,
    pane: String,
): List<SettingCard> {
    val words = words(typed)
    return mapNotNull { card ->
        val about = "$pane ${card.title.orEmpty()}"
        val rows = card.rows.filter { words.allIn("$about ${it.title} ${it.note.orEmpty()} ${it.words}") }
        val buttons = card.buttons.filter { words.allIn("$about ${it.title} ${it.words}") }
        if (rows.isEmpty() && buttons.isEmpty()) null else SettingCard(listOfNotNull(pane, card.title).joinToString(" · "), rows, card.note, buttons)
    }
}

/** A button or a menu at the end of a line leaves room for what it is about. */
private val AT_END =
    Modifier.layout { measurable, room ->
        val most = max(170.dp.roundToPx(), (room.maxWidth * 0.45f).roundToInt())
        val placeable = measurable.measure(room.constrain(Constraints(maxWidth = most)))
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/** What is at the [start], a title, what it means or how that goes, and something at the end. */
@Composable
internal fun Line(
    title: String,
    note: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    part: Boolean = false,
    mood: Mood? = null,
    start: (@Composable () -> Unit)? = null,
    end: @Composable () -> Unit = {},
) = Row(
    modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .padding(start = if (part) 32.dp else 16.dp, end = 16.dp, top = 9.dp, bottom = 9.dp)
        .alpha(if (enabled) 1f else DISABLED),
    Arrangement.spacedBy(12.dp),
    Alignment.CenterVertically,
) {
    start?.invoke()
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 15.sp)
        if (note != null) if (mood != null) Status(note, mood) else Note(note)
    }
    end()
}

@Composable
internal fun Note(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier, color = LocalSettingsColors.current.muted, fontSize = 13.sp)

private val GROUP_GAP = 24.dp
private val IN_GROUP = 10.dp

/** Groups one under another: a title, a note, a card and its buttons. Every row is an item of the list, so a card may be as long as it likes. */
@Composable
internal fun CardList(
    cards: List<SettingCard>,
    modifier: Modifier,
    padding: PaddingValues,
) = LazyColumn(modifier, contentPadding = padding) {
    cards.forEachIndexed { place, card ->
        item(contentType = "head") {
            Column(Modifier.fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = if (place == 0) 0.dp else GROUP_GAP)) {
                if (card.title != null) Text(card.title, Modifier.padding(bottom = IN_GROUP).semantics { heading() }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (card.note != null) Note(card.note, Modifier.padding(bottom = IN_GROUP))
            }
        }
        items(card.rows.size, contentType = { "row" }) { CardPart(first = it == 0, last = it == card.rows.lastIndex, card.rows[it].content) }
        if (card.buttons.isNotEmpty()) {
            item(contentType = "buttons") {
                FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(8.dp, Alignment.End)) {
                    card.buttons.forEach { SettingsButton(it.title, enabled = it.enabled, onClick = it.onClick) }
                }
            }
        }
    }
}

/** A card is drawn row by row: only its [first] and [last] ones have round corners. */
@Composable
private fun CardPart(
    first: Boolean,
    last: Boolean,
    content: @Composable () -> Unit,
) {
    val colors = LocalSettingsColors.current
    val top = if (first) CARD_CORNER else 0.dp
    val bottom = if (last) CARD_CORNER else 0.dp
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .background(colors.card)
            .drawWithContent {
                drawContent()
                // The edges a row doesn't have are drawn where the clip hides them.
                val corner = CARD_CORNER.toPx()
                val above = if (first) 0f else 2 * corner
                val below = if (last) 0f else 2 * corner
                val line = 1.dp.toPx()
                drawRoundRect(
                    colors.cardLine,
                    Offset(line / 2, line / 2 - above),
                    Size(size.width - line, size.height + above + below - line),
                    CornerRadius(corner),
                    Stroke(line),
                )
                if (!first) drawRect(colors.cardLine, size = Size(size.width, line))
            },
    ) { content() }
}
