package dev.zenmobile.browser.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** An Essential is put to sleep by pulling its tile down: the icon goes after the finger, and the moon comes in its place. */
internal class SleepPull {
    /** How far it is: at 1 the moon stands where the icon was. */
    var part by mutableFloatStateOf(0f)
        private set
    private var settling: Job? = null

    /** Whether it has come all the way just now. Further down nothing moves, so that a little way back is enough to change one's mind. */
    fun by(amount: Float): Boolean {
        settling?.cancel()
        val before = part
        part = (part + amount).coerceIn(0f, 1f)
        return part == 1f && before < 1f
    }

    /** Let go at a [speed] in ways a second. */
    fun release(
        scope: CoroutineScope,
        speed: Float,
        onSleep: () -> Unit,
    ) = settle(scope) {
        if (isEnough(part, speed)) {
            slide(1f, 90)
            onSleep()
        }
        slide(0f, 260)
    }

    fun back(scope: CoroutineScope) = settle(scope) { slide(0f, 260) }

    private fun settle(
        scope: CoroutineScope,
        how: suspend () -> Unit,
    ) {
        settling?.cancel()
        settling = scope.launch { how() }
    }

    private suspend fun slide(
        to: Float,
        ms: Int,
    ) = animate(part, to, animationSpec = tween(ms)) { value, _ -> part = value }

    companion object {
        /** All the way, or some of it in a flick. */
        fun isEnough(
            part: Float,
            speed: Float,
        ): Boolean = part >= 1f || (part >= 0.4f && speed >= 10f)
    }
}

/** From the middle of a tile to where its icon can't be seen any more. */
private val WAY = 37.dp

/** Lets a tile be pulled down while it is [awake]. */
@Composable
internal fun Modifier.pulledToSleep(
    pull: SleepPull,
    awake: Boolean,
    onSleep: () -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val way = with(LocalDensity.current) { WAY.toPx() }
    // It may fall asleep by itself, under the finger.
    LaunchedEffect(awake) { if (!awake) pull.back(scope) }
    return draggable(
        rememberDraggableState { if (pull.by(it / way)) haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
        Orientation.Vertical,
        enabled = awake,
        onDragStopped = { pull.release(scope, it / way, onSleep) },
    )
}

/** What is on such a tile. The small handle tells that it is awake and can be pulled. */
@Composable
internal fun BoxScope.PulledTile(
    pull: SleepPull,
    awake: Boolean,
    content: @Composable () -> Unit,
) {
    val text = LocalChrome.current.text
    val handle by animateFloatAsState(if (awake) 1f else 0f, tween(200), label = "handle")
    Box(
        Modifier.matchParentSize().graphicsLayer {
            translationY = pull.part * WAY.toPx()
            alpha = 1f - pull.part
        },
        Alignment.Center,
    ) { content() }
    Icon(
        Icons.Sleep,
        null,
        Modifier.align(Alignment.Center).size(22.dp).graphicsLayer {
            translationY = (pull.part - 1f) * WAY.toPx()
            alpha = pull.part
        },
        tint = text,
    )
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp).size(14.dp, 3.dp).graphicsLayer { alpha = handle * (1f - pull.part) }.background(text.copy(alpha = 0.35f), CircleShape))
}
