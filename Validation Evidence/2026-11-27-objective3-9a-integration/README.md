# Objective 3 integration on objective-2 fixes 9a

Status: local checkpoint and checks, not objective closure or live acceptance.
Base: `9a69595b33d6eb5f49475b5849e4a3e0d2bb0bb3`; backup:
`codex/backup-roadmap-03-before-9a-20261127-ebd13a3` at old `ebd13a3`.
The six Hub commits were rebased from old base 353 onto 9a. The new capture
terminal/auth-generation and cold preference journal restore/overlay are retained;
session-manager and the causal journal remain identical to 9a. The snapshot,
publisher, calendar/completeness and zero-fresh-query contracts remain intact.

The owned Hub fixture receives explicit synthetic auth/backend seed per process,
as already verified in backup checkpoint b3908c0. App/helper bytes are unchanged
by that fixture adaptation; Firebase Auth persistence is not tested. Historical
353/660/902 evidence remains historical and unmodified. Version stays provisional
v2.8.6, 76 assets, with regenerated release metadata and no publication.

## Executed checks

Node 24.12.0, ESLint 10 / Jest 30.5, Windows, Chrome for Testing 158.0.8127.36.
Coverage and app Jest commands finished before any owned browser run. No timeout
was raised. All final commands below exit 0; negatives require real child exit 1.

| Command | Result |
| --- | --- |
| npm ci; lint:ratchet; test:no-skips | Passed; locked dependencies unchanged |
| test:coverage:gate | 76 suites / 1145 tests; 81.21% statements, >=70% required |
| test:app; test:app:offline | 6/6 and 2/2 journeys |
| Immutable 9a baseline/candidate/comparison | Five identical fixtures pass; weekly 5→2, login 2→1 and expired overlap 3→1; fresh phases 0→0 |
| test:e2e:daily-hub and negative | Passed; native LS/IDB, full process restarts, explicit mock UID, empty/stale/foreign/corrupt cases; real cleanup-negative child |
| test:e2e:outbox and negative (final) | Passed in outbox-positive-final / outbox-negative-final; causal/atomic/cold/replay checks preserved; cleanup trace run ID 869b128e-013a-4654-9e69-519b4437eb2c matches its failed child result |
| Multiple-pending probe | Passed; unknown S1 then independent S2 still cannot persist/finalize |
| test:e2e:upgrade; release:write/check | Passed, provisional v6 / 76 assets, no bump or publication |

Raw minimum read units, returned documents, fallbacks and metadata remain separate
in comparison.json. This is controlled mock-SDK measurement, not a Firebase bill.
Native UI/storage are real; transport/auth identities are synthetic. No service,
credential, production account, live-QA worktree or physical device was touched.

## Retained failure and bounded fixture correction

The first outbox negative correctly failed its verifier because a primary error
preceded cleanup: second weekly UI save exceeded the unchanged 400×5ms poll
budget. `outbox-negative` retains the failed JSON/trace/log. The first positive
and `outbox-profile` are retained too; a profiled run without product changes
completed weekly saves in 1.81, 1.93, 2.24 and 2.09 seconds with 69–76 immutable
batches and 278–309 invalidation reads. No owner loss or incorrect finalization
was established. This is observed local journal/backlog overhead; there is no
compaction, latency SLA or claimed Firestore cost impact.

Only the independent weekly fixture now starts on a separate loopback origin.
Earlier cross-tab/cold/replay/capture checks keep all their data in their original
origin until owned-profile cleanup. No journal record is cleared to make those
checks pass, no wait/deadline is expanded, and product code is unchanged. The
final positive and real cleanup negative pass; the old failure is not relabeled.
This is not approval of a new performance gate. Root accepted this fixture scope.

Index manifests preserve LF and UTF-8 BOM, hash only tracked artifacts, and mark
PNGs -text. The parent owns final integration, CI/CodeQL, both exact-SHA independent
reviews and actual two-client acceptance. The subsequently reported stale durable
draft/queued-journal reconciliation fix remains a later objective-2 dependency;
9a alone does not close that new finding. No objective is declared complete.
