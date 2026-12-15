# Plan: a refresh asked for while another runs waits its turn

Spec: `spec.md` (AC-1 to AC-13). Parent: `feature/refresh-cooldown`. Line numbers are those of
this branch's parent head `6388432`. `S` = `local/feed/service/FeedLoadService.kt`,
`F` = `local/feed/FeedFragment.kt`, `P` = `org.schabi.newpipe.enhancements.refreshqueue`.

## 1. What the code does today

| Fact | Where |
|---|---|
| A start while a refresh runs is dropped | `S:85-87` (`intent == null \|\| loadingDisposable != null`) |
| Two callers start the service: the page and *Refresh anyway* | `F:1113-1119`, `refreshcooldown/SkippedMessageUi.kt:53-59` |
| Every end goes through `stopService()` on the main thread: success `S:98-99`, error `S:228-231`; Cancel only sets a flag, the chain then completes as a success | `S:113-117`, `S:212-214`, `FeedLoadManager.kt:129,132,260-262` |
| The loader has state that is never reset (cancel flag, error list, counters); the service makes one loader in `onCreate` | `FeedLoadManager.kt:42-47`, `S:71-74` |
| The end of a refresh is one event in a holder of one value. The page on screen turns it into its final state and then resets the holder to "idle"; a page off screen leaves it there | `FeedEventManager.kt:10-26`, `FeedViewModel.kt:74-86` |
| A page decides what an event means from the group of the refresh *started last* | `feedliveupdate/FeedLiveUpdate.kt:126`, `FeedRefreshLog.kt:34-38` |
| A page that the running refresh does not concern gets no state at all, so nothing on it is redrawn | `FeedLiveUpdate.kt:33` |
| What a refresh skipped is held in one slot for the whole app, and every manual start empties it | `refreshcooldown/SkipReports.kt:9-29`, `CooldownRefresh.kt:32-35` |
| The line above the list is written in one function, called for every state | `F:984-990`, `F:723` |

Two consequences shape the design:

- **The next refresh must not start at the instant the previous one ends.** It would
  overwrite the end event before the page has shown it, and it would change "the refresh
  started last" so that the page no longer takes the event as its own: the page would stay
  in its progress look and lose its end messages. So the service waits for the page (section 4).
- **A waiting page is told nothing by its view model** while another feed's refresh runs.
  It needs a signal of its own for "the queue changed" (section 5).

## 2. Shape of the change

The service stays the only place that decides. Upstream's two callers are not touched: they
start the service as today, and the service, instead of dropping a start, hands it to the
queue. The service is kept alive, in the foreground, across the whole queue; for each
request it makes a new loader and runs its own start code again.

New files in `P` (`app/src/main/java/org/schabi/newpipe/enhancements/refreshqueue/`):

| File | Kind | Content |
|---|---|---|
| `RefreshQueue.kt` | plain Kotlin | the queue and its rules (section 3) |
| `EndWait.kt` | plain Kotlin + RxJava | "the page has taken the end, or 3 s have passed" (section 4) |
| `EndReports.kt` | plain Kotlin | what each feed's last refresh skipped, one per feed (section 7) |
| `QueueTexts.kt` | plain Kotlin | which message, with which arguments, for an outcome (section 5) |
| `QueueService.kt` | glue | the four calls from `S` |
| `QueuePage.kt` | glue | the two calls from `F`: binding, snackbar, waiting line |

New resource file `res/values/enhancements_refresh_queue.xml` (section 8). No setting, no
preference, no database change (AC-13).

## 3. The queue (AC-1, AC-3, AC-4, AC-9, AC-12)

```kotlin
data class Request(val groupId: Long, val forced: List<Long>?)   // forced == null: an ordinary refresh

sealed class Outcome {
    object Starts : Outcome()                                  // nothing was running
    data class Waits(val behind: Request?) : Outcome()        // behind == null: between two refreshes
    object AlreadyRunning : Outcome()
    object AlreadyWaiting : Outcome()
    object AllIsWaiting : Outcome()
}

class RefreshQueue {
    val running: Request?
    val waiting: List<Request>
    val version: Long                                 // raised by every change below
    fun arrived(request: Request, busy: Boolean): Outcome
    fun next(): Request?                              // end of a refresh: running = null, removes and returns the head
    fun cancel()                                      // empties `waiting`
    fun isWaiting(groupId: Long): Boolean
    fun takeNotice(groupId: Long): Notice?            // the last outcome other than Starts, for the asking feed's page; once
    companion object { val app: RefreshQueue }
}
data class Notice(val request: Request, val outcome: Outcome)
```

