# Keep position: plan

How `spec.md` (AC-1..AC-14) is built. Paths are relative to
`app/src/main/java/org/schabi/newpipe/` unless they start with `res/` (`app/src/main/res/`). Line
numbers are those of `dev` at `cd87fc7`. `KP` stands for
`org.schabi.newpipe.enhancements.keepposition.KeepPosition`; hooks spell it out in full so that no
import line is added. "Always-start" is the upstream switch, "keep" the new one.

## 1. How the code works today

- **Store.** A queue keeps one recovery position per item, keyed by the item's uuid
  (`player/playqueue/PlayQueue.java:63`, `:457-495`). Both are serialized with the queue and
  survive the copy every intent makes (`util/SerializedCache.java:70`,
  `util/NavigationHelper.java:88`, `:601`).
- **Capture.** `Player.setRecovery()` (`player/Player.java:474-487`) writes the ExoPlayer position
  of the queue's current item, if above 0; upstream calls it next to every reload in 1.2. Progress
  saves (`player/PlayerHistoryController.kt:70`) and a history resume
  (`player/PlayerStartController.kt:147`) write it too, and only applying it clears it. So a
  stored position never tells a reload from a start.
- **Apply.** A load is a new `MediaSourceManager` (`Player.java:500-508`). It blocks the player
  (`player/PlayerPlaybackStateController.kt:117-130`), builds the source (`Player.sourceOf`,
  `Player.java:1224-1232`, on an io thread, `player/mediaitem/StreamInfoResolver.kt:26`), then
  synchronizes (`player/PlayerTransportController.kt:216-282`): `:271-280` seeks to the stored
  position if `shouldSeek()`, else to the default position, 0:00.
- **Gate.** `Player.shouldSeek()` (`Player.java:1068-1070`) is "always-start is off". Callers:
  `Player.java:1227` (start position given to the source), `PlayerTransportController.kt:272`
  (the seek), `PlayerStartController.kt:114` (seek in place).

### 1.1 The spec's "Today" claims

| Claim | Verdict from the code |
|---|---|
| Always-start (Advanced, default off) starts at 0:00 | Holds: `res/xml/advanced_settings.xml:35-40`, the gate above. |
| Player switch restarts at 0:00 | Holds whenever the switch reloads (1.3). No reload, and the place is kept, when background/foreground only toggles tracks (`player/PlayerSourceController.kt:56-77`). |
| Quality change restarts at 0:00 | Holds: `player/PlayerMenuController.kt:449-452`. |
| Error recovery restarts at 0:00 | Holds for network-type errors (`player/PlayerErrorHandler.kt:125-151`, `:198-201`) and a decoder failure after a released surface (`:153-165`). Other decoder errors close the player (`:166-185`): nothing to keep. |
| A time in a description or comments is not honoured | Holds only for times that are links (1.4 b). **Refuted** for times written as text (1.4 a): they seek the running player directly, ungated. See Q5. |
| A video link with a start time is not honoured | Holds (1.4 c). |
| With always-start off all of these work | Holds: every path uses the gate. |

### 1.2 Every path that loads the playing video again

All are calls of `Player.reloadPlayQueueManager()`, or a service restart (1.3 row 5).

| Caller | Cause | Kind |
|---|---|---|
| `PlayerStartController.kt:163` | player type changed in `handleIntent` | reload; a start if `initPlayback` ran just before |
| `PlayerStartController.kt:208` | `initPlayback`: new ExoPlayer, new or re-opened queue | start |
| `PlayerSourceController.kt:43`, `:59` | video source switched off/on | reload |
| `PlayerMenuController.kt:452` | quality | reload |
| `player/PlayerTracksController.kt:150` | audio track | reload |
| `PlayerErrorHandler.kt:165`, `:200` | error recovery | reload |
| `PlayerErrorHandler.kt:237`, `Player.java:560` | live window lost, live resumed | reload of a live stream |

### 1.3 Player switches, end to end

| # | Switch | Path |
|---|---|---|
| 1 | Page buttons Background / Popup | `fragments/detail/VideoDetailFragment.kt:523-551` -> `NavigationHelper.java:162-186` -> running service, `handleIntent`. The copy equals the player's queue (`PlayQueue.java:599-617`), so branch `:101` or `:121` keeps the ExoPlayer; then `:161-163` reloads. |
| 2 | Thumbnail tap while background/popup plays | `VideoDetailFragment.kt:835-841` -> `:553-571` -> as 1. |
| 3 | Queue screen "Switch to main / popup" (offered only for the background player, `player/PlayQueueActivity.java:106-112`; "Switch to background" is never shown) | `PlayQueueActivity.java:140-151`; for main an activity intent (`NavigationHelper.java:585-607`, `MainActivity.java:857-870`, `NavigationHelper.java:427-432`) -> `VideoDetailFragment.kt:553-571` -> as 1. |
| 4 | Minimize to popup | `Player.java:1386-1388` -> as 1. |
| 5 | Popup's fullscreen button | `player/PlayerClickController.kt:123-130`: `setRecovery()`, then **stops the service** (`player/PlayerService.java:223-227`, `:205-221`; `PlayerHolder` unbinds, `player/helper/PlayerHolder.java:307-312`), then an activity intent with a queue copy. A new service and `Player` get it: `playQueue == null`, type VIDEO to VIDEO, not the history branch (`PlayerStartController.kt:140`: a position is stored), so `initPlayback` at `:155`. For the player this is identical to "play after the player was closed". |
| 6 | Minimize to background, coming back, popup screen off/on | `player/PlayerBroadcastReceiver.kt:44-51`, `:142-155` -> `Player.java:1380-1385` -> `PlayerSourceController.kt:25-80`: reloads only at `:43` / `:59`. |

### 1.4 Where a link's time enters

| | Kind | Path | Gated |
|---|---|---|---|
| a | Time written as text: description (`util/external_communication/TextLinkifier.java:195`), comments (`info_list/holder/CommentsMiniInfoItemHolder.java:287` -> `InternalUrlsHandler.java:101-103`) | `DetailPlayerEvents.seekTo` -> `PlayerBroadcastReceiver.kt:38-43` seeks the running player; without one nothing happens | no |
| b | Timestamp link: address ending in `&t=<digits>` (description, `TextLinkifier.java:244`) or `#timestamp=<digits>` (comments, `util/CommentTextOnTouchListener.java:55`) | `util/external_communication/InternalUrlsHandler.java:97-135` -> `playOnMain` `:201-222` -> `SinglePlayQueue(info, ms)` (`player/playqueue/SinglePlayQueue.java:23-26`, stores the position) -> main player page -> `handleIntent` | yes |
| c | Video link with a start time: any other link tapped in the app (`InternalUrlsHandler.java:136-151`) or sent by another app, both via `RouterActivity` | "Show info": `NavigationHelper.java:682-698`; the page loads the raw address (`fragments/detail/VideoDetailViewModel.kt:69-80`) and builds `SinglePlayQueue(info)` (`VideoDetailFragment.kt:454`, `:580`). A player choice: `RouterActivity.java:746`, `:796`, `:806-810`. Both get the time only in `SinglePlayQueue.java:18-20`, from `info.getStartPosition()`, which the extractor parses from the address | yes |

In `handleIntent`, b and c seek in place (`:101-120`) only if the playing queue holds exactly that
one video; otherwise `initPlayback` replaces the queue (`:152-158`); never the history branch.
Stored positions that are **not** timed starts: history resume, progress saves, the cast receiver
(`cast/CastReceiver.kt:215`), Bilibili round play (its extractor reports the round's elapsed time
as start position, without a link).

## 2. Mechanism

The feature never stores or applies a position. It lifts the always-start gate, for one item and
one load, when that item carries a **mark**. Position, seek and "Use fast inexact seek" stay
upstream's, so a marked load behaves as with always-start off (AC-5, AC-6, AC-14). State is one
process-wide tracker (UI, service and every `Player` share a process: no `android:process` in the
manifest). A mark names an item by uuid, which survives queue copies and service restarts.

- **Reload mark** (at most one): item uuid + owner. Set inside `Player.reloadPlayQueueManager()`
  (H1), so by every present and future reload, owned by that `Player`; and by the popup's
  fullscreen button (H6) with owner "any player", because that reload continues in a new service.
  Set only if all hold: the last synchronization, of any player, was this player on the queue's current item (the
  ExoPlayer is on it), the ExoPlayer position is above 0, the item is not live. `initPlayback`
  and the reload right after it always fail this (new ExoPlayer, position 0): a start never sets
  a mark. A failed attempt changes nothing.
- **Timed mark** (a set of up to 16 uuids, oldest dropped): set where a queue is built from a
  timestamp link (H7) or from a start time in a video's address (H8), not for live streams or
  round play. Nothing else sets it.
- **Consumption.** Every synchronization of any item in any player (H3) moves that item's marks
  into a grant that lives for that one call and is read at the seek decision (H4), and **always**
  discards the reload mark. The seek in place (H5) consumes a timed mark too.

**A start is never taken for a reload:** a reload mark exists only from the instant a reload of
the playing item U began until the next synchronization. If that is another item (next, previous,
pick, new video), the mark is gone, so returning to U later starts at 0:00. If the player is
closed first, a new player's load of U does not fit the owner. Marks are not derived from stored
positions, so history resume and earlier-played items never fit. Items preloaded during a reload
have another uuid. **A reload is never taken for a start:** the reload's own manager
synchronizes U next, unless the user starts something else first. **A timed start is the only
exempt start:** only H7/H8 set the mark, for the uuid of the queue built for that tap; its first
load consumes it, so a later start of the same item has none (AC-14). Accepted overlap: a start
of U itself while its own reload is in flight (sub-second, same player) continues; and Q6.

