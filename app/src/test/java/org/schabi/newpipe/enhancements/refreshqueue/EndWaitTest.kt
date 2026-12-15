package org.schabi.newpipe.enhancements.refreshqueue

import io.reactivex.rxjava3.processors.BehaviorProcessor
import io.reactivex.rxjava3.schedulers.TestScheduler
import org.junit.Assert.assertEquals
import org.junit.Test
import org.schabi.newpipe.local.feed.service.FeedEventManager.Event
import java.util.concurrent.TimeUnit

/**
 * AC-2, AC-10 (plan section 4): the next refresh starts when the page on screen has taken the
 * end of the previous one (the event holder is back to "idle"), or after three seconds.
 *
 * The stream is shaped like `FeedEventManager.events()`: a holder of one value behind a
 * made-up first "idle" item.
 */
class EndWaitTest {
    private val scheduler = TestScheduler()
    private val holder = BehaviorProcessor.create<Event>()
    private fun events() = holder.startWithItem(Event.IdleEvent)

    private fun waitFor(timeoutMillis: Long = 3_000): () -> Boolean {
        var done = false
        endTaken(events(), timeoutMillis, scheduler).subscribe { done = true }
        return { done }
    }

    /** The made-up first item is not the page's answer: with the end still in the holder the wait goes on. */
    @Test
    fun ac10_theFirstIdleItemOfTheStreamIsNotTakenForTheEnd() {
        holder.onNext(Event.SuccessResultEvent())
        val done = waitFor()

        scheduler.advanceTimeBy(2_999, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
    }

    /** The page had already taken the end when the wait began: no waiting. */
    @Test
    fun ac10_idleAlreadyThere_completesAtOnce() {
        holder.onNext(Event.SuccessResultEvent())
        holder.onNext(Event.IdleEvent)
        val done = waitFor()

        scheduler.triggerActions()
        assertEquals(true, done())
    }

    /** The page takes the end after a second: the wait ends then, not at the timeout. */
    @Test
    fun ac10_idleAfterASecond_completesThen() {
        holder.onNext(Event.SuccessResultEvent())
        val done = waitFor()

        scheduler.advanceTimeBy(1_000, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
        holder.onNext(Event.IdleEvent)
        scheduler.triggerActions()
        assertEquals(true, done())
    }

    /** No page takes the end: three seconds, then the next refresh starts anyway. */
    @Test
    fun ac10_noPageTakesTheEnd_completesAfterThreeSeconds() {
        holder.onNext(Event.SuccessResultEvent())
        val done = waitFor()

        scheduler.advanceTimeBy(2_999, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
        scheduler.advanceTimeBy(1, TimeUnit.MILLISECONDS)
        assertEquals(true, done())
    }

    /** AC-2: a refresh that failed is waited for in the same way. */
    @Test
    fun ac2_afterAFailureTheWaitIsTheSame() {
        holder.onNext(Event.ErrorResultEvent(IllegalStateException("test")))
        val done = waitFor()

        scheduler.advanceTimeBy(500, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
        holder.onNext(Event.IdleEvent)
        scheduler.triggerActions()
        assertEquals(true, done())
    }

    /** A holder that never had a value (no refresh ever posted): the timeout still ends the wait. */
    @Test
    fun ac2_anEmptyHolder_completesAtTheTimeout() {
        val done = waitFor(timeoutMillis = 200)

        scheduler.advanceTimeBy(199, TimeUnit.MILLISECONDS)
        assertEquals(false, done())
        scheduler.advanceTimeBy(1, TimeUnit.MILLISECONDS)
        assertEquals(true, done())
    }

    /** Plan section 4: three seconds. */
    @Test
    fun ac10_theTimeoutIsThreeSeconds() {
        assertEquals(3_000L, END_WAIT_MILLIS)
    }
}
