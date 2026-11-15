package org.schabi.newpipe.enhancements.queueguard

import android.content.Context
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import org.schabi.newpipe.App
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.player.PlayerService
import org.schabi.newpipe.player.helper.PlayerHolder
import org.schabi.newpipe.player.playqueue.PlayQueue
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.SparseItemUtil

// Android glue between the plain-Kotlin controller and upstream (plan 3.3). Every effect reuses
// upstream code: the long-press entries' own actions and NavigationHelper.

/** The switch "Ask before replacing the queue", read from the default shared preferences on every call. */
internal object PrefsGuardSettings : GuardSettings {
    override fun askBeforeReplacing(): Boolean {
        val app = App.getApp()
        return PreferenceManager.getDefaultSharedPreferences(app)
            .getBoolean(app.getString(R.string.enh_queue_guard_ask_key), ASK_BEFORE_REPLACING_DEFAULT)
    }
}

/** The one record of the process: written by [QueueGuard.noteAutoQueued], read by [HolderPlayerStateSource]. */
internal val autoQueuedRecord = AutoQueuedRecord()

/** The player as [PlayerHolder] sees it. */
internal object HolderPlayerStateSource : PlayerStateSource {
    override fun current(): PlayerState {
        val holder = PlayerHolder.getInstance()
        val kind = when (holder.type) {
            PlayerService.PlayerType.VIDEO -> PlayerKind.MAIN
            PlayerService.PlayerType.AUDIO -> PlayerKind.BACKGROUND
            PlayerService.PlayerType.POPUP -> PlayerKind.POPUP
            null -> null
        }
        val queue = holder.player?.playQueue
        val current = queue?.item
        // By index, not by iterating the list: hook Q1 can append on another thread meanwhile.
        val uuids = if (queue == null) {
            emptyList()
        } else {
            (0 until queue.size()).mapNotNull { queue.getItem(it)?.uuid }
        }
        return PlayerState(
            kind = kind,
            queueSize = holder.queueSize,
            currentServiceId = current?.serviceId ?: -1,
            currentUrl = current?.url,
            autoQueuedCount = autoQueuedRecord.countIn(uuids),
        )
    }
}

/** The tap actions of [item] in [fragment]: today's tap is [replay], the others are long-press entries. */
internal class FragmentTapActions(
    private val fragment: Fragment,
    private val item: StreamInfoItem,
    private val replay: Runnable,
) : TapActions {
    override fun openAsToday() = replay.run()

    // What upstream's long-press entries of the same names do for one video (StreamAction.kt),
    // without their visibility test: the dialog decides which of them it offers.
    override fun enqueue() = withQueue { context, queue -> NavigationHelper.enqueueOnPlayer(context, queue) }

    override fun enqueueNext() = withQueue { context, queue -> NavigationHelper.enqueueNextOnPlayer(context, queue) }

    override fun startInBackground() =
        withQueue { context, queue -> NavigationHelper.playOnBackgroundPlayer(context, queue, true) }

    override fun startInPopup() = withQueue { context, queue -> NavigationHelper.playOnPopupPlayer(context, queue, true) }

    private fun withQueue(play: (Context, SinglePlayQueue) -> Unit) {
        val context = fragment.requireContext()
        SparseItemUtil.fetchItemInfoIfSparse(context, item) { queue -> play(context, queue) }
    }
}

/** The list actions of a play button that would play [queue]: today's press is [asToday]. */
internal class QueueListActions(
    private val context: Context,
    private val queue: PlayQueue,
    private val asToday: Runnable,
) : ListActions {
    override fun playAsToday() = asToday.run()

    override fun enqueueAll() = NavigationHelper.enqueueOnPlayer(context, queue)

    /**
     * Upstream's "enqueue next" moves only the last video of a list behind the current one, so the list is
     * appended to the player's own queue and then moved behind its current item, one move per video.
     */
    override fun enqueueAllNext() {
        val target = PlayerHolder.getInstance().player?.playQueue
        if (target == null) {
            NavigationHelper.enqueueNextOnPlayer(context, queue)
            return
        }
        Toast.makeText(context, R.string.enqueued_next, Toast.LENGTH_SHORT).show()
        target.append(queue.streams)
        for (move in movesForPlayNext(target.size(), queue.streams.size, target.index)) {
            target.move(move.from, move.to)
        }
    }
}
