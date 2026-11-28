# Objective 3 renewal on the V3/maintenance foundation

Status: **local integration and checks passed; objective remains open**. No push,
PR, deployment, service/account write or credential operation was performed.
The parent owns final integration, hosted checks, exact-SHA independent reviews,
real-backend/client acceptance and publication.

The immutable measurement/integration base is
`353d569152a7aa20b1df06ec566d0da34e6d5755`, the unpublished objective-2 V3 plus
maintenance prerequisite prepared as v2.8.6 / 75 assets. Published main was
identified by the parent as `3cf38202`. This renewal keeps provisional v2.8.6 and
adds the Hub module to the SW graph, yielding 76 assets without a version bump.

Starting head `edb4757d175fa7d6c77ba134e2d3b32bc623caf8` was clean. Local backup
branch `codex/backup-roadmap-03-before-v3-20261127-edb4757` preserves it. Its five
objective-3 commits were rebased with `--onto 353d569... 62b71bd...`, producing
pre-renewal-check head `19be874b23965e883f0fce93ed521d13de8f7a10` and the reviewed
working changes described here. Runtime hashes identify actual tested sources;
a runner's `checkoutSha`/`parentHead` is not a claim that committed 19be contains
those working changes. `source-manifest.json` hashes Git-index bytes, preserving
LF/BOM, and `artifact-manifest.json` lists only tracked artifacts. The final local
checkpoint contains those exact sources and artifacts.

Historical directories `2026-11-27-objective3`, `2026-11-27-objective3-integration`
and `docs/evidence/daily-hub-baseline-9028320.json` are unchanged from the backup
branch. They remain historical, including their older failing/passing scopes.
This new record never runs current code while labeling it 902 or 660.

## Integration changes and observed regression

- Conflicts retained the V3 eligibility guard, persist-before-RPC, immutable
  batches and causal ordering; preference-only Hub recomputation reuses fresh
  sessions. `OfflineManager`, journal/order/storage, `LocalFirstCache`,
  session-store/session-manager and the session publisher remain identical to 353.
- Scripts and CI retain both positive/negative outbox gates and both Hub gates.
  The Hub cleanup negative has a reusable cross-platform verifier with a unique
  run ID, preventing stale failed artifacts from satisfying a new child run.
  The runner retains actual source provenance and exhaustive cleanup.
- The first focused run reproduced **two Hub queries after accepted Quick Log**:
  V3 ACK notification fetched before the shared session publisher fetched again.
  Queue events now update only sync/pending/conflict presentation; session
  generations and reads remain owned by the shared mutation publisher.
  `focused-before-queue-presentation-fix.txt` preserves the observed failure.
  Current app tests assert one query after Quick Log/deletion and zero queries
  for terminal queue presentation even when the snapshot has expired.
- ESLint 10 found an unsafe-finally throw and one indentation warning in the
  older measurement tooling. Cleanup errors now retain a failed runner result
  and are rethrown after cleanup; no suppression or threshold relaxation was
  added. `lint-before-migration-fix.txt` preserves the original diagnostics.
- A new actual-app SDK-mock case commits S1 but loses its acknowledgement, then
  accepts an independent Quick Log S2. The app renders both records while S1's
  pending tickets still reject a durable Hub read and no outcome is frozen.
  This complements `pending-probe.json` using real cache/helper modules: rendered
  sessions 1, durable false, persisted false, canFinalize false. Both are local
  injected-fault evidence, not backend incidents or live acceptance.

The [implementation contract](../../docs/daily-hub-snapshot-integration.md)
describes UID/schema/window validation, empty snapshots, separate latest DTO,
30-second elapsed TTL, separate calendar clock, request/ABA guards, persistence,
bounded completeness and the unchanged counter/epoch/fingerprint contracts.

## Exact controlled before/after measurement

`baseline-353d569.json` is executed from a Git archive of the full immutable SHA.
`candidate.json` uses actual current app/helper bytes. Both use the same harness,
mock SDK/state hashes and controlled calendar/elapsed clock. `comparison.json`
requires matching fixtures/clock/input hashes and preserves every raw label,
phase and telemetry reconciliation. These are synthetic minimum read units,
**not a Firebase bill or live backend measurement**.