## 3. New files

In `app/src/main/java/org/schabi/newpipe/enhancements/keepposition/`; tests in the same package
under `app/src/test/java/`.

### 3.1 `KeepPositionTracker.kt`: plain Kotlin, no Android imports

```kotlin
interface KeepPositionSettings {
    val alwaysStartFromBeginning: Boolean   // upstream switch, default false
    val keepPosition: Boolean               // new switch, default true
}
enum class Mark { NONE, RELOAD, TIMED }

fun shouldSeek(alwaysStartFromBeginning: Boolean, keepPosition: Boolean, mark: Mark): Boolean
fun isTimedLinkStart(startPositionSeconds: Long, isRoundPlay: Boolean, isLive: Boolean): Boolean

class KeepPositionTracker(private val settings: KeepPositionSettings) {
    fun onTimedStart(itemUuid: String)
    fun onReload(player: Any, queueItemUuid: String?, positionMs: Long, isLive: Boolean)
    fun onSwitch(player: Any, queueItemUuid: String?, positionMs: Long, isLive: Boolean)
    fun shouldSeekInPlace(player: Any, linkItemUuid: String?, playingItemUuid: String?,
                          reloadFollows: Boolean): Boolean
    fun peekMark(player: Any, itemUuid: String): Mark
    fun shouldSeekOnLoad(player: Any, itemUuid: String): Boolean
    fun onSynchronize(player: Any, itemUuid: String)
    fun shouldSeekOnSynchronize(player: Any, itemUuid: String): Boolean
    companion object { const val MAX_TIMED = 16 }
}
```

`shouldSeek`, first match wins. Settings are read at decision time, never when a mark is set.

| # | Condition | Result | AC |
|---|---|---|---|
| 1 | `alwaysStartFromBeginning == false` | `true` | AC-9 |
| 2 | `mark == TIMED` | `true` | AC-12, AC-13, AC-14, the exception in AC-8 |
| 3 | `mark == RELOAD && keepPosition` | `true` | AC-2, AC-3, AC-4 |
| 4 | otherwise | `false` | AC-7, AC-8, AC-10 |

`isTimedLinkStart` = `startPositionSeconds > 0 && !isRoundPlay && !isLive`.

Tracker state: `timed` (insertion-ordered uuids, the 17th drops the oldest); `reload` = (uuid,
owner, timedFlag) or none, owner being a player or ANY; `synced` = (player, uuid) or none;
`grant` = (uuid, Mark) or none. `player` is an opaque token compared by identity and held weakly
(tests keep their `Any()` in a `val`). "`reload` fits (p, u)": its uuid is u and its owner is p
or ANY. All methods are `@Synchronized`.

| Method | Effect |
|---|---|
| `onTimedStart(u)` | add u to `timed`. |
| `onReload(p, u, pos, live)` | no change unless `u != null && pos > 0 && !live && synced == (p, u)`. Then `reload = (u, p, flag)`; flag = timedFlag of the previous `reload` if that fits (p, u), else false. |
| `onSwitch(p, u, pos, live)` | the same with owner ANY. |
| `shouldSeekInPlace(p, link, playing, reloadFollows)` | `t` = link was in `timed`; remove it. If `t && reloadFollows && playing != null`: `reload = (playing, p, true)`. Returns `shouldSeek(settings, TIMED if t else NONE)`. |
| `peekMark(p, u)` | no change. TIMED if u is in `timed`, or `reload` fits (p, u) with timedFlag; RELOAD if `reload` fits (p, u); else NONE. |
| `shouldSeekOnLoad(p, u)` | `shouldSeek(settings, peekMark(p, u))`. |
| `onSynchronize(p, u)` | `m = peekMark(p, u)`; remove u from `timed`; `grant = (u, m)` if m is not NONE, else none; `reload = none`; `synced = (p, u)`. |
| `shouldSeekOnSynchronize(p, u)` | m = the grant's mark if its uuid is u, else NONE; `grant = none`; returns `shouldSeek(settings, m)`. |

### 3.2 `KeepPosition.kt`: Android glue, not unit tested

`class PrefsKeepPositionSettings(context: Context) : KeepPositionSettings` reads
`always_start_from_beginning_key` (default false) and `enh_keep_position_key` (default true) from
the default shared preferences on every access. `object KeepPosition` holds a lazily created
`KeepPositionTracker(PrefsKeepPositionSettings(App.getApp()))` and one `@JvmStatic` function per
hook that only unwraps arguments:

| Function | Calls |
|---|---|
| `onReload(player: Player)` | `tracker.onReload(player, player.playQueue?.item?.uuid, player.currentPosition, isLive(player))` |
| `onSwitchToMainPlayer(player: Player)` | `tracker.onSwitch(...)` with the same arguments |
| `shouldSeekOnLoad(player: Player, item: PlayerMediaItem): Boolean` | `tracker.shouldSeekOnLoad(player, item.uuid)` |
| `onSynchronize(player: Player, item: PlayerMediaItem)` | `tracker.onSynchronize(player, item.uuid)` |
| `shouldSeekOnSynchronize(player: Player, item: PlayerMediaItem): Boolean` | `tracker.shouldSeekOnSynchronize(player, item.uuid)` |
| `shouldSeekInPlace(player: Player, linkQueue: PlayQueue, oldPlayerType: PlayerService.PlayerType): Boolean` | `tracker.shouldSeekInPlace(player, linkQueue.item?.uuid, player.playQueue?.item?.uuid, oldPlayerType != player.playerType)` |
| `onTimestampLink(queue: PlayQueue)` | nothing for an empty queue; else `tracker.onTimedStart(uuid)` if `isTimedLinkStart(queue.getRecoveryPosition(item) / 1000, false, live(item.streamType))`: the same rule function as the next row, so the live exception of AC-10 is one unit-tested rule for both kinds of timed start |
| `onLinkStartPosition(queue: PlayQueue, info: StreamInfo)` | `tracker.onTimedStart(uuid)` if `isTimedLinkStart(info.startPosition, info.isRoundPlayStream, live(info.streamType))` |

`isLive(player)` mirrors the private `Player.isCurrentStreamLive()` (`Player.java:563-570`):
`StreamTypeUtil.isLiveStream` of the queue item's `streamType`, or of `player.currentStreamInfo`'s.
Only public members of `Player` are used (`getPlayQueue`, `getCurrentPosition`,
`getCurrentStreamInfo`, `getPlayerType`).

## 4. Hook points

7 upstream files, 9 lines marked `ENH:keep-position`: 6 added, 3 changed in place. Each was
checked against the cited line.

| # | Where | Line |
|---|---|---|
| H1 | `player/Player.java`, `reloadPlayQueueManager()`, new first statement before `:501` | `KP.onReload(this); // ENH:keep-position` |
| H2 | `player/Player.java:1227`, `sourceOf`, replaces `final long initialPositionMs = shouldSeek()` | `final long initialPositionMs = KP.shouldSeekOnLoad(this, item) // ENH:keep-position` |
| H3 | `player/PlayerTransportController.kt`, new line after `:240` `player.setCurrentItem(item)` | `KP.onSynchronize(player, item) // ENH:keep-position` |
| H4 | `player/PlayerTransportController.kt:272`, replaces `&& player.shouldSeek()` | `&& KP.shouldSeekOnSynchronize(player, item) // ENH:keep-position` |
| H5 | `player/PlayerStartController.kt:114`, replaces `if (player.shouldSeek()) {` | `if (KP.shouldSeekInPlace(player, newQueue, oldPlayerType)) { // ENH:keep-position` |
| H6 | `player/PlayerClickController.kt`, new line after `:124` `player.setRecovery()`, before the service is stopped | `KP.onSwitchToMainPlayer(player) // ENH:keep-position` |
| H7 | `util/external_communication/InternalUrlsHandler.java`, `playOnMain`, new line after `:221` | `KP.onTimestampLink(playQueue); // ENH:keep-position` |
| H8 | `player/playqueue/SinglePlayQueue.java`, new line after `:19`, inside the `if` | `KP.onLinkStartPosition(this, info); // ENH:keep-position` |
| H9 | `res/xml/advanced_settings.xml`, new line after `:40` | see section 5 |

H2 and H4 are continuation lines; the trailing comment is legal there in Java and Kotlin. H3 is
needed besides H4 because `:272` is not reached when no position is stored, in the error branches
(`:243-258`) or on a gapless move to the next item (`:259-261` false), and marks must be
consumed regardless. All nine hooks are single lines. H5 passes `oldPlayerType` (`:34`)
because the reload at `:161-163` after a seek in place must keep the link's time even with keep
off (AC-12). After the hooks `Player.shouldSeek()` has no callers; it stays.

Left alone on purpose: the ten call sites of 1.2 (H1 is their one common point); the other
`setRecovery()` callers (`VideoDetailFragment.kt:526`, `:546`, `:839`,
`PlayQueueActivity.java:141-153`, `Player.java:1387`, `PlayerService.java:172`, `:214`,
`PlayerServiceForAuto.java:183`, `:231`), which end in `handleIntent` and H1 or stop the player;
the track toggle (`PlayerSourceController.kt:56-77`) and the `prepare()` of a stopped player
(`PlayerStartController.kt:109-113`, `:129-133`): no reload, ExoPlayer keeps its place; the
renewal of an expired source (`player/playback/MediaSourceManager.java:523-541`): the item is
unchanged, so nothing is decided (`PlayerTransportController.kt:237-239`); live reloads (AC-10,
H1 refuses them); text times (1.4 a, ungated already); `InternalUrlsHandler.playOnPopup`
(`:165-199`, no caller); `CastReceiver.kt:215` and round play (not timed starts).

