package org.schabi.newpipe.enhancements.refreshqueue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AC-1, AC-3, AC-4, AC-9, AC-12 (plan section 3): the queue and its rules, plain Kotlin.
 * `busy` is the service's own "a refresh is in progress".
 */
class RefreshQueueTest {
    private val all = Request(Request.ALL)
    private val a = Request(1L)
    private val b = Request(2L)
    private val c = Request(3L)

    private fun queueRunning(first: Request): RefreshQueue = RefreshQueue().also {
        assertEquals(Outcome.Starts, it.arrived(first, busy = false))
    }

    /** AC-12: with nothing running a request starts, nothing waits and no notice is left. */
    @Test
    fun ac12_nothingRunning_theRequestStarts() {
        val queue = RefreshQueue()
        assertNull(queue.running)

        assertEquals(Outcome.Starts, queue.arrived(a, busy = false))

        assertEquals(a, queue.running)
        assertEquals(emptyList<Request>(), queue.waiting)
        assertNull("a start is not announced", queue.takeNotice(a.groupId))
        assertFalse(queue.isWaiting(a.groupId))
    }

    /** AC-1: a request made while a refresh runs is kept, behind the running one. */
    @Test
    fun ac1_aRequestDuringARefreshWaits() {
        val queue = queueRunning(a)

        assertEquals(Outcome.Waits(a), queue.arrived(b, busy = true))

        assertEquals(a, queue.running)
        assertEquals(listOf(b), queue.waiting)
        assertTrue(queue.isWaiting(b.groupId))
        assertFalse("the running feed is not waiting", queue.isWaiting(a.groupId))
    }

    /** AC-1: requests start in the order they were made, one at a time. */
    @Test
    fun ac1_requestsStartInTheOrderTheyWereMade() {
        val queue = queueRunning(a)
        queue.arrived(c, busy = true)
        queue.arrived(b, busy = true)
        queue.arrived(all, busy = true)

        val order = ArrayList<Request>()
        while (true) {
            queue.ended()
            assertNull("between two refreshes none is running", queue.running)
            val next = queue.next() ?: break
            // the service restarts itself with the request: it arrives with busy == false
            assertEquals(Outcome.Starts, queue.arrived(next, busy = false))
            assertEquals(next, queue.running)
            order.add(next)
        }

        assertEquals(listOf(c, b, all), order)
        assertEquals(emptyList<Request>(), queue.waiting)
        assertNull(queue.running)
    }

    /** Plan section 4: a request that arrives between two refreshes is appended behind the waiting ones. */
    @Test
    fun ac1_aRequestBetweenTwoRefreshesIsAppended() {
        val queue = queueRunning(a)
        queue.arrived(b, busy = true)
        queue.ended()

        assertEquals("the ended feed can be asked for again", Outcome.Waits(null), queue.arrived(a, busy = true))
        assertEquals(listOf(b, a), queue.waiting)
        assertTrue("the head keeps waiting until it is started", queue.isWaiting(b.groupId))
    }

    /** AC-3: nothing is added when a refresh of the same feed is running or waiting. */
    @Test
    fun ac3_theSameFeedIsNotKeptTwice() {
        val queue = queueRunning(a)

        assertEquals(Outcome.AlreadyRunning, queue.arrived(a, busy = true))
        assertEquals(emptyList<Request>(), queue.waiting)

        queue.arrived(b, busy = true)
        assertEquals(Outcome.AlreadyWaiting, queue.arrived(b, busy = true))
        assertEquals(listOf(b), queue.waiting)
    }

    /** AC-3: nothing is added for a group when "All" is waiting; "All" itself is then already waiting. */
    @Test
    fun ac3_aGroupIsNotKeptWhenAllIsWaiting() {
        val queue = queueRunning(a)
        queue.arrived(all, busy = true)

        assertEquals(Outcome.AllIsWaiting, queue.arrived(b, busy = true))
        assertEquals(Outcome.AlreadyWaiting, queue.arrived(all, busy = true))
        assertEquals(listOf(all), queue.waiting)
    }

    /** AC-3: the running feed asked for again is "already running" even when "All" waits (rule 2 before rule 4). */
    @Test
    fun ac3_theRunningFeedIsAlreadyRunning_alsoWhenAllWaits() {
        val queue = queueRunning(a)
        queue.arrived(all, busy = true)

        assertEquals(Outcome.AlreadyRunning, queue.arrived(a, busy = true))
    }

    /** AC-3: a request for a group while "All" is running is kept. */
    @Test
    fun ac3_aGroupIsKeptWhileAllIsRunning() {
        val queue = queueRunning(all)

        assertEquals(Outcome.Waits(all), queue.arrived(b, busy = true))
        assertEquals(listOf(b), queue.waiting)
    }

    /** AC-3: a group asked for before "All" keeps its place; "All" is appended behind it. */
    @Test
    fun ac3_allAskedForAfterAGroupIsAppended() {
        val queue = queueRunning(a)
        queue.arrived(b, busy = true)

        assertEquals(Outcome.Waits(a), queue.arrived(all, busy = true))
        assertEquals(listOf(b, all), queue.waiting)
    }

