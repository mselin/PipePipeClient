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

Old heads of every branch: local `refs/presync-20261211/*`. The branches as they were before 5.6.0 (video page in Java): local tags `pre-560/*`.

1. Extractor and PipePipe branches onto the new upstream. Check: old -> new diff has the patch-id of upstream's diff. Done locally (extractor base `be51098`, fix `9da2ef2`, docs `6531729`; PipePipe docs `e58b45d`), not pushed.
2. Client base and the branches git rebases cleanly: base `8aba07d`, group-sort, group-dialog, backup-safety, download-fixes, tls-checks, release-views, player-memory, default-open-action, refresh-cooldown, docs/handover. Check: unit tests of each in the device-test build. Rebased locally, tests not run.
3. Client branches with conflicts, resolved in place (the conflicting commit is resolved, the test and plan commits are amended with `--fixup` + `rebase -i --autosquash`, each plan got an amendment dated 2026-12-11). Check per branch: `check-layers.sh origin/dev`, its unit tests. All rebased locally, layer check passed; unit tests only run for queue-guard so far.
   - crash-fixes: `PlayerBroadcastReceiver.kt` hook moved to upstream's `ACTION_SEEK_TO` branch (same line text).
   - queue-guard: P1-P6 moved from `VideoDetailFragment.kt` to `VideoDetailFragment.java`; `QueueGuard.kt` uses `expandMainPlayer(context)` and the `ACTION_SEEK_TO` broadcast instead of the removed `DetailPlayerEvents`.
   - keep-position: F1 moved to `VideoDetailFragment.java` (`onPageStopsPlayer(player, serviceId, url);`).
   - subscription-scale: the 4 hooks in the removed Compose files dropped; now 32 lines in 9 files.
   - crash-fixes-more: C1d moved from `DetailActions.kt` to two lines of `VideoDetailFragment.java` (tap and long press); 46 lines in 12 files.
   - feed-live-update: upstream `7cdb1ff` now keeps the list visible itself and removed the in-page progress display; our hook moved from inside `handleProgressState` to its call site in `handleResult`. Tests, plan and spec note still to adapt.
4. `build/device-test` rebuilt; full local build and unit tests. Check: 0 failures.
5. Push everything with `--force-with-lease`; integration = base. CI on all branches; `device-build` draft, certificate checked; APK link to the owner.
6. "Updating channels doesn't seem to work": investigation on the installed build `924c900` (snapshot worktrees `/home/user/wt/snapshot-924c900`, `/home/user/wt/snapshot-extractor-99b14d2`), see Subagent files. Check: a cause with evidence, or the log the owner must capture.

## Established

Owner's rules (verbatim where quoted):
- Spec -> Plan -> Tests -> Code, one commit per layer (`spec(f):`, `plan(f):`, `test(f):`, `code(f):`); questions only through the append-only `enhancements/<f>/questions.md`; `enhancements/tools/check-layers.sh origin/dev` and `--open-questions` must pass.
- "One feature at time is good. One PR per feature too." "Do not make automatically pr to original project": PRs stay inside the forks and name the fork as target explicitly.
- "PR is like a free puppy. When you get one, you own it": follow up on your PRs; the owner merges.
- Private: the owner's e-mail, uploaded backups and logs are never committed or sent anywhere; the debug keystore lives only in the Actions secret.