Sequence: login/Dashboard → History → Dashboard → Routines → Dashboard →
language/routine selection → three fresh overlapping refreshes → advance
30,001 ms → three expired overlapping refreshes. The clock starts at
2026-11-20T12:00:00.000Z and advances with the actual calendar debounce.

| Fixture | Weekly baseline queries / returned docs / minimum units | Weekly candidate | Latest baseline → candidate queries / docs / minimum units |
| --- | --- | --- | --- |
| 3 recent | 5 / 15 / 15 | 2 / 6 / 6 | 0 / 0 / 0 → 0 / 0 / 0 |
| Empty | 5 / 0 / 5 | 2 / 0 / 2 | 3 / 0 / 3 → 2 / 0 / 2 |
| 3 old only | 5 / 0 / 5 | 2 / 0 / 2 | 3 / 3 / 3 → 2 / 2 / 2 |
| Exactly 1,500 | 5 / 7,500 / 7,500 | 2 / 3,000 / 3,000 | 0 / 0 / 0 → 0 / 0 / 0 |
| 1,501 | 5 / 7,505 / 7,505 | 2 / 3,002 / 3,002 | 0 / 0 / 0 → 0 / 0 / 0 |

Both baseline and candidate have **zero additional Hub session queries/documents
in the named fresh phases**, including empty accounts. The measured change is
login weekly queries 2→1 and expired overlap 3→1. No artificial fresh-navigation
saving or added baseline request is claimed. Each candidate required cycle has
one bounded weekly query and at most one limit-1 fallback.

Protocol/counter metadata minimum units are separate: 75→15 for recent/old/exact,
72→12 for empty/over-cap. Preference raw requests stay 2→2 or 1→1 respectively;
the extra read is a derived outcome transaction. Calendar minimum/monthly
requests stay one each, with their own returned-document and telemetry counters.
History, routines and suggestions are retained in raw artifacts. The baseline
weekly telemetry undercounts discarded overlap (recent: raw 15 versus telemetry
9); the candidate reconciles raw 6 with telemetry 6. Raw delivered API counters
determine the comparison, not that telemetry mismatch.

Reproduce with new output paths, preserving this record:

```powershell
node scripts/measure-daily-hub.mjs --baseline 353d569152a7aa20b1df06ec566d0da34e6d5755 --output "tmp/new-baseline.json"
node scripts/measure-daily-hub.mjs --output "tmp/new-candidate.json"
node scripts/compare-daily-hub-measurements.mjs --baseline "tmp/new-baseline.json" --candidate "tmp/new-candidate.json" --output "tmp/new-comparison.json"
```

## Executed gates

Node v24.12.0 / Windows; lockfile ESLint 10 and Jest 30.5. Chromium is Chrome for
Testing 158.0.8127.36 in an owned isolated automation profile. All commands below
exit 0; each negative verifier requires its actual browser child to exit 1.

| Command | Observed evidence |
| --- | --- |
| `npm ci` | Completed early; dependency manifests unchanged from 353; `npm-ci.txt`. |
| `npm run lint:ratchet` | Zero warnings/errors; `lint.txt`. |
| `npm run test:no-skips` | No skipped tests; `no-skips.txt`. |
| Focused Hub/cache/V3 suites | 5 suites / 118 tests pass; `focused.txt`. |
| Multiple-pending probe | Passed, persistence/finalization false; `pending-probe.json`. |
| Baseline/candidate/compare scripts | Five identical fixtures pass; measurement JSON and logs. |
| `npm run test:coverage:gate` | 76 suites / 1134 tests pass; 81.07% statements, 83.58% lines, 71.61% branches, 87.77% functions. Requirement >=70% statements. `coverage.txt`, summary and full JUnit. |
| `npm run test:app` | 6 suites / 6 journeys; `app.txt`. |
| `npm run test:app:offline` | 2 suites / 2 journeys; `offline.txt`. |
| `npm run test:e2e:daily-hub` | `browser-positive/evidence.json` passed, trace/screenshots retained. |
| `npm run test:e2e:daily-hub:negative` | Verifier passed: matching run ID, child 1, failed JSON, expected cleanup error, trace retained. |
| `npm run test:e2e:outbox` | Native V3 atomic/causal/storage/ACK checks pass; `outbox-positive`. |
| `npm run test:e2e:outbox:negative` | Real cleanup-negative verifier passes; `outbox-cleanup-negative`. |
| `npm run test:e2e:upgrade` | Controlled two-version service-worker upgrade/offline/reconnect pass; `upgrade`. Fixture release labels remain synthetic. |
| `npm run release:write` / `release:check` | Provisional v2.8.6, 76 cached assets, two-build check; no publication. |
| `git diff --check` | No whitespace errors; new logs are LF with table padding removed; PNGs are explicitly `-text`. |

