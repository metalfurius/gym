# Daily Hub integration — current-main candidate, objective 3 remains open

Latest November28 review correction: both judges rejected ec0 for shared-generation persistence and
measurement result handling. The [new correction ledger](../Validation%20Evidence/2026-11-28-objective3-shared-marker/) retains both reports,
A's native two-realm reproduction, root failures, two permanent baseline regressions and renewed
AFFA/candidate measurements. It records the unpublished successor; final same-SHA checks/reviews remain open.


Current November28 candidate is integrated onto accepted/public v2.8.6 main affa033a845b38fffd2c153e2203dc0c06124bea.
[Current composition, regressions and new baseline comparison](../Validation%20Evidence/2026-11-28-objective3-affa-integration/)
records v2.8.7 preparation, measured weekly-query reduction 5 to 2, zero fresh incremental reads and the
guarded idle rejected-attempt repair. Final frozen-head checks and two independent reviews remain required.
The queue presentation-only rule below has that narrowly guarded missing-durable-snapshot exception;
accepted mutation ACKs still rely on their shared publisher. All earlier renewal descriptions below are historical.

Latest historical renewal uses sync checkpoint `ac5f08e4f75e741e77abbb6aced8a4758121425b`,
including the original prepared-capture payload/context recovery, routine identity
guards, legacy-week conflict metadata and the isolated 26-scenario native runner.
The [ac5 renewal ledger](../Validation%20Evidence/2026-11-27-objective3-ac5-renewal/README.md)
records current checks. All earlier records below retain their original scope.

Previous sequential-stack update: the Hub was rebased onto objective-2 fixes
`9a69595b33d6eb5f49475b5849e4a3e0d2bb0bb3`. The queued-capture terminal/generation
guards and cold preference restore/overlay are retained. Current gates and the
renewed immutable-9a comparison are in the
[new integration ledger](../Validation%20Evidence/2026-11-27-objective3-9a-integration/README.md).
The 353-based record below remains the earlier renewal's scope; its then-open
base-fix status and counts are historical, not current acceptance claims.

The renewed implementation is based on immutable V3/maintenance checkpoint
`353d569152a7aa20b1df06ec566d0da34e6d5755`. That prerequisite is unpublished;
the parent identified published main as `3cf38202`. This checkout keeps the
provisional v2.8.6 version and regenerates release metadata without publishing.
The [renewal ledger](../Validation%20Evidence/2026-11-27-objective3-v3-renewal/README.md)
contains the actual measurement provenance, local commands, raw results and
index-derived source/artifact hashes. Objective acceptance remains open.

The local backup branch `codex/backup-roadmap-03-before-v3-20261127-edb4757`
retains pre-renewal head `edb4757d175fa7d6c77ba134e2d3b32bc623caf8`.
Its five objective-3 commits were rebased onto 353. All earlier 660/902 and root
integration evidence remains byte-for-byte historical; it is not relabeled as
an execution of the renewed source.

## Snapshot and mutation contracts

`DailyHubSnapshotCache` uses objective 2's UID/auth/mutation scope, injected
calendar clock, verified cache barriers, counter/epoch protocol and shared
session publisher. It stores a version-1 envelope under
`daily-hub:<uid>:weekly`: owner, serialized sessions, original fetched timestamp,
calendar reference/window, source, completeness, truncation and session revision.
The cap stays 1,500 stored sessions with a 1,501-document query lookahead. An empty
weekly result is valid. Its optional one-record latest-workout DTO is stored
separately with original fields/date; a raw Firestore document ID wins over data.id.

The elapsed TTL stays 30 seconds, inclusive at exactly 30,000 ms. Calendar-window
changes independently invalidate freshness. Fresh navigation, language/routine
selection and preference-only edits reuse sessions, including empty snapshots.
Online auth initialization obtains one authoritative cycle to observe remote
changes. Expiry, explicit refresh, changed calendar window, reconnect and shared
session mutations refresh bounded data. UID/window/auth/mutation generations
coalesce in-flight work; a forced refresh supersedes ordinary work, and delayed
results/errors cannot affect a later account or an A→B→A generation.

The generation marker remains `daily-hub:<uid>:generation:v1`. Snapshot writes
take the shared UID cache lock and recheck the marker. Shared session invalidators
clear runtime state without repeating fallible durable eviction after acceptance;
objective 2 owns preflight, independent pending tickets and immutable-receipt
recovery. New editor flows using that publisher inherit the same eviction contract.

The V3 queue's terminal event may occur before a capture publishes its session
mutation. Queue events now update only the Hub's sync/pending presentation and
conflict notice; session reads belong to the shared mutation subscriber.
Preference producers separately recompute their presentation. The actual-app
regression verifies one query after accepted Quick Log/deletion, and zero queries
when queue metadata changes while a snapshot is expired. V3 IDB authority,
immutable batches, causal DAG and persist-before-RPC modules remain unchanged.

Memory/durable/offline/stale/history results always have canFinalize=false. Even
fresh complete server data cannot authorize freezing when storage/barrier proof
fails. An actual-app SDK-mock test commits S1 but loses its acknowledgement, then
accepts a different Quick Log S2. The current server view renders, the original S1
tickets still block durable storage, and no weekly outcome is finalized. The
outcome transaction still revalidates counter, protocol epoch and target bases.

ES/EN presentation distinguishes saved/offline/stale timestamps, unavailable
snapshots, limited history and current data that could not be saved for offline
use. Stale/offline reuse preserves the fetched timestamp. Foreign/corrupt/future
entries never receive a fresh saved timestamp. Storage loss fails conservatively.