## 5. New resources

`res/values/enhancements_keep_position.xml`, in `values/` only (other languages fall back, AC-11):

| Name | English text |
|---|---|
| `enh_keep_position_key` (`translatable="false"`) | `enh_keep_position_key` |
| `enh_keep_position_title` | `Keep position of the playing video` |
| `enh_keep_position_summary` | `The video continues where it was when it moves between players, changes quality or recovers from an error` |

Boolean preference `enh_keep_position_key`, default `true` in the XML and in the glue. H9 is one
line directly after the always-start element (`advanced_settings.xml:35-40`):

```xml
        <SwitchPreferenceCompat android:defaultValue="true" android:key="@string/enh_keep_position_key" android:title="@string/enh_keep_position_title" android:summary="@string/enh_keep_position_summary" app:singleLineTitle="false" app:iconSpaceReserved="false" /> <!-- ENH:keep-position -->
```

## 6. AC coverage

Unit tests are JUnit 4 against `KeepPositionTracker.kt`, with a hand-written
`KeepPositionSettings` (both on unless stated) and plain `Any()` players. `sync(p,U)` is
`onSynchronize`; "load U in p" is `shouldSeekOnLoad`, `onSynchronize`, `shouldSeekOnSynchronize`,
and its result is that of the two `shouldSeek*` calls. Manual steps: section 7.

| AC | Piece | Verified by |
|---|---|---|
| AC-1 | H9, section 5 | Unit: parse both XML files with `javax.xml` (path `src/main/res/...`, else `app/src/main/res/...`): the new element directly follows the always-start one, default `true`, title and summary texts as in section 5. Manual M1 (how it renders). |
| AC-2 | H1, H6, H3, H4 | Unit: `sync(p,U)`, `onReload(p,U,5000,false)`, load U in p -> true; a second load -> false. `sync(p1,U)`, `onSwitch(p1,U,5000,false)`, `onReload(p2,U,0,false)`, load U in p2 -> true. Manual M2 (the hooks, every direction). |
| AC-3, AC-4 | H1 (same call as AC-2) | Unit: as AC-2; reload and load twice in a row (error loop) -> true both times. Manual M3, M4. |
| AC-5 | upstream's position; guards of `onReload` | Unit: `pos <= 0`, `u == null` or not synchronized -> `peekMark` NONE. Manual M2 (the position, inexact seek). |
| AC-6 | nothing touched | Manual M2 (paused stays paused). |
| AC-7 | rule 4, consumption, owner, guards | Unit: no mark -> false. Reload mark for U, `sync(p,V)`, load U -> false. `peekMark(p,V)` during U's reload -> NONE. Mark of p1, load U in p2 -> false. Mark, `sync(p,U)` without the decision, `sync(p,V)`, load U -> false. Manual M5. |
| AC-8 | rules 2-4 | Unit: keep off: the AC-2 sequences -> false, the AC-12 sequences -> true. Manual M6. |
| AC-9 | rule 1 | Unit: always-start off: `shouldSeek` true for every mark and keep value; all three tracker decisions true without any mark. Manual M6. |
| AC-10 | live guards | Unit: `onReload` / `onSwitch` with `live = true` -> NONE; `isTimedLinkStart(90,false,true)` false (the rule both H7 and H8 go through). Manual M7 (that the glue passes the live flag). |
| AC-11 | section 5 | Unit: the three names exist in `values/`; only the key has `translatable="false"`. |
| AC-12 | H7, H5, H2-H4 | Unit, keep off: `onTimedStart(T)`, load T -> true. `shouldSeekInPlace(p,T,U,false)` true once, then false. `sync(p,U)`, `onTimedStart(T)`, `shouldSeekInPlace(p,T,U,true)`, `onReload(p,U,90000,false)`, load U -> true. Manual M8. |
| AC-13 | H8, `isTimedLinkStart` | Unit: (90,false,false) true; (0,false,false), (90,true,false) false; then as AC-12. Manual M8. |
| AC-14 | consumption; nothing else sets TIMED | Unit: a second load of T -> false. The 17th timed uuid drops the first. After a timed load of T, `onReload(p,T,90000,false)` gives RELOAD, not TIMED. Manual M8. |

Wiring on the JVM (added after the code review, finding F13): a test reads the seven upstream
files as text (path `src/main/...`, else `app/src/main/...`) and expects these counts of lines
containing `ENH:keep-position`: `player/Player.java` 2, `player/PlayerTransportController.kt` 2,
`player/PlayerStartController.kt` 1, `player/PlayerClickController.kt` 1,
`util/external_communication/InternalUrlsHandler.java` 1, `player/playqueue/SinglePlayQueue.java`
1, `res/xml/advanced_settings.xml` 1. Each code hook line must name
`org.schabi.newpipe.enhancements.keepposition.KeepPosition` in full and call the function section
4 gives for it (`onReload`, `shouldSeekOnLoad`, `onSynchronize`, `shouldSeekOnSynchronize`,
`shouldSeekInPlace`, `onSwitchToMainPlayer`, `onTimestampLink`, `onLinkStartPosition`). A hook
lost in a rebase then fails the unit tests, as for the other features.

## 7. Manual device script

Always-start on, keep on, a video of 10+ minutes at about 2:00, unless stated.
- **M1** Advanced settings: the new switch is directly below always-start, on, summary as in 5.
- **M2** Page Background, thumbnail (back to main), Popup, the popup's fullscreen button, queue
  screen "Switch to main" and "Switch to popup"; "Minimize on app switch" set to background, then
  to popup: leave the app and return. Each time it continues within a second of where it was.
  Repeat one step paused (stays paused) and one with "Use fast inexact seek" on.
- **M3** Pick another quality, and another audio track if offered: continues.
- **M4** Flight mode until the player buffers, then back: continues.
- **M5** Next, previous, an earlier item picked in the queue, the video after a switched one, a
  video from history with "Resume playback" on, close the player and press play: all at 0:00.
- **M6** Keep off: M2-M4 restart at 0:00, M8 still goes to its time. Always-start off, keep on
  and off: M2-M5 and M8 behave as upstream.
- **M7** A live stream: switch player and change quality: at the live edge, as before. Open a
  link to a live stream with a start time (`?t=90`), and tap an `&t=` link to one if a
  description has one: at the live edge too.
- **M8** A description with an `&t=` link: tap it for the playing video alone in its queue
  (jumps, no restart), inside a longer queue, and with nothing playing. Share
  `https://youtu.be/<id>?t=90` from a browser once per "open" action. Each goes to its time;
  then close the player and press play: 0:00.

## 8. Order of work

1. Section 5 resources, then H9. 2. `KeepPositionTracker.kt` until the unit tests are green.
3. `KeepPosition.kt`. 4. H1-H8, each exactly the line of section 4. 5.
`./gradlew :app:testDebugUnitTest -DskipFormatKtlint`, `enhancements/tools/check-layers.sh origin/dev`,
and `git grep "ENH:keep-position"` lists 9 lines. 6. Section 7 on a device.

## 9. Assumptions and risks

Planned with these assumptions, all confirmed by the spec:
- **Q4, A4** (AC-12, AC-14): a timestamp link for the playing video inside a longer queue replaces
  the queue and loads at the link's time, as today with always-start off; only a one-video queue
  is sought in place.
- **Q5, A5** (AC-12, AC-14): times written as text stay untouched.
- **Q6, A6** (AC-2, AC-7): after the popup's fullscreen button, if Autoplay does not start the main
  player, pressing play continues at the kept position unless another video was started first.
- **Q7, A7** (AC-10, AC-12, AC-13): a live stream gets no timed mark.

Risks and edge cases:
- Parity, not more: the position is the one upstream stores. Where upstream loses it with
  always-start off (unknown duration in `Player.setRecovery()`, `Player.java:481-486`), so does
  the feature.
- H2 runs on an io thread: the tracker must stay synchronized.
- `handleIntent` reloads the old queue at `:161-163` while a history lookup is pending
  (`:135-151`). That sets a mark for the old item; the new item's synchronization discards it.
- The page rebuilds a queue from the link's info when it has none (`VideoDetailFragment.kt:580`,
  also after a process restore): a new timed start, as today with always-start off.
- Marks live in memory: after process death everything starts at 0:00, the safe side.
- A live stream whose queue item is not typed live, reloaded before its info is known, gets a
  reload mark and seeks as with always-start off.

## Amendment 2

Plans spec "Amendment 2, 2026-11-18" (AM-1 to AM-4) as reworded after A12 and A13. Line numbers
in this section are those of this branch (its base is `dev` at `ed88d77`, not `cd87fc7` as the
head of this file says; in the merged build `Player.java` is up to 8 lines further down).
Sections 1 to 9 stay as written except where 10.1 says otherwise. New names: **A** = the address
of an item, `itemAddress(serviceId, url)`; **both on** = always-start on and keep on.

### 10.1 Statements above that are wrong, and what holds instead

