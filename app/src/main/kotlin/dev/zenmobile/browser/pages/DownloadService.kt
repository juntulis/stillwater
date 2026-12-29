package dev.zenmobile.browser.pages

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.zenmobile.browser.Browser
import dev.zenmobile.browser.R
import dev.zenmobile.browser.percent

/**
 * Keeps the app working while files come, also when the user has left it, and shows how they go.
 * They don't depend on it: without it Android may just stop the app before they are here.
 */
class DownloadService : Service() {
    private val downloads: Downloads? get() = Browser.running?.downloads
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private var lastStart = 0
    private var isWaiting = false

    override fun onBind(intent: Intent?): IBinder? = null

    // Where Android doesn't know the type yet, `ServiceCompat` leaves it out.
    @SuppressLint("InlinedApi")
    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        lastStart = startId
        downloads?.service = this
        if (intent?.action == CANCEL) {
            downloads?.cancelAll()
            show()
            return START_NOT_STICKY
        }
        try {
            // Android ends the app if a service that was started so doesn't show itself, even when there is nothing to show any more.
            ServiceCompat.startForeground(this, GOING_ID, going(downloads?.going.orEmpty()), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: RuntimeException) {
            // The user has left the app meanwhile, or today's time for this is over.
            stop()
        }
        show()
        return START_NOT_STICKY
    }

    /** Android gives it six hours a day. */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) = stop()

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (downloads?.service === this) downloads?.service = null
    }

    /** Something is different in the list. Android ignores those who tell this too often. */
    internal fun changed() {
        if (isWaiting) return
        isWaiting = true
        main.postDelayed({
            isWaiting = false
            show()
        }, SHOW_MS)
    }

    private fun show() {
        val going = downloads?.takeIf { it.service === this }?.going.orEmpty()
        if (going.isEmpty()) stop() else notifications.notify(GOING_ID, going(going))
    }

    private fun stop() {
        if (downloads?.service === this) downloads?.service = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Not when it was started again meanwhile.
        stopSelf(lastStart)
    }

    /** Tells the user who is elsewhere now. */
    internal fun ended(download: Download) {
        val app = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        if (app.importance <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return
        val notification =
            notification(if (download.isDone) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
                .setContentTitle(download.name)
                .setContentText(getString(if (download.isDone) R.string.pages_download_here else R.string.pages_download_not_here))
                .setAutoCancel(true)
        notifications.notify(download.id, ENDED_ID, notification.build())
    }

    private fun going(all: List<Download>): Notification {
        val progress = all.progress()
        val cancel = PendingIntent.getService(this, 0, Intent(this, DownloadService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return notification(android.R.drawable.stat_sys_download)
            .setContentTitle(all.singleOrNull()?.name ?: getString(R.string.pages_downloads_going, all.size))
            .setContentText(if (progress != null) percent((progress * 100).toInt()) else Formatter.formatShortFileSize(this, all.sumOf { it.got }))
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            // Most files are here sooner than Android shows it then, in ten seconds.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .addAction(0, getString(if (all.size > 1) R.string.pages_download_cancel_all else R.string.pages_cancel), cancel)
            .build()
    }

    private fun notification(icon: Int): NotificationCompat.Builder {
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.pages_downloads), NotificationManager.IMPORTANCE_LOW))
        val app = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(icon).setContentIntent(app)
    }

    internal companion object {
        private const val CANCEL = "cancel"
        private const val CHANNEL = "downloads"
        private const val GOING_ID = 1
        private const val ENDED_ID = 2
        private const val SHOW_MS = 1_000L

        /** Android allows it only while the app is on screen; but a page may begin a file when the user has just left. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (_: IllegalStateException) {
                // It comes without the service then.
            }
        }
    }
}
