package dev.zenmobile.browser.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import dev.zenmobile.browser.ui.SavedPages.Completion

/**
 * The rest of the address that is being typed in a field, shown after it. On desktop it is added
 * as selected text; a phone's keyboard would lose its place then, so it is only drawn until the user takes it.
 */
@Stable
internal class AddressCompletion(private val state: TextFieldState) {
    /** Where to look for it; null until that is ready. */
    var pages by mutableStateOf<SavedPages?>(null)

    /** After something was deleted or an address was pasted the user doesn't want it, until more is typed. */
    private var wanted by mutableStateOf(false)

    /** Where the text is, as it was drawn last. */
    var layout: () -> TextLayoutResult? = { null }

    /** How far that has moved: a long address doesn't fit in the field. */
    val scroll = ScrollState(0)

    val current: Completion? get() = of(state.text.toString(), state.selection)

    private fun of(
        typed: String,
        selection: TextRange,
    ): Completion? = if (wanted && selection == TextRange(typed.length)) pages?.complete(typed) else null

    /** Makes it a part of what was typed, to go on from there. Returns whether there was any. */
    fun take(): Boolean {
        val whole = current?.text?.takeIf { it.length > state.text.length } ?: return false
        state.setTextAndPlaceCursorAtEnd(whole)
        return true
    }

    /** Whether something is at [x] in the field that wasn't typed. */
    fun isAt(x: Float): Boolean {
        val typed = state.text.length
        val drawn = layout()?.takeIf { typed > 0 && it.layoutInput.text.length > typed } ?: return false
        return x + scroll.value > drawn.getHorizontalPosition(typed, usePrimaryDirection = true)
    }

    /** For what is typed in the field. */
    val input =
        InputTransformation {
            val before = originalText.toString()
            val after = asCharSequence().toString()
            if (before == after) return@InputTransformation
            val shown = of(before, originalSelection)
            val deleted = isDeletion(before, originalSelection, after)
            wanted = !deleted && !isPasted(before, originalSelection, after)
            // The first press only takes away what wasn't typed.
            if (deleted && shown != null && shown.text.length > before.length && before.startsWith(after)) revertAllChanges()
        }

    /** Draws it in the field. */
    fun output(style: SpanStyle) =
        OutputTransformation {
            val typed = length
            val whole = of(asCharSequence().toString(), selection)?.text.orEmpty()
            if (whole.length > typed) {
                append(whole.substring(typed))
                addStyle(style, typed, length)
            }
        }

    companion object {
        /** Text that is replaced by a shorter one was still typed. */
        internal fun isDeletion(
            before: String,
            selection: TextRange,
            after: String,
        ): Boolean = if (selection.collapsed) after.length < before.length else after == before.removeRange(selection.min, selection.max)

        /** An address that came at once is what the user wants already. A word the keyboard offers comes so too, but there is no slash in it. */
        internal fun isPasted(
            before: String,
            selection: TextRange,
            after: String,
        ): Boolean = after.length - (before.length - selection.length) > 1 && '/' in after
    }
}

/** A tap after what was typed takes the completion, as does going there with a key. */
internal fun Modifier.taking(completion: AddressCompletion): Modifier =
    onPreviewKeyEvent { event -> event.type == KeyEventType.KeyDown && (event.key == Key.DirectionRight || event.key == Key.MoveEnd) && completion.take() }
        .pointerInput(completion) {
            awaitEachGesture {
                // Before the field, which would put the cursor where the finger is.
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                // A longer press is for its menu.
                val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation(PointerEventPass.Initial) }
                if (up != null && completion.isAt(up.position.x) && completion.take()) up.consume()
            }
        }
