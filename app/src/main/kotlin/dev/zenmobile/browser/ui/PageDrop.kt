package dev.zenmobile.browser.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.zenmobile.browser.model.Side

/** A tab dragged from the sidebar over the pages: where it would go. The screen tells where they are, the sidebar what is over them. */
class PageDrop {
    /** The pages, in the root's coordinates; null when nothing can be dropped there. */
    var area by mutableStateOf<Rect?>(null)

    /** Whether the split on screen is shown on its side: then sides mean others in the state. */
    var turned by mutableStateOf(false)

    /** Null while nothing is over the pages. */
    var over by mutableStateOf<Over?>(null)

    /** The side as it is seen; null is the middle. */
    data class Over(val side: Side?) {
        fun inState(turned: Boolean): Side? = if (turned) side?.turned() else side
    }

    /** What a finger at a place is over. */
    fun at(position: Offset): Over? =
        area?.takeIf { it.contains(position) }?.let { Over(Side.at((position.x - it.left) / it.width, (position.y - it.top) / it.height)) }
}
