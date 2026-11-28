# Complete offline session payload QA oracle

**LIVE NOT RUN.** Authoring-only QA change from rejected candidate
`cc389d42320ecf6bf11949203505cca06ceb08b0`, in isolated worktree
`C:/tmp/gym-live-qa-full-payload`, branch `codex/live-qa-full-payload`.
No real Chrome/SDK session, account, Auth/Firestore service, credential, push or dispatch was used.
This is not a product fix, live acceptance result or judge approval. The two product Progress findings remain
outside this change. Root must integrate all separate repairs, obtain two new reviews of the exact candidate,
and run both actual machines against that SHA.

## Preserved rejected-candidate evidence

- [Exact original Judge-B probe source](baseline-probe-exact.js.txt) and
  [original probe results](judge-b-original-probe-results.json) are byte-for-byte historical copies. Specific
  `-text` attributes preserve their original CRLF bytes. The original results contain three failed assertions:
  the payload false positive and two separate Progress assertions. They have not been relabeled as success.
- Before changing the oracle, the unmodified payload probe ran in this isolated worktree. Its
  [failing log](baseline-payload-reproduction.txt) and [Jest JSON](baseline-payload-reproduction.json) show the
  real helper accepting `pesoUsuario: 86` instead of queued `null`, with perfect receipt/counter metadata.
  The temporary executable copy was removed; its exact source remains above. No live service was involved.

## Changed contract

The independent QA-only codec copies the complete owned descriptor payload from the real durable journal,
retains owner/session/queue IDs and original enqueue time, derives the expected raw document, hashes both typed
trees and recursively freezes the original Node copy before reconnect. The existing cold restart must preserve
the exact queue metadata/hashes. Replay validates the original reference before enabling network, compares all
raw REST fields before learning any surface digest, and repeats the complete comparison after reload. Later
online surface checks on both roles retain the original expected hash.

The only expected transformation is `sessionData.fechaIso` to Firestore `fecha`. The source date must match the
actual UI serializer's canonical millisecond ISO format. User/session IDs must already exist and match; no field
is invented or discarded, including `id` and unknown nested fields. Null/missing, map/array shape/order, signed
zero, integer/double, special doubles and literal type-like map keys remain distinct. Raw REST int64 digits and
timestamp nanoseconds are preserved; unsupported source values fail closed. Server document identity and
create/update timestamps are checked separately. No product/SDK writer is imported for the expectation.

Full originals remain only in the existing private `result.json` field `originalOfflineIntentProofs`. The
unchanged final callback/redactor and actual retained private file descriptors are tested by writing/parsing
and resealing these copies with the same hashes using realistic UUID/UID strings and fake credentials. The
coordinated action contains only IDs/hashes and bounded metadata, below 4 KiB in the actual helper fixture.
No artifact path, allocator, redactor, final-write logic or global secret rule is weakened.

Adversarial tests invoke the real replay helper through its parsed AST, with explicit synthetic read-only
boundaries and independently written REST fixtures. They cover the original weight bug, variants, unknown
leaves, cardio goals versus measured durations, nanosecond drift, extra/missing/null fields, nested arrays,
signed zero, integer/double and fake type tags. Weight, variant and unknown-leaf corruption are also introduced
only after reload. Every drift rejects before `exactlyOnceAfterReconnectAndReload` can become true. Receipt,
identity, original-reference and timestamp guards remain active.

## Executed authoring gates

| Check | Actual result |
| --- | --- |
| Locked dependency install | `npm ci --ignore-scripts`, exit 0; 400 packages; existing 18 moderate audit findings; dependency files unchanged |
| Original focused suites plus new oracle suite | [9 suites / 189 tests passed](focused.txt), [Jest JSON](focused-results.json): original 147 plus 42 new, zero skipped |
| ESLint 10 with zero warnings | [Passed](lint.txt) |
| No skipped tests | [Passed](no-skips.txt) |
| Release integrity, temporary two-build check | [Passed](release.txt): v2.8.6, 75 resources; no version/cache graph change |
| Six changed/new JS modules: syntax | [Passed](authoring-checks.json) |
| CLI missing explicit mode / invalid argument | [Expected nonzero](negative-missing-mode.txt), [expected nonzero](negative-argument.txt), before any services |

The [source manifest](source-manifest.json) hashes the Git canonical source/evidence bytes and records unchanged
product/workflow/protocol/lifecycle/artifact slices. Historical raw copies have separately explicit raw hashes.
Its own bytes and post-commit read-only checks are excluded to avoid a self-referential hash. The final handoff
supplies the clean commit SHA, commit-range whitespace check and exact-SHA `--validate-run` result.

The 60 phases, all original 47 phases and their order, project/UID/calendar/frozen-week guards, receipts/counters,
real SDK/SW/profile lifecycle, account isolation, public UI actions and owned cleanup remain required. No app,
backend, policy, workflow, dependency or version change is included. The actual paired 60-phase scenario has not
started during this authoring task. A future run needs a fresh UUID and an unfrozen pair such as December 4→11
or later within the unchanged calendar guard. It cannot provide phone, iOS or installed-PWA acceptance.
