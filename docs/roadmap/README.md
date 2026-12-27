# Roadmap execution plans

**Active extension:** [8. Native Android and permanent web/PWA](08-android-native.md) — approved scope, implementation in progress, no acceptance claimed. Existing delivered objectives and the deferred physical iOS gate retain their status.

Status: current delivery scope complete; physical iOS validation owner-deferred, December 4, 2026. Published runtime source is
`14770d04d37ff2b31da4879e6ec2b599ec986172` / **v2.8.10**. Objectives **1, 2, 3, 5, 6 and 7 are accepted and published**
after two independent GPT-6.1-Sol xhigh approvals of each identical final source SHA.
[Module source approvals, parity and actual publication](../module-boundaries-publication-2026-12-04.md).
[Editor source approvals and actual publication](../saved-workout-publication-2026-11-29.md).
[Retained backup acceptance](../backup-publication-2026-11-29.md).
[Retained v6 → v7 installed journey and P0 closure](../publication-v7-installed-2026-11-29.md) was accepted through PR #112; the old v5 loss and earlier failed attempts remain failed.

Objective **4 remains partial, with physical Safari/Home Screen PWA criterion QA-05 explicitly deferred by the
owner on December 4**. It is not run or approved and is outside the current delivery scope; no active work
remains in that original scope. Objective 8 extends it with separately reviewed Android work. [Decision and resumption condition](../ios-physical-validation-deferral-2026-12-04.md).
The old unaccepted module branch was not merged wholesale; its useful delta was renewed on accepted v9 and
approved/published as the exact source linked above.
[UPGRADE-PLAN.md](../../UPGRADE-PLAN.md) owns active priority. Original criterion IDs and seven individual plans
remain stable. Their v2.8.3 starting-point descriptions and old local results are historical.

| Order | Individual plan                                            | Required dependencies                                  | Closure evidence                                                                                                |
| ----- | ---------------------------------------------------------- | ------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------- |
| Done | [Production delivery](01-production-delivery.md)           | Actual v7 deployment/purge/two sweeps and retained v6 → v7 journey     | Successful real purge, repeated canonical coherence, preserved workout through update/offline/reconnect         |
| Done | [History, progress and sync](02-history-progress-sync.md) | Accepted/published v2.8.6 | Both same-SHA final reviews, actual Windows/Ubuntu 60/60, identical merged tree and verified publication |
| Done | [Read-optimized Daily Hub](03-read-optimized-daily-hub.md) | Accepted/published v2.8.7 | Both exact-head approvals, AFFA comparison 5 → 2 cycles, persistent snapshot, zero fresh-cache session reads |
| Deferred | [Maintenance and quality](04-maintenance-quality.md) | Published #107/#109 foundations; QA-05 owner-deferred | Original physical Safari/Home Screen PWA evidence remains required if resumed; not run or approved. |
| Done | [Portable backup](05-portable-backup.md)                   | Objective 2 account/completeness rules                 | Accepted/published v2.8.8; exact typed export, honest local-only files and reviewed restore design                               |
| Done | [Saved-workout editing](06-saved-workout-editing.md) | Accepted/published v2.8.9 on objectives 2/3/5 contracts | Both exact-head approvals, actual two-host 27/27, raw/ID/date preservation and verified publication |
| Done | [Module boundaries](07-module-boundaries.md) | Accepted/published v2.8.10 preserving objectives 2/3/5/6 | Both exact-head approvals, 228 pure/11 typed/40 read phases, native offline update and verified publication |
| In progress | [Native Android + web/PWA](08-android-native.md) | Existing account, receipt, conflict, typed-wire and release contracts | Signed APK, cross-client/offline compatibility, actual Android rest alarms, preserved-state update and two final-head reviews |

Write all seven plans before beginning implementation. Deliver in this order; while an external gate is open,
independent preparation or implementation may continue without describing the blocked objective as delivered.
Keep feature work separate from maintenance and the final refactor. No artificial delivery dates are assigned.