| Where | Statement | What holds |
|---|---|---|
| 1, Capture | "upstream calls it next to every reload" | `Player.setRecovery()` (`Player.java:474-487`) writes nothing while the duration is unknown: `min(pos, TIME_UNSET)` is negative. `PlayerSourceController.kt:43-44` calls it after the reload. The synchronization clears the stored position (`PlayerTransportController.kt:278`). So a reload that begins after a synchronization and before the source is prepared has no stored position (AM-3). |
| 1.1, error row | "Other decoder errors close the player: nothing to keep" | A player closed because of an error is now kept (AM-1). The closes are listed in 10.2; one of them was not known: the video page stops the service on **every** error except "behind live window". |
| 1.2 | "All are calls of `reloadPlayQueueManager()`, or a service restart" | Three more: `handleIntent` re-initialises the player when the queues differ (`PlayerStartController.kt:152-158`, AM-2); the player is closed because of an error and the next start loads the same video (AM-1); the manager replaces the playing source in place (`playback/MediaSourceManager.java:454-467`, `:523-541`, AM-4, not covered). |
| 1.3 row 1 | "The copy equals the player's queue" | Only while the page holds the player's own queue (`VideoDetailFragment.kt:642-643`). A page reopened from a list holds a fresh queue (`:137`, `:454`, `:580`). |
| 2 | "The feature never stores or applies a position" | It still never applies one. It now stores one in three places (10.4: G1, and the glue of H1 and H6). |
| 2 | "a start never sets a mark"; "If the player is closed first, a new player's load of U does not fit the owner"; "Accepted overlap: a start of U itself while its own reload is in flight" | A start of the video that is playing continues (AM-2), and so does the next start of a video whose player was closed because of an error (AM-1). Every other start stays a start. |
| 4, "Left alone" | "the renewal of an expired source ... nothing is decided" | Nothing is decided, but that the position is kept there is not shown. AM-4. |
| 7, M4 and M5 | "Flight mode ...: continues"; "close the player and press play: 0:00" | M4 depends on the player type and on Autoplay (10.2, E-b); replaced by M9 to M18. M5 holds for a close of a player that was playing or paused normally. |
| 9, first risk | "Where upstream loses it ... so does the feature" | Overridden by AM-3 while both are on. |

### 10.2 What closes the player (AM-1, and the page's stop for AM-2)

Every ExoPlayer error arrives in `PlayerErrorHandler.onPlayerError` (`PlayerErrorHandler.kt:86-196`),
on the main thread. The spec's three cases of "closed because of an error":

| | Case | Path |
|---|---|---|
| E-a | The player closes itself: `player.onPlaybackShutdown()` at `:98` (terminal SABR), `:140` (IO error with "Response code: 403"), `:180` (decoder init), `:185` (every unlisted code) | `Player.java:573-579` -> `PlayerService.stopService()` (`PlayerService.java:223-227`) -> `cleanup()` (`:205-221`) -> `Player.destroy()` (`Player.java:452-472`). Synchronous, inside `onPlayerError`. |
| E-b | The page stops the player: `player.listeners.onPlayerError(playerError, isCatchableException)` at `:195`. `isCatchableException` is true only for "behind live window" (`:102`), so this covers every other error, **also the ones just recovered** by `recoverFromNetworkError()` (`:198-201`) | `PlayerListeners.kt:82-84` -> `PlayerHolder.java:259-264` -> `VideoDetailFragment.onPlayerError` (`VideoDetailFragment.kt:702-708`) -> `hideMainPlayerOnLoadingNewStream()` (`:587-600`). For the main player type: if `isAutoplayEnabled()` (`:603-607`) it only stops ExoPlayer (`stopForImmediateReusing`; the pending reload continues in the same player); otherwise `playerHolder.stopService()` (`:598`, `PlayerHolder.java:143-147`), which destroys the service a moment later: `onDestroy` -> `cleanup()` -> `Player.destroy()`. |
| E-c | The user closes a player that has been failing since an error | any close below, while the tracker's `failing` state names that player (10.3) |

E-b is the likely cause of the owner's finding: Autoplay is "only on Wi-Fi" by default
(`PlayerHelper.java:406-429`), so `isAutoplayEnabled()` turns false the moment the phone leaves
Wi-Fi; it is also false after the page followed the player to another item
(`VideoDetailFragment.kt:698`). The player type stays "main" while the app is in the background
with "minimize to background" (`Player.java:1385`).

Every close, by anyone, ends in `Player.destroy()`: `PlayerService.cleanup()` and
`PlayerServiceForAuto.java:225-234` are its only callers. (`destroyPlayer()` is also called by
`initPlayback`; that is a re-initialisation, not a close.) The closes by the user:
`PlayerBroadcastReceiver.kt:90` (notification), `PopupWindowController.kt:249`,
`PlayerClickController.kt:144`, `PlayerMediaSession.java:146`, `VideoDetailFragment.kt:323`,
`:773`, `:598` reached from `:415` or `:511` (the page loads a video and Autoplay is not
allowed), `sleep/TimerStopReceiver.java:12`, `CarConnectionStateReceiver.java:48`,
`MediaSourceManager.java:236-238` (queue emptied; nothing in the player calls
`PlayQueue.error()`).

The design: the error (E1) puts the player into the state **failing**; the one place every
close passes (D1, `Player.destroy()`) turns "failing and not played on" into a close mark; the
page's stop (F1) does the same at once, because between its request and the destroy the dying
player may still recover.

### 10.3 Changed and new signatures

`KeepPositionTracker.kt` (plain Kotlin, no Android imports). Unchanged: `KeepPositionSettings`,
`Mark`, `shouldSeek`, `isTimedLinkStart`, `onTimedStart`, `peekMark`, `shouldSeekOnLoad`,
`shouldSeekOnSynchronize`, `MAX_TIMED`. The new parameters of existing methods have defaults,
so every existing test compiles and keeps its meaning.

```kotlin
const val NO_POSITION = -1L

/** "serviceId|url", or null when url is null or empty. The identity PlayQueue.equals() uses. */
fun itemAddress(serviceId: Int, url: String?): String?

/** Glue rule for H1 and H6: store the mark's position when the queue has none. */
fun shouldStore(markPositionMs: Long, storedPositionMs: Long): Boolean   // mark > 0 && stored <= 0

/** Whether a player that failed at failedAtMs has played on since. */
fun hasPlayedOn(failedAtMs: Long, positionMs: Long, durationKnown: Boolean, isPlaying: Boolean): Boolean
    // isPlaying || (durationKnown && abs(positionMs - failedAtMs) > KeepPositionTracker.MOVED_MS)

class KeepPositionTracker(private val settings: KeepPositionSettings) {
    // changed: return value, durationKnown
    fun onReload(player: Any, queueItemUuid: String?, positionMs: Long, isLive: Boolean,
                 durationKnown: Boolean = true): Long
    fun onSwitch(player: Any, queueItemUuid: String?, positionMs: Long, isLive: Boolean,
                 durationKnown: Boolean = true): Long
    // changed: itemAddress
    fun onSynchronize(player: Any, itemUuid: String, itemAddress: String? = null)
    // new
    fun onErrorBegin(player: Any, itemUuid: String?, itemAddress: String?, positionMs: Long,
                     isLive: Boolean, durationKnown: Boolean)
    fun onPlayerClosed(player: Any, positionMs: Long, durationKnown: Boolean, isPlaying: Boolean)
    fun onPageStopsPlayer(player: Any, playingUuid: String?, playingAddress: String?,
                          positionMs: Long, isLive: Boolean, isEnded: Boolean,
                          durationKnown: Boolean, isPlaying: Boolean, pageAddress: String?)
    fun onStartIntent(player: Any, playingUuid: String?, playingAddress: String?,
                      positionMs: Long, isLive: Boolean, isEnded: Boolean, durationKnown: Boolean,
                      newUuid: String?, newAddress: String?, sameQueue: Boolean): Long
    fun peekClosePosition(itemAddress: String): Long   // probe: the close mark's position for A, else NO_POSITION
    fun isFailing(player: Any): Boolean                // probe
    companion object { const val MAX_TIMED = 16; const val MOVED_MS = 2000L }
}
```

`RECOVERY_UNSET` is `Long.MIN_VALUE` (`PlayQueue.java:50`), so "stored <= 0" covers "unset" and a
0 written by a progress save.

New state, next to `timed`, `reload`, `synced`, `grant` of 3.1 (players held weakly, as before):

- `carried` = (owner: a player or ANY, uuid, positionMs) or none: the position the last mark for
  that item carried. Unlike `reload` it survives the synchronization of its own item. "Fits
  (p, u)" as for `reload`.
- `failing` = (player, uuid, address, positionMs) or none: that player had a playback error on
  that item at that position and is not known to have played on.
- `closeMark` = (address, positionMs, source player) or none: the any-owner mark for "the
  player of this video was closed, continue it at the next start". One slot.

**"Played on"** is `hasPlayedOn`: the player is playing right now (ExoPlayer's `isPlaying`:
ready, play-when-ready, not suppressed), or it knows its duration and its position is more than
2 seconds away from where it failed. It is evaluated only where the glue reads the player
anyway (E1, D1, F1); no hook on playback progress is needed. The retry loop cannot fool it: each
retry seeks back to the same position (the reload mark and AM-3 see to that), a source that
does not load has no duration, and a synchronization or a buffering state proves nothing and
is not used. If a retry does make the video play, that is playing on. What it can get "wrong"
is harmless by construction: a recovered player that is paused within 2 seconds of the error
position and then closed continues at the error position, which is where it was.

**Position of a mark**, `position(p, u, positionMs, durationKnown)`, first match:

| # | Condition | Position |
|---|---|---|
| 1 | `positionMs > 0` | `positionMs` |
| 2 | `!durationKnown` and `carried` fits (p, u) | `carried.positionMs` |
| 3 | otherwise | none |

