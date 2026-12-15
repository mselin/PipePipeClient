# A refresh asked for while another runs waits its turn

Asked for by the owner on 2026-12-11 ("write the spec, queue it"), after the report "Updating
channels doesn't seem to work": with about 1600 subscriptions a refresh is slow, and a pull
on a group or on "All" made in that time did nothing and said nothing. Built on
`feature/refresh-cooldown` (and through it on `feature/feed-live-update`), because it changes
the same feed loader, feed page and messages.

## Today

- One refresh runs at a time. A refresh asked for while another runs is not started, not
  remembered and not mentioned. This holds for a pull, a tap on the line above the list and
  for *Refresh anyway*.
- On a page that the running refresh does not concern (group B's page while group A is
  refreshed) the pull indicator goes back at once. On a page it does concern (the "All" page
  while a group is refreshed) the indicator keeps turning and shows the other refresh's
  progress, so it looks as if the request had been taken.
- When a refresh skipped every channel because of the cooldown, it ends within a second and
  the only sign is the short message "… skipped. Refresh anyway".

## Terms

- **Feed**: "All" or one channel group.
- **Request**: asking for a refresh of a feed by pulling down, by tapping the line above the
  list, or with *Refresh anyway*.
- **Waiting**: a request that was taken while another refresh runs and has not started yet.

## Acceptance criteria

### Waiting

- **AC-1** A request made while a refresh runs is kept and starts by itself when the
  refreshes before it have ended. Requests start in the order they were made, one at a time.
- **AC-2** The next request starts after the one before it has ended in any way: finished,
  finished with channels that could not be loaded, or failed.
- **AC-3** A request is not kept twice. Nothing is added when a refresh of the same feed is
  running or waiting, or when a refresh of "All" is waiting (it will include every group).
  A request for a group while "All" is *running* is kept: channels that "All" has already
  refreshed are in cooldown by then and are skipped as usual.
- **AC-4** *Refresh anyway* made while a refresh runs waits like any other request and then
  refreshes exactly the channels it was offered for. It is kept in addition to a waiting
  ordinary request for the same feed.
- **AC-5** A waiting request starts whether or not its feed's page is still open. It is lost
  when the app is closed or stopped by the system; nothing is kept across a restart.

### What the user sees

- **AC-6** When a request is made while a refresh runs, the page says at once what happened,
  in a short message that goes away by itself:
  - kept: that it waits, and for which feed's refresh ("Refreshing «Music» first. This feed
    is refreshed after it.");
  - not kept because the same feed is already running or waiting: that it is already
    running, or already waiting;
  - not kept because "All" is waiting (AC-3): that a refresh of all channels is already
    waiting and includes this feed.
  The pull indicator does not go back silently any more.
- **AC-7** While a page's own feed is waiting, the line above its list says so in place of
  "Feed last updated: …", and the pull indicator is off. The exception is a page that is
  showing the running refresh's results arrive (the "All" page while a group is refreshed):
  there the line says that the feed is waiting and the indicator stays on. When its refresh starts, the page
  shows it like any refresh. A page whose feed is neither running nor waiting shows nothing
  of all this, as today.
- **AC-8** The refresh notification shows the running refresh as today and, when requests
  are waiting, how many.
- **AC-9** *Cancel* in the notification stops the running refresh and drops every waiting
  request. The pages that were waiting go back to "Feed last updated: …".
- **AC-10** Each refresh ends as today on its own page: the messages about channels that
  could not be loaded, the count of feeds not loaded, the highlighting of new items, and the
  skipped message of `refresh-cooldown`. The next refresh waits up to 3 seconds for the
  open page to show this. A feed whose page is not on screen when its refresh ends, and
  which is followed by another refresh, later shows the right list, the count of feeds not
  loaded and (within a minute) the skipped message, but not the list of channels that could
  not be loaded and not the highlighting of that refresh.

### Nothing was refreshed

- **AC-11** When a refresh ends and every channel of the feed was skipped because of its
  cooldown, the message says that nothing was refreshed and why, and still offers *Refresh
  anyway* ("Nothing refreshed: all 212 channels were refreshed recently."). When only some
  were skipped the message is the one of today.

### General

- **AC-12** With no refresh running, a request behaves exactly as today. The background
  check for new videos that the notifications use behaves as today and never waits.
- **AC-13** No setting. All new texts are translatable; English is delivered, other
  languages fall back to English.

## Replaces

- `feed-live-update` AC-11, second sentence ("A refresh asked for on a page that the running
  refresh does not concern is not started, as today; the pull indicator goes back and nothing
  is said."): such a request now waits (AC-1) and the page says so (AC-6). The first sentence
  stays, except for "pulling to refresh while one runs", which is AC-1 to AC-7 here.
- `refresh-cooldown` AC-8: unchanged except for the text in the case of AC-11.

## Not covered

- Running two refreshes at the same time, or making one refresh faster.
- A list of the waiting requests, reordering them, or removing a single one.
- Keeping waiting requests across a restart of the app.
- Merging a waiting group request into a later request for "All" (the group is refreshed
  first, then "All" skips its channels through their cooldown).

## Note, 2026-12-26: upstream 5c0c1cc

Upstream changed how a refresh ends (see the notes of this date in `feed-live-update` and
`refresh-cooldown`). For AC-10 that means:

- "As today" no longer includes messages about channels that could not be loaded: upstream
  removed them from the feed page. The count of feeds not loaded, the highlighting of new
  items and the skipped message are unchanged.
- "The next refresh waits up to 3 seconds for the open page to show this" becomes: the next
  refresh starts half a second after the end of the one before. Upstream no longer offers
  a way to tell that a page has shown the end, and half a second is enough for the page on
  screen to receive it; it is shorter than the wait it replaces in the case where no page
  was on screen.
- The last sentence loses its exception "but not the list of channels that could not be
  loaded", which no page shows any more.