## Shared invariants and checks

- Persisted session identity controls deduplication: two workouts on one day count twice; replay of one ID counts once.
- Keep Spanish wire fields, legacy aliases, execution/load variants, historical weekly outcomes and queued original timestamps.
- Every read, result application, cache key and queued mutation has an explicit owner UID. Account changes invalidate pending UI work.
- A bounded page/window or stale local snapshot is not a complete history. Incomplete data cannot freeze a weekly outcome.
- Do not weaken gates, add skipped tests, force an empty success, or claim mock/browser-fixture evidence proves a live backend/device result.

Use the target checkout's executable scripts. At this baseline the common code-change gate is `npm ci`,
`npm run lint:ratchet`, `npm run test:no-skips`, `npm run test:app`, `npm run test:app:offline`, and
`npm run test:coverage:gate` (statements >=70%), plus green CodeQL on the candidate. Run focused new regression
cases as specified by each plan. Cached-asset changes also require `npm run release:check` and
`npm run test:e2e:upgrade`, with regenerated `release.json` when appropriate. Objective 4 extends reproducible
browser coverage; it must not describe the local `merge-ready` proposal or advisory formatting as existing policy.
Report commands, exits and limitations rather than only a test count. A docs-only planning change needs link,
scope and policy checks; application tests recorded for it are baseline evidence, not implementation acceptance.

## Evidence record

For each objective, keep one review record in its PR, with immutable CI/artifact links and hashes for manual
attachments. Record objective/criterion IDs, full baseline SHA, full candidate SHA, diff scope, commands/exits,
test fixtures and clocks, browser/device/OS versions, observed values, known failures and external dependencies.
Read-count evidence includes request counts and document reads by telemetry label, not an unsubstantiated claim
of lower billing. Live evidence names the deployed SHA and release revision, URL, run ID, UTC timestamps and
redacted account/device identifiers. Never include credentials or another user's workout data.

Use `not run`, `failed`, `blocked`, and `passed` accurately. An unexecuted checklist is not evidence. Commit source,
fixtures, docs and release metadata before freezing the candidate; publish run artifacts against that SHA without
creating a self-referential evidence commit. If evidence is committed later, it creates a new candidate and must
be reviewed as such. Existing dated files under `Validation Evidence/` remain historical evidence.

## Two-judge merge protocol

1. Use an isolated branch/worktree from current `origin/main`. Complete the objective's implementation, tests,
   documentation and generated PWA metadata. Declare the diff and every criterion; no unrelated feature scope.
2. Freeze full PR head SHA **H**, baseline **B**, and the evidence record. Run required gates on **H**. Resolve
   failures before requesting acceptance. Pin all evidence to **H**, or explain the exact deployed descendant
   and prove its relation to **H** for production verification.
3. Spawn **two distinct independent judge agents**, each explicitly **GPT-6.1-Sol** with **xhigh** reasoning.
   Neither may have implemented the change. Give both **B**, **H**, the entire diff, relevant source, individual
   plan, shared invariants and the same evidence. Each inspects and verifies independently before seeing the
   other's verdict. A fallback model, one judge twice, or implementer self-review does not satisfy this gate.
4. Each verdict must state `APPROVE` or `REQUEST_CHANGES`, exact **H**, model/effort, each criterion's
   pass/fail/blocked result, checks independently run, findings with locations, and material limitations.
   Missing required live/account/device evidence prevents approval of objective completion. Resolve every
   actionable finding or explicitly obtain both judges' reasoned agreement that it does not apply.
5. Any implementation fix, rebase, generated-file change, or added commit changes **H** to **H'**. Refresh
   affected verification and obtain **two new independent approvals of the identical H'**. Never combine
   approvals from different heads. A moved base requires checking the merged tree and renewing review if rebased.
6. Merge only after the two approvals and required checks match the final head. Preserve their links and verify
   the merged tree contains the reviewed change. The planner/implementer cannot substitute its judgment for either
   approval. If several PRs are necessary, every implementation PR gets both reviews; dependencies do not confer approval.