Row 2 is the answer to "the player is still loading the previous reload": a player that reports
0 without a duration has not got its position back yet, and the position the previous mark
carried is the one the video had. With a known duration a 0 is a real 0 (no mark, as before).

**Methods** (all `@Synchronized`; "both on" is read from the settings inside the call):

| Method | Effect | Returns |
|---|---|---|
| `onReload(p, u, pos, live, dur)` | No change unless `u != null && !live && synced == (p, u)` and `position(p, u, pos, dur)` is some P. Then `reload = (u, p, flag)` (flag as in 3.1), `carried = (p, u, P)`. | P if a mark was set and both on, else `NO_POSITION` |
| `onSwitch(...)` | The same with owner ANY for `reload` and `carried`. | the same |
| `shouldSeekInPlace(...)` | As in 3.1; additionally `carried = none` when it returns true (the seek in place moved the position). | as in 3.1 |
| `onSynchronize(p, u, a)` | As in 3.1, then: `carried = (p, u, its position)` if it fits (p, u), else none. `failing` stays only if `failing.player === p && failing.uuid == u` (the retry of the same item); else none (another video was started). `closeMark` stays only if `a != null`, `closeMark.address == a` and `closeMark.source === p` (its own dying player); else none. | |
| `onErrorBegin(p, u, a, pos, live, dur)` | No change unless `u != null && a != null && !live && synced == (p, u)` and `position(p, u, pos, dur)` is some P. Then: if `failing` is (p, u) and `!hasPlayedOn(failing.positionMs, P, dur, false)`, no change (the first error's position stays); else `failing = (p, u, a, P)`. | |
| `onPlayerClosed(p, pos, dur, playing)` | If `failing.player === p`: if `!hasPlayedOn(failing.positionMs, pos, dur, playing)` then `closeMark = (failing.address, failing.positionMs, p)`; then `failing = none`. Else nothing. | |
| `onPageStopsPlayer(p, u, a, pos, live, ended, dur, playing, pageA)` | First match: (1) `failing.player === p` and `!hasPlayedOn(failing.positionMs, pos, dur, playing)`: `closeMark` from `failing`, as above; `failing` stays (D1 follows). (2) `u != null && a != null && a == pageA && !live && !ended && synced == (p, u)` and `position(p, u, pos, dur)` is some P: `closeMark = (a, P, p)`. (3) nothing. | |
| `onStartIntent(...)` | table below | |
| `peekClosePosition(a)`, `isFailing(p)` | no change | |

`onStartIntent`, first match wins. P4 = `position(p, playingUuid, positionMs, durationKnown)`.

| # | Condition | Effect | Returns |
|---|---|---|---|
| 1 | `newUuid == null` or `newAddress == null` | none | `NO_POSITION` |
| 2 | `sameQueue` | none (the player keeps its queue and its ExoPlayer; H1 and H5 handle it) | `NO_POSITION` |
| 3 | `newUuid` is in `timed` | `closeMark = none`, `failing = none` (a timed start wins, AC-12, AC-13) | `NO_POSITION` |
| 4 | `playingUuid != null && playingAddress == newAddress && !isLive && !isEnded && synced == (p, playingUuid)` and P4 is some P | `closeMark = none`, `failing = none`; `reload = (newUuid, p, false)`; `carried = (p, newUuid, P)` | P if both on, else `NO_POSITION` |
| 5 | `closeMark != null && closeMark.address == newAddress` | P = its position; `closeMark = none`, `failing = none`; `reload = (newUuid, ANY, false)`; `carried = (ANY, newUuid, P)` | P if both on, else `NO_POSITION` |
| 6 | otherwise (another video, an ended video, or the same one without a claim) | `closeMark = none`, `failing = none` | `NO_POSITION` |

**"The video that is playing" (row 4, A12)** means: the player this intent arrives at is
synchronized on an item with the same address as the new queue's current item, whatever its
uuid and whatever the player type was or becomes; playing, paused, buffering, or stopped by the
page for reuse (`stopForImmediateReusing`; ExoPlayer keeps the position after `stop()`); not
live; not ended (`PlayerPlaybackState.COMPLETED`: an ended video restarts at 0:00, as today;
continuing at its end would end it again at once); and at a position above 0. The condition
`playerTypeChanged` of the first version of this amendment is gone.

Rows 4 and 5 set an ordinary reload mark for the **new** queue's item, so the existing H2, H3 and
H4 do the rest, and `shouldSeek` rule 3 keeps deciding (keep off: 0:00, AC-8; always-start off:
upstream, AC-9). Row 6 never touches `reload`: the mark of the popup's fullscreen button (H6)
must survive the intent that follows it. The close mark is dropped by row 3, 4, 5 or 6 (the next
start, whatever it plays) and by the synchronization of anything but its own video in its own
dying player: "used once, or another video was started".

Checks for row 4:

- **`shouldSeekInPlace` (H5).** Row 2 comes first, and two one-item queues with the same video
  are equal, so G1 does nothing where H5 can act. A tap on the playing video with an **equal**
  queue never restarted it and still does not: branch `:101` or `:121` keeps the ExoPlayer and
  only calls `prepare()` if it was stopped.
- **Timed start.** Row 3 comes before rows 4 and 5: a queue built from a link with a time
  (H7, H8) is never given the player's or the mark's position; upstream's stored link time and
  the TIMED mark decide, as before.
- **The same address twice.** Only the current items are compared: the player's current item
  against the new queue's current item. If the player is on another item, a start of A is
  row 6 even if A is elsewhere in the player's queue. Only the new queue's current uuid gets the
  mark and the stored position; a second copy of A in the new queue starts at 0:00 when its
  turn comes. The close mark is keyed by address, so it serves whichever copy is started next.
- **Queue-guard.** That feature may ask before a tap replaces the queue. Nothing here is set at
  the tap: row 4 reads the player and sets its mark only when the start intent has arrived in
  `handleIntent`; rule (2) of `onPageStopsPlayer` runs only when the page has loaded the video
  and stops the player. A cancelled dialog leaves the tracker untouched.

**Sequence for A13: a recovered error must not resume.** Both on, U (address A) in p.

| Step | Call | `failing` | `closeMark` | Result |
|---|---|---|---|---|
| playing at 120000 | `onSynchronize(p, U, A)` earlier | none | none | |
| network error | `onErrorBegin(p, U, A, 120000, false, true)` | (p, U, A, 120000) | none | |
| recovery reload | `onReload(p, U, 120000, false, true)`, load, `onSynchronize(p, U, A)` | stays (same player, same item) | none | seek to 120000 |
| plays on for a minute | no call | stays | none | |
| user closes it | `onPlayerClosed(p, 180000, true, true)` | none | none | played on |
| same video started | `onStartIntent(p2, null, null, 0, false, false, false, N, A, false)` | none | none | `NO_POSITION`; load N: 0:00 |

And the stuck player (E-c):

| Step | Call | `failing` | `closeMark` | Result |
|---|---|---|---|---|
| network error | `onErrorBegin(p, U, A, 120000, false, true)` | (p, U, A, 120000) | none | |
| retry, synchronized, fails again | `onReload`, load, `onSynchronize(p, U, A)`, `onErrorBegin(p, U, A, 120000, false, false)` | unchanged | none | |
| ... any number of times | | unchanged | none | |
| user closes it | `onPlayerClosed(p, 120000, false, false)` | none | (A, 120000, p) | |
| same video started | `onStartIntent(p2, ..., N, A, false)` | none | none | 120000; load N seeks |

**State machine for AM-3.** Both on, U playing in p at 5000 ms, `synced = (p, U)`. "Queue" is what
upstream has stored for U; the glue column is 10.5.

| Step | Call | `reload` | `carried` | Returns | Queue after the glue |
|---|---|---|---|---|---|
| a. reload begins | `onReload(p, U, 5000, false, true)` | (U, p) | (p, U, 5000) | 5000 | 5000 (upstream's own value, or stored by the glue if it had none) |
| b. second reload before a. was synchronized | `onReload(p, U, 5000 or 0, false, false)` | (U, p) | (p, U, 5000) | 5000 | 5000 (kept) |
| c. load, synchronize | `shouldSeekOnLoad` true, `onSynchronize(p, U, A)`, `shouldSeekOnSynchronize` true | none | (p, U, 5000) | | upstream seeks to 5000 and clears it: unset |
| d. reload before the source of c. is prepared | `onReload(p, U, 5000, false, false)`; or `(p, U, 0, false, false)` | (U, p) | (p, U, 5000) | 5000 | 5000, stored by the glue: this is the fix |
| e. load, synchronize | as c. | none | (p, U, 5000) | | seek to 5000 |
| f. playing again, later reload at 9000 | `onReload(p, U, 9000, false, true)` | (U, p) | (p, U, 9000) | 9000 | 9000 |
| g. another item | `onSynchronize(p, V, B)` | none | none | | |
| h. back at U, at 0 without duration | `onSynchronize(p, U, A)`, `onReload(p, U, 0, false, false)` | none | none | `NO_POSITION` | untouched |

Without the amendment step d. leaves the queue unset and e. seeks to the default position, 0:00.

### 10.4 Hooks

Four new lines: one each in `PlayerStartController.kt`, `PlayerErrorHandler.kt`,
`VideoDetailFragment.kt` and `Player.java`. The nine existing hook lines keep their exact text;
H1, H3 and H6 change only in the glue. (The first version of this amendment had a second line
E2 at the end of `onPlayerError`; D1 replaces it.)

**G1, `player/PlayerStartController.kt`**, new line between `:99` and `:100`:

```kotlin
         * */
        org.schabi.newpipe.enhancements.keepposition.KeepPosition.onStartIntent(player, newQueue) // ENH:keep-position
        // seek to timestamp if stream is already playing
```

Why here: after the two enqueue returns (`:42-55`), which are not starts; before the first read
of the new queue's stored position (`:105`, and `:140`), and before `initPlayback` (`:155`,
`:203`) destroys the ExoPlayer whose position row 4 reads. Nothing between `:77` and here
changes either queue, so the glue's `player.playQueue == newQueue` equals `samePlayQueue`. Call
order after it, when the glue stored a position in `newQueue` (rows 4 and 5, both on): branch
`:101` is not entered (see "Checks for row 4"; with unequal service ids and the same url it is
entered, H5 refuses, nothing is re-initialised and the video simply goes on); branch `:121`
needs `samePlayQueue`; the history branch `:135` needs an unset position and is skipped; `:155`
runs `initPlayback(newQueue, ...)`, the call the history branch would have made after its
lookup. So the queue is replaced exactly as today; only the lookup, whose single effect is a
stored position, is left out. Then `initPlayback`, and `:161-163` if the type changed, call H1
with the new ExoPlayer: `synced` is not (p, new uuid), nothing changes. H2 sees the mark, H3
takes it, H4 seeks to what G1 stored.

**E1, `player/PlayerErrorHandler.kt`**, `onPlayerError`, new line after `:87`:

```kotlin
        Log.e(Player.TAG, "ExoPlayer - onPlayerError() called with:", error)
        org.schabi.newpipe.enhancements.keepposition.KeepPosition.onErrorBegin(player) // ENH:keep-position
```

The first statement that can read the position, before any branch stops, reloads or destroys the
player. ExoPlayer is idle after the error and still holds the position (10.9).

**D1, `player/Player.java`**, `destroy()`, new line after `:455`:

```java
            Log.d(TAG, "destroy() called");
        }
        org.schabi.newpipe.enhancements.keepposition.KeepPosition.onPlayerClosed(this); // ENH:keep-position
```

The one statement every close passes (10.2), and the ExoPlayer is still alive: `destroyPlayer()`
(`:460`) stops and releases it afterwards. Before it, `cleanup()` only saves progress and
detaches views; nothing there changes position, duration or play state.

**F1, `fragments/detail/VideoDetailFragment.kt`**, `hideMainPlayerOnLoadingNewStream`, new line
between `:597` and `:598`:

```kotlin
        } else {
            org.schabi.newpipe.enhancements.keepposition.KeepPosition.onPageStopsPlayer(player, vm.serviceId, vm.url) // ENH:keep-position
            playerHolder.stopService()
```

The exact statement with which the page closes the player. It serves two cases. E-b: called
from `:706` inside `onPlayerError`, after E1; rule (1) sets the close mark at once. AM-2 without
Autoplay: called from `:415` when the page has loaded a video; if that is the video the player
is on, rule (2) sets the close mark, so that pressing play on the page continues (with Autoplay
allowed the page takes the other branch, the player lives on and G1 row 4 does it). `vm.url` is
the page's video at `:415` and `:706`; at `:511` it is still the page being left (see Risks).
`player` is non-null and of the main type here (`:590`).

Orders. E-a: E1 (`failing`) -> `:98/:140/:180/:185` -> `cleanup()` -> D1: not played on ->
`closeMark`. E-b: E1 -> `:199-200` (H1: reload mark of p) -> `:195` -> F1 rule (1): `closeMark`
-> `stopService` requested -> later, in any order, the reload's synchronization (same video,
same player: `failing` and `closeMark` stay) and `onDestroy` -> D1 (sets the same mark again, or
nothing if the dying player played on; the mark of F1 stays either way). E-c: E1 -> retries ->
the user's close -> D1 -> `closeMark`. Then for all: the user starts the video -> new service
-> `handleIntent` -> G1 row 5.

