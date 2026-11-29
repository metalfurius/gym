# Saved-workout editor: sequential stack integration

This is a local integration checkpoint, not objective completion, published
release evidence or final live acceptance. Its immutable base is portable-backup
checkpoint `548e75c6df016d83875ec88de436739e9e13f71d`, based on Daily Hub
`b458deec0b0ada8c549c6b80e3daa5d19c6b9434` and corrected sync foundation
`9a69595b33d6eb5f49475b5849e4a3e0d2bb0bb3`. The prior editor head
`5a400bb3c2020582ac1bb20de6a13710c1b866a3` is retained as
`codex/backup-roadmap-06-before-stack9a-20261127-5a400bb`.
Exactly its four foundation/implementation/review-fix commits were rebased from
old backup base `8c00739b41bf77d21ba3c2dd807e1f8df6ccbde2`.
The runtime source parent is `e00b4c1559087c006748ea66d8412c927e8b3bde`;
final staged bytes are recorded by the source manifest. The parent owns the
final stack freeze and exact-SHA reviews.

## Scope and preservation

App conflicts retain the renewed Hub snapshot/status publisher, the corrected
cold-preference restore/overlay and all owner/generation guards. The editor adds
its pending overlay/status and disables outcome finalization while an owned edit
remains. The limited-data notice continues to use the conservative Hub result;
an offline durable cache never authorizes a frozen weekly outcome. CI/package
resolution keeps all Hub/outbox/backup/editor positive and negative commands,
ESLint 10, Jest 30.5 and the permanent 70% statements gate. Metadata remains
unpublished v2.8.6, with all 93 cached assets.

`inherited-source-comparison.json` records immutable Git-blob comparisons:

- The V3 outbox journal/storage/order, session manager and Hub snapshot helper
  equal the objective 5 base byte for byte. No shared-array queue, clock ordering,
  online-before-persist or journal fallback was introduced.
- The backup codec, repository and service equal source
  `51302b951f9c16fee0e2faaaf4bee936d5891cd0`, used in the prior real export
  transport check. This is source correspondence, not a new live export/editor
  acceptance claim. Existing objective 5 live evidence is unchanged.
- Every `saved-workout-*` utility/module equals the correction source
  `5a400bb3c2020582ac1bb20de6a13710c1b866a3`. Its original local and review-fix
  evidence directories are unchanged.

The editor still sends one four-write atomic commit: same-ID session patch with
update-time precondition, session counter with exactly `revision` and
`lastSessionId`, edit head, and immutable operation receipt. The 400-set case is
one save, without chunking. Its opaque typed payload is re-encoded before JSON;
raw unknown values, aliases, goals, signed bodyweight loads, negative zero and
int64/nonfinite/timestamp/reference values retain their original wire handling.
Explicit `predecessorOperationId` chains use the V3 causal foundation.

All four preliminary review corrections remain: recomputed/removed known derived
weight totals; normalized visual overlays separate from raw persistence; selected
branch/current typing as Copy source with dirty-switch confirmation; and the
shared load-mode resolver with canonical nullish precedence. Partial serializer
mocks expose the real normalizer.

## Executed checks and diagnostics

Node v24.12.0, Windows, Java 21.0.9. Native journeys use an owned Chromium
158.0.8127.36 profile and loopback fixtures with Firebase SDK mocks. Real-engine
tests use only the loopback Firestore emulator and `demo-gym-sync`. No account,
credential, deployment or live backend operation was performed. Coverage/Jest,
the emulator and browsers run in separate phases, without raised test timeouts.

The first focused run failed one test, and the first full run failed two of 1,330
tests. Both are retained as `focused-initial-failed.txt` and
`coverage-initial-failed*` / `full-initial-failed-junit.xml`. They selected the
first session-ID button after the editor added Edit before Delete. The Hub test
opened Edit instead of deleting; the replay test waited for the enabled Edit
button while Delete was still awaiting its original attempt. The only subsequent
code changes select `data-action="delete-session"` for the existing click/wait.
All original persistence, delete, UI refresh and count assertions remain. This
is a test contract correction, not a product fix or a passing failed run.
The renewed focused run passes **11 suites / 140 tests**.

