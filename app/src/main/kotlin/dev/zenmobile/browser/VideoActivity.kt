package dev.zenmobile.browser

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import dev.zenmobile.browser.pages.FloatingVideo
import dev.zenmobile.browser.ui.SmallWindow
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/** Android's small window with the video of a page; see [FloatingVideo]. Made big again, it leads to the page. */
class VideoActivity : ComponentActivity(), FloatingVideo.Window {
    private lateinit var view: GeckoView
    private lateinit var small: SmallWindow

    /** Null when there is nothing to show: Android brought back only the window, or the video is over. */
    private var video: FloatingVideo? = null
    private var entered = false
    private var expanded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = GeckoView(this)
        setContentView(view)
        small = SmallWindow(this) { video?.source?.playOrPause() }
        val floating = Browser.running?.pages?.video
        val copy = floating?.opened(this) ?: return finish()
        video = floating
        addOnPictureInPictureModeChangedListener { if (!it.isInPictureInPictureMode) left() }
        show(copy)
    }

    override fun show(copy: GeckoSession) {
        view.releaseSession()
        view.setSession(copy)
        // Only now does Gecko put the video in it.
        copy.loadUri("about:blank")
        changed()
    }

    override fun changed() = setPictureInPictureParams(small.params(video?.source, byItself = true))

    override fun close() {
        video = null
        view.releaseSession()
        finish()
    }

    override fun onResume() {
        super.onResume()
        when {
            video == null -> Unit
            expanded -> expand()
            !entered -> {
                entered = true
                if (!enterPictureInPictureMode(small.params(video?.source, byItself = true))) {
                    Browser.running?.onPageMessage(getString(R.string.pages_no_small_window))
                    video?.refused()
                }
            }
        }
    }

    /** Closed by the user or made big again: only the first one stops the activity. */
    private fun left() {
        when (lifecycle.currentState) {
            Lifecycle.State.CREATED -> video?.dismiss()
            Lifecycle.State.RESUMED -> expand()
            else -> expanded = true
        }
    }

    private fun expand() {
        val video = video ?: return
        video.expand()
        startActivity(Intent(this, MainActivity::class.java))
    }

    override fun onDestroy() {
        super.onDestroy()
        small.release()
        video?.gone(this)
    }

    companion object {
        fun open(context: Context) = context.startActivity(Intent(context, VideoActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }
}
