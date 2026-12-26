package org.schabi.newpipe.enhancements.refreshqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** AC-6, AC-11 (plan sections 5 and 7): which message an outcome gets, and with which name. */
class QueueTextsTest {
    private val names = mapOf(1L to "Music", Request.ALL to "What's New")
    private val nameOf: (Long) -> String? = { names[it] }

    /** AC-6: kept, behind a feed whose name is known: the message names it. */
    @Test
    fun ac6_waitsBehindANamedFeed() {
        assertEquals(NoticeText(QueueMessage.WAITS_BEHIND, "Music"), QueueTexts.notice(Outcome.Waits(Request(1L)), nameOf))
        assertEquals(NoticeText(QueueMessage.WAITS_BEHIND, "What's New"), QueueTexts.notice(Outcome.Waits(Request(Request.ALL)), nameOf))
        assertEquals(
            "Refresh anyway of a feed is named like the feed",
            NoticeText(QueueMessage.WAITS_BEHIND, "Music"),
            QueueTexts.notice(Outcome.Waits(Request(1L, listOf(4L))), nameOf)
        )
    }

    /** AC-6: kept, but the running feed's name is not known, or the request came between two refreshes. */
    @Test
    fun ac6_waitsWithoutAName() {
        assertEquals(NoticeText(QueueMessage.WAITS, null), QueueTexts.notice(Outcome.Waits(Request(9L)), nameOf))
        assertEquals(NoticeText(QueueMessage.WAITS, null), QueueTexts.notice(Outcome.Waits(null), nameOf))
        assertEquals("an empty name is no name", NoticeText(QueueMessage.WAITS, null), QueueTexts.notice(Outcome.Waits(Request(1L))) { "" })
    }

    /** AC-6: the three "not kept" messages. */
    @Test
    fun ac6_notKept() {
        assertEquals(NoticeText(QueueMessage.ALREADY_RUNNING, null), QueueTexts.notice(Outcome.AlreadyRunning, nameOf))
        assertEquals(NoticeText(QueueMessage.ALREADY_WAITING, null), QueueTexts.notice(Outcome.AlreadyWaiting, nameOf))
        assertEquals(NoticeText(QueueMessage.ALL_IS_WAITING, null), QueueTexts.notice(Outcome.AllIsWaiting, nameOf))
    }

    /** AC-12: a start says nothing. */
    @Test
    fun ac12_aStartHasNoMessage() {
        assertNull(QueueTexts.notice(Outcome.Starts, nameOf))
    }

    /** AC-11: the "nothing refreshed" text when every channel was skipped, today's text when only some were. */
    @Test
    fun ac11_nothingRefreshedOnlyWhenEveryChannelWasSkipped() {
        assertEquals(true, QueueTexts.nothingRefreshed(EndReport(1L, listOf(1L, 2L), nothingLoaded = true)))
        assertEquals(false, QueueTexts.nothingRefreshed(EndReport(1L, listOf(1L, 2L), nothingLoaded = false)))
    }

    /** The five messages of plan section 5, and no other. */
    @Test
    fun theFiveMessages() {
        assertEquals(
            listOf("WAITS_BEHIND", "WAITS", "ALREADY_RUNNING", "ALREADY_WAITING", "ALL_IS_WAITING"),
            QueueMessage.values().map { it.name }
        )
    }
}
