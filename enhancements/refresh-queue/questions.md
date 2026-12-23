## Q1 plan -> spec
AC-7 says that while a page's own feed is waiting the pull indicator is off. On a page that
also shows the running refresh (the "All" page while a group is refreshed: its list fills in
with that group's new videos), the indicator is kept on by `feed-live-update`'s own marked
line, which this feature would have to change. Working assumption: on such a page the line
above the list says "Waiting for another refresh to finish" and the indicator stays on; on
every other waiting page it is off.

## Q2 plan -> spec
AC-10, for a page that is not on screen when its refresh ends and whose feed is followed by
another refresh: the list of channels that could not be loaded and the highlighting of new
items live in one app-wide event that the next refresh replaces (upstream; the same loss
exists today when a second refresh is started by hand). Working assumption: the next refresh
waits up to 3 seconds for the page; if the page is not on screen it starts anyway. That page
later shows the right list, the "Not loaded: n" count and (within a minute) the skipped
message, but not the error list and not the highlighting of that refresh.

## Q3 plan -> spec
AC-6 lists two "not kept" messages (already running, already waiting). AC-3 has a third
case: a group's request is not kept because "All" is waiting. Working assumption: its own
message, "A refresh of all channels is already waiting. It includes this feed."

## A1 spec
Accepted by the owner on 2026-12-15. AC-7 now names the exception: on a page that shows the
running refresh's results the line says waiting and the indicator stays on.

## A2 spec
Accepted by the owner on 2026-12-15. AC-10 now says what a page that was not on screen keeps
and what it loses, and names the wait of up to 3 seconds.

## A3 spec
Accepted by the owner on 2026-12-15. AC-6 has the third message.

## Q4 tests -> plan
Four points where the tests need more than the plan's signatures give:
1. Section 3 has `next()` clear `running`, and section 4 says a request that arrives during
   the wait gets `Waits(null)` while the head still waits. Both hold only if the end and the
   start of the next are two calls. The tests use `ended()` (clears `running`) at the end of a
   refresh and `next()` (removes and returns the head) after the wait.
2. `QueueTexts` is listed as plain Kotlin but is to return a resource id, which a plain file
   may not name. The tests use `QueueTexts.notice(outcome, nameOf): NoticeText?` with
   `NoticeText(message: QueueMessage, name: String?)` and an enum `QueueMessage` of the five
   messages, and `QueueTexts.nothingRefreshed(report): Boolean`; the glue maps to resources.
   The message with a name is the string `enh_refresh_queue_waits_behind`, the one without
   `enh_refresh_queue_waits`.
3. The three seconds are the constant `END_WAIT_MILLIS` next to the top-level function
   `endTaken(events, timeoutMillis, scheduler)` in `EndWait.kt`.
4. The instrumented `QueueServiceTest` needs a device database in which a refresh has
   nothing to load and an end that some page takes; it cannot be run here and would only be
   compiled. Working assumption: not written; device checklist steps 1, 4 and 5 cover it.

## A4 plan
All four accepted; the plan's sections 3, 4, 5 and 10 are amended in the commit that adds
this answer.

## Q5 tests -> plan
Three tests of the parent features pin lines this feature changes, as plan section 7
expected for one of them: `NewFilesSourceTest` (refresh-cooldown) pins `SkipReports.app` in
the two edited files, and `FeedLiveWiringTest` (feed-live-update) pins that its progress line
is the last line of `updateRefreshViewState()`. Working assumption: both are amended on this
branch in their own `test(<feature>):` commits; nothing else of the parents' tests changes.

## A5 plan
Accepted. The waiting line must follow the progress line to replace it (answer A1), so the
parent's test now allows this feature's line between its line and the closing brace.

## Q6 code -> plan
Section 4 has the wait end when `FeedEventManager.events()` shows "idle". That stream never
shows the idle of a reset to those already subscribed: `reset()` hides the item it posts
(`FeedEventManager.kt:22-26`), so only a new subscription sees it, and the wait would always
last the full three seconds unless the page was done before it began. Working assumption:
the glue reads the holder again every 150 ms (a fresh subscription each time) and gives
`endTaken` that sequence; `endTaken` and its tests are unchanged.

## A6 plan
Accepted; noted in the plan's amendment.