    /** AC-4: "Refresh anyway" waits like any request, in addition to an ordinary request for the same feed. */
    @Test
    fun ac4_refreshAnywayWaitsInAdditionToAnOrdinaryRequest() {
        val queue = queueRunning(a)
        val anyway = Request(b.groupId, listOf(7L, 8L))
        queue.arrived(b, busy = true)

        assertEquals(Outcome.Waits(a), queue.arrived(anyway, busy = true))
        assertEquals(listOf(b, anyway), queue.waiting)
        assertEquals("the same Refresh anyway is one", Outcome.AlreadyWaiting, queue.arrived(Request(b.groupId, listOf(7L, 8L)), busy = true))
        assertEquals("other channels are another request", Outcome.Waits(a), queue.arrived(Request(b.groupId, listOf(9L)), busy = true))
    }

    /** AC-4: "Refresh anyway" for the running feed, and with "All" waiting, is kept: an ordinary refresh would skip its channels. */
    @Test
    fun ac4_refreshAnywayIsKeptForTheRunningFeedAndBehindAll() {
        val queue = queueRunning(a)
        queue.arrived(all, busy = true)
        val anywayA = Request(a.groupId, listOf(5L))
        val anywayB = Request(b.groupId, listOf(6L))

        assertEquals(Outcome.Waits(a), queue.arrived(anywayA, busy = true))
        assertEquals(Outcome.Waits(a), queue.arrived(anywayB, busy = true))
        assertEquals(listOf(all, anywayA, anywayB), queue.waiting)
    }

    /** AC-4: it then refreshes exactly the channels it was offered for: the ids come back unchanged. */
    @Test
    fun ac4_theIdsOfRefreshAnywayComeBackUnchanged() {
        val queue = queueRunning(a)
        queue.arrived(Request(b.groupId, listOf(3L, 1L, 2L)), busy = true)
        queue.ended()

        assertEquals(Request(b.groupId, listOf(3L, 1L, 2L)), queue.next())
    }

    /** AC-9: Cancel drops every waiting request; the running one is ended by upstream. */
    @Test
    fun ac9_cancelDropsEveryWaitingRequest() {
        val queue = queueRunning(a)
        queue.arrived(b, busy = true)
        queue.arrived(c, busy = true)

        queue.cancel()

        assertEquals(emptyList<Request>(), queue.waiting)
        assertFalse(queue.isWaiting(b.groupId))
        assertEquals("the running refresh is still the running one until it ends", a, queue.running)
        queue.ended()
        assertNull(queue.next())
    }

    /** AC-6: the outcome of a request made during a refresh is left for the asking feed's page, once. */
    @Test
    fun ac6_theNoticeIsTakenOnce_andOnlyByItsFeed() {
        val queue = queueRunning(a)
        queue.arrived(b, busy = true)

        assertNull(queue.takeNotice(a.groupId))
        assertNull(queue.takeNotice(c.groupId))
        assertEquals(Notice(b, Outcome.Waits(a)), queue.takeNotice(b.groupId))
        assertNull("taken once", queue.takeNotice(b.groupId))

        queue.arrived(b, busy = true)
        assertEquals(Notice(b, Outcome.AlreadyWaiting), queue.takeNotice(b.groupId))
        queue.arrived(a, busy = true)
        assertEquals(Notice(a, Outcome.AlreadyRunning), queue.takeNotice(a.groupId))
    }

    /** AC-6: a newer outcome for the same feed replaces an older one that was not shown. */
    @Test
    fun ac6_aNewerNoticeReplacesAnOlderOne() {
        val queue = queueRunning(a)
        queue.arrived(b, busy = true)
        queue.arrived(b, busy = true)

        assertEquals(Notice(b, Outcome.AlreadyWaiting), queue.takeNotice(b.groupId))
        assertNull(queue.takeNotice(b.groupId))
    }

    /** AC-7, AC-9, plan section 5: every change raises the version, so the pages redraw. */
    @Test
    fun ac7_everyChangeRaisesTheVersion() {
        val queue = RefreshQueue()
        var seen = queue.version
        fun changed(what: String) {
            assertTrue("$what must raise the version", queue.version > seen)
            seen = queue.version
        }

        queue.arrived(a, busy = false); changed("a start")
        queue.arrived(b, busy = true); changed("a request that waits")
        queue.arrived(b, busy = true); changed("a request that leaves a notice")
        queue.cancel(); changed("cancel")
        queue.arrived(c, busy = true); seen = queue.version
        queue.ended(); changed("the end of a refresh")
        queue.next(); changed("the start of the next")
    }

    /** AC-7: a feed is waiting through an ordinary request or through Refresh anyway. */
    @Test
    fun ac7_aFeedWaitsThroughEitherKindOfRequest() {
        val queue = queueRunning(a)
        queue.arrived(Request(b.groupId, listOf(1L)), busy = true)

        assertTrue(queue.isWaiting(b.groupId))
        assertFalse(queue.isWaiting(c.groupId))
    }

    /** Plan, risk 3: a start that finds the service idle replaces a stale running request. */
    @Test
    fun risk3_aStartOnAnIdleServiceReplacesAStaleRunningRequest() {
        val queue = queueRunning(a)

        assertEquals(Outcome.Starts, queue.arrived(b, busy = false))
        assertEquals(b, queue.running)
    }

    /** The one instance of the app. */
    @Test
    fun theAppHasOneQueue() {
        assertTrue(RefreshQueue.app === RefreshQueue.app)
        assertEquals(-1L, Request.ALL)
    }
}
