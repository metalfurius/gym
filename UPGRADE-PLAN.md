# My Workout Tracker - Product and Technical Roadmap

Last reviewed: November 29, 2026

## Scope and Status

This is the ordered product and technical backlog. The published baseline is **v2.8.7**, from
[main at 407beb6](https://github.com/metalfurius/gym/commit/407beb6c6a443ac94db8f2fd0572576d5db4560b).
Objectives 2 and 3 are accepted and published. Objective 1 has passing actual delivery and retained
installed-v6 → v7 evidence; this closure record requires two final same-SHA reviews before merge.
[Source approvals, publication and actual installed journey](docs/publication-v7-installed-2026-11-29.md).

- **Done:** merged into `main` with validation evidence.
- **Partial / local:** some foundations are shipped, but the remaining implementation is local or unmerged.
- **Next:** the first improvement to complete.
- **Planned:** ordered work with an explicit completion condition.
- **Deferred:** outside the current delivery queue; reconsider only when the stated trigger applies.

The local `codex/stabilize-read-optimized-v1` branch contains work that is absent from published `main`.
In particular, read optimization commit `9a6d883` and the proposed `merge-ready` contract are not shipped.
Port useful changes onto current `main` and validate them against the newer release, counting, and preference contracts.

## Verified Baseline

- Version **2.8.7** was published November 28 UTC (November 29 local acceptance record), through protected PR #111 after two independent GPT-6.1-Sol xhigh approvals of the identical final source SHA. Reviewed and merged trees are identical.
- Reviewed-source checks passed **1,421 tests / 96 suites / 83.40% statements**, all 13 local gate groups, all 16 required hosted checks and CodeQL. Original failed controls/retries and prior rejected candidates remain retained.
- Objective 2 remains complete: both actual Windows/Ubuntu clients passed **60/60 phases** on its reviewed source, published in v2.8.6. Those sync/account/date/full-payload contracts are preserved by objective 3.
- Objective 3 is complete: persistent per-user Daily Hub snapshots and durable shared generation guards, fresh-cache zero extra session reads, measured weekly query cycles **5 → 2** against published AFFA across five fixtures. No billing reduction is inferred.
- Actual Cloudflare delivery purged **79 URLs in four batches**, passed **two 79-response canonical sweeps** and matched the exact successful Pages deployment and release assets.
- The retained real **installed-v6 → v7** client preserved its exact original capture through normal startup update and a DNS-denied offline cold restart. One offline public Save and normal reconnect/reopen produced **one exact server session**, unchanged original submission date and revision **0 → 1 → 1**. Four hidden-automation scheduling flags and all earlier failed attempts are documented. The separate older v5 → v6 loss remains failed.
- Maintenance #109 and eight Linux/Windows browser gates remain published. **Objective 4 stays open** for actual Safari/Home Screen PWA evidence. The separately reviewed editor backend is deployed; editor frontend acceptance is separate.

[Publication, exact sources, retained-client evidence and limitations](docs/publication-v7-installed-2026-11-29.md).
Earlier dated release and failed-candidate records retain their original results.

## Delivered

| Status | Capability                                     | Delivered behavior and evidence                                                                                                                                                                                                                                                                                                                                                                                                                       |
| ------ | ---------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Done | Persistent Daily Hub read optimization | Published v2.8.7 after both exact-head approvals, measured current-main read reduction and verified delivery. [Evidence](docs/publication-v7-installed-2026-11-29.md). |
| Done | History, progress and durable synchronization | Accepted and published v2.8.6, both exact-head reviews and real two-host 60/60. [Evidence](docs/sync-publication-2026-11-28.md). |
| Done   | Core workout tracking                          | Authentication, routine editing, strength/cardio sessions, history, rest timer, and in-progress session recovery.                                                                                                                                                                                                                                                                                                                                     |
| Done   | Quick Log, Daily Hub, and activity calendar    | Lightweight workout entries, monthly session count, last workout, weekly progress, calendar activity, and offline queue status. [Scope](docs/quick-log-daily-hub-readiness.md).                                                                                                                                                                                                                                                                       |
| Done   | Exercise variants and ES/EN                    | Execution mode and external/bodyweight load selection during a session, device-local variant memory, previous-workout suggestions, and translated UI. [Scope](docs/session-variants-i18n-plan.md).                                                                                                                                                                                                                                                    |
| Done   | Weekly consistency                             | Monday-based weeks, a rolling 52-week window, current/best streaks, cloud preferences, and frozen historical outcomes. An unfinished current week preserves the previous streak. [Scope](docs/weekly-consistency-streaks-plan.md), [current-week fix](https://github.com/metalfurius/gym/commit/0092457).                                                                                                                                             |
| Done   | Consistent session counting                    | Daily Hub and calendar count persisted sessions; two workouts on one day count twice, and duplicate delivery of the same session is not counted twice. Legacy `*Days` fields remain compatibility aliases. [PR #97](https://github.com/metalfurius/gym/pull/97).                                                                                                                                                                                      |
| Done   | Weekly target editing                          | Target changes work every day without a three-edit cap, survive logout/login, and replay offline changes. Preferences load before dashboard finalization so they are not overwritten with the default of 3. [PR #101](https://github.com/metalfurius/gym/pull/101).                                                                                                                                                                                   |
| Done   | Numeric input correctness                      | Decimal weights are preserved; repetitions require whole numbers. Comma/dot input and strength/cardio form validation have regression coverage. [Fix](https://github.com/metalfurius/gym/commit/8ba3d20).                                                                                                                                                                                                                                             |
| Done   | Progress charts, statistics, and accessibility | Best-record and trend statistics, period filters, and a text/table chart alternative are delivered. [Fix](https://github.com/metalfurius/gym/commit/2d63198). History/Progress correctness follow-up is accepted under objective 2.                                                                                                                                                                                                                              |
| Done   | Routine export/import                          | JSON clipboard export and validated import into the signed-in account, including batched writes and import status. Imports create copies and require a connection; workout history is not included. [PR #98](https://github.com/metalfurius/gym/pull/98).                                                                                                                                                                                             |
| Done   | PWA update implementation                      | Release revisions, asset hashes, verified service-worker installation, cache-busting update requests, session preservation, and offline restart. CDN-transformed HTML is checked by revision while other assets retain hash verification. [PR #79](https://github.com/metalfurius/gym/pull/79), [#99](https://github.com/metalfurius/gym/pull/99), [#100](https://github.com/metalfurius/gym/pull/100). Actual cache delivery and retained installed-client evidence are recorded in [v7 acceptance](docs/publication-v7-installed-2026-11-29.md). |
| Done   | Local-first foundations and quality tooling    | Per-user caching for several data paths, Firebase usage telemetry, documented Firestore compatibility, offline replay tests, no-skipped-tests enforcement, coverage ratchet, and browser smoke scripts. Daily Hub v1.1 persistent snapshots and measured read reduction are now delivered.                                                                                                                                                                                        |

Historical November 28 review update, before the accepted e55 source: both independent judges rejected unpublished `cc389d4` despite its passing local and hosted checks. Three reproduced issues concern cache barriers after definitive rejection, warm Progress completeness while offline, and the real-QA runner's partial payload comparison. The [integration record](docs/sync-integration-2026-11-28.md) tracks their corrections and historical failures. Those issues were open at that checkpoint; the later accepted e55 result and v2.8.6 publication above supersede that status.

Historical November 28 follow-up: the same-intent cancellation races and cached offline Hub notice regression were corrected in accepted v6/v7. Their failures remain retained; they are no longer unpublished objective-2 work.

## Next Improvements, in Priority Order

Implementation plans and criterion IDs for all seven active objectives are in
[the execution index](docs/roadmap/README.md). Each implementation PR must receive two independent
**GPT-6.1-Sol xhigh** approvals of its identical final head before merge. A prerequisite merge does not
close an objective whose required operational/device evidence is still outstanding.

The original P0 production problem now has passing operational evidence, submitted here for final closure review.
P1's remaining device gate is highest priority. Independent backup work may proceed while physical iOS access
is unavailable, followed by saved-workout editing and the final refactor. No delivery dates are committed.

| Order | Priority | Improvement | State | Completion condition |
| --- | --- | --- | --- | --- |
| 4 | P1 | Maintain dependencies and reproducible quality checks | Published foundations; actual iOS evidence open | Actual Safari and Home Screen PWA offline/preservation/update scenarios pass. |
| 5 | P2 | Portable workout-history backup | Next implementation; local exporter and actual paginated/UI proofs need renewal on current main | Complete versioned own-account export with honest completeness, exact values and reviewed restore design. |
| 6 | P2 | Correct saved workouts without recreating them | Local implementation; reviewed server deployed, actual frontend acceptance open | Same ID/date, valid corrections, durable reconnect/conflict safety and coherent views. |
| 7 | P2 | Separate dashboard, Quick Log and weekly responsibilities | Local implementation; integrate after 5/6 | Behavior, wire/queue contracts, read ceilings and PWA graph preserved. |

### 1. Reliable Production Cache Delivery — Operational Evidence Complete

[Current closure evidence](docs/publication-v7-installed-2026-11-29.md) ties the real 79-URL purge and two
canonical sweeps to the exact deployed v7 SHA, then follows the same retained v6 installation through update,
offline restart, one offline Save and normal reconnect/reopen without duplicate. The old v5 failure remains
failed. Two independent final reviews of this closure documentation are required before merging it.

Historical prerequisite: the Cloudflare credential and Gym rule order were repaired by [PR #103](https://github.com/metalfurius/gym/pull/103).
The workflow binds immutable checkouts/purge to the successful matching Pages deployment and rejects superseded
runs. Real v4/v5/v6/v7 delivery results remain in their dated records.

### 2. History, Progress, and Sync Correctness — Delivered

Accepted and published in v2.8.6 through [PR #106](https://github.com/metalfurius/gym/pull/106).
Both same-SHA independent reviews passed SYNC-01 through SYNC-07 after the real two-host 60-phase run.
The [publication record](docs/sync-publication-2026-11-28.md) ties those verdicts and artifacts to the
identical merged tree. Keep these account, mutation, durable-intent, completeness and routine-selection
regressions as prerequisites of objectives 3, 5, 6 and 7.

### 3. Read-Optimized Weekly Consistency v1.1 — Delivered

Published in v2.8.7 through [PR #111](https://github.com/metalfurius/gym/pull/111), after both independent
exact-head approvals. Persistent per-owner snapshots, shared durable generations, empty-result reuse,
in-flight deduplication and guarded invalidation preserve accepted sync and completeness contracts.
The five-fixture AFFA comparison records weekly query cycles 5 → 2 and zero extra fresh-cache session reads.
[Final checks, reviews, measurement links and publication](docs/publication-v7-installed-2026-11-29.md).

### 4. Dependencies and Reproducible Quality Checks

Published foundations: reviewed browser infrastructure in #107 and maintenance in #109. The latter replaces
#67/#70, migrates ESLint 10 with its configuration, updates the Jest/Prettier toolchain and four pinned Actions,
aligns executable documentation, and makes the coverage floor permanent. The eight Linux/Windows browser jobs,
normal/delayed Chromium upgrade, app/offline checks and actual rules emulator all passed on the published SHA.
Formatting remains advisory and `merge-ready` is not a delivered command. Eighteen moderate audit findings
remain documented; zero high/critical were reported in the application tooling audit.

Still required: actual mobile Safari and Home Screen PWA scenarios, including offline cold start, preserved
workout and old-installed-to-new update. No physical iOS result has been observed. See the
[criterion-by-criterion record](docs/maintenance-evidence-2026-11-27.md). Keep coverage at or above 70%.

### 5. Portable Workout-History Backup

Routine sharing already exists. Start with a versioned JSON export of the signed-in user's persisted sessions,
routine definitions, and weekly preferences. Exclude credentials and other accounts, preserve legacy-compatible
values, and show record counts plus whether the export is complete or limited to locally available data.

Done when exported values and counts match saved records, including decimal weights and execution variants,
and a documented restore design has validation, preview, and duplicate-handling rules. Implement restoration
as a separate reviewed step after export fidelity is established; do not imply the existing routine import
restores workout history.

### 6. Correct Saved Workouts Without Recreating Them

History currently offers viewing and deletion. Add a focused edit flow for a saved workout's label, notes,
weights, repetitions, and durations so a recording error does not require deleting and recreating the session.
Keep session identity and training date unchanged in the first version; changing historical dates needs a
separate decision about frozen weekly outcomes. Depend on the cache/invalidation work in priority 2.

Done when the editor validates the same values as session capture, preserves execution/load variants and
compatibility fields, and refreshes history, progress, and dashboard without duplicating a session. An edit
must survive reload and reconnection; define conflict handling before enabling concurrent/offline edits.
Provide ES/EN copy and keyboard-accessible validation. Existing best-record/trend statistics and suggestions
are already delivered and are not a new feature to build again.

### 7. Smaller Modules

Move Quick Log parsing, Daily Hub assembly, weekly calculations, and preference persistence out of the main
application orchestrator into explicit modules. Preserve the Firestore and queue contracts, including the
legacy field aliases. Keep this refactor separate from product behavior changes and update the PWA asset manifest
when modules change. Measure against the read budget established in priority 3.

## Deferred or Retired Work

- **Retired:** the March-May six-week schedule, expired weekly coverage steps, and fixed 45/35/20 allocation.
  The quality floor is now 70%; use the ordered backlog instead of reopening an elapsed cycle.
- **Retired as new features:** Quick Log, weekly streaks, language switching, routine import, best-record/trend
  statistics, previous-workout suggestions, accessible chart alternatives, and the recent numeric/target fixes.
  Their follow-ups belong to the specific items above.
- **Reclassified:** Linux/Windows Chromium/Firefox browser CI is delivered. Physical mobile coverage remains
  open. PWA update, public cache delivery and the retained v6 → v7 installed-client journey have passing evidence; the separate physical iOS gate remains open.
- **Deferred:** optional personal challenges until the core flow is reliable and a concrete user need is defined.
  Social sharing, leaderboards, and competitive mechanics have no implementation commitment.
- **Deferred:** nutrition and broader body-composition/goal schemas. Reconsider only with a concrete use case,
  data contract, and migration plan. Existing bodyweight load support is already delivered.

## Delivery and Roadmap Maintenance

For behavior changes, keep lint and CodeQL green, add relevant app/offline regression coverage, avoid skipped
tests, and meet the 70% statements threshold. Changes to cached assets must pass release-integrity checks;
release validation must distinguish CI success, deployment success, and public/installed-client verification.
If a correctness or release check fails, prioritize diagnosis and recovery over expanding product scope.

On each merged milestone, update this file and the README summary, link the merged PR/release evidence, and
remove that item from the active queue. Record outstanding operational failures separately from delivered code.
Keep detailed feature specifications as references; this file owns priority and shipped/pending status.

Historical November28 real acceptance follow-up, before e55 acceptance: both judges requested changes on `dbdb4e6` after the actual Windows/Ubuntu run failed its final paired gate (A59/60, B60/60 then peer failure). Both independently reproduced a pending routine refresh erasing a newer selection. The correction preserves a still-valid choice when cache/server results apply, with explicit empty/removed/account-switch cases. The [failed real60 record](Validation%20Evidence/2026-11-28-real60-failed-dbdb/) retains originals and both verdicts; the [selection correction](Validation%20Evidence/2026-11-28-routine-selection-refresh/) records baseline2FAIL/4PASS and candidate6PASS plus focused39PASS. This reproduced race is a plausible explanation, not a proven unique cause of the recorded timeout. At that checkpoint a new frozen head, all gates, both renewed reviews and a complete same-source real60 remained required. These subsequently passed on e55, as recorded above.
