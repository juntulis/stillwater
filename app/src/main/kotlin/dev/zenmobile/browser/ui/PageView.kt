package dev.zenmobile.browser.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.TextureView
import android.view.VelocityTracker
import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.children
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.zenmobile.browser.pages.HiddenSides
import dev.zenmobile.browser.pages.Page
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.PanZoomController
import org.mozilla.geckoview.PanZoomController.InputResultDetail

/**
 * The web page itself. Until a page has something to show, the [cover] is seen instead of a white flash.
 * [onTouched] is called before the page gets a touch. Usually the page is a surface under the window;
 * one [overlaid] on others is drawn in the window: slower, but it can fade and have round corners.
 * With a [pull] the sidebar can be swiped out over it.
 */
@Composable
internal fun PageView(
    page: Page,
    modifier: Modifier = Modifier,
    cover: Color = Color(0xFF1C1B1A),
    overlaid: Boolean = false,
    pull: SidebarPull? = null,
    onTouched: () -> Unit = {},
) {
    LifecycleStartEffect(page) {
        page.visible = true
        onStopOrDispose { page.visible = false }
    }
    AndroidView(
        factory = { TouchedView(it).apply { if (overlaid) drawInWindow() } },
        modifier = modifier,
        onRelease = { view -> (view.tag as? Page)?.detach(view) },
        update = { view ->
            view.onTouched = onTouched
            view.pull = pull
            val old = view.tag as? Page
            if (old !== page) {
                old?.detach(view)
                view.tag = page
            }
            page.attach(view, cover.toArgb())
        },
    )
}

private class TouchedView(context: Context) : GeckoView(context) {
    var onTouched: () -> Unit = {}

    /** For the next touch; one that has begun keeps what it had. */
    var pull: SidebarPull? = null
    private var pulling: PagePull? = null

    /** What Gecko draws into when it isn't a surface of its own, and how it hears about that. */
    private var texture: TextureView? = null
    private var gecko: TextureView.SurfaceTextureListener? = null

    fun drawInWindow() {
        setViewBackend(BACKEND_TEXTURE_VIEW)
        val texture = children.filterIsInstance<TextureView>().firstOrNull() ?: return
        val gecko = texture.surfaceTextureListener ?: return
        this.texture = texture
        this.gecko = gecko
        texture.surfaceTextureListener =
            object : TextureView.SurfaceTextureListener by gecko {
                // Gecko would take every picture it has drawn for a new surface and draw it again, 60 times a second.
                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
            }
    }

    /** Gecko can't draw into what it has. A texture doesn't give a new surface by itself. */
    override fun requestNewSurface() {
        val texture = texture ?: return super.requestNewSurface()
        post { texture.surfaceTexture?.let { gecko?.onSurfaceTextureAvailable(it, texture.width, texture.height) } }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            onTouched()
            (tag as? Page)?.touched()
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            pulling?.forget()
            pulling = pull?.let { PagePull(it, ViewConfiguration.get(context)) }
            (tag as? Page)?.onHiddenSides = pulling?.let { it::onHiddenSides }
        }
        return pulling?.onTouch(event, this) ?: super.onTouchEvent(event)
    }

    /** What the page would get without the sidebar. */
    fun toPage(event: MotionEvent) = super.onTouchEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // The volume and the like isn't about the page.
        if (event.action == KeyEvent.ACTION_DOWN && !event.isSystem) (tag as? Page)?.touched()
        return super.dispatchKeyEvent(event)
    }
}

