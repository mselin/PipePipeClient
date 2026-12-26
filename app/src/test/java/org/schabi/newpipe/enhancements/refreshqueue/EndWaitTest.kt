package org.schabi.newpipe.enhancements.refreshqueue

import io.reactivex.rxjava3.processors.BehaviorProcessor
import io.reactivex.rxjava3.schedulers.TestScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.local.feed.service.FeedEventManager.Event
import org.schabi.newpipe.util.DEFAULT_THROTTLE_TIMEOUT
import java.util.concurrent.TimeUnit

/**
 * AC-2, AC-10 (plan section 4 as amended on 2026-12-26): the next refresh starts a fixed pause
 * after the end of the previous one. Upstream announces the end as an "idle" event and has no
 * way to tell that a page has shown it, so the pause is what lets the page on screen get it.
 */
class EndWaitTest {
    private val scheduler = TestScheduler()

    private fun pause(millis: Long = END_PAUSE_MILLIS): () -> Boolean {
        var done = false
        endPause(millis, scheduler).subscribe { done = true }
        return { done }
    }

    /** Half a second, not sooner and not later. */
    @Test
    fun ac10_thePauseEndsAfterItsTime() {
        assertEquals(500L, END_PAUSE_MILLIS)
        val done = pause()

        scheduler.advanceTimeBy(499, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
        scheduler.advanceTimeBy(1, TimeUnit.MILLISECONDS)
        assertEquals(true, done())
    }

    /** The time is the caller's. */
    @Test
    fun ac10_thePauseTakesTheGivenTime() {
        val done = pause(40)

        scheduler.advanceTimeBy(39, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
        scheduler.advanceTimeBy(1, TimeUnit.MILLISECONDS)
        assertEquals(true, done())
    }

    /** AC-10: the pause is clearly longer than the time a feed page may hold an event back. */
    @Test
    fun ac10_thePauseOutlastsThePagesThrottle() {
        assertTrue(END_PAUSE_MILLIS >= 4 * DEFAULT_THROTTLE_TIMEOUT)
    }

    /**
     * AC-10: why there is a pause. A page's stream is `throttleLatest(120 ms)`. Without a pause
     * the first progress event of the next refresh replaces the end in the throttle and the
     * page never shows the loaded state; with the pause it shows the end and then the progress.
     */
    @Test
    fun ac10_withoutThePauseTheEndIsLostInThePagesThrottle_withItThePageGetsIt() {
        fun seenByThePage(pauseMillis: Long): List<Event> {
            val time = TestScheduler()
            val holder = BehaviorProcessor.createDefault<Event>(Event.IdleEvent)
            val seen = mutableListOf<Event>()
            holder.throttleLatest(DEFAULT_THROTTLE_TIMEOUT.toLong(), TimeUnit.MILLISECONDS, time).subscribe { seen += it }
            time.advanceTimeBy(1_000, TimeUnit.MILLISECONDS)
            holder.onNext(Event.ProgressEvent(40, 40)) // passes at once and opens a throttle window
            time.advanceTimeBy(10, TimeUnit.MILLISECONDS)
            holder.onNext(Event.IdleEvent) // the end, held back by the throttle
            endPause(pauseMillis, time).subscribe { holder.onNext(Event.ProgressEvent(0, 20)) } // the next refresh
            time.advanceTimeBy(5_000, TimeUnit.MILLISECONDS)
            return seen.drop(2)
        }

        assertEquals("no pause: the page goes from progress to progress", listOf<Event>(Event.ProgressEvent(0, 20)), seenByThePage(0))
        assertEquals(
            "with the pause: the end, then the next refresh",
            listOf(Event.IdleEvent, Event.ProgressEvent(0, 20)),
            seenByThePage(END_PAUSE_MILLIS)
        )
    }
}