### 10.5 `KeepPosition.kt` (glue)

`address(item)` = `itemAddress(item.serviceId, item.url)`; `dur(player)` = `player.duration > 0`.

| Function | Body |
|---|---|
| `onReload(player)` (H1) | `q = player.playQueue`, `item = q?.item`; `P = tracker.onReload(player, item?.uuid, player.currentPosition, isLive(player), dur(player))`; `if (q != null && item != null && shouldStore(P, q.getRecoveryPosition(item))) q.setRecovery(q.index, P)` |
| `onSwitchToMainPlayer(player)` (H6) | the same with `tracker.onSwitch` |
| `onSynchronize(player, item)` (H3) | `tracker.onSynchronize(player, item.uuid, address(item))` |
| `onErrorBegin(player: Player)` (E1) | `item = player.playQueue?.item`; `tracker.onErrorBegin(player, item?.uuid, item?.let(::address), player.currentPosition, isLive(player), dur(player))` |
| `onPlayerClosed(player: Player)` (D1) | `tracker.onPlayerClosed(player, player.currentPosition, dur(player), player.isPlaying)` |
| `onPageStopsPlayer(player: Player?, pageServiceId: Int, pageUrl: String?)` (F1) | nothing if `player == null`; `item = player.playQueue?.item`; `tracker.onPageStopsPlayer(player, item?.uuid, item?.let(::address), player.currentPosition, isLive(player), player.currentState.isCompleted, dur(player), player.isPlaying, itemAddress(pageServiceId, pageUrl))` |
| `onStartIntent(player: Player, newQueue: PlayQueue)` (G1) | `playing = player.playQueue?.item`, `new = newQueue.item`; `P = tracker.onStartIntent(player, playing?.uuid, playing?.let(::address), player.currentPosition, isLive(player), player.currentState.isCompleted, dur(player), new?.uuid, new?.let(::address), player.playQueue == newQueue)`; `if (new != null && P > 0) newQueue.setRecovery(newQueue.index, P)` |

`Player.getDuration()` (`Player.java:1755-1757`) is 0 without an ExoPlayer and `C.TIME_UNSET`
(negative) while unknown; `Player.isPlaying()` (`:1459-1461`) is ExoPlayer's `isPlaying`;
`getCurrentState()` (`:1443`) keeps `COMPLETED` after a `stop()` (the idle callback only clears
`isPrepared`, `PlayerPlaybackStateController.kt:67-68`). G1 overwrites whatever the new queue has
stored: the position of the mark is "the position it had"; H1 and H6 only fill a gap, so
upstream's own value stays where it has one (AC-5). `setRecovery` before `queue.init()` is safe
(`PlayQueue.java:637-641`; upstream does it at `PlayerStartController.kt:147`). Only public
members of upstream classes are used.

### 10.6 Marked lines after the amendment

9 upstream files, 13 lines (was 7 and 9). Per file, in file order, the function each line calls:

| File | Count | Functions |
|---|---|---|
| `player/Player.java` | 3 | `onPlayerClosed`, `onReload`, `shouldSeekOnLoad` (the last two unchanged) |
| `player/PlayerTransportController.kt` | 2 | `onSynchronize`, `shouldSeekOnSynchronize` (unchanged) |
| `player/PlayerStartController.kt` | 2 | `onStartIntent`, `shouldSeekInPlace` |
| `player/PlayerClickController.kt` | 1 | `onSwitchToMainPlayer` (unchanged) |
| `player/PlayerErrorHandler.kt` | 1 | `onErrorBegin` |
| `fragments/detail/VideoDetailFragment.kt` | 1 | `onPageStopsPlayer` |
| `util/external_communication/InternalUrlsHandler.java` | 1 | `onTimestampLink` (unchanged) |
| `player/playqueue/SinglePlayQueue.java` | 1 | `onLinkStartPosition` (unchanged) |
| `res/xml/advanced_settings.xml` | 1 | unchanged |

Exact text of the four new lines, without indentation (8 spaces for G1, E1, D1; 12 for F1):

```
org.schabi.newpipe.enhancements.keepposition.KeepPosition.onStartIntent(player, newQueue) // ENH:keep-position
org.schabi.newpipe.enhancements.keepposition.KeepPosition.onErrorBegin(player) // ENH:keep-position
org.schabi.newpipe.enhancements.keepposition.KeepPosition.onPlayerClosed(this); // ENH:keep-position
org.schabi.newpipe.enhancements.keepposition.KeepPosition.onPageStopsPlayer(player, vm.serviceId, vm.url) // ENH:keep-position
```

`git grep "ENH:keep-position" -- app/src/main` lists 13 lines.

### 10.7 Tests

**Existing tests.** All compile unchanged and stay green (defaults: `durationKnown = true`,
`itemAddress = null`; none calls a new method). Their meaning narrows: AC-7's "pressing play
after the player was closed begins at 0:00"
(`KeepPositionTrackerStartTest.ac7_playAfterThePlayerWasClosedBeginsAtZero`, and the class
comment "a start never sets a mark") now means a player that was not failing and a start that
passed no `onStartIntent` claim; the KDoc should say so and point to the AM-1 and AM-2 tests.
`ac7_reloadMarkOfOnePlayerDoesNotFitAnotherPlayer` stays true: the close mark is a separate
mark, not a wider owner.

**New tracker tests** (both on unless stated; `sync(p, U, A)` is `onSynchronize`; "load" as in
section 6 but with the address where a row says so; p1, p2 are different players; U, N are
uuids of the same video with address A; V has address B). `err(p,U,A,pos,dur)` is
`onErrorBegin(p,U,A,pos,false,dur)`; `closed(p,pos,dur,playing)` is `onPlayerClosed`;
`start(p,N,A)` is `onStartIntent(p,null,null,0,false,false,false,N,A,false)` (a new player).

