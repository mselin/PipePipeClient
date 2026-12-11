# Handover

Working state of the fork's enhancement work in `mselin/PipePipeClient` (this repo, the lead),
`mselin/PipePipeExtractor` and `mselin/PipePipe`; the other two point here. Rules for this file:
`docs/HANDOVER-PROTOCOL.md`. Design doc: `enhancements/PROCESS.md`. Roadmap: `enhancements/TODO.md`
(stale since 2026-11-16, see Established), reports `enhancements/BACKLOG.md`, review `enhancements/FINDINGS.md`.

## Task

Updated PipePipe, PipePipeClient and PipePipeExtractor repos main to the same level as originals, make new build.

Also somehow Updating channels doesn't seem to work, check that.

(Owner's message of 2026-12-11. Upstream moved: client `dev` `80661a4` -> `7cdb1ff` (25 commits: v5.6.1, v5.6.2, the video page back in Java (`efde586` reverts the #111 refactor), the Compose lists removed (`d76e680`), feed refresh reworked (`c3ec541`, `68f2e48`, `7ba6f34`, `7cdb1ff`)); extractor `main` `8fa38a4` -> `39dd1d5` (10 commits); PipePipe `main` `5c06ea7` -> `84ab76c` (5 commits).)

## Plan

Old heads of every branch: local `refs/presync-20261211/*`. The branches as they were before 5.6.0: local tags `pre-560/*`.

1. Extractor and PipePipe branches onto the new upstream. Check: old -> new diff has the patch-id of upstream's diff. Done, pushed.
2. Client base and the branches git rebases cleanly (base, group-sort, group-dialog, backup-safety, download-fixes, tls-checks, release-views, player-memory, default-open-action, docs/handover). Done.
3. Client branches with conflicts or broken tests, resolved in place (the conflicting commit is resolved, test and plan commits are amended with `--fixup` + `rebase -i --autosquash`, each plan got an amendment dated 2026-12-11). Check per branch: `check-layers.sh`, its unit tests. Done.
   - crash-fixes: `PlayerBroadcastReceiver.kt` hook moved to upstream's `ACTION_SEEK_TO` branch (same line text).
   - queue-guard: P1-P6 moved from `VideoDetailFragment.kt` to `VideoDetailFragment.java`; `QueueGuard.kt` uses `expandMainPlayer(context)` and the `ACTION_SEEK_TO` broadcast instead of the removed `DetailPlayerEvents`.
   - keep-position: F1 moved to `VideoDetailFragment.java`.
   - subscription-scale: the 4 hooks in the removed Compose files dropped; now 32 lines in 9 files.
   - crash-fixes-more: C1d is two lines of `VideoDetailFragment.java` (tap and long press); 46 lines in 12 files.
   - feed-live-update: upstream `7cdb1ff` keeps the list visible itself and removed the in-page progress display and `isRefreshing`. Our line in `handleProgressState` became a changed line at its call site in `handleResult`; FeedFragment is 6 added, 6 changed. `spec.md` has a note of 2026-12-11 (AC-1 and AC-4 are now upstream's, AC-6 is the pull indicator) for the owner to read.
   - refresh-cooldown: no line moved; its wiring test follows feed-live-update's new line, and `notifications_settings.xml` lost upstream's "fetch channel tabs" entry.
4. `build/device-test` rebuilt; full local build and unit tests. Check: 0 failures. Done.
5. Push everything with `--force-with-lease`; integration = base. CI on all branches; `device-build` draft, certificate checked; APK link to the owner. See Verification.
6. "Updating channels doesn't seem to work": read on the installed build `924c900`. Done, see Established; the owner still has to say which page they meant.

## Established

Owner's rules (verbatim where quoted):
- Spec -> Plan -> Tests -> Code, one commit per layer (`spec(f):`, `plan(f):`, `test(f):`, `code(f):`); questions only through the append-only `enhancements/<f>/questions.md`; `enhancements/tools/check-layers.sh origin/dev` and `--open-questions` must pass.
- "One feature at time is good. One PR per feature too." "Do not make automatically pr to original project": PRs stay inside the forks and name the fork as target explicitly.
- "PR is like a free puppy. When you get one, you own it": follow up on your PRs; the owner merges.
- Private: the owner's e-mail, uploaded backups and logs are never committed or sent anywhere; the debug keystore lives only in the Actions secret.

Branches (heads on 2026-12-11):
- Client: `dev` = upstream `7cdb1ff` (5.6.2 and later; the video page is Java again, no Compose lists), never committed to. `enhancements/base` `8aba07d` = dev + CI, `enhancements/` docs and tools; `enhancements/integration` = base.
- Client PRs (branch -> base): #2 group-sort, #3 queue-guard, #4 default-open-action (on #3), #5 keep-position, #6 release-views, #7 group-dialog, #8 tls-checks, #9 crash-fixes, #10 backup-safety, #11 subscription-scale, #12 player-memory, #13 download-fixes, #14 crash-fixes-more (on #9), #15 feed-live-update (on #11), #16 refresh-cooldown (on #15). All others target `enhancements/integration`.
- `build/device-test` `0016e30`: reset to base, then merge in order group-sort, default-open-action, keep-position, release-views, group-dialog, backup-safety, tls-checks, crash-fixes-more, player-memory, download-fixes, refresh-cooldown. Rebuilt, never rebased. A push runs `.github/workflows/device-build.yml`: APK as a draft pre-release (newest 5 kept), signed with the Actions secret keystore, certificate SHA-256 `da396bcc...b136c8a`.
- Extractor: `main` = upstream `39dd1d5`; `enhancements/base` `be51098`; integration = base; `fix/keep-tls-checks` `9da2ef2` (PR #1 into integration); `build/device-test` = that fix. CI job `extractor-tests`.
- PipePipe: `main` = upstream `84ab76c`; Issues on (findings filed 2026-11-16 as 1-23).
- Rulesets (owner-made): client "Default" (dev), "dev PR", "CI" (integration and `feature/**` require `layers` and `unit-tests`, admin bypass); extractor "Default", "main PR", "CI" (`extractor-tests`).

Build and test:
- `flock /tmp/pipepipe-gradle.lock ./gradlew :app:testDebugUnitTest --rerun :app:compileDebugAndroidTestKotlin :app:assembleDebug -DskipFormatKtlint --console=plain`, with the extractor at `../PipePipeExtractor` on the matching branch (`fix/keep-tls-checks`).
- Rebasing after a sync: base onto `dev`, then each branch onto its parent's new head using the parent's old head as upstream (`git rebase --onto <parent> <parent-old-head> <branch>`).

Device diagnostics (owner's GrapheneOS phone, package `InfinityLoop1309.NewPipeEnhanced.debug`):
- ACRA catches app crashes, so they are not in `adb logcat -b crash`. Use `adb shell dumpsys activity exit-info <package>`; ANR stacks: `adb shell dumpsys dropbox --print data_app_anr`.
- Logs: `adb logcat -G 64M` first, then `adb logcat -b events,system,main -d > kill.txt`.

"Updating channels doesn't seem to work" (2026-12-11, read on `924c900`, nothing run, no log from the owner):
- No defect found in the fork's lines on the refresh path (cooldown rule, refresh log, live update, on-screen gate, list updates).
- Upstream at `80661a4`, fixed by this sync: the group editor's channel picker listed only channels already in the group (`FeedGroupDialogViewModel.kt:39` -> `SubscriptionManager.getSubscriptions`; fixed by `5137852`). The feed refresh made 2-4 requests per YouTube channel (every tab), one failed tab failed the channel, and `delay()` without a scheduler ran the fetches on computation threads (fixed by `c3ec541`, `68f2e48`, `7ba6f34`). Side effect of `c3ec541`: shorts and livestream tabs are no longer fetched for the feed and the setting for it is gone.
- Fork behaviour that is as specified but silent: a pull on group B while group A refreshes is dropped without a sign (feed-live-update AC-11); a refresh in which every channel is in cooldown shows only an 8 s message. No fork line on this path logs.
- To tell the cases apart on the phone: `adb logcat -d -v threadtime | grep -E "FeedLoadService|FeedLoadManager"` after one pull (`onStartCommand` = the pull arrived; `Failed to extract from channel ...` per failed channel; `AntiBotException`/429 = rate limit), and `adb exec-out run-as <package> cat shared_prefs/<package>_preferences.xml | grep -E "feed_update_threshold_key|enh_refresh_cooldown"`.

Findings of 2026-11-27 (from the owner's logs):
- ANRs: Groupie 2.10.1 `Section.update` is quadratic (`DiffCallback` -> `GroupUtils.getItem` walks the list); 1600 subscriptions took ~3 s per update in the debug build (ANR stack 24.11 15:03). Fixed by subscription-scale AC-8 (Subscriptions tab) and AC-9 (group editor `FeedGroupDialog.kt:367`, group page `SubscriptionListFragment.kt:216`) with `enhancements/subscriptionscale/SectionUpdate.kt`.
- Background exits "FREEZER / Sync transaction while frozen" (importance 400, nothing playing) are the OS freezer; the log shows the system Calendar provider killed the same way. Cost: a cold start.
- 27.11 07:52 jump to 0:00 was a new queue item. Upstream side bug: `Player.setRecovery()` wrote the old item's position (77 s) onto the new item; keep-position ignored it (H4 seek=false).
- Keep-position does not cover: a play after the player was closed (error, Android Auto, notification); Android Auto's `MediaBrowserPlaybackPreparer`; a page reopened with a non-equal queue. The owner has "Always start from beginning" on, so every fresh start is 0:00.
- Upstream 5.6.0 (`aa31606`) loads seek previews at the first touch; D-pad seeking shows none until then. player-memory keeps its bounded loader on top (`LazySeekbarPreviews.clear()`).
- RSS 1.3-1.9 GB with a ~70 MB Java heap (native memory); no out-of-memory exit seen.

## Changes

- Sync of 2026-12-11: every client branch (`enhancements/base`, `docs/handover`, the 15 `feature/*`, `build/device-test`), every extractor branch and PipePipe `docs/handover` rebased onto the new upstream. Seven client features were adapted (Plan step 3). PRs keep their numbers.
- Sync of 2026-11-30: all branches rebased, no conflicts.
- Handover bootstrap (2026-11-27): client PR mselin/PipePipeClient#17 into `enhancements/base`; extractor PR mselin/PipePipeExtractor#2; PipePipe PR mselin/PipePipe#28 into `main`. The redirect links resolve once #17 is merged.

## Verification

- Local, `build/device-test` `0016e30` with the extractor on `9da2ef2`: 1982 unit tests, 2 skipped, 0 failed; androidTest sources compile; debug APKs (5.6.2) built. `check-layers.sh origin/dev` and `--open-questions` pass on device-test; the layer check passes on each adapted branch against its parent.
- Extractor: old -> new diff = upstream's diff (patch-id) on all three branches.
- CI and the device-build draft after the push: `layers` and `unit-tests` passed on all 17 client branches, `extractor-tests` on the 3 extractor branches (one run on `fix/keep-tls-checks` failed resolving Gradle plugins and was re-run). Draft `device-test-20261211-1020-0016e30`: certificate SHA-256 `da396bcc...b136c8a`, `classes.dex` identical to the local build.
- Unverified on a device: everything adapted in this sync (queue-guard P1-P6, keep-position F1 and crash-fixes-more C1d on the Java video page; the feed during a refresh on top of upstream's new page); AC-8 and AC-9 of subscription-scale; the device checklists of all features.

## Dead ends

- `--refresh-dependencies`: Maven Central throttles this machine. Never use it.
- GraphQL (`gh pr list`) is refused here: use `gh api repos/...` (REST). Job logs: `gh api repos/<o>/<r>/actions/jobs/<id>/logs`; failed jobs can be re-run.
- Repository settings, releases and remote branch deletion are refused from a session; the owner does them in the UI.
- The device-build secret must be an Actions secret, not an Agents secret.
- A 16 MB log buffer covers ~15 minutes of the debug build. Dropbox ANR entries often lack Java stacks ("tombstoned reported failure").
- Rebasing a child onto a recomputed merge-base after the parent moved caused add/add conflicts; use the parent's old head.

## Next

Owner's follow-up of 2026-12-11: "Updating channels" meant the feed refresh on a group and on "All" ("refresh can be quite slow"); then "yes, write the spec, queue it". New feature `refresh-queue`: branch `feature/refresh-queue` on `feature/refresh-cooldown`, `enhancements/refresh-queue/spec.md` committed (`0670058`), pushed, no PR yet. Next action: the owner reads the spec (choices to confirm: Cancel drops the waiting requests too; a group asked for while "All" runs still waits; nothing kept across a restart); then the plan layer.

Owner: install draft `device-test-20261211-1020-0016e30` (drafts are only visible when signed in to GitHub as the repo owner) and try one refresh at a time; if a single refresh still does nothing, capture the log in Established.

Candidate next tasks: keep-position for starts after a close and for Android Auto; the upstream `setRecovery` wrong-item position; refresh `enhancements/TODO.md` and `PROCESS.md`; the native memory use.

## Subagent files

None.
