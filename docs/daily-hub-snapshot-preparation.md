# Historical Daily Hub snapshot preparation — objective 3 remains open

Historical record: this page describes preparation on `9028320` before objective 2's corrected source.
It does not describe the current worktree or the current read baseline. The old generation key and integration
instructions below are superseded by [the November 27 integration record](daily-hub-snapshot-integration.md).
Keep the linked 902 JSON as historical evidence; the new comparison loads immutable `660aaeb` source explicitly.

Prepared against `9028320061aa388cd529a5a415d4785e1e084a82` (published main after the P0 tooling prerequisite).
This is an unwired helper and a measured baseline, not the completed Daily Hub optimization. Application code,
Firestore queries, release v2.8.4 and the objective 2 worktree are unchanged. Final integration must follow the
reviewed objective 2 account/mutation/clock/completeness contract and receive both required independent reviews.

## Prepared helper

`js/utils/daily-hub-snapshot.js` stores schema-version-1 snapshots under `daily-hub:<uid>:weekly`. Each envelope
names its owner, serialized sessions, exact fetched time, 52-week window/reference date, 1,500-session cap,
source, completeness/truncation flags and atomic server session revision. The existing session serializer is
reused; Spanish fields, legacy aliases, execution/load variants and original queued dates retain their values.
Successful empty snapshots are distinct from absence, invalid entries and stale entries.

Freshness is still 30 seconds, inclusive at the boundary. A changed reference date/window requires a refresh
even inside that interval. Durable or memory results never grant `canFinalize`; `complete` preserves the source
snapshot's completeness, while `limited` also accounts for stale/offline presentation. Only a just-fetched current
server result can retain objective 2's already-validated `canFinalize: true`.

Owner/auth/mutation adapters are mandatory. Same UID/window/scope/generation callers share one pending fetch
cycle, including overlapping forced callers. A forced refresh supersedes an older ordinary cycle. Pending entries
clear after success or failure. Auth transitions, including A→B→A, and session mutation scopes invalidate late
results. Mutation invalidation changes the runtime generation synchronously, then persists a versioned generation
token under `daily-hub-generation:<uid>:v1` and deletes the snapshot. Writes/deletes are serialized per UID; an
already-started stale write is removed before invalidation completes. A changed mutation scope also invalidates
cached data before a delayed mutation listener finishes. Invalidation's durability guarantee begins when its
returned promise resolves. Persistence failures must remain failures; local storage availability is still an
external dependency of offline restoration.

The helper does not issue Firestore queries. Integration must keep objective 2's 52-week query with **1,501-row
lookahead**, retain at most 1,500 sessions with the correct truncation flag, and run at most one limit-1 latest
fallback when the weekly window is empty. A history page must never be passed as a complete weekly result.

## Baseline measurement

The [JSON record](evidence/daily-hub-baseline-9028320.json) executes the current application with mocked
Firestore. It records requests, returned documents, minimum read units and usage telemetry separately. It is
not a live account test or a billing claim. The controlled clock starts at `2026-11-20T12:00:00.000Z` and advances
350 ms while each real 300-ms calendar debounce settles; all ordinary navigation stays inside the 30-second TTL.
Every scenario starts with a cold history fixture to represent a separate client. Session fixtures contain
3 recent records, zero records, 3 records from January 2024, or 1,501 recent records; each has one routine and
one preference document.

Sequence: login/dashboard → history → dashboard → routines → dashboard → language/routine selection → three
overlapping dashboard refreshes. Counts below cover the entire sequence. `q / docs / units` means API requests /
returned documents / minimum read units, where an empty query still has one minimum unit.

