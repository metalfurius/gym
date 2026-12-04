# Application responsibility extraction

**Subsequent accepted publication:** objective 7 is accepted and published as v2.8.10 through PR #119.
[Both exact-source approvals, completed criteria, final evidence and actual deployment](module-boundaries-publication-2026-12-04.md).

The implementation note below is retained as its **pre-review historical checkpoint**. Its candidate/pending
statements describe when it was authored; they are not the current publication status. Initial failures and
synthetic/live limits remain unchanged.

Status: current implementation renewal, December 4, 2026; not accepted or published. Immutable accepted baseline:
`6f927ce3e58e4617ac613aefa857688dae439a17` / v2.8.9. The original seven plans and MOD-01 through MOD-06 remain
unchanged in [plan 7](roadmap/07-module-boundaries.md). The previous local objective-7 candidate
`82d99a493a1786eb5f37afe9f93f81a38876bbbb` was not accepted or published. Its feature-only delta is being ported,
not merged wholesale; its old evidence does not establish current acceptance.

## Ordered renewal plan

1. Pin current main and inventory current interfaces, wire/queue contracts, cache/TTL, clocks and import graph.
2. Port the pure boundaries and compatibility facade; compare the fixed corpus directly with accepted main.
3. Extract weekly preference state/persistence and explicit once-only replay initialization; retain current
   conflict observations, receipt replay, immutable logical timestamps and rejected-intent retention.
4. Extract Hub repository/state assembly with explicit owner/scope, calendar/elapsed clocks, invalidation,
   completeness and rendering adapters. Retain all current idle durable-snapshot repair guards.
5. Compare actual-app typed documents, descriptors, ownership and UI traces against the same immutable main;
   renew the five-fixture/40-phase read measurement and require every phase/counter to remain identical.
6. Cache all seven imported new modules, regenerate coherent version/hash metadata, and run offline update/restart.
7. Complete product journeys and shared gates on the frozen final SHA, require hosted checks and fresh CodeQL,
   then obtain two independent GPT-6.1-Sol/xhigh approvals of that identical SHA before a normal protected merge.
8. Verify the merged tree, deployment, purge and canonical assets before recording objective completion.

## Before/after ownership map

| Previous owner | New owner | Explicit app adapter |
| --- | --- | --- |
| Quick Log mixed parsing/weekly/Hub algorithms | Four pure cores behind `quick-log.js` | Existing facade clock and language defaults |
| `app.js` weekly scalar/maps/cache owner/time/request generation | `createWeeklyPreferencesManager` | Current UID/account scope, clocks, cache/queue, read telemetry, controls/toasts/loading |
| `app.js` preference fetch/save/finalization and both replay registrations | Weekly manager `fetch/save/finalize/initialize` | Initialization after both managers exist, before auth replay; Hub invalidation/refresh callbacks |
| `app.js` bounded Hub queries, snapshot cache and presentation generation | `createDailyHubManager` | Current UID/account scope, history/routines/selection, calendar/elapsed clocks, cache/queue and telemetry |
| `app.js` Hub assembly and lifecycle | Hub manager `refresh/invalidateRequest/invalidateSession/resetRuntime` | DOM state/sync/completeness/result rendering; the exported async `refreshDailyHub` delegate remains |
| Diagnostic error paths importing `app.js` | `firebase-diagnostics-loader.js` | Original exported loader remains compatible; auth bootstrap remains outside managers |
| Owned transaction importing auth UI | Existing `auth-state.js` getter | Same getter already re-exported by auth; current transaction attempt-proof body stays unchanged |

Neither manager imports `app.js` or owns a copied DOM layer. Constructing a manager performs no reads or queue
replay. `initialize()` registers each existing preference descriptor exactly once. Account/logout invalidation
clears both managers. There is only one weekly preference store and one Hub snapshot runtime.

## Retained accepted contracts

- Spanish raw fields, unknown/legacy aliases, persisted session IDs, same-day counting, frozen outcomes, goals
  (including explicit zero/blank/null), null-safe visualization and independent metric availability remain intact.
- `preferences.saveWeeklyTarget` retains original operation/revision/fingerprint/timestamp and the observed
  weekly conflict IDs. A rejected dispatch remains journaled for receipt replay; a separate blanket conflict
  resolution or permanent-error cancellation must not be reintroduced.
- Legacy `preferences.syncWeeklyState` remains a fresh recomputation intent, never a trusted derived snapshot.
- Preference cache key `user-preferences:UID` and ten-minute elapsed TTL, Hub `daily-hub:UID:weekly` key/schema,
  30-second freshness, 52-week/1500-session window, latest fallback and ownership/durability fences stay unchanged.
- One captured calendar date flows through each refresh. Elapsed TTL time stays separate. Request supersession,
  UID ABA, durable generations and Web Locks remain authoritative.
- Hub completeness is cleared before a server query and while offline. The current idle rejected-write repair
  retains all queue, owner and persisted-cache guards, including `session.edit`; queue presentation alone adds no reads.
- Accepted outbox/backup/editor source and attempt-only proof bodies are retained; only the session manager's
  two diagnostic import paths and the owned transaction's getter import move. No schema, rules or policy changes.
- All seven new local imports must be cached and hashed. The next coherent release is v2.8.10; this is candidate
  metadata until accepted and actually deployed.

## Evidence and limits

Renewed evidence must bind commands/exits, source hashes and fixtures to the final candidate. Controlled typed
and read comparisons execute application modules with the repository Firebase transport mock; they do not prove
live Firebase traffic or lower billing. Native browser journeys prove their observed origins and fixture flows,
not physical iOS. The objective-6 actual acceptance/publication remains separately retained in
[its accepted record](saved-workout-publication-2026-11-29.md). Physical iOS objective 4 stays open.

The optional `UPGRADE_SMOKE_BASELINE_SHA` mode of the existing upgrade runner installs cached source from
immutable v2.8.9 main and updates to candidate source, including the seven newly added modules. It preserves
the existing v2.7.0/v2.7.1 fixture labels, workout/update/offline oracles, deadline and failure handling. Evidence
records the actual source SHAs, app hashes and original release manifests separately from those fixture labels.
The shell is synthetic. The separate Hub browser journey executes the real app and new modules through an
offline restart; neither check establishes an authenticated production-origin installed-client journey.

Initial port diagnostics and later acceptance evidence are kept separately. A failed gate stays failed even if a
later source fixes it. No current judge approval, final test count, actual deployment or objective completion is
claimed by this implementation note.
