package org.schabi.newpipe.enhancements.refreshqueue

/** The messages a page shows for a request made while a refresh runs. */
enum class QueueMessage { WAITS_BEHIND, WAITS, ALREADY_RUNNING, ALREADY_WAITING, ALL_IS_WAITING }

/** [name]: the feed that is refreshed first, for [QueueMessage.WAITS_BEHIND] only. */
data class NoticeText(val message: QueueMessage, val name: String?)

object QueueTexts {
    /** The message for [outcome]; `null` for a start. [nameOf] gives a feed's name if it is known. */
    fun notice(outcome: Outcome, nameOf: (Long) -> String?): NoticeText? = when (outcome) {
        is Outcome.Starts -> null
        is Outcome.Waits -> {
            val name = outcome.behind?.let { nameOf(it.groupId) }?.takeIf { it.isNotEmpty() }
            if (name != null) NoticeText(QueueMessage.WAITS_BEHIND, name) else NoticeText(QueueMessage.WAITS, null)
        }
        is Outcome.AlreadyRunning -> NoticeText(QueueMessage.ALREADY_RUNNING, null)
        is Outcome.AlreadyWaiting -> NoticeText(QueueMessage.ALREADY_WAITING, null)
        is Outcome.AllIsWaiting -> NoticeText(QueueMessage.ALL_IS_WAITING, null)
    }

    /** Whether the skipped message says "nothing refreshed": every channel of the feed was skipped. */
    fun nothingRefreshed(report: EndReport): Boolean = report.nothingLoaded
}