## Exact renewed comparison

Run with the installed lockfile dependencies and new output paths:

~~~powershell
npm ci
node scripts/measure-daily-hub.mjs --baseline 353d569152a7aa20b1df06ec566d0da34e6d5755 --output "tmp/baseline-353.json"
node scripts/measure-daily-hub.mjs --output "tmp/candidate.json"
node scripts/compare-daily-hub-measurements.mjs --baseline "tmp/baseline-353.json" --candidate "tmp/candidate.json" --output "tmp/comparison.json"
~~~

The baseline runner extracts the named commit's actual js/index modules through
Git archive. Both sources use the same controlled app harness, synthetic SDK and
clock, with matching input hashes. Current-checkout modules cannot masquerade as
a historical SHA. Runner/cleanup failure marks the measurement failed rather
than leaving a successful status. This is controlled local measurement, not a
live backend test or a Firebase bill.

Clock starts at 2026-11-20T12:00:00.000Z and advances with the real 350 ms calendar
debounce. Sequence: login/Dashboard → History → Dashboard → Routines → Dashboard
→ language/routine selection → three fresh overlapping Dashboard requests →
advance 30,001 ms → three expired overlapping requests. The fixtures are 3 recent,
empty, 3 January-2024-only, exactly 1,500 and 1,501 recent sessions, each with one
routine, preferences and explicit protocol/counter documents.

| Fixture | Weekly baseline q / docs / min units | Weekly candidate q / docs / min units | Latest baseline → candidate q / docs / min units |
| --- | --- | --- | --- |
| 3 recent | 5 / 15 / 15 | 2 / 6 / 6 | 0 / 0 / 0 → 0 / 0 / 0 |
| Empty | 5 / 0 / 5 | 2 / 0 / 2 | 3 / 0 / 3 → 2 / 0 / 2 |
| 3 old only | 5 / 0 / 5 | 2 / 0 / 2 | 3 / 3 / 3 → 2 / 2 / 2 |
| Exactly 1,500 | 5 / 7,500 / 7,500 | 2 / 3,000 / 3,000 | 0 / 0 / 0 → 0 / 0 / 0 |
| 1,501 | 5 / 7,505 / 7,505 | 2 / 3,002 / 3,002 | 0 / 0 / 0 → 0 / 0 / 0 |

The baseline already adds zero Hub queries in fresh phases. No saving is claimed
there: the measured weekly-query change is login 2→1 and expired overlap 3→1.
Each candidate required refresh has one weekly query and at most one fallback.
Protocol/counter metadata is separate: minimum units 75→15 for recent/old/exact,
72→12 for empty/over-cap. Preference requests stay 2→2 or 1→1 respectively.
Calendar minimum-bound/monthly requests stay one each in every fixture. Their
returned-document counts are retained separately, along with routine/History
reads. No read was added merely to make savings appear larger.

Baseline weekly telemetry omits discarded overlapping responses; the recent
fixture records 9 minimum units while raw delivered responses read 15 documents.
Candidate raw and telemetry units match at 6. Both sides' discrepancies remain in
the raw reconciliation; raw API counters determine the comparison.

## Native browser and compatibility gates

`npm run test:e2e:daily-hub` runs unchanged app/helper modules with native
Chromium IndexedDB/localStorage, an isolated owned profile, full process restarts,
a loopback fixture server and the synthetic SDK. Import maps replace the SDK;
Chart/fonts and the fixture worker asset list are isolated. It checks fresh
nonempty reuse, online reload, stale and empty offline full-process restarts,
exact fetched timestamps, zero offline SDK reads, reconnect, foreign/corrupt
entries, IDB-open failure and a 390-pixel viewport. It proves local behavior only.

`npm run test:e2e:daily-hub:negative` starts a real child with a unique run ID,
injects a cleanup exception after actual browser close and requires child exit 1,
failed evidence, successful assertions, that same run ID and a retained trace.
Server/profile/trace cleanup still runs. Both Hub gates and both V3 outbox gates
are retained in CI. Exact commands/exits, counts and final local coverage are in
the renewal ledger. Shared numeric, session identity/counting, routine-import,
auth/ABA, calendar DST and PWA contracts run in the full suite.

## Open acceptance and historical records

The parent reported during this renewal that reviewed main-108 rules were really
deployed/read back (SHA b177634716de15d1d320ffe07f28f2581a6198a57ec7aef8d90ecc9977805504,
ruleset 6ad50078) and that the admin global protocol version 1 / epoch
gym-sync-v1-2026-11 was created and read back with Firebase 200. This is a parent
operational update, not a backend check executed by this candidate. The earlier
authoring records correctly retain their then-missing-backend status.

The parent also owns a newly reported objective-2 normal-capture queued-form
retry finding. This renewal does not change capture/session-manager or repair
that base finding. Its eventual fix must be integrated and affected gates renewed.
Final hosted CI/CodeQL, both exact-SHA independent GPT-6.1-Sol xhigh reviews,
real-client/backend acceptance and publication remain parent-owned and open.
No physical iOS or live billed-read result is claimed.

Historical records are [660 authoring evidence](../Validation%20Evidence/2026-11-27-objective3/README.md),
[root integration evidence](../Validation%20Evidence/2026-11-27-objective3-integration/README.md),
and [902 preparation](daily-hub-snapshot-preparation.md). Their source hashes and
observations remain historical, including the original failing multiple-pending
probe. The renewed probe and actual-app case pass on the independent-ticket base;
they do not turn those old failures into old-source successes.
