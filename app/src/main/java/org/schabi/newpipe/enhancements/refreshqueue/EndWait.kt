package org.schabi.newpipe.enhancements.refreshqueue

import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Scheduler
import java.util.concurrent.TimeUnit

/**
 * How long the next refresh waits after the end of the one before, so that the page on screen
 * gets that end: upstream announces it as an "idle" event, a feed page lets an event through
 * at most every 120 ms (`DEFAULT_THROTTLE_TIMEOUT`) and keeps only the latest, so a progress
 * event of the next refresh inside that time would replace the end.
 */
const val END_PAUSE_MILLIS = 500L

/** Completes [pauseMillis] after it is subscribed to. */
fun endPause(pauseMillis: Long = END_PAUSE_MILLIS, scheduler: Scheduler): Completable =
    Completable.timer(pauseMillis, TimeUnit.MILLISECONDS, scheduler)