AM-1:

| # | Sequence | Expected |
|---|---|---|
| 1 | `sync(p1,U,A)`, `err(p1,U,A,5000,true)`, `closed(p1,5000,true,false)` (E-a) | `isFailing(p1)` was true after the error, false after the close; `peekClosePosition(A)` 5000 |
| 2 | then `start(p2,N,A)` | returns 5000; `peekMark(p2,N)` RELOAD; `peekClosePosition(A)` `NO_POSITION`; load N in p2 seeks; a second load of N does not |
| 3 | the first table "Sequence for A13" (recovered, played on, closed) | as in the table: no mark, 0:00 |
| 4 | the second table (stuck player closed by the user) | as in the table |
| 5 | `sync`, `err(…5000,true)`, then `closed(p1,5000,true,true)` (playing); `closed(p1,9000,true,false)` (moved 4 s); `closed(p1,6500,true,false)` (within 2 s); `closed(p1,9000,false,false)` (no duration) | no mark; no mark; 5000; 5000 |
| 6 | `closed(p2,…)` while p1 is failing | nothing changes; p1 still failing |
| 7 | `closed(p1,…)` with no error before | no mark |
| 8 | `sync`, `err`, `onPageStopsPlayer(p1,U,A,5000,false,false,true,false,A)`, then `closed(p1,5000,false,false)` (E-b) | 5000 after the page's stop and after the close; then as 2 |
| 9 | as 8, but between the two: `onReload(p1,U,5000,false,true)`, load U in p1 with address A, and the close is `closed(p1,30000,true,true)` (the dying player recovered) | the reload's load seeks; `peekClosePosition(A)` stays 5000; the start of 2 returns 5000 |
| 10 | `sync`, `err(…5000,true)`, later `onPageStopsPlayer(p1,U,A,90000,false,false,true,true,B)` (healthy again, the page loads another video) | no mark (rule 1 refused: played on; rule 2 refused: other address) |
| 11 | as 1, then `start(p2,V-uuid,B)`, then `start(p2,N,A)` | both `NO_POSITION`; the mark is gone after the first |
| 12 | as 1, then `sync(p2,V,B)`; or `sync(p2,N,A)` (same video, another player, no intent) | mark gone |
| 13 | `sync(p1,U,A)`, `err`, then `sync(p1,V,B)` (next item in the failing player), `closed(p1,0,false,false)` | not failing after the sync; no mark |
| 14 | `err` of a live stream; with uuid or address null; in a player not synchronized on the item; at position 0 with known duration | not failing; a close sets no mark |
| 15 | `sync`, `err(…5000,true)`, retry, `err(…5000,false)`, `err(…0,false)` | `failing` keeps 5000 |
| 16 | `sync`, `err(…5000,true)`, later `err(…60000,true)` (played on in between, new error) | a close now marks 60000 |
| 17 | `sync(p1,U,A)`, `onReload(p1,U,5000,false,true)`, load U, `err(p1,U,A,0,false)`, `closed(p1,0,false,false)` | 5000 (the carried position) |
| 18 | 2 with keep off; with always-start off | returns `NO_POSITION` both times; keep off: load N does not seek; always-start off: every decision seeks (AC-9) |
| 19 | as 1, `onTimedStart(N)`, then `start(p2,N,A)` | `NO_POSITION`, close mark gone, load N is TIMED and seeks |
| 20 | as 1, then `onStartIntent(p2,…,N,A,sameQueue = true)` | `NO_POSITION`, the mark stays |
| 21 | two closes: A at 5000, then B at 7000 | only B's mark |

AM-2 (U playing in p at 5000, `sync(p,U,A)` done; `tap(…)` is
`onStartIntent(p,U,A,5000,false,false,true,N,A,false)` unless a row changes an argument):

| # | Sequence | Expected |
|---|---|---|
| 1 | `tap` | 5000; `peekMark(p,N)` RELOAD, `peekMark(p,U)` NONE |
| 2 | then `onReload(p,N,0,false,false)` once or twice (`initPlayback`, `:161-163`), load N in p | mark unchanged by the reloads; load seeks; second load does not; a later `tap`-less load of N: 0:00 |
| 3 | `isEnded = true` | `NO_POSITION`, no mark (an ended video restarts) |
| 4 | `sameQueue = true` | `NO_POSITION`, no mark, an existing reload mark for U untouched |
| 5 | new address B | `NO_POSITION`, no mark |
| 6 | `isLive = true`; position 0 with known duration; a player that is not synchronized on U (`sync(p,V,B)` last, playing uuid U) | `NO_POSITION`, no mark |
| 7 | N is timed (`onTimedStart(N)` first) | `NO_POSITION`; `peekMark(p,N)` TIMED; load N seeks as a timed start, a second load does not |
| 8 | keep off; always-start off | `NO_POSITION`; mark set; load N: keep off no seek, always-start off seeks |
| 9 | `sync(p1,U,A)`, `onSwitch(p1,U,5000,false)` (H6), then `start(p2,U,A)` | `NO_POSITION` and `peekMark(p2,U)` still RELOAD (row 6 leaves `reload` alone) |
| 10 | a close mark for A at 4000 exists (`err(p,U,A,4000,true)`, `onPageStopsPlayer(p,U,A,4000,false,false,true,false,A)`), then `tap` | row 4 wins: 5000, close mark gone |
| 11 | `tap` at position 0 without duration after `onReload(p,U,5000,false,true)` and its load | 5000 (carried) |
| 12 | the page stops the player for the same video: `onPageStopsPlayer(p,U,A,5000,false,false,true,true,A)`, `closed(p,5000,true,true)`, `start(p2,N,A)` | `peekClosePosition(A)` 5000 after the first call and after the close; the start returns 5000 |
| 13 | 12 with `pageAddress` B or null; with `isEnded`; with `isLive`; at position 0 with known duration | no mark; the start returns `NO_POSITION` |
| 14 | 12, then `start(p2,V-uuid,B)` before the start of N | both `NO_POSITION` |
| 15 | a player closed with no error and no page stop: `closed(p,5000,true,true)`, `start(p2,N,A)` | `NO_POSITION` (AC-7 for a normal close) |

AM-3: the table "State machine for AM-3" in 10.3, one test per step sequence a-c, a-e, f, g-h;
plus the three rows of "Position of a mark"; `onSwitch` with the same rows; `onReload` returns
`NO_POSITION` with keep off and with always-start off while `peekMark` is RELOAD; `carried` of p1
gives nothing to p2 (`sync(p1,U)`, reload at 5000, load, then `sync(p2,U)`,
`onReload(p2,U,0,false,false)`: `NO_POSITION`, no mark); after `shouldSeekInPlace` returned true
a reload at 0 without duration sets no mark from an older `carried`.

Rule functions: `shouldStore(5000, Long.MIN_VALUE)` true, `(5000, 0)` true, `(5000, 4000)` false,
`(NO_POSITION, Long.MIN_VALUE)` false, `(0, 0)` false. `itemAddress(0, "u")` is `"0|u"`,
differs from `itemAddress(1, "u")`; null for a null or empty url. `hasPlayedOn(5000, 5000,
true, false)` false; `(5000, 7000, true, false)` false (exactly 2 s); `(5000, 7001, true,
false)` true; `(5000, 2999, true, false)` true; `(5000, 90000, false, false)` false;
`(5000, 5000, false, true)` true.

**Wiring test.** The map of `KeepPositionWiringTest` becomes the table of 10.6. Add placement
checks on the file text: in `Player.java` the `onPlayerClosed` line is after the line containing
`public void destroy()` and before the next line containing `destroyPlayer();`; in
`PlayerErrorHandler.kt` the `onErrorBegin` line is before the first line containing
`player.onPlaybackShutdown()` and before the first containing `player.saveStreamProgressState()`;
in `VideoDetailFragment.kt` the next non-blank line after the hook is
`playerHolder.stopService()` and the previous one is `} else {`; in `PlayerStartController.kt`
the `onStartIntent` line is after the line containing `val samePlayQueue` and before the first
line containing `newQueue.getRecoveryPosition(`.

**Device script** (adds to section 7; both on, a video of 10+ minutes at about 2:00, a debug
build). M4 is replaced by M9 and M11.

- **M9 (AM-1, the page closes the player).** Autoplay "Only on Wi-Fi" (the default), mobile data
  available. Play on the video's page in the main player on Wi-Fi. Switch Wi-Fi off. The player
  disappears from the page (thumbnail) and an error notification may show. Press play on the
  page: continues within a few seconds of where it was. Repeat with the app in the background
  when Wi-Fi goes ("Minimize on app switch": background), then return and press play.
- **M10 (AM-1, the error shuts the player down).** Settings > Debug: show "Crash the player".
  While playing, page menu "Crash the player" > "Remote". The player closes. Press play:
  continues. Then crash it again, play **another** video, come back to the first: 0:00.
- **M11 (AM-3).** Background player, flight mode on for 30 seconds (several failed recoveries in
  a row), flight mode off: continues where it was, not at 0:00. Also: pick another quality and,
  before the picture is back, pick a third one: continues.
- **M12 (AM-2, another player).** Play U in the background player. Long-press another video in
  a list and enqueue it. Tap U in a list or in the history (confirm the queue question if
  asked): its page opens without playing. Tap the thumbnail: the main player continues where
  the background player was; the queue holds only U, as before this change. Repeat from the
  popup player.
- **M13 (AM-2, same player, Autoplay allowed).** On Wi-Fi, U in the main player, another video
  enqueued, the page minimized. Tap U in a list: the page opens and U continues where it was,
  playing. The same with U paused: continues at the position (playing or not as today).