/** One touch of a page, from the finger down to the last one up, that may become a [pull] of the sidebar. */
private class PagePull(
    private val pull: SidebarPull,
    sizes: ViewConfiguration,
) {
    private val gesture = PullGesture(pull.edge, 2f * sizes.scaledTouchSlop, ViewConfiguration.getLongPressTimeout().toLong())
    private val fastest = sizes.scaledMaximumFlingVelocity.toFloat()
    private var speed: VelocityTracker? = VelocityTracker.obtain()

    /** How fast the finger left if that was before the page answered. */
    private var left: Float? = null
    private var leftAt = 0L

    fun onTouch(
        event: MotionEvent,
        view: TouchedView,
    ): Boolean {
        speed?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture.down(event.x, event.y, event.eventTime)
                // One that has stopped has nobody to answer.
                val stopped = view.session?.isOpen != true
                view.onTouchEventForDetailResult(event).accept { answered(PullGesture.Asked.GECKO, stopped || (it != null && it.leavesSwipe(pull.edge))) }
                // Not every page can answer, and a busy one takes too long.
                view.postDelayed({ answered(PullGesture.Asked.PAGE, true) }, PAGE_ANSWERS_MS)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val before = gesture.phase
                val moved = gesture.move(event.x, event.y, event.eventTime)
                if (gesture.phase == PullGesture.Phase.SWIPED && before == PullGesture.Phase.UNSURE) {
                    // What only follows a finger sideways (touch-action) is known once it goes that way.
                    view.onTouchEventForDetailResult(event).accept { if (it != null && it.keptByPage()) answered(PullGesture.Asked.GECKO, false) }
                    return true
                }
                if (gesture.phase == PullGesture.Phase.PULLING) {
                    if (before == PullGesture.Phase.SWIPED) view.toPage(event, MotionEvent.ACTION_CANCEL)
                    pull.onMoved(moved)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                speed?.computeCurrentVelocity(1000, fastest)
                val last = if (event.actionMasked == MotionEvent.ACTION_UP) speed?.xVelocity ?: 0f else 0f
                if (gesture.phase == PullGesture.Phase.PULLING) pull.onReleased(last)
                if (gesture.phase == PullGesture.Phase.SWIPED) {
                    left = last
                    leftAt = SystemClock.uptimeMillis()
                }
                gesture.end()
                follow()
            }
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) recycle()
        return when (gesture.phase) {
            PullGesture.Phase.UNSURE, PullGesture.Phase.SWIPED, PullGesture.Phase.PAGE -> view.toPage(event)
            PullGesture.Phase.PULLING, PullGesture.Phase.DONE -> true
        }
    }

    /** What the page says about what is under the finger. */
    fun onHiddenSides(sides: HiddenSides) = answered(PullGesture.Asked.PAGE, !(if (pull.edge == SidebarEdge.LEFT) sides.left else sides.right))

    private fun answered(
        by: PullGesture.Asked,
        free: Boolean,
    ) {
        gesture.answered(by, free)
        follow()
    }

    /** The sidebar comes out by itself after a swipe that was over too soon to pull it, unless a stuck page answers much later. */
    private fun follow() {
        val speed = left ?: return
        val free = gesture.free ?: return
        left = null
        if (!free || SystemClock.uptimeMillis() - leftAt > TOO_LATE_MS) return
        pull.onMoved(gesture.along)
        pull.onReleased(speed)
    }

    /** Another touch has begun. */
    fun forget() {
        left = null
        recycle()
    }

    private fun recycle() {
        speed?.recycle()
        speed = null
    }

    private fun TouchedView.toPage(
        event: MotionEvent,
        action: Int,
    ) {
        val changed = MotionEvent.obtain(event)
        changed.action = action
        toPage(changed)
        changed.recycle()
    }

    /** The page as a whole doesn't move sideways, or already is at its very edge. */
    private fun InputResultDetail.leavesSwipe(edge: SidebarEdge): Boolean {
        val hidden = if (edge == SidebarEdge.LEFT) PanZoomController.SCROLLABLE_FLAG_LEFT else PanZoomController.SCROLLABLE_FLAG_RIGHT
        return !keptByPage() &&
            scrollableDirections() and hidden == 0 &&
            overscrollDirections() and PanZoomController.OVERSCROLL_FLAG_HORIZONTAL != 0
    }

    private fun InputResultDetail.keptByPage() = handledResult() == PanZoomController.INPUT_RESULT_HANDLED_CONTENT

    private companion object {
        const val PAGE_ANSWERS_MS = 250L
        const val TOO_LATE_MS = 1000L
    }
}