| Fixture | `dashboard.dailyHub` q / docs / units | latest fallback q / docs / units | Calendar minimum + monthly q / docs / units | Preferences q / docs / units |
| --- | --- | --- | --- | --- |
| 3 recent | 7 / 21 / 21 | 0 / 0 / 0 | 2 / 6 / 6 | 1 / 1 / 1 |
| Empty | 19 / 0 / 19 | 19 / 0 / 19 | 2 / 0 / 2 | 1 / 1 / 1 |
| 3 old only | 7 / 0 / 7 | 7 / 7 / 7 | 2 / 3 / 4 | 1 / 1 / 1 |
| 1,501 recent | 7 / 10,500 / 10,500 | 0 / 0 / 0 | 2 / 1,511 / 1,511 | 1 / 1 / 1 |

Each ordinary dashboard return adds one weekly query for the nonempty/old/high-volume fixtures and three weekly
queries plus three fallback queries for the empty fixture. The three overlapping refreshes add three weekly
queries (nine for an empty account), with the corresponding fallback counts for old/empty accounts. These are
baseline defects, not candidate savings. The helper's unit tests currently prove zero additional fetch cycles
through six fresh reuses for 0, 1 and 1,500 sessions; actual-app candidate navigation still needs to be wired
and measured with the same harness.

The raw record retains routine, calendar, history and exercise-cache work. Limit-10 history/exercise queries share
a raw shape label; their existing telemetry labels are separately retained. Missing exercise-backup document
requests have a minimum read unit even though existing telemetry records zero and drops the operation. The
baseline current-main monthly calendar query returns all 1,501 fixture records; this observation does not
authorize removing objective 2's new completeness/read ceilings.

## Required integration after objective 2

Construct `DailyHubSnapshotCache` with `getAccountOwnerId`, `captureAccountScope`, `isAccountScopeCurrent` and
`calendarNow` from objective 2. The shared fetch guard must use account/mutation scope, not a per-render request
ID: presentation request IDs belong at result application and must not cancel another subscriber's fetch.
Supply the bounded server fetcher's `sessions`, `complete`, `weeklyWindowTruncated`, `sessionRevision`, `source`,
`canFinalize` and `windowStartIso`. Recompute presentation/preferences with fresh sessions rather than forcing
a read. Use `limited` when presenting stale/offline snapshots; do not turn preserved `complete` into authority
to freeze historical outcomes.

Connect the snapshot invalidator to every save, Quick Log, delete, edit and replay path through the shared
mutation publisher, before subscribers request new dashboard data. Await durable invalidation. Preserve scope
checks before/after disk and network operations. Wire explicit refresh, reconnect/expiry and calendar-window
changes, then verify one refresh cycle and at most one fallback. Account changes must guard cached application
as well as network application. No optimistic snapshot patch policy has been added.

## READ-01–07 matrix at this preparation milestone

| ID | Current evidence | Still required |
| --- | --- | --- |
| READ-01 | Mock actual-app baseline on full main SHA; per-label raw/telemetry counters | Identical candidate measurement after integration, final SHA pinning |
| READ-02 | Helper tests: six fresh reuses add zero fetches for empty/nonempty/1,500 | Actual app navigation, language and routine preference wiring/assertions |
| READ-03 | Deferred helper overlap, forced supersession, failure/retry tests | Actual app weekly/fallback query counts under overlap |
| READ-04 | Real LocalFirstCache localStorage-fallback hydration with new instances; stale/empty/corrupt/foreign cases | Real browser reload/offline cold start and reconnect; IndexedDB path and storage-failure evidence |
| READ-05 | Auth A→B→A, mutation scope, durable invalidation, late disk write, TTL/date tests | All objective 2 mutation hooks; app-level reconnect/preference/account cases |
| READ-06 | Stored cap and truncated/incomplete round-trip tests; cached results cannot finalize | Integrated 1,500/1,501 lookahead, no-freeze assertions and unchanged counting/queue timestamps |
| READ-07 | Focused snapshot + actual-app measurement checks and lint/no-skips | Shared gates, release/PWA graph update, two-version browser smoke and both final-SHA judges |

No row is a claim of complete objective acceptance. No live account or installed browser profile was accessed.
