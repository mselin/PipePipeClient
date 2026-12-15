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