All calls are made on the main thread (`onStartCommand`, the end callbacks, the receiver and
the page all run there); the class is not synchronised and says so.

`arrived(request, busy)`, `busy` being the service's own "a refresh is in progress":

1. `!busy`: `running = request`, `Starts`. This is today's path, also for the request the
   service itself restarts with (section 4). AC-12.
2. `request == running`: `AlreadyRunning`.
3. `request in waiting`: `AlreadyWaiting`.
4. `request.forced == null` and an ordinary request for "All" is in `waiting`, and the
   request is not for "All": `AllIsWaiting`.
5. else appended to `waiting`: `Waits(running)`.

Rules 2-4 compare whole requests, so *Refresh anyway* (ids set) and an ordinary request for
the same feed are different and both are kept (AC-4); the same *Refresh anyway* twice is one.
A group asked for while "All" runs passes rule 4 (it looks at `waiting` only) and is kept
(AC-3). Outcomes 2-5 are stored as the notice of `request.groupId`, replacing an older one.

AC-5: the object lives in the process and nowhere else.

## 4. From one refresh to the next (AC-1, AC-2, AC-5, AC-10)

At the end of a refresh (`stopService()`, after `disposeAll()`), `QueueService.continueWith`:

- nothing waiting: `RefreshQueue.next()` (clears `running`), returns `false`; the service
  stops as today.
- else returns `true` (the service does not stop, and stays in the foreground with its last
  notification) and waits with `EndWait`:

  ```kotlin
  /** Completes when [events] shows "idle", or after [timeoutMillis]. The first item of FeedEventManager.events() is always a made-up idle and is skipped. */
  fun endTaken(events: Flowable<FeedEventManager.Event>, timeoutMillis: Long = 3_000, scheduler: Scheduler): Completable
  ```

  "Idle" means the page on screen has shown the end and reset the holder
  (`FeedViewModel.kt:84-86`); that can already be the case when the wait begins. The timeout
  is for "no page of that feed is on screen". Then, on the main thread: `next()`; if it
  returns a request, the restart given by the hook line runs: `loadingDisposable = null`, a
  new `FeedLoadManager`, and `onStartCommand` with an intent built from the request (group
  id, and the ids for *Refresh anyway*). If the queue was emptied meanwhile, the glue stops
  the service the way `stopService()` does (`ServiceCompat.stopForeground`, `stopSelf`).

`onStartCommand` then sets up the notification and the Cancel receiver again and calls
`startForeground` with the same id, exactly as for a first start. A request that arrives
during the wait finds the service busy (`loadingDisposable` is still non-null) and is
appended (`Waits(null)`).

AC-2 follows from the hook's place: success, "finished with errors" and failure all reach
`stopService()`.

## 5. What the page shows (AC-6, AC-7, AC-9)

`QueuePage.bind(fragment, groupId, groupName, redraw)` is called once per view, next to the
page's own state observer. It

- remembers the feed's name for messages (`groupName`, or `R.string.fragment_feed_title`
  for "All", as `F:419-423` titles the page) in a map of the process;
