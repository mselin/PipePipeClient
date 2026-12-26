package org.schabi.newpipe.enhancements.refreshqueue

import android.app.Service
import android.content.Context
import android.content.Intent
import androidx.core.app.ServiceCompat
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.enhancements.refreshcooldown.SkipReports
import org.schabi.newpipe.local.feed.service.FeedLoadService

/** Glue: the four calls from `FeedLoadService`. Main thread. */
object QueueService {
    private fun requestOf(intent: Intent) = Request(
        intent.getLongExtra(FeedLoadService.EXTRA_GROUP_ID, FeedGroupEntity.GROUP_ALL_ID),
        intent.getLongArrayExtra(SkipReports.EXTRA_FORCED)?.toList()
    )

    private fun intentOf(context: Context, request: Request): Intent =
        Intent(context, FeedLoadService::class.java).putExtra(FeedLoadService.EXTRA_GROUP_ID, request.groupId).apply {
            request.forced?.let { putExtra(SkipReports.EXTRA_FORCED, it.toLongArray()) }
        }

    /** A start reached the service; [busy]: it has a refresh in progress and upstream will drop the start. */
    @JvmStatic
    fun arrived(intent: Intent, busy: Boolean) {
        RefreshQueue.app.arrived(requestOf(intent), busy)
    }

    /**
     * The running refresh has ended. `false`: nothing waits, the service stops as upstream does.
     * `true`: the service stays; after a short pause, in which the page on screen gets the end,
     * [restart] is called with the next request's intent.
     */
    @JvmStatic
    fun continueWith(service: Service, restart: (Intent) -> Unit): Boolean {
        val queue = RefreshQueue.app
        queue.ended()
        if (queue.waiting.isEmpty()) return false
        endPause(END_PAUSE_MILLIS, AndroidSchedulers.mainThread())
            .subscribe {
                val next = queue.next()
                if (next != null) {
                    restart(intentOf(service, next))
                } else {
                    // emptied during the pause: stop the way FeedLoadService.stopService() does
                    ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    service.stopSelf()
                }
            }
        return true
    }

    /** The notification's line about waiting requests, or `null`. */
    @JvmStatic
    fun waitingText(context: Context): CharSequence? {
        val count = RefreshQueue.app.waiting.size
        return if (count == 0) null
        else context.resources.getQuantityString(R.plurals.enh_refresh_queue_notification_waiting, count, count)
    }

    /** Cancel was pressed: nothing that waits is started. */
    @JvmStatic
    fun cancelled() = RefreshQueue.app.cancel()
}