| Executed gate | Result | Evidence |
| --- | --- | --- |
| Root `npm ci` | Exit 0 | `npm-ci.txt` |
| Lint ratchet / no skipped tests | Exit 0; lint repeated after selector correction | `lint.txt`, `lint-final.txt`, `no-skips.txt` |
| Renewed complete coverage gate | 90 suites / 1,330 tests passed, statements 84.23%, minimum 70% | `coverage.txt`, `coverage-summary.json`, `full-junit.xml` |
| App integrations / offline recovery and retry | 8 suites / 9 tests; 2 suites / 2 tests passed | `app.txt`, `offline.txt` |
| Actual Firestore rules engine and strict reporter | 30 tests passed, zero failure/cancellation/skip/TODO; one 400-set atomic save and both legacy derived-alias cases | `rules.txt`, `rules-npm-ci.txt`, `java-version.txt` |
| Immutable-base read comparison | Same five fixtures, fresh zero; no additional session requests, documents or minimum read units | `baseline.json`, `candidate.json`, `comparison.json` |
| Native editor / deliberate raw-field-loss negative | Both verifier commands exit 0; negative child exit 1 with failed JSON/PNG/trace | `editor-positive.txt`, `editor-negative.txt` |
| Native backup / deliberate missing-record negative | Both verifier commands exit 0; negative child exit 1 with failed JSON/PNG/trace | `backup-positive.txt`, `backup-negative.txt` |
| Native Hub / deliberate cleanup negative | Both verifier commands exit 0; negative trace and child evidence share the asserted run ID | `hub-positive.txt`, `hub-negative.txt` |
| Native outbox / cleanup-negative | **Both commands exit 1**, not accepted | `outbox-positive-final.txt`, `outbox-negative-final.txt` |
| Chromium upgrade / release integrity | Both exit 0; provisional v2.8.6 / 93 assets | `upgrade.txt`, `release-check.txt` |

Read-budget measurements use immutable Git archive **548e75c6** versus this
runtime, the same five fixtures and controlled clock. Session requests/documents,
minimum read units, metadata probes and telemetry stay separate. Fresh refreshes
remain zero session queries; expired weekly queries remain 2 to 2 for every
fixture, including empty/latest fallback and exact/over-cap cases. No additional
query was added to claim savings. This is mock-transport measurement, not a
Firebase bill or new live-service result.

Final command statuses and exact counts are recorded in `gate-results.json` and
adjacent logs after execution. The isolated emulator install retains its existing
14 moderate audit findings; application dependencies were not changed to address
that separate tooling tree.

## Acceptance still open

| Criterion | Local verification scope | Still required |
| --- | --- | --- |
| EDIT-01 | Allowed values, same identity/date, four writes, actual-engine atomic 400-set save | Final reviewed source and real raw before/after |
| EDIT-02 | Typed fidelity and all four legacy/derived/copy review corrections | Final real-service editor comparison |
| EDIT-03 | Owned V3 persistence, explicit offline chain, cold reload/replay and matching receipts | Later objective 2 durable draft reconciliation; real independent clients |
| EDIT-04 | CAS/conflict/delete/fresh-ID resolution and retained branches in fixtures/engine | Two-client live edit and deletion evidence |
| EDIT-05 | Actual app surfaces, conservative snapshot/finalization and unchanged read budget | Final integrated live surface/read measurements |
| EDIT-06 | ES/EN validation, keyboard, branch/copy and focus assertions | Final reviewed-source run and actual target devices |
| EDIT-07 | Shared/local gates below, with any failed native gate explicit | Expanded objective 2 runner, complete final-stack positive/negative matrix, hosted CI/CodeQL and two independent same-SHA reviews |

The inherited outbox global 60-second deadline already failed during objective 5
integration; its original failures and measured ten-tab cleanup comparison remain
in that ledger. The parent authorized continuing with explicit failed gates.
The independently expanded objective 2 runner and all final-stack native matrices
must pass after the later rebase. No split, longer wait, reduced assertion or
product change is used here to turn that failure into success. Local O(backlog)
journal scanning/no compaction remains a performance limitation, without an SLA
or Firestore cost claim.

The actual renewed positive run `9040c50e-8935-49ec-8d70-742dc9fea0f8` reached
the capture ABA section before its 60-second global deadline expired. Five prior
capture cases are retained; the rest of ABA, deliberate-two-capture and weekly
sections did **not** complete in this run and are not claimed as passing. Closing
the ten already-finished standalone fixture tabs took 36 ms, retained their
profile/storage, and did not solve the deadline. Its cleanup reported no error.
The negative child `a590ed58-c3bc-4405-a591-d585d209661c` also hit a primary
timeout and then retained the deliberate `cleanup-owner` exception, so its
verifier correctly exited 1 rather than approving the cleanup negative. Both
failed JSON/PNG/trace sets remain intact. `native-command-exits.json` records the
observed commands' exits; the aggregate checkpoint explicitly retains failed
native gates.

The newer objective 2 fix for stale durable drafts after primary/mirror removal
failure is not in this base. The parent will rebase that dependency and renew
affected checks. Backend sync policy deployment/global marker now exist according
to the parent, but those operations and prior live checks are not evidence of
this candidate. Saved-edit policy/deployment acceptance, two real clients,
physical iOS, publication and objective closure remain open.

Only tracked artifacts are manifested. Text is LF without padding; hashes use
canonical Git index bytes while retaining UTF-8 BOM; PNG files use `-text`.