- observes a `LiveData<Long>` of `RefreshQueue.version` with the view's lifecycle. On every
  change it calls `redraw` (the page's `updateRefreshViewState()`), and, if the page is
  resumed, shows `takeNotice(groupId)` as a snackbar of the usual short length.

`QueuePage.waitingLine(context, groupId)` returns the text "Waiting for another refresh to
finish" while `isWaiting(groupId)`, else `null`. It is the last line of
`updateRefreshViewState()`, so it replaces both "Feed last updated: …" and, on a page that
shows another feed's running refresh, that refresh's counts.

Messages (`QueueTexts`, plain: outcome + names in, resource id + arguments out):

| Outcome | Text |
|---|---|
| `Waits(behind)`, name of `behind` known | "Refreshing %1$s first. This feed is refreshed after it." |
| `Waits`, name unknown or `behind == null` | "Another refresh is running. This feed is refreshed after it." |
| `AlreadyRunning` | "This feed is already being refreshed." |
| `AlreadyWaiting` | "This feed is already waiting to be refreshed." |
| `AllIsWaiting` | "A refresh of all channels is already waiting. It includes this feed." |

The pull indicator: on a page the running refresh does not concern, `feed-live-update`'s
line `F:1120` turns it off as before, now followed by the message (AC-6). When the page's own
refresh starts, the page gets progress states and looks like any refreshing page. After
Cancel the version changes, the pages redraw, and the line is "Feed last updated: …" again
(AC-9).

## 6. Notification and Cancel (AC-8, AC-9)

- `QueueService.waitingText(context)`: `null` when nothing waits, else "%d more waiting"
  (plural). Set as the notification's sub-text each time upstream updates the notification
  (at most every 1.5 s, `S:57`), so the number can lag by that much.
- `QueueService.cancelled()` empties the queue, as the first thing the Cancel receiver does.
  Upstream's cancel then ends the running refresh as a success, `continueWith` finds nothing
  waiting, and the service stops.

## 7. The end of each refresh (AC-10, AC-11)

Shown by the page on screen as today; section 4 keeps the next refresh from overtaking it.
For a page that is *not* on screen when its refresh ends, see Q2.

The skipped message must survive the start of the next refresh, and must know whether
anything was loaded. `EndReports` replaces the one slot:

```kotlin
data class EndReport(val groupId: Long, val skipped: List<Long>, val nothingLoaded: Boolean)
class EndReports(offerMillis: Long = SkipReports.OFFER_MILLIS) {
    fun clear(groupId: Long)                                   // a new refresh of this feed
    fun publish(groupId: Long, skipped: List<Long>, loaded: Int, nowMillis: Long)   // none skipped: clears the feed's
    fun take(pageGroupId: Long, nowMillis: Long): EndReport?   // once, within the offer time
}
```

Three files of `refresh-cooldown` (fork files, package `refreshcooldown`) are edited to use it:

- `CooldownRefresh.kt`: `SkipReports.app.clear()` -> `EndReports.app.clear(groupId)`; `select`
  also remembers `selection.load.size`; `done()` publishes to `EndReports.app`.
- `SkippedMessageUi.kt`: takes from `EndReports.app`; the text is
  `QueueTexts.skipped(report)`: with `nothingLoaded` the new plural "Nothing refreshed: all
  %d channels were refreshed recently" (one: "Nothing refreshed: the channel was refreshed
  recently"), else `refresh-cooldown`'s plural as today. *Refresh anyway* is unchanged; its
  start now waits when a refresh runs instead of being dropped (AC-4), and the comment that
  says "dropped" is corrected.
- `SkipReports.kt`: keeps its constants; the class and its `app` instance stay for
  `refresh-cooldown`'s own tests and are no longer written by the app.

`refresh-cooldown`'s unit tests must stay green. Where one of them pins the text of the
edited lines (`NewFilesSourceTest`), it is amended on this branch in a commit
`test(refresh-cooldown): …`, and the Tests layer says so in `questions.md`.

## 8. The upstream edits

Six added lines, none changed. `G` = `org.schabi.newpipe.enhancements.refreshqueue`.

**`local/feed/service/FeedLoadService.kt`**: 4 added.
- `+` before `S:85` (`if (intent == null || loadingDisposable != null) {`):
  `if (intent != null) G.QueueService.arrived(intent, loadingDisposable != null) // ENH`
- `+` after `S:114` (`disposeAll()` in `stopService()`):
  `if (G.QueueService.continueWith(this) { loadingDisposable = null; feedLoadManager = FeedLoadManager(this); onStartCommand(it, 0, 0) }) return // ENH`
- `+` before `S:200` (`notificationManager.notify(...)` in `updateNotificationProgress`):
  `notificationBuilder.setSubText(G.QueueService.waitingText(this)) // ENH`
- `+` before `S:213` (`feedLoadManager.cancel()`): `G.QueueService.cancelled() // ENH`

**`local/feed/FeedFragment.kt`**: 2 added.
- `+` after `F:214` (the state observer):
  `G.QueuePage.bind(this, groupId, groupName) { updateRefreshViewState() } // ENH`
- `+` after `F:989` (`feed-live-update`'s line, last in `updateRefreshViewState()`):
  `G.QueuePage.waitingLine(requireContext(), groupId)?.let { feedBinding.refreshText.text = it } // ENH`

The marked lines of `subscription-scale`, `feed-live-update` and `refresh-cooldown` in these
two files are not edited; `refresh-cooldown`'s line `S:93` and its report line `F:724` keep
their neighbours.

Resources, `res/values/enhancements_refresh_queue.xml`: the five messages of section 5,
`enh_refresh_queue_line_waiting`, and the plurals `enh_refresh_queue_notification_waiting`
and `enh_refresh_queue_nothing_refreshed`.

## 9. Unchanged behaviour (AC-12)

- Nothing running: `arrived(…, busy = false)` only records the request; `continueWith`
  returns `false`; no text is set (`setSubText(null)`); `waitingLine` is `null`; no notice.
  The one difference is section 7's per-feed report in place of the single slot.
- The notification check uses its own loader (`NotificationWorker.kt:42`), never the service,
  and `CooldownRefresh` with `ignore` touches no report.

## 10. Verification

Unit tests (JVM), package `refreshqueue`:

| Test | AC | What |
|---|---|---|
| `RefreshQueueTest` | 1, 3, 4, 9, 12 | decision table of `arrived` over running / waiting / forced / "All"; order of `next()`; `cancel`; notices taken once and only by their feed; `version` raised by every change |
| `EndWaitTest` | 2, 10 | with a test scheduler and a processor shaped like `FeedEventManager`: idle already there, idle after 1 s, never (3 s), the made-up first idle is not taken for it |
| `EndReportsTest` | 10, 11 | a report survives another feed's clear and publish; cleared by its own feed; taken once; offer time; `nothingLoaded` |
| `QueueTextsTest` | 6, 11 | outcome -> resource and arguments; the skipped text for all / some |
| `RefreshQueueResourcesTest` | 13 | every text exists in English, plurals have `one` and `other`, placeholders match |
| `RefreshQueueWiringTest` | all | the six lines, their neighbours and order; nothing else marked `ENH:refresh-queue`; the earlier features' lines in `S` and `F` whole and in order; the three edited `refreshcooldown` files call `EndReports` |

Instrumented (compiled in CI, run on a device): `QueueServiceTest` with the real service and
a loader that has nothing to load: two starts in a row run one after the other and the
service stops after the second.

Device checklist (owner): (1) pull on group A, then on B: message, B's line says waiting, B
starts when A ends; (2) pull on B twice more: "already waiting"; (3) the notification counts
the waiting requests; (4) Cancel: A stops, B's line is back, nothing else starts; (5) leave
the app during A with B waiting: B still runs; (6) a pull within the cooldown: "Nothing
refreshed: all n channels…", *Refresh anyway* works, also when pressed during another refresh.

## 11. AC coverage

| AC | Section | Tests |
|---|---|---|
| 1 | 3, 4 | queue, wiring, instrumented |
| 2 | 4 | end wait, wiring |
| 3, 4 | 3 | queue |
| 5 | 3, 4 | instrumented, device 5 |
| 6 | 5 | texts, device 1-2 |
| 7 | 5 | wiring, device 1 (see Q1) |
| 8 | 6 | wiring, device 3 |
| 9 | 3, 6 | queue, device 4 |
| 10 | 4, 7 | end wait, end reports (see Q2) |
| 11 | 7 | texts, end reports |
| 12 | 9 | queue, wiring |
| 13 | 8 | resources |

## 12. Risks

1. **The service restarts itself in place** (new loader, `onStartCommand` called by its own
   code). Chosen over stopping and starting the service because a start from the background
   can be refused by Android once the foreground service has stopped (AC-5).
2. **Up to 3 s between two refreshes** when no page takes the end. During that time the
   Cancel button does nothing (upstream has unregistered its receiver); the next refresh's
   Cancel works again.
3. **A service destroyed without ending its refresh** while the process lives would leave
   `running` set; the next start has `busy == false` and overwrites it (rule 1), but requests
   still in `waiting` would start only after that next refresh.
4. **The notification's count** lags by up to 1.5 s, and does not change while a refresh
   posts no progress.
5. **Feed names** in messages are known only for pages opened in this process; otherwise the
   unnamed text is used.

## Amendment, 2026-12-15: answers to Q4, and upstream 110db45

- Section 3: the end of a refresh is two calls. `ended()` clears `running` when the refresh
  ends; `next()` removes and returns the head of `waiting` after the wait of section 4. So
  during the wait nothing is running, the head is still waiting, and a new request gets
  `Waits(null)`. Where section 4 says "`next()` (clears `running`)" read `ended()`.
- Section 5: `QueueTexts.notice(outcome, nameOf): NoticeText?` returns
  `NoticeText(message: QueueMessage, name: String?)`, `QueueMessage` being an enum of the five
  messages (`WAITS_BEHIND`, `WAITS`, `ALREADY_RUNNING`, `ALREADY_WAITING`, `ALL_IS_WAITING`);
  `Starts` gives `null`. `QueueTexts.nothingRefreshed(report): Boolean`. The glue maps the
  enum to the strings `enh_refresh_queue_waits_behind`, `_waits`, `_already_running`,
  `_already_waiting`, `_all_waiting`.
- Section 4: `END_WAIT_MILLIS = 3_000L`, next to the top-level `endTaken` in `EndWait.kt`.
- Section 10: no instrumented test; device checklist steps 1, 4 and 5 stand for it.
- Upstream `110db45`: the page now reads the group's name from the database after the view
  is made (`groupName` can change). The bind line is unchanged; the name remembered for
  messages is the one at binding time, and the unnamed text covers an empty one.
- Section 4 (answer A6): `FeedEventManager.reset()` hides its idle from current subscribers, so
  the glue gives `endTaken` the holder's value sampled every 150 ms through a fresh
  subscription each time. The next refresh therefore starts at most about 150 ms after the
  page has taken the end.

## Amendment, 2026-12-26: on upstream 5c0c1cc

Upstream `a3a6838` removed the result events and `FeedEventManager.reset()`. The end of a
refresh is an `IdleEvent` that `FeedLoadManager.startLoading` posts on the main thread
before the service's callback runs `stopService()`. Nothing tells that a page has shown it.

- Section 4 and section 3 (`EndWait.kt`): `endTaken(events, timeoutMillis, scheduler)` and
  `END_WAIT_MILLIS` are replaced by `endPause(pauseMillis = END_PAUSE_MILLIS, scheduler)`
  with `END_PAUSE_MILLIS = 500`: a `Completable.timer`. `QueueService.continueWith` waits
  for it and then does what it did; the 150 ms sampling of the holder (answer A6) is gone.
- Why a pause is still needed: a feed page's stream is `throttleLatest(120 ms)`, which
  keeps only the latest item. The first progress event of the next refresh, posted inside
  that time, would replace the idle event, and the page would get neither its final list
  nor the skipped message. After 120 ms the idle event has left the throttle and is ahead
  of every later event. 500 ms leaves room; the query that follows needs no waiting for,
  because the stream keeps its order.
- Section 8, `FeedLoadService.kt`: the four marked lines are unchanged. Upstream's error
  callback now calls `stopService()` itself (`handleError` is gone), so a failed refresh
  still reaches `continueWith`.
- Section 10, `EndWaitTest`: the pause's length and timing, and the throttle case above
  with and without the pause.
- Section 12, risk 2 reads: half a second between two refreshes, always.
- `SkippedMessageUi` (refresh-cooldown's file, edited by this feature): `offer(fragment,
  groupId)` as amended there; this feature's change (`EndReports`, the second text) is
  unchanged.
