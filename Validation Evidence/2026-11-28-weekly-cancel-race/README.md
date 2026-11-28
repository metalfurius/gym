# Weekly cancellation race — local correction

Base `8ef3dcd060fcbfb123c6d8409a729277f6820c4b`, branch `codex/weekly-cancel-race`,
isolated worktree `C:/tmp/gym-weekly-cancel-race`. The session correction in that base is
unchanged. This checkpoint is unpublished and closes no roadmap objective. No real service,
credential, account, backend rule, journal schema, payload format or version number changed.

## Confirmed baseline and linearization

The reproduction uses the real `persistWeeklyTargetOperation`, transactional SDK mock,
native/durable journal and the actual Settings click handler. It does not replace the
weekly writer with an invented rejecting callback.

1. Six actual target operations establish week `2026-11-23`, server revision 6, target 3.
   An actual stale base-5 operation produces its immutable conflict receipt at revision 6;
   its local `old-conflict` intent is retained and observed by the replacement.
2. A persists a new base-6 / target-5 replacement, with immutable operation ID, queue ID,
   original timestamp and `observedWeeklyConflictIds:['old-conflict']`.
3. A receives SDK authorization denial. Its denial-recovery read captures the truthful
   revision-6 snapshot and is paused before returning it. B restores **the same** intent,
   commits it as revision 7 with an applied receipt, then loses the SDK acknowledgement.
4. A resumes its already-captured revision-6 read. The old code treats its denial as a
   permanent intent failure and appends `cancelled`. Cold state therefore has an applied
   receipt at revision 7, a cancelled replacement, and the unresolved observed conflict.

`baseline-with-state.txt` records this failure in both the common direct outbox path and
the real Settings UI. It also records a separate real `persistWeeklyOutcomes` denial being
cancelled; that third case demonstrates the wrong policy, not an independently reproduced
sibling race. All three baseline assertions fail (2 suites). The replay loop already retained
permanent errors at the base; there was no replay cancellation branch to remove.

The pinned Chrome 158.0.8127.36 native runner reproduces the Settings race against immutable
base assets served through `git show 8ef3dcd:<path>`. Tabs A/B share one native origin/profile,
IndexedDB and WebLocks. Their synthetic SDK backend instances are explicitly transferred
using the existing fixture timestamp codec. The complete applied receipt and cold state are
recorded before the positive assertion fails. See `native-baseline/result.json`: failed,
cancelled replacement, pending 1 old conflict, applied receipt revision 7, cleanup errors [].
An unrelated accepted routine-read intent may also appear in the app journal.

## Minimal product change

Only `js/utils/offline-manager.js` and `saveWeeklyTargetPreference` in `js/app.js` change.
The durable account-write retention set is exactly session save, Quick Log, delete,
weekly-target save and weekly-state recomputation. A write error leaves these intents
nonterminal for acceptance/receipt replay or confirmed explicit conflict. The direct
Settings helper follows the same policy instead of manually calling `cancelOperation`.
`routines.fetch` keeps its existing permanent-read error policy. Explicit caller-authorized
abandonment remains an API and is never used as proof of global non-commit.

No leases, schema, server behavior, retry policy or reads were added. The existing atomic
observed-conflict ACK remains unchanged: a replacement receipt must be recovered before
its fresh eligible observed IDs and its own accepted tombstone persist in one batch.
Late/foreign/other-week IDs remain governed by the already-tested exact-ID/fresh-week checks.
Payloads, IDs and timestamps stay immutable. An unauthorized writer can remain pending
until authorization returns or explicit abandonment; no new abandonment UI is provided.

The seal compares the entire app after omitting only the weekly-save helper, proving the
Hub and every other app region byte-identical to this base, BOM included. Nineteen protected
modules/fixtures/scripts/rules remain byte-identical, including the session proof, cache,
journal/DAG, weekly transaction utility and shared native runners. No other worktree changed.

## Executed candidate evidence

