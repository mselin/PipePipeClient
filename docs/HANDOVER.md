# Handover

Working state of the fork's enhancement work in `mselin/PipePipeClient` (this repo, the lead),
`mselin/PipePipeExtractor` and `mselin/PipePipe`; the other two point here. Rules for this file:
`docs/HANDOVER-PROTOCOL.md`. Design doc: `enhancements/PROCESS.md`. Roadmap: `enhancements/TODO.md`
(stale since 2026-11-16, see Established), reports `enhancements/BACKLOG.md`, review `enhancements/FINDINGS.md`.

## Task

yes, accepted, write the tests

Did you make sabotaged version of PipePipe client? At first the version worked well for few days, now it is not working so well. Same thing happened previously.

Updated PipePipe, PipePipeClient and PipePipeExtractor to the upstream versions, make new build.

Also do the review, because last version worked perfectly till today morning, and today morning it's update started slowing down and becoming crashy

(Owner's messages of 2026-12-15. "accepted" = the working assumptions Q1-Q3 of `refresh-queue`. Upstream moved: client `dev` `7cdb1ff` -> `110db45` (15 commits: feed default switched to the RSS path `86ac238`, error handling reworked `110db45`, playlist-thumbnail crash fixed `b6c708c`, plugin token accounts); extractor `main` `39dd1d5` -> `81fe8ef`; PipePipe `main` `84ab76c` -> `ad91577`.)

## Plan

Old heads: local `refs/presync-20261215/*` (lost with the container; the remote had them before the push).

1. Sync onto the new upstream. Done: extractor and PipePipe clean (patch-id of old -> new diff = upstream's diff). Client: 14 branches clean, 4 adapted in place with plan amendments dated 2026-12-15:
   - keep-position: `PlayerErrorHandler.kt` was rewritten upstream; the `onErrorBegin` line is again the first statement after the log line.
   - release-views: upstream's `BaseStateFragment` now clears and null-checks `errorPanelHelper` itself; our guards there are dropped, two lines stay (`emptyStateView`, `loadingProgressBar` set to null). `ChannelVideosFragment.onDestroyView` kept.
   - crash-fixes: upstream removed `ChannelFragment.isContentUnsupported()`; the `onResume` condition is one line, the method 8 marked lines.
   - crash-fixes-more: upstream fixed the playlist-without-thumbnail crash (`b6c708c`); our line is dropped, 45 lines in 11 files; spec note (the playlist now takes the added video's thumbnail).
   - backup-safety: upstream's two plugin cookie-override keys are listed in `REVIEWED_NOT_LOGIN` (stored in `plugin_<id>` files that no export reads).
2. `build/device-test` rebuilt, full local build and tests. Done, 0 failures.
3. Push, CI, device-build draft, certificate. See Verification.
4. `refresh-queue` Tests and Code layers. Done 2026-12-15: six test classes and six source files in `.../enhancements/refreshqueue/`, 4 marked lines in `FeedLoadService.kt`, 2 in `FeedFragment.kt`, two refresh-cooldown files edited (report kept per feed in `EndReports`). Q1-Q6 answered. Check: suite green, layer check passes, merged last into `build/device-test`.
5. Review of build `0016e30` for "worked for days, then slow and crashy". Done, see Established.

## Established

Owner's rules (verbatim where quoted):
- Spec -> Plan -> Tests -> Code, one commit per layer (`spec(f):`, `plan(f):`, `test(f):`, `code(f):`); questions only through the append-only `enhancements/<f>/questions.md`; `enhancements/tools/check-layers.sh origin/dev` and `--open-questions` must pass.
- "One feature at time is good. One PR per feature too." "Do not make automatically pr to original project": PRs stay inside the forks and name the fork as target explicitly.
- "PR is like a free puppy. When you get one, you own it": follow up on your PRs; the owner merges.
- Private: the owner's e-mail, uploaded backups and logs are never committed or sent anywhere; the debug keystore lives only in the Actions secret.

Branches (heads on 2026-12-15):
- Client: `dev` = upstream `110db45` (5.6.2 and later), never committed to. `enhancements/base` `6569827` = dev + CI, `enhancements/` docs and tools; `enhancements/integration` = base.
- Client PRs (branch -> base): #2 group-sort, #3 queue-guard, #4 default-open-action (on #3), #5 keep-position, #6 release-views, #7 group-dialog, #8 tls-checks, #9 crash-fixes, #10 backup-safety, #11 subscription-scale, #12 player-memory, #13 download-fixes, #14 crash-fixes-more (on #9), #15 feed-live-update (on #11), #16 refresh-cooldown (on #15). All others target `enhancements/integration`.
- `build/device-test` `f0d8022`: reset to base, then merge in order group-sort, default-open-action, keep-position, release-views, group-dialog, backup-safety, tls-checks, crash-fixes-more, player-memory, download-fixes, refresh-queue (which contains refresh-cooldown). Rebuilt, never rebased. A push runs `.github/workflows/device-build.yml`: APK as a public pre-release with a tag `device-test-<date>-<commit>` (owner's decision 2026-12-16; newest 5 kept, older ones removed with their tags; workflow change is on `enhancements/base`, feature branches still sit on the older base until the next sync), signed with the Actions secret keystore, certificate SHA-256 `da396bcc...b136c8a`.
- Extractor: `main` = upstream `81fe8ef`; `enhancements/base` `4856ef6`; integration = base; `fix/keep-tls-checks` `6c8d780` (PR #1 into integration); `build/device-test` = that fix. CI job `extractor-tests`.
- PipePipe: `main` = upstream `ad91577`; Issues on (findings filed 2026-11-16 as 1-23).
- Rulesets (owner-made): client "Default" (dev), "dev PR", "CI" (integration and `feature/**` require `layers` and `unit-tests`, admin bypass); extractor "Default", "main PR", "CI" (`extractor-tests`).

Build and test:
- `flock /tmp/pipepipe-gradle.lock ./gradlew :app:testDebugUnitTest --rerun :app:compileDebugAndroidTestKotlin :app:assembleDebug -DskipFormatKtlint --console=plain`, with the extractor at `../PipePipeExtractor` on the matching branch (`fix/keep-tls-checks`).
- Rebasing after a sync: base onto `dev`, then each branch onto its parent's new head using the parent's old head as upstream (`git rebase --onto <parent> <parent-old-head> <branch>`).

Device diagnostics (owner's GrapheneOS phone, package `InfinityLoop1309.NewPipeEnhanced.debug`):
- ACRA catches app crashes, so they are not in `adb logcat -b crash`. Use `adb shell dumpsys activity exit-info <package>`; ANR stacks: `adb shell dumpsys dropbox --print data_app_anr`.
- Logs: `adb logcat -G 64M` first, then `adb logcat -b events,system,main -d > kill.txt`.

Review of build `0016e30` (2026-12-15, source only, no log or stack trace from the phone; the owner: fine for four days, slow and crashy from the morning of 2026-12-15, same pattern with an earlier build):
- No time bomb, date or use-count check, hidden network call or unbounded state in the fork: every added line outside `enhancements/` is marked, build files unchanged, the only clock reads are `LazySeekbarPreviews.kt:165`, `SkipReports.kt:33` and the cooldown's `now`. With default settings the fork sends no more requests than upstream.
- Best-supported cause, unproven: that build loads each YouTube channel with an anonymous InnerTube `browse` POST, 6 in parallel, no pause, ~1600 per "All" refresh, and every failed channel is retried by every later refresh (no backoff). Upstream moved all users to the RSS path on 2026-12-13 (`86ac238`, with a settings migration) and calls the channel-page path a blocking risk. While blocked, the extractor repeats up to three extra requests per channel under a static lock (`YoutubeParsingHelper.java:696-730`). This sync has the RSS default.
- That build misreads several rejections as "channel gone" and offers Unsubscribe (`FeedFragment.kt:856-882,938-976`); fixed upstream by `ba1a8d5`/`110db45`, in this sync.
- Crash candidates, none confirmed: fork, a synchronous list update during a refresh racing a pending `updateAsync` (`feedliveupdate/FeedListUpdate.kt:44-48`); upstream, the feed page's stream has no error handler (`FeedViewModel.kt:74`). An oversized error list is ruled out (20 traces max).
- Fork cost that is constant from day one: during a refresh the list query reruns per stored batch (at most every 2.12 s) and up to 500 rows are diffed on the main thread.
- To confirm on the phone: refresh a small group, then `adb logcat -d -v time -s FeedLoadManager:* FeedLoadService:* UndeliveredErrors:* App:* AndroidRuntime:*` (`ReCaptchaException`/`AntiBotException` = throttled, `ParsingException` = changed response); a crash: `adb shell dumpsys activity exit-info <package>` and the ACRA report.
- Earlier reading (2026-12-11): the group editor's picker bug and the 2-4 requests per channel were upstream's and are fixed; a pull while another refresh runs is dropped silently (what `refresh-queue` changes).

Findings of 2026-11-27 (from the owner's logs):
- ANRs: Groupie 2.10.1 `Section.update` is quadratic (`DiffCallback` -> `GroupUtils.getItem` walks the list); 1600 subscriptions took ~3 s per update in the debug build (ANR stack 24.11 15:03). Fixed by subscription-scale AC-8 (Subscriptions tab) and AC-9 (group editor `FeedGroupDialog.kt:367`, group page `SubscriptionListFragment.kt:216`) with `enhancements/subscriptionscale/SectionUpdate.kt`.
- Background exits "FREEZER / Sync transaction while frozen" (importance 400, nothing playing) are the OS freezer; the log shows the system Calendar provider killed the same way. Cost: a cold start.
- 27.11 07:52 jump to 0:00 was a new queue item. Upstream side bug: `Player.setRecovery()` wrote the old item's position (77 s) onto the new item; keep-position ignored it (H4 seek=false).
- Keep-position does not cover: a play after the player was closed (error, Android Auto, notification); Android Auto's `MediaBrowserPlaybackPreparer`; a page reopened with a non-equal queue. The owner has "Always start from beginning" on, so every fresh start is 0:00.
- Upstream 5.6.0 (`aa31606`) loads seek previews at the first touch; D-pad seeking shows none until then. player-memory keeps its bounded loader on top (`LazySeekbarPreviews.clear()`).
- RSS 1.3-1.9 GB with a ~70 MB Java heap (native memory); no out-of-memory exit seen.

## Changes

- Sync of 2026-12-15: all client, extractor and PipePipe branches rebased onto the new upstream; five client features adapted (Plan step 1). PRs keep their numbers.
- `feature/refresh-queue` (on `feature/refresh-cooldown`): spec, plan, tests, code; head `989e14e`; PR into `feature/refresh-cooldown` inside the fork. `FeedEventManager.reset()` hides its idle from current subscribers (`FeedEventManager.kt:22-26`), so `QueueService` samples the holder every 150 ms to see that the page took the end (Q6/A6).
- Sync of 2026-12-11: video-page hooks moved to Java, Compose hooks dropped, feed-live-update adapted to upstream's own "list stays visible".
- Handover bootstrap (2026-11-27): client PR mselin/PipePipeClient#17, extractor PR mselin/PipePipeExtractor#2, PipePipe PR mselin/PipePipe#28.

## Verification

- Sync of 2026-12-23 (upstream v5.7.1 and later: client `dev` `6a56da4` -> `6cfedbb`, extractor `main` -> `3f0e742`, PipePipe `main` -> `0e2462d`). Upstream added sorting of the Subscriptions tab, group export, search in the add-to-playlist dialog, and switched the feed's RSS path off by default again (`d36318c`). One conflict: `SubscriptionViewModel.kt` (subscription-scale); its two changed lines now sit inside upstream's `combineLatest` (plan amendment and spec note of 2026-12-23: a list sorted by subscriber count re-sorts on new counts only when the tab is reopened). Wiring test adapted. Other files changed on both sides read, hooks in place. Local, `build/device-test` `f0d8022` with the extractor on `dddef67`: 2039 unit tests, 2 skipped, 0 failed; androidTest sources compile; APKs built; layer check passes. Push at most 3 branches per `git push`, or GitHub creates no push events and CI does not start; otherwise start runs with `gh api -X POST repos/<o>/<r>/actions/workflows/<file>/dispatches -f ref=<branch>`.
- CI after the sync of 2026-12-23: `layers` and `unit-tests` passed on base and all 17 feature branches, `extractor-tests` on the extractor branches (three jobs re-run for failed dependency or plugin downloads, a known flake). Public pre-release `device-test-20261223-1939-f0d8022`: certificate `da396bcc...b136c8a`; 37 of 39 dex files identical to the local build, the other two differ as before only in lambda-class numbering and one debug parameter name.
- CI and the device-build draft after the push: `layers` and `unit-tests` passed on all 17 synced client branches (one `unit-tests` run on feed-live-update failed resolving a Gradle plugin and was re-run), `extractor-tests` on the 3 extractor branches. Draft `device-test-20261215-0917-0666077`: certificate SHA-256 `da396bcc...b136c8a`; all 39 dex files identical to the local build.
- Unverified on a device: all of `refresh-queue` (the service restarting itself for the next request, the up-to-3 s gap between two refreshes in which Cancel has nothing to cancel, the notification count); everything adapted in the syncs of 2026-12-11 and 2026-12-15; the review's cause (needs the log above). The draft of 0666077 (CI line above) is the build without refresh-queue.

## Dead ends

- `--refresh-dependencies`: Maven Central throttles this machine. Never use it.
- GraphQL (`gh pr list`) is refused here: use `gh api repos/...` (REST). Job logs: `gh api repos/<o>/<r>/actions/jobs/<id>/logs`; failed jobs can be re-run.
- Repository settings, releases and remote branch deletion are refused from a session; the owner does them in the UI.
- The device-build secret must be an Actions secret, not an Agents secret.
- A 16 MB log buffer covers ~15 minutes of the debug build. Dropbox ANR entries often lack Java stacks ("tombstoned reported failure").
- A new container starts with an empty Gradle cache and Maven Central answers 429: retry in a loop (each try caches more), set `ANDROID_HOME=/opt/android-sdk`, and symlink the extractor as `../PipePipeExtractor` next to the worktrees. CI can fail the same way on plugin resolution; re-run the job.
- Rebasing a child onto a recomputed merge-base after the parent moved caused add/add conflicts; use the parent's old head.

## Next

Owner: install the newest public pre-release of `f0d8022` (releases page) (RSS feed path by default). If refresh is still slow or the app crashes, capture the log named in Established before anything else; do not press Unsubscribe on a "Could not load feed" dialog while refresh misbehaves.

Next action here: follow the `refresh-queue` PR and the device-build draft of `85c77aa`; then the owner's device checklist (plan section 10): pull on group A then B (message, waiting line, notification count), pull twice (already waiting), Cancel, leave the app mid-queue, pull inside the cooldown ("Nothing refreshed" with Refresh anyway).

Candidate next tasks: the list-update race of `FeedListUpdate.kt:44-48` (make the refresh-time update asynchronous too, or cancel the pending one); a backoff for channels that fail repeatedly; keep-position for starts after a close and for Android Auto; refresh `enhancements/TODO.md` and `PROCESS.md`.

## Subagent files

None.
