# Saved-workout editing: historical local validation

Current November 29 integration, accepted dependencies, renewed checks and remaining real-account gates are recorded in [the current integration](saved-workout-current-integration.md). Everything below describes the original local checkpoints, not current acceptance or publication. The two original ledger READMEs are retained as inert text with exact byte hashes; their referenced old logs are not copied into the current tree.

Latest renewal uses backup checkpoint `1718ff8fa433e91d5dfd4c79da6cc3896191c37f`,
including the ac5 prepared-capture/routine/legacy fixes and isolated native fixture.
Current checks are in the
[historical ac5 renewal ledger](../Validation%20Evidence/2026-11-29-editor-validation-renewal/raw/historical-ac5-README.md.txt).
The earlier dependency and native failure records below retain their original
historical source and scope, rather than describing the renewed gate status.

The current sequential integration is based on portable-backup checkpoint
`548e75c6df016d83875ec88de436739e9e13f71d`, containing the corrected 9a sync
foundation, V3 causal journal and renewed Daily Hub. Its renewed checks and
remaining failures/dependencies are recorded in the
[historical stack integration ledger](../Validation%20Evidence/2026-11-29-editor-validation-renewal/raw/historical-stack9a-README.md.txt).
The following original implementation record retains its historical source,
version and scope. It does not establish acceptance for the integrated candidate.

Status: **local implementation and gates passed; not objective closure or a published release**.
Starting source: `ff4ba4d1a2abb31e8a1edab5cf9b3608c3f37bbb` in
`codex/roadmap-06-saved-workout-editing`. No candidate SHA exists for this WIP;
the parent will commit, rebase final dependencies and freeze a review SHA.

All execution below uses synthetic fixtures only, except the Java Firestore
emulator, which runs the actual rules engine against `demo-gym-sync` on loopback.
No live account, credential, rules deployment or backend write was used here.

| Criterion | Local evidence | Acceptance still open |
| --- | --- | --- |
| EDIT-01 | Strict allowed patch/unit validation; one atomic 20×20/400-set engine commit; actual app/native UI signed comma weight, reps and measured seconds; same ID/date/count | Final frozen-source CI and real raw before/after |
| EDIT-02 | Typed wire/POST -0, int64, special doubles, timestamps, bytes/references, aliases/unknown/goal preservation | Real editor service comparison, including legacy account data |
| EDIT-03 | Real local cache/outbox cold restore, reverse-clock explicit chain, ack loss and same-ID replay; native network offline plus reload with REST unavailable then reconnect | Final objective 2 causal journal rebase and two real clients/devices |
| EDIT-04 | Actual engine parallel same/different-session CAS; retained conflict/delete draft, immutable fence and fresh-ID resolution; separate branches retained | Two-client real-service conflict and deletion |
| EDIT-05 | App/native history/detail, pending Progress table, suggestions, calendar type and month/session counts; mutation invalidation hooks | Objective 3 snapshot/read-ceiling integration and final live surface measurements |
| EDIT-06 | ES/EN unit/app and native Tab/Enter/Escape, errors, discard, focus return and draft selection | Final reviewed-source CI; actual target devices |
| EDIT-07 | Shared gates recorded below after execution | Two same-SHA independent GPT-6.1-Sol xhigh approvals and final CI |

## Executed while implementing

Node `v22.23.5`, Windows. Chromium `158.0.8127.37` in a fresh, owned temporary
profile; no user browser/profile was touched. Java `21.0.9`.

- Actual rules engine: **27 tests passed** in `tmp-edit-rules-atomic2.log` before
  the last added different-session contention case. That final expanded run is
  recorded below after execution. The strict reporter's real skip/TODO/failure
  negative checks are included.
- Focused patch/wire/service/cache/app regression passes are retained in
  `tmp-edit-integrated-first.log`, `tmp-edit-recovery-tests.log` and
  `tmp-edit-branches.log`. The final aggregate/shared run below supersedes those
  intermediate counts.
- Actual app integration: 2 tests passed in `tmp-edit-app-integration.log`.
- Native positive with all pending surfaces passed at
  `tmp/browser-gates/saved-workout-2026-11-27T14-48-43-546Z-23492/evidence.json`.
  It observed one atomic online save, unchanged three-session membership,
  Progress 9 reps after acknowledgement and 7 reps from the pending overlay,
  signed -1.5 kg pending suggestion, unchanged mixed calendar type, two durable
  offline edits through cold reload and exactly two reconnect applications,
  explicit remote conflict/fresh-ID resolution and a deleted draft that never
  recreated the session. Cold reload used an unavailable REST endpoint; the
  separate preceding offline stage used actual CDP network disconnection.
