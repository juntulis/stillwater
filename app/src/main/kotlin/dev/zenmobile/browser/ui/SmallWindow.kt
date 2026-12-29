package dev.zenmobile.browser.ui

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.content.ContextCompat
import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.R
import dev.zenmobile.browser.pages.Page
import dev.zenmobile.browser.pages.VideoSize
import dev.zenmobile.browser.tr

/** Android's picture-in-picture for an activity: shaped as its video, with a button to stop it and to go on. */
internal class SmallWindow(
    private val activity: ComponentActivity,
    onButton: () -> Unit,
) {
    private val name = "${activity.packageName}.${activity.javaClass.simpleName}.PLAY"
    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) = onButton()
        }

    init {
        ContextCompat.registerReceiver(activity, receiver, IntentFilter(name), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun release() = activity.unregisterReceiver(receiver)

    /** Entered [byItself] when the user leaves the activity, on phones that can do that. */
    fun params(
        page: Page?,
        byItself: Boolean,
    ): PictureInPictureParams {
        val video = page?.video ?: VideoSize.USUAL
        val (width, height) = video.shape
        val playing = page?.playing == true
        val text = if (playing) tr("Pause", "Stabdyti") else tr("Play", "Groti")
        val icon = Icon.createWithResource(activity, if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        val pressed = PendingIntent.getBroadcast(activity, 0, Intent(name).setPackage(activity.packageName), PendingIntent.FLAG_IMMUTABLE)
        val params = PictureInPictureParams.Builder().setAspectRatio(Rational(width, height)).setActions(listOf(RemoteAction(icon, text, text, pressed)))
        place(video)?.let(params::setSourceRectHint)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) params.setAutoEnterEnabled(byItself)
        return params.build()
    }

    /** Where the video is while it has the whole screen: the window grows out of there. */
    private fun place(video: VideoSize): Rect? {
        val (width, height) = activity.window.decorView.run { width to height }
        if (width == 0 || height == 0) return null
        val (across, down) = video.shape
        val scale = minOf(width.toFloat() / across, height.toFloat() / down)
        val left = ((width - across * scale) / 2).toInt()
        val top = ((height - down * scale) / 2).toInt()
        return Rect(left, top, width - left, height - top)
    }
}

/**
 * A video that has the whole screen goes on in a small window when the user leaves the browser, if they
 * want so. Returns whether the browser is in it now: then there is only room for the page.
 */
@Composable
internal fun inSmallWindow(browser: Browser): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    if (!browser.pages.video.possible) return false
    val page = browser.peekPage ?: browser.page
    val current by rememberUpdatedState(page)
    val window = remember(activity) { SmallWindow(activity) { current?.playOrPause() } }
    var inside by remember(activity) { mutableStateOf(activity.isInPictureInPictureMode) }
    val ready = page != null && page.fullscreen && page.video != null && page.playing && browser.settings.floatFromApp
    val leaves by rememberUpdatedState(ready)
    DisposableEffect(activity) {
        val changed =
            Consumer<PictureInPictureModeChangedInfo> {
                inside = it.isInPictureInPictureMode
                // Closed by the user, and not made big again: the activity is stopped by then.
                if (!inside && activity.lifecycle.currentState == Lifecycle.State.CREATED) current?.pause()
            }
        val leaving =
            Runnable {
                if (leaves && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) activity.enterPictureInPictureMode(window.params(current, byItself = true))
            }
        activity.addOnPictureInPictureModeChangedListener(changed)
        activity.addOnUserLeaveHintListener(leaving)
        onDispose {
            activity.removeOnPictureInPictureModeChangedListener(changed)
            activity.removeOnUserLeaveHintListener(leaving)
            window.release()
        }
    }
    val playing = page?.playing
    val video = page?.video
    // Turned, the video is elsewhere.
    val size = LocalWindowInfo.current.containerSize
    LaunchedEffect(window, ready, playing, video, size) { activity.setPictureInPictureParams(window.params(page, ready)) }
    return inside
}
