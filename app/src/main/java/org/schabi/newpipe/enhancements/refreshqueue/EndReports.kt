package org.schabi.newpipe.enhancements.refreshqueue

import org.schabi.newpipe.enhancements.refreshcooldown.SkipReports

/** What a refresh of [groupId] skipped because of the cooldown. [nothingLoaded]: it loaded no channel at all. */
data class EndReport(val groupId: Long, val skipped: List<Long>, val nothingLoaded: Boolean) {
    val count: Int get() = skipped.size
}

/**
 * What each feed's last refresh skipped, one report per feed, so that the start of the next
 * feed's refresh does not take away the message of the one before.
 */
class EndReports(private val offerMillis: Long = SkipReports.OFFER_MILLIS) {
    private class Held(val report: EndReport, val publishedAt: Long)

    private val held = HashMap<Long, Held>()

    /** A new refresh of this feed: what its last one skipped is no longer offered. */
    @Synchronized
    fun clear(groupId: Long) {
        held.remove(groupId)
    }

    /** An empty [skipped] clears the feed's report. */
    @Synchronized
    fun publish(groupId: Long, skipped: List<Long>, loaded: Int, nowMillis: Long) {
        if (skipped.isEmpty()) {
            held.remove(groupId)
        } else {
            held[groupId] = Held(EndReport(groupId, skipped.toList(), loaded == 0), nowMillis)
        }
    }

    /** The report of [pageGroupId], once, while its offer lasts. */
    @Synchronized
    fun take(pageGroupId: Long, nowMillis: Long): EndReport? {
        val entry = held.remove(pageGroupId) ?: return null
        return if (nowMillis - entry.publishedAt <= offerMillis) entry.report else null
    }

    companion object {
        @JvmField
        val app = EndReports()
    }
}