- Native runner negative passed in `tmp-edit-browser-negative.log`: the child
  runner returned exit 1 for deliberate unknown-field loss and retained failed
  JSON, PNG and trace. Final-source native passes below supersede that run.

Initial implementation failures were kept as diagnostics, not counted as
acceptance: excessive deeply duplicated Rules validation reached the engine's
1,000-expression budget; the selected contract keeps one atomic full save and
enforces nested fidelity in the strict client. UI tests found disabled-control
focus ordering and it was corrected. Browser harness iterations corrected an
ES/EN reset after reload and an attempted fixture read while network-offline;
the final journey waits for lifecycle/loading barriers, not sleeps as success.
The first emulator -0 assertion assumed its seed was retained; it now compares
the actual returned baseline and reports the emulator normalization separately.

## Final local gates

Executed on the final local runtime sources, Node `v22.23.5` / Windows:

| Command | Result | Local output |
| --- | --- | --- |
| `npm run lint:ratchet` | Exit 0, zero warnings/errors | `tmp-edit-final-lint.log`; repeated after source fixes |
| Explicit ESLint for the new browser and emulator `.mjs` files | Exit 0 | Included in final source checks |
| `npm run test:no-skips` | Exit 0 | No skipped tests found |
| `npm run test:app` | Exit 0, 8 suites / 9 tests | `tmp-edit-shared-app.log` |
| `npm run test:app:offline` | Exit 0, 2 suites / 2 tests | `tmp-edit-final-offline.log` |
| `npm run test:coverage:gate` | Exit 0, **82 suites / 1,176 tests**, **83.43% statements**, required >=70% | `tmp-edit-accepted-local-coverage.log` |
| Isolated `tests/firestore`: `npm ci --ignore-scripts`, then `npm test` | Both exit 0; **28 tests**, real rules engine, zero skip/TODO/cancellation | `tmp-edit-rules-ci.log`, `tmp-edit-accepted-local-rules.log` |
| `npm run release:write` then `npm run release:check` | Exit 0, local v2.8.5 / **90 cached assets**, two-build metadata v2.8.5 -> v2.8.6 | `tmp-edit-final-release.log`; final console repeat |
| `npm run test:e2e:upgrade` | Exit 0, actual Chromium A->B, preserved session, offline/reconnect | `tmp-edit-final-upgrade.log`; `tmp/upgrade-smoke/2026-11-27T15-03-13-663Z-24592/` |
| `npm run test:e2e:saved-workout` | Exit 0, native actual-app synthetic journey | `tmp-edit-accepted-local-browser.log`; `tmp/browser-gates/saved-workout-2026-11-27T15-07-53-251Z-23108/` |
| `node scripts/browser-saved-workout-smoke.mjs --verify-negative` | Exit 0 verifier; real child **exit 1**, failed JSON/PNG/trace for deliberate unknown-field corruption | `tmp-edit-accepted-local-negative.log`; corresponding new `saved-workout-*/negative/` artifacts |
| `git diff --check` | Exit 0 | No whitespace errors |

The native positive uses Chrome `158.0.8127.37` with an owned profile and loopback
port. The final transport also bounds token refresh, HTTP fetch and body parsing;
a stalled-token regression confirms no later request is sent after the deadline.
Its operation is snapshotted before awaits, so a caller changing the original
object cannot alter an in-flight payload under the old ID. Numeric -0 intent
values are normalized into typed-safe parser text before durable serialization.

The first full shared run failed 3 deletion journeys because their old selectors
chose the first session-ID button, which is now Edit. Those selectors now target
`data-action=delete-session`; every original deletion/replay/count assertion is
retained. The focused 11 regression tests and final full 1,176-test run pass.

The isolated emulator dependency install reports **14 moderate audit findings**
in its existing Firebase tooling tree. This feature did not run force/downgrade
fixes or alter main application dependency versions. `@firebase/util` is now an
explicit exact dev dependency at its already-locked `1.11.0` for test token
construction; the lock adds only that root declaration. Maintenance owns the
remaining audit disposition.

All logs/artifacts above are local ignored files. They are not immutable CI
links, a deployed candidate SHA or evidence of live-editor Firebase acceptance.
The parent must publish CI artifacts against the actual review SHA. The source
has no version bump and the asset hashes are not described as published.

## External gates

All actual backend/deployment/account/device work, the final objectives 2/3/5
rebase, read-budget comparison, Linux/Windows CI and exact-SHA independent
reviews belong to the parent. Nothing here proves a live editing release or
physical iOS. Historical evidence directories were not changed.
