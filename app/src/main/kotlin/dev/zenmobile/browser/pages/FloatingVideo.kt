package dev.zenmobile.browser.pages

import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.zenmobile.browser.R
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.ContentDelegate
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.PictureInPictureController.SessionPictureInPicture

private const val TAG = "FloatingVideo"

/** Android may silently refuse to open a window once the user is in another app. */
private const val OPEN_MS = 5_000L

/**
 * The video that plays in a small window over everything, while the user looks at other pages or is in
 * other apps. It goes on playing in its page: the window has a session of its own with a copy of what
 * is seen. There is one at a time. Main thread only.
 */
@OptIn(ExperimentalGeckoViewApi::class)
class FloatingVideo internal constructor(
    private val pages: Pages,
    /** Opens a [Window]. */
    private val open: () -> Unit,
) {
    /** Few phones have no such windows. */
    val possible = pages.context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** The small window itself. */
    interface Window {
        fun show(copy: GeckoSession)

        /** Whether the video plays, or how wide it is, isn't as it was. */
        fun changed()

        /** Closes it without calling back. */
        fun close()
    }

    /** The page the video is in. Observable by Compose. */
    internal var source by mutableStateOf<Page?>(null)
        private set

    /** Gecko was asked for the video of a page, and isn't done with it yet. */
    private class Request(
        val page: Page,
        var byItself: Boolean,
    ) {
        /** Not any more when the user came back, asked for another one, or has got it. */
        var wanted = true
    }

    /** At most one for each page: what Gecko answers doesn't tell which it was. */
    private val requests = mutableListOf<Request>()
    private val main = Handler(Looper.getMainLooper())
    private var copy: GeckoSession? = null
    private var window: Window? = null

    /** The video went to the window because its tab was left: it comes back with the tab too. */
    private var byItself = false

    /** Whether there is one of this tab. Observable by Compose. */
    fun isFrom(tabId: String): Boolean = source?.tabId == tabId

    /** Shows the video of a page in the window, or takes it back to the page. */
    fun toggle(page: Page) {
        if (page === source) close() else ask(page, byItself = false)
    }

    /** A page that is left while its video plays. */
    internal fun left(page: Page) {
        if (possible && page !== source && requests.none { it.page === page && it.wanted }) ask(page, byItself = true)
    }

    internal fun cameBack(page: Page) {
        if (page === source && byItself) close()
        requests.forEach { if (it.page === page && it.byItself) it.wanted = false }
    }

    /** The page has to go on as if it was on screen: many stop their video when it isn't. */
    internal fun keeps(page: Page): Boolean = page === source || requests.any { it.page === page }

    internal fun listen(page: Page) =
        page.session.setPictureInPictureDelegate(
            object : SessionPictureInPicture.Delegate {
                override fun onEnterPictureInPicture(
                    session: GeckoSession,
                    placementToken: String,
                ) = found(page, placementToken)

                override fun onExitPictureInPicture(session: GeckoSession) {
                    if (page === source) close(tellGecko = false)
                }
            },
        )

    private fun ask(
        page: Page,
        byItself: Boolean,
    ) {
        requests.forEach { it.wanted = false }
        requests.firstOrNull { it.page === page }?.let {
            it.wanted = true
            it.byItself = byItself
            return
        }
        val request = Request(page, byItself).also(requests::add)
        page.session.sessionPictureInPicture.run {
            setKeepActive(true)
            request().accept({ done(request) }) {
                Log.w(TAG, "No small window", it)
                done(request)
            }
        }
    }

    /** If there was a video, it is in the window by now. */
    private fun done(request: Request) {
        if (!requests.remove(request)) return
        release(request.page)
        if (request.wanted && !request.byItself) pages.say(R.string.pages_no_video)
    }

    /** A page may also ask by itself, but only one the user looks at. */
    private fun found(
        page: Page,
        token: String,
    ) {
        val request = requests.firstOrNull { it.page === page }
        if (token.isEmpty() || !(request?.wanted ?: pages.isShown(page.tabId))) {
            page.session.sessionPictureInPicture.exit()
            return
        }
        val before = source
        if (before != null && before !== page) before.session.sessionPictureInPicture.exit()
        source = page
        byItself = request?.byItself == true
        request?.wanted = false
        if (before != null && before !== page) release(before)
        page.session.sessionPictureInPicture.setKeepActive(true)

        val old = copy
        val new = GeckoSession(GeckoSessionSettings.Builder(page.session.settings).pictureInPictureToken(token).build())
        new.contentDelegate = Copied()
        new.open(pages.runtime)
        copy = new
        val window = window
        if (window != null) {
            window.show(new)
        } else {
            open()
            main.postDelayed({ if (this.window == null && copy === new) close() }, OPEN_MS)
        }
        old?.close()
    }

    /** What is to be shown in a window that has just opened; null when it isn't needed any more. */
    internal fun opened(window: Window): GeckoSession? {
        val copy = copy ?: return null
        this.window?.close()
        this.window = window
        return copy
    }

    /** The window is gone, whatever the reason. */
    internal fun gone(window: Window) {
        if (window !== this.window) return
        this.window = null
        close()
    }

    /** The user closed the window: the video isn't wanted any more. */
    internal fun dismiss() {
        source?.pause()
        close()
    }

    /** Android doesn't let the window be small. Whoever only went to another tab isn't taken back for that. */
    internal fun refused() = if (byItself) close() else expand()

    /** The user wants to see the video in its page. */
    internal fun expand() {
        val tab = source?.tabId ?: return
        close()
        pages.owner.onTabWanted(tab)
    }

    internal fun changed(page: Page) {
        if (page === source) window?.changed()
    }

    /** What was in the page is gone. */
    internal fun ended(page: Page) {
        if (requests.removeAll { it.page === page }) release(page)
        if (page === source) close()
    }

    /** The video goes on in its page only. */
    private fun close(tellGecko: Boolean = true) {
        val page = source ?: return
        source = null
        if (tellGecko && page.session.isOpen) page.session.sessionPictureInPicture.exit()
        // The view lets go of the copy first.
        window?.close()
        window = null
        copy?.close()
        copy = null
        release(page)
    }

    private fun release(page: Page) {
        if (keeps(page)) return
        val left = page.session.sessionPictureInPicture.setKeepActive(false)
        page.tellShown()
        // The browser itself isn't on screen, and its view won't say so again.
        if (left) page.session.setActive(false)
    }

    private inner class Copied : ContentDelegate {
        override fun onKill(session: GeckoSession) = lost(session)

        override fun onCrash(session: GeckoSession) = lost(session)

        private fun lost(session: GeckoSession) {
            if (session === copy) close()
        }
    }
}