The native Hub run includes equal LS/IDB copies, zero incremental fresh SDK
session queries, one weekly online-reload/reconnect cycle, stale and empty full
process offline restarts with exact timestamps and zero SDK reads, foreign/corrupt
entry rejection, IDB-open failure and 390px layout. Fixture adaptations are
explicit: SDK import map, isolated Chart/fonts and fixture worker/release assets.
Actual app/helper bytes are unchanged and hashed. This is not a live backend or
an installed production-device run. Use new `DAILY_HUB_BROWSER_EVIDENCE_DIR`,
`OUTBOX_SMOKE_EVIDENCE_DIR`, `UPGRADE_SMOKE_EVIDENCE_DIR` paths and the appropriate
`CHROME_PATH` when reproducing.

## READ-01–07 and remaining acceptance

| Criterion | Executed local evidence | Remaining |
| --- | --- | --- |
| READ-01 exact before/after | Immutable 353 app archive versus candidate, identical five fixtures/clock/harness/mock hashes, raw and metadata counters. | Parent final integration/SHA pinning and independent reviews; this prerequisite baseline is not relabeled published main. |
| READ-02 fresh zero reads | Exact fresh-phase assertions for every fixture, including empty/latest DTO; actual app preference/language/routine reuse. | Final integrated-head checks and acceptance evidence. |
| READ-03 coalesced cycles | Deferred forced/ordinary overlap, one fallback, failure/retry and superseded errors/results; expired overlap raw 3→1. | Repeat affected checks after the remaining base fix/integration. |
| READ-04 owned offline persistence | Native full-process stale/empty restarts, exact times, zero offline SDK reads; foreign/corrupt/IDB failure; deterministic UID/ABA cases. | Final-head browser run and parent real-client/backend acceptance; no physical-device claim. |
| READ-05 correct invalidation | Separate calendar/TTL, forced/window/mutation and accepted Quick Log/delete tests; two independent pending-mutation cases cannot persist/finalize; V3 ACK presentation adds no query. | Integrate the parent's pending objective-2 capture correction, then renew affected gates. |
| READ-06 honest completeness | Exact 1,500 versus 1,501 lookahead, truncated offline restart, cached snapshots never finalize, unknown S1 remains fenced after S2. | Final real backend/fence/cross-device proof and both exact-SHA reviews. |
| READ-07 compatibility | All listed shared gates, native Hub/outbox negatives, upgrade, numeric/session counting, import, auth/backup, calendar DST remain green. | Hosted final-head CI/CodeQL, final release integration/publication and independent reviews. |

During this renewal the parent reported real deployment/readback of reviewed
main-108 rules (SHA `b177634716de15d1d320ffe07f28f2581a6198a57ec7aef8d90ecc9977805504`,
ruleset `6ad50078`) and creation/readback of the exact admin global policy
`{version:1,epoch:'gym-sync-v1-2026-11'}` with Firebase 200. Those are parent-owned
operational observations. This implementer did not execute them, and they are
not acceptance of this candidate. Historical authoring records retain their
then-unavailable backend state.

The parent also reported a newly confirmed objective-2 normal-capture queued-form
retry finding: the preserved form permits a second new ID. It is owned by the
parent; this renewal does not edit session-manager/capture or fix that base
finding. The integrated objective remains open until that correction, renewed
checks, final independent reviews and real-client acceptance. A green 1134-test
run does not supersede that known limitation. No objective closure, live billing,
physical iOS result or production upgrade is claimed here.
