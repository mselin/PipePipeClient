package org.schabi.newpipe.enhancements.refreshqueue

/** One asked-for refresh of a feed. [forced] set: "Refresh anyway" for exactly these channels. */
data class Request(val groupId: Long, val forced: List<Long>? = null) {
    companion object {
        /** `FeedGroupEntity.GROUP_ALL_ID`. */
        const val ALL = -1L
    }
}

/** What became of a request that reached the service. */
sealed class Outcome {
    /** Nothing was running: it starts, as without this feature. */
    object Starts : Outcome()

    /** Kept. [behind]: the running refresh, or `null` between two refreshes. */
    data class Waits(val behind: Request?) : Outcome()
    object AlreadyRunning : Outcome()
    object AlreadyWaiting : Outcome()

    /** Not kept: a refresh of "All" is waiting and will include this feed. */
    object AllIsWaiting : Outcome()
}

/** The outcome of a request, for the page of the feed that asked. */
data class Notice(val request: Request, val outcome: Outcome)

/**
 * The refreshes that wait for the running one, in the order they were asked for.
 *
 * Not synchronised: every call is made on the main thread (the service's `onStartCommand`,
 * its end callbacks and its receiver, and the feed pages).
 */
class RefreshQueue {
    var running: Request? = null
        private set

    private val waitingRequests = ArrayList<Request>()
    val waiting: List<Request> get() = waitingRequests.toList()

    /** Raised by every change, so that pages can redraw. */
    var version: Long = 0L
        private set

    private val notices = HashMap<Long, Notice>()
    private val listeners = ArrayList<(Long) -> Unit>()

    /** [listener] is called with the new [version] after every change. */
    fun onChange(listener: (Long) -> Unit) {
        listeners.add(listener)
    }

    private fun changed() {
        version++
        for (listener in listeners.toList()) listener(version)
    }

    /**
     * A start reached the service. [busy]: the service has a refresh in progress (also during
     * the wait between two refreshes).
     */
    fun arrived(request: Request, busy: Boolean): Outcome {
        val outcome = when {
            !busy -> {
                running = request
                Outcome.Starts
            }
            request == running -> Outcome.AlreadyRunning
            request in waitingRequests -> Outcome.AlreadyWaiting
            request.forced == null && request.groupId != Request.ALL && Request(Request.ALL) in waitingRequests ->
                Outcome.AllIsWaiting
            else -> {
                val behind = running
                waitingRequests.add(request)
                Outcome.Waits(behind)
            }
        }
        if (outcome != Outcome.Starts) notices[request.groupId] = Notice(request, outcome)
        changed()
        return outcome
    }

    /** The running refresh has ended; nothing is running until the next start arrives. */
    fun ended() {
        running = null
        changed()
    }

    /** Removes and returns the request to start next, or `null`. */
    fun next(): Request? {
        val head = if (waitingRequests.isEmpty()) null else waitingRequests.removeAt(0)
        changed()
        return head
    }

    /** Cancel: drops every waiting request. The running refresh is ended by the loader. */
    fun cancel() {
        waitingRequests.clear()
        changed()
    }

    fun isWaiting(groupId: Long): Boolean = waitingRequests.any { it.groupId == groupId }

    /** The last outcome other than [Outcome.Starts] of a request for [groupId]; once. */
    fun takeNotice(groupId: Long): Notice? = notices.remove(groupId)

    companion object {
        @JvmField
        val app = RefreshQueue()
    }
}