Branches (heads on 2026-11-30):
- Client: `dev` = upstream `80661a4` (5.6.0 `aa31606` + EJS solver assets and SABR read-ahead batches), never committed to. `enhancements/base` `f5e1e81` = dev + CI, `enhancements/` docs and tools; `enhancements/integration` = base.
- Client PRs (branch -> base): #2 group-sort, #3 queue-guard, #4 default-open-action (on #3), #5 keep-position, #6 release-views, #7 group-dialog, #8 tls-checks, #9 crash-fixes, #10 backup-safety, #11 subscription-scale, #12 player-memory, #13 download-fixes, #14 crash-fixes-more (on #9), #15 feed-live-update (on #11), #16 refresh-cooldown (on #15). All others target `enhancements/integration`.
- `build/device-test` `924c900`: reset to group-sort, then merge in order default-open-action, keep-position, release-views, group-dialog, backup-safety, tls-checks, crash-fixes-more, player-memory, download-fixes, refresh-cooldown. Rebuilt, never rebased. A push runs `.github/workflows/device-build.yml`: APK as a draft pre-release (newest 5 kept), signed with the Actions secret keystore, certificate SHA-256 `da396bcc...b136c8a`.
- Extractor: `main` = upstream `8fa38a4`; `enhancements/base` `bc793c3`; integration = base; `fix/keep-tls-checks` `99b14d2` (PR #1 into integration); `build/device-test` = that fix. CI job `extractor-tests`.
- PipePipe: `main` = upstream v5.6.0 (`5c06ea7`, upstream unchanged on 2026-11-30); Issues on (findings filed 2026-11-16 as 1-23).
- Rulesets (owner-made): client "Default" (dev), "dev PR", "CI" (integration and `feature/**` require `layers` and `unit-tests`, admin bypass); extractor "Default", "main PR", "CI" (`extractor-tests`).

Build and test:
- `flock /tmp/pipepipe-gradle.lock ./gradlew :app:testDebugUnitTest --rerun :app:compileDebugAndroidTestKotlin :app:assembleDebug -DskipFormatKtlint --console=plain`, with the extractor at `../PipePipeExtractor` on the matching branch (`fix/keep-tls-checks`).
- Rebasing after a sync: base onto `dev`, then each branch onto its parent's new head using the parent's old head as upstream (`git rebase --onto <parent> <parent-old-head> <branch>`).

Device diagnostics (owner's GrapheneOS phone, package `InfinityLoop1309.NewPipeEnhanced.debug`):
- ACRA catches app crashes, so they are not in `adb logcat -b crash`. Use `adb shell dumpsys activity exit-info <package>`; ANR stacks: `adb shell dumpsys dropbox --print data_app_anr`.
- Logs: `adb logcat -G 64M` first, then `adb logcat -b events,system,main -d > kill.txt`.

Findings of 2026-11-27 (from the owner's logs):
- ANRs: Groupie 2.10.1 `Section.update` is quadratic (`DiffCallback` -> `GroupUtils.getItem` walks the list); 1600 subscriptions took ~3 s per update in the debug build (ANR stack 24.11 15:03). Fixed by subscription-scale AC-8 (Subscriptions tab) and AC-9 (group editor `FeedGroupDialog.kt:367`, group page `SubscriptionListFragment.kt:216`) with `enhancements/subscriptionscale/SectionUpdate.kt`.
- Background exits "FREEZER / Sync transaction while frozen" (importance 400, nothing playing) are the OS freezer; the log shows the system Calendar provider killed the same way. Cost: a cold start.
- 27.11 07:52 jump to 0:00 was a new queue item. Upstream side bug: `Player.setRecovery()` wrote the old item's position (77 s) onto the new item; keep-position ignored it (H4 seek=false).
- Keep-position does not cover: a play after the player was closed (error, Android Auto, notification); Android Auto's `MediaBrowserPlaybackPreparer`; a page reopened with a non-equal queue. The owner has "Always start from beginning" on, so every fresh start is 0:00.
- Upstream 5.6.0 (`aa31606`) loads seek previews at the first touch; D-pad seeking shows none until then. player-memory keeps its bounded loader on top (`LazySeekbarPreviews.clear()`).
- RSS 1.3-1.9 GB with a ~70 MB Java heap (native memory); no out-of-memory exit seen.

## Changes

- Sync of 2026-11-30: every client branch (`enhancements/base`, `docs/handover`, the 15 `feature/*`, `build/device-test`) and every extractor branch (`enhancements/base`, `fix/keep-tls-checks`, `docs/handover`, `build/device-test`) rebased onto the new upstream; no conflicts, no fork file changed. PRs keep their numbers.
- Handover bootstrap (2026-11-27): client `docs/handover` (`docs/HANDOVER-PROTOCOL.md`, this file, pointer lines in `enhancements/PROCESS.md` and `TODO.md`), PR mselin/PipePipeClient#17 into `enhancements/base`; extractor `docs/handover` (`docs/HANDOVER.md` redirect, pointer line in `enhancements/README.md`), PR mselin/PipePipeExtractor#2 into `enhancements/base`; PipePipe `docs/handover` (`docs/HANDOVER.md` redirect), PR mselin/PipePipe#28 into `main`, which makes it the fork's only addition to `main`.
- The redirect links point at the client's `enhancements/base`; they resolve once #17 is merged.

## Verification

- Sync: all 17 client and 3 extractor branches: old -> new diff = upstream's diff (patch-id); `check-layers.sh` passed on all 16 client branches with commits; device-test merge without conflicts. Full local run of `build/device-test` `924c900`: 1984 unit tests, 2 skipped, 0 failed; APKs built.
- CI after the push: `layers` and `unit-tests` passed on all 17 client branches and their PRs, `extractor-tests` on all 3 extractor branches. Draft `device-test-20261130-0035-924c900`: certificate SHA-256 `da396bcc...b136c8a`, `classes.dex` identical to the local build.
- Before the sync: `build/device-test` `449193e`, 1984 unit tests, 2 skipped, 0 failed; CI green on every branch.
- Unverified on a device: AC-8 and AC-9; the device checklists of all features; keep-position with the KeepPosition log.

## Dead ends

- `--refresh-dependencies`: Maven Central throttles this machine. Never use it.
- GraphQL (`gh pr list`) is refused here: use `gh api repos/...` (REST). Job logs: `gh api repos/<o>/<r>/actions/jobs/<id>/logs`; failed jobs can be re-run.
- Repository settings, releases and remote branch deletion are refused from a session; the owner does them in the UI.
- The device-build secret must be an Actions secret, not an Agents secret.
- A 16 MB log buffer covers ~15 minutes of the debug build. Dropbox ANR entries often lack Java stacks ("tombstoned reported failure").
- Rebasing a child onto a recomputed merge-base after the parent moved caused add/add conflicts; use the parent's old head.

## Next

Owner: install draft `device-test-20261130-0035-924c900` (449193e + upstream's two commits) and run the AC-8/AC-9 device check (during a feed refresh: switch tabs, open a channel and return, search the Subscriptions tab, the group editor and "All" channels; `adb logcat -s Choreographer` must show no "Skipped" above 30 frames).

Candidate next tasks: keep-position for starts after a close and for Android Auto (needs the owner's spec answer and a KeepPosition log); the upstream `setRecovery` wrong-item position; refresh `enhancements/TODO.md` and `PROCESS.md` (branch list, PR targets); the native memory use.

## Subagent files

- `docs/handover/updating-channels.md`: investigation of the owner's "Updating channels doesn't seem to work" on build `924c900`; running (started 2026-12-11).
