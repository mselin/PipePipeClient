package org.schabi.newpipe.enhancements.refreshqueue

import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Flowable
import io.reactivex.rxjava3.core.Scheduler
import org.schabi.newpipe.local.feed.service.FeedEventManager
import java.util.concurrent.TimeUnit

/** How long the next refresh waits for a page to show the end of the one before. */
const val END_WAIT_MILLIS = 3_000L

/**
 * Completes when [events] shows "idle" (the page on screen has shown the end of the refresh
 * and reset the holder), or after [timeoutMillis] (no page of that feed is on screen).
 *
 * The first item of `FeedEventManager.events()` is always a made-up idle and is skipped; the
 * holder's own value follows it at once.
 */
fun endTaken(
    events: Flowable<FeedEventManager.Event>,
    timeoutMillis: Long = END_WAIT_MILLIS,
    scheduler: Scheduler
): Completable =
    events.skip(1)
        .filter { it is FeedEventManager.Event.IdleEvent }
        .firstElement()
        .ignoreElement()
        .ambWith(Completable.timer(timeoutMillis, TimeUnit.MILLISECONDS, scheduler))