7. After deployment, record the merged/release SHAs and live evidence, then update this index, the main roadmap
   and README. Remove an objective from the active queue only after all its completion criteria are met and both
   judges have reviewed the complete evidence. A release check, deploy success and user-observed update are separate results.

Owner scope exception, December 4: QA-05 is explicitly postponed rather than accepted. It may leave the
active queue under the [recorded owner decision](../ios-physical-validation-deferral-2026-12-04.md), with its
original criteria and not-run status retained. This does not close objective 4 in full or waive another gate;
the two-judge merge protocol still applies to this documentary scope change.

Main-only production workflow changes have a real verification dependency: a narrowly declared **prerequisite**
implementation PR may receive both judges' approval and merge before that new workflow can run on `main`.
Its scope and pending live criteria must be explicit. This is permission to merge that prerequisite, **not** to
close objective 1. Actual purge/canonical/installed-client evidence and a separately two-judge-reviewed closure
record are still required. Apply the same rule to a necessary reviewed device-test prerequisite; an absent iOS
device never becomes a passing manual test.

## Operational evidence and device gate

- Cloudflare: a new zone-scoped account token is verified, the production secret is updated, and the real
  workflow repaired rule order, purged 64 URLs and passed two canonical sweeps on v2.8.4 and v2.8.5. Credentials are absent
  from the evidence. The later actual v6 → v7 installed journey and PR #112 close objective 1. Objective 4 physical iOS evidence remains not run and owner-deferred.
- Real devices/accounts: retain or obtain a designated test account, two independent devices for sync evidence,
  a previously installed client for production upgrades, and an actual iOS device for Safari/Home Screen PWA
  evidence. Record unavailable access as a dependency and keep the corresponding criteria open.
- Backend activation: the base rules were deployed and the administrator-owned global sync attestation was created.
  The separately two-judge-reviewed editor rules extension then superseded them, with exact-source readback;
  the real 47-phase run used that backend. See the dated evidence above for the server component SHA/hash and
  its limited approval scope. Client features remain local until their own accepted rollout; server deployment
  does not approve the frontend, editor scenarios or objective completion.

## Historical acceptance attempts before e55 publication

The following dated attempts remain unchanged in scope. Objective 2 was subsequently accepted on e55 and
published as recorded above; these old open/rejected statements describe their own checkpoints.

November 28 acceptance update: both independent judges requested changes on `cc389d4`. The three reproduced
findings and isolated corrections are recorded in the [integration record](../sync-integration-2026-11-28.md).
The real 47-phase result remains historical. The new 60-phase driver, full-payload oracle and integrated source
need their own real run and identical-SHA approvals; current local authoring results close no objective.

Latest November28 follow-up: c872d97 was rejected despite all 27 gates passing. Session and weekly durable writes now retain intent on errors; NoCommit only cleans the current cache attempt. Offline Hub completeness and invalidated-cache recovery are corrected, including normal auth/replay without a manual refresh. See the integration record for immutable checkpoints and scoped tests. New combined-head checks, two same-SHA reviews and real60 remain mandatory; no objective is closed.

November28 real acceptance follow-up: both judges requested changes on `dbdb4e6` after the actual Windows/Ubuntu run failed its final paired gate (A59/60, B60/60 then peer failure). Both independently reproduced a pending routine refresh erasing a newer selection. The correction preserves a still-valid choice when cache/server results apply, with explicit empty/removed/account-switch cases. The [failed real60 record](../../Validation%20Evidence/2026-11-28-real60-failed-dbdb/) retains originals and both verdicts; the [selection correction](../../Validation%20Evidence/2026-11-28-routine-selection-refresh/) records baseline2FAIL/4PASS and candidate6PASS plus focused39PASS. This reproduced race is a plausible explanation, not a proven unique cause of the recorded timeout. A new frozen head, all gates, both renewed reviews and a complete same-source real60 remain required. No objective is closed.
