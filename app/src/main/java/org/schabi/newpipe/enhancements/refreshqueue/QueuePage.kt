package org.schabi.newpipe.enhancements.refreshqueue

import android.content.Context
import androidx.fragment.app.Fragment
import androidx.lifecycle.MutableLiveData
import com.google.android.material.snackbar.Snackbar
import org.schabi.newpipe.R

/** Glue: the two calls from `FeedFragment`. Main thread. */
object QueuePage {
    private val versions = MutableLiveData<Long>().also { live ->
        RefreshQueue.app.onChange { live.value = it }
    }

    /** Names of the feeds whose pages were opened in this process, for the messages. */
    private val names = HashMap<Long, String>()

    /**
     * Binds a feed page to the queue for the life of its view: on every change [redraw] runs
     * (the page's line above the list), and a notice for this feed is shown.
     */
    @JvmStatic
    fun bind(fragment: Fragment, groupId: Long, groupName: String, redraw: () -> Unit) {
        names[groupId] = groupName.ifEmpty { fragment.getString(R.string.fragment_feed_title) }
        versions.observe(fragment.viewLifecycleOwner) {
            if (fragment.view == null) return@observe
            redraw()
            if (fragment.isResumed) showNotice(fragment, groupId)
        }
    }

    private fun showNotice(fragment: Fragment, groupId: Long) {
        val view = fragment.view ?: return
        val notice = RefreshQueue.app.takeNotice(groupId) ?: return
        val text = QueueTexts.notice(notice.outcome) { names[it] } ?: return
        val context = view.context
        val message = when (text.message) {
            QueueMessage.WAITS_BEHIND -> context.getString(R.string.enh_refresh_queue_waits_behind, text.name)
            QueueMessage.WAITS -> context.getString(R.string.enh_refresh_queue_waits)
            QueueMessage.ALREADY_RUNNING -> context.getString(R.string.enh_refresh_queue_already_running)
            QueueMessage.ALREADY_WAITING -> context.getString(R.string.enh_refresh_queue_already_waiting)
            QueueMessage.ALL_IS_WAITING -> context.getString(R.string.enh_refresh_queue_all_waiting)
        }
        // no suitable parent view: no message
        runCatching { Snackbar.make(view, message, Snackbar.LENGTH_LONG).show() }
    }

    /** The text for the line above the list while this feed waits, else `null`. */
    @JvmStatic
    fun waitingLine(context: Context, groupId: Long): CharSequence? =
        if (RefreshQueue.app.isWaiting(groupId)) context.getString(R.string.enh_refresh_queue_line_waiting) else null
}