- **M14 (AM-2, same player, Autoplay not allowed).** Autoplay "Never" (or on mobile data). As
  M13: the page opens without a player. Press play: continues where it was. Then tap **another**
  video, do not play it, go back to U and press play: 0:00.
- **M15 (AM-2 limits).** Let U play to its end, tap U in a list: 0:00. While U plays, open a
  link to U with a time (`?t=90`, or an `&t=` link in a description): goes to the link's time.
  Cancel the queue question of M12 if one is shown: U keeps playing untouched, and a later
  normal close and start is 0:00.
- **M16 (AM-1, stuck player closed by the user).** Background player (then the popup player),
  flight mode on, wait until it shows loading or an error, close it from the notification,
  flight mode off, start the same video from a list: continues where the error hit.
- **M17 (AM-1, recovered error does not resume).** Background player, flight mode on for a few
  seconds and off again, let it play on for a minute, close it from the notification, start
  the same video: 0:00.
- **M18 (switches, live).** M9, M13 and M16 with keep off: 0:00; with always-start off: as
  upstream. M9 and M13 with a live stream: at the live edge.

### 10.8 Merge check

`git diff origin/dev <branch>` for every local branch, on the files of this amendment:

| File | Edit here | Other branches | Result |
|---|---|---|---|
| `player/Player.java` | one line added after `:455` in `destroy()` (H1 at `:501`, H2 at `:1228` unchanged) | `crash-fixes` and `crash-fixes-more` add `:353-359` in `initPlayer`; `player-memory` adds `:378` in `setupMediaSession` | nearest foreign change is 77 lines above: merges cleanly. In the merged build `destroy()` has the same text, 8 lines further down. |
| `player/PlayerStartController.kt` | one line added after `:99` | `player-memory` replaces `:217` inside `initPlayback` | 117 lines apart: clean |
| `player/PlayerErrorHandler.kt` | one line added after `:87` | none (identical to `dev` on every branch and in `build/device-test`) | clean |
| `fragments/detail/VideoDetailFragment.kt` | one line added after `:597` | none | clean |
| `player/PlayerClickController.kt` | none (H6 unchanged) | `crash-fixes-more` changes `:184` | nothing to merge |
| `player/PlayerTransportController.kt`, `player/PlayerProgressController.kt`, `player/playqueue/PlayQueue.java` | none | `player-memory`, `crash-fixes-more` (progress), `queue-guard` (`PlayQueue.java:326`) | nothing to merge |

No conflict is expected.

### 10.9 Risks, and what was checked

ExoPlayer 2.18.7, read with `javap -c` in the cached `exoplayer-core-2.18.7` runtime jar:

| Behaviour relied on | Status |
|---|---|
| `getCurrentPosition()` inside `onPlayerError` still returns the position: the internal player stops with "reset position" false, and `stop()` / `stopInternal(false, ...)` copy the playback info with only the state set to idle | checked in `ExoPlayerImpl.stopInternal`, `getCurrentPositionUsInternal`, `ExoPlayerImplInternal.stopInternal` -> `resetInternal(.., false, ..)` |
| After `stop()` (the block of a reload, `stopForImmediateReusing`) the position and the timeline, so the duration, are kept | checked, same methods |
| `onPlayerError` is delivered before `onPlaybackStateChanged(IDLE)`, in one batch | checked in `ExoPlayerImpl.updatePlaybackInfo`. Not relied on: E1 only reads. |
| `setMediaSource(source, false)` keeps window index and position as a masked position; `seekTo` is masked at once. So a retrying player reports the error position, not 0 | checked in `ExoPlayerImpl.setMediaSourcesInternal` (reads `getCurrentPosition()`). That the app's playlist source always offers that window index is **assumed**; if not, ExoPlayer falls back to 0, "Position of a mark" row 2 takes over, and `hasPlayedOn` is false without a duration. |
| `getDuration()` is `TIME_UNSET` until the new source is prepared; `isPlaying()` is false in every state but ready with play-when-ready | assumed (documented behaviour, not traced through the app's sources) |
| D1 reads a living ExoPlayer: `destroy()` is entered before `destroyPlayer()` releases it | read in `Player.java:452-460` |
| A released player | never read |

App behaviour, read in the code and not run: the page's `onPlayerError` is called synchronously
from `:195`; `PlayerService.stopService()` destroys synchronously, `context.stopService()` does
not; `Player.destroy()` has no caller but the two services' `cleanup()`; the page reloads on a
tap of the same video and stops or reuses the main player at `:415`
(`NavigationHelper.java:433-435`, `VideoDetailFragment.kt:130-139`, `:411-415`). How the
queue-guard dialog routes such a tap was not read; the plan does not depend on it.

Risks:

- **Which cause the owner hit is not known.** A log of one reproduction would settle it:
  `ExoPlayer - onPlayerError()` followed by `destroy() called` without
  `onPlaybackShutdown() called` is E-b; with it, E-a; `Playback - Rewinding to correct index`
  with no `Setting recovery` before it is AM-3.
- **AM-4 is not covered.** A log would show `MediaSource - Reloading currently playing` or
  `MediaSource - Loaded=[...]` / `Updating index=[n]` for the playing index with no
  `Playback - onPlaybackBlock() called` before it and no `Playback - Rewinding to correct index`
  after it, and the position back at 0. It needs an edit inside `MediaSourceManager`.
- **"Played on" is sampled, not tracked.** Wrong only in these ways: a recovered player paused
  within 2 seconds of the error position and then closed continues there (the same place); a
  recovered player that the user seeks back to within 2 seconds of the error position, pauses
  and closes, likewise; a failing player whose old source still reports a duration and in which
  the user drags the seek bar more than 2 seconds away before closing starts at 0:00.
- **F1 rule (2) at `:511`** (back inside the page's history): the page being left is compared,
  not the one being shown. Leaving U's page while the main player plays U, without Autoplay,
  sets a close mark for U; it is dropped as soon as anything else is started, and otherwise a
  later start of U continues. See Q14.
- The autoplay branch of E-b (`stopForImmediateReusing`) keeps the player alive; the reload
  mark covers it, and `failing` covers a close before it played on.
- `carried` can be stale for a video that never reports a duration and sits at 0: a reload
  there would go back to the last mark's position. Live streams are refused.
- G1 skips the history lookup when it stored a position; with "Resume playback" on, the
  history's own position is not used for that one start.
- A tap on the playing video now keeps its position but still replaces the queue and
  re-initialises the player (a short reload), as today.
- E1, D1, F1 and G1 run on the main thread; the tracker stays synchronized for H2.
- The marks live in memory: after process death the next start is 0:00, as the spec says.

### 10.10 Order of work

1. Tests: 10.7 (they fail until the code exists). 2. `KeepPositionTracker.kt`: 10.3.
3. `KeepPosition.kt`: 10.5. 4. G1, E1, D1, F1: exactly the lines of 10.4 and 10.6. 5. Unit
tests, `check-layers.sh origin/dev`, `git grep "ENH:keep-position" -- app/src/main` lists 13
lines. 6. M9 to M18 on a device.

AC coverage added: AM-1 = E1, D1, F1 rule (1), G1 row 5, H2 to H4 (M9, M10, M16, M17);
AM-2 = G1 row 4, F1 rule (2) with G1 row 5, H2 to H4 (M12 to M15); AM-3 = glue of H1 and H6,
`carried` (M11); AM-4 = none.

## Diagnostics (2026-11-22)

The owner reports that after playback stops and is started again, the video still begins at
0:00 (issue mselin/PipePipe#25, after amendment 2). The path cannot be told from reading.

In debug builds (`MainActivity.DEBUG`), the glue `KeepPosition.kt` logs every hook call under
the tag `KeepPosition`: the hook, the player, the item (first 8 characters of its uuid and its
address), the position and whether the duration is known, the decision or the position the
tracker returned, what was stored in the queue, and the settings that decide: "Keep position",
"Always start play from beginning", watch history and "Resume playback". No behaviour
changes; the tracker and the hook lines are untouched. Release builds log nothing.

## Amendment 3 (2026-12-11): upstream's video page is Java again

Upstream commit `efde586` reverted its refactor of the video page: `VideoDetailFragment.kt` is
gone and `fragments/detail/VideoDetailFragment.java` holds the page again. No acceptance
criterion changes and nothing changes in `enhancements/keepposition/`. Hook F1 moves to the Java
file with the same call; the other twelve marked lines are in files upstream kept.

**F1, `fragments/detail/VideoDetailFragment.java`**, `private void
hideMainPlayerOnLoadingNewStream()`, in the branch without Autoplay, directly above
`playerHolder.stopService();`, indented 12 spaces:

```java
            org.schabi.newpipe.enhancements.keepposition.KeepPosition.onPageStopsPlayer(player, serviceId, url); // ENH:keep-position
```

`serviceId` and `url` are the page's own fields (what `vm.serviceId` and `vm.url` were).
`player` is not `null` there, because the method returns earlier unless
`player.videoPlayerSelected()`; `onPageStopsPlayer` takes a nullable player all the same. Where
the sections above name `VideoDetailFragment.kt` or line numbers of it, they describe the page
before this amendment; the paths through the page (Background, Popup, thumbnail, Back, the
error) are the same in the Java file.

Tests. `KeepPositionWiringTest` reads F1 from the Java file: its text, 12 spaces, the lines
around it (`} else {` above, `playerHolder.stopService();` below) and the method it is in. No
plain function changed. Device script: unchanged.