The initial focused run passes 38 tests in 5 suites, including the two real-writer cases,
Settings race, the earlier session race, atomic observed-ID resolution and weekly transaction
contracts. The final focused run passes 77 tests / 7 suites. The first full run retained
1339 passes and two failures: old expectations still required writer cancellation. The journal
test now verifies the same safe cancellation/aborted-ACK boundary for the permanently rejected
`routines.fetch` read. The app test now requires optimistic 4 / server 7 / one durable intent,
cold ID/payload/time equality, then allowed replay to server 4 / accepted / no pending intent.
The final isolated full gate passes 1,341 tests / 89 suites, statements 82.59% (119.830 s).
App6/offline2, lint/no-skips, native26 positive (22.227 s), native26 cleanup negative
(23.532 s), upgrade and release75 all pass. No assertion was skipped and no wait was extended. `coverage-first.txt` retains both original
failures. Final commands, counts, coverage and timings are in `checks.json` and the logs.

The native positive passes the same Settings interleaving: cold replacement remains
nonterminal, pending 2 (replacement plus observed conflict); payload/observed IDs/timestamp
match; receipt replay resolves the old conflict and accepts the replacement; pending becomes
0, preferences revision stays 7, target is 5, conflict notice is hidden. Duplicate replay
performs no extra transaction. The screenshot, exact operation/queue IDs and before/after
states are retained. Its real cleanup-negative child finishes those assertions and actual
owner close, injects a cleanup exception, then must publish failed/exit 1 with a matching-run
server-close trace. The verifier passes only for that expected failure.

Two native fixture failures are preserved and excluded from product evidence: a local
`server` variable initially shadowed the loopback server before initialization; a later
dynamic bootstrap could expose the fixture marker without installing DOMContentLoaded
Settings listeners, so it never reached the denial gate. The final runner uses the same
static browser bootstrap as the shared native26 harness, without increasing any timeout or
weakening assertions. Its baseline fails on the actual cancellation state and its candidate
passes. Initial lint also caught an unnecessary regex escape; that diagnostic is retained.

## Limits and integration

This correction addresses the confirmed weekly analog of the session race (SYNC-04),
immutable ownership/time and atomic resolution compatibility (SYNC-02/05), with common
regression/release checks (SYNC-07). It does not replace the remaining complete SYNC-01–07
acceptance matrix. All browser SDK/auth responses are fixtures; none are real Firebase
denials or a newly executed real two-device test. The prior real 47-phase run remains
historical. The combined candidate, final 60-phase backend run, CI/CodeQL and two independent
same-SHA reviews remain parent-owned work.

The separate parent Hub fix is not included. The base's session app regression still uses
its explicit connectivity refresh at `tests/integration/rejected-session-barriers.test.js:53`;
it is not evidence of automatic auth-only durable snapshot recovery. The parent will remove
that trigger and verify the normal replay observer after combining the independent changes.
The current 06/07 interface is documented in `docs/session-rejection-proof.md`; later
extraction must preserve both Settings and common outbox account-write retention.

Run the commands in `checks.json` after `npm ci`. The native runner accepts `--baseline`
(expected failure), or `--negative-cleanup` (expected failed child); the wrapper
`verify-native-negative.mjs` verifies the cleanup negative. Set `CHROME_PATH` to an existing
verified runtime and `CHROME_EXPECTED_VERSION=158.0.8127.36`. Native output directories are
exclusive; the runner accepts `WEEKLY_RACE_EVIDENCE_DIR` for a fresh root, while the negative
wrapper uses this checkout's default root. Only owned temporary loopback servers were used.

Source/artifact manifests use exact tracked Git index bytes: LF by attributes, BOM retained,
binary PNGs `-text`. Text log trailing padding is removed without altering observations;
original failed results and traces are retained. Self-referential manifest files are excluded
from the artifact manifest. The containing commit identifies the candidate; the ledger does
not claim a self-hash or publication. `seal-evidence.mjs` verifies all 75 release assets,
the two-file runtime scope, the unchanged app regions, protected sources and native hashes.
