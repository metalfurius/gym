# Rejected session mutation barriers

Base: cc389d42320ecf6bf11949203505cca06ceb08b0. This isolated follow-up owns six runtime files: owned-transaction.js, session-store.js, local-first-cache.js, offline-manager.js, session-manager.js and history-manager.js. There is no app.js/Progress/shared QA script, backend, rules, account, credential or other-worktree change. Release remains unpublished local v2.8.6 with 75 assets. Local validation does not close objective 2 or replace root's exact-head integration, two reviews and real-client acceptance.

## Reproductions retained

The supplied judge sources and native JSON are preserved byte for byte under original-inputs/, with binary Git attributes and original sizes/SHA-256 in original-input-provenance.json. Readable copies are also included. Their original predicates assert the presence of the bug and were not executed as passing candidate tests. In particular, the supplied native probe throws a generic untyped error without the session adapter; that is not a trusted no-commit proof and now remains queued in the corresponding negative unit test.

baseline-regression.txt is our positive app regression before implementation: a retained workout is created through the real session transaction adapter with counter 1 and an immutable receipt, then a separate Quick Log is denied before applying. Its document and receipt remain absent and the counter remains 1, yet four pending barriers remain after the outbox's cancelled ACK. This regression fails on the expected zero-pending assertion.

baseline-rejected/result.json, run 98709b92-c4ba-4b2f-81b6-05bd490ab202, serves every application/mock asset from immutable Git base cc389 with an owned native Chromium profile. It collects the full failure before its positive assertion fails: retained workout 1, rejected new document absent, cancelled queue entry, eight pending copies across localStorage/IndexedDB, cold cache null and cold offline count 0 despite queue count 0. Its exit 1, trace and cleanup-empty result are retained. Its exact runner bytes are native-before-format.mjs.txt; baseline source hashes are checked against the base, not today's source.

recovery-read-denial-reproduction.txt records another real failing workflow found before freezing: a Commit applied, its acknowledgement was lost, exact-receipt recovery legitimately cleared the older barriers, then a replay read was denied. Treating zero current ready writers as proof that the entire intent was rejected incorrectly produced cancelled ACK/pending 0 at revision 1. The final implementation separates attempt cleanup from permission to cancel the durable intent.

## Proof and lifecycle

The audited SDK 11.6.1 contract and primary-source URLs are documented in docs/session-rejection-proof.md. The adapter inventories all callbacks and prepared writes across internal SDK retries and outer denial retries. A fresh private wrapper/nonce records proof of no Commit by this attempt when no callback could submit writes, or when one final potentially writing callback receives an explicit SDK FirebaseError authorization rejection. Earlier ready writers, later callbacks, SDK success followed by another failure, transport ambiguity and reused SDK failure objects cannot acquire this proof. Counter equality, receipt absence alone and a public error code never substitute for it.

That structural proof can settle only this attempt's four unique barrier tickets. A separate stronger permission is required to cancel an outbox intent: a unique rejected Commit, SessionStore's absent pertinent immutable receipts and planned actual session change, verified durable ticket cleanup, no older unknown ticket for the same identity, the exact dispatch/UID/session/kind and the current private call epoch. Read failures, existing-receipt returns and no-op legacy receipt writes leave the intent nonterminal. This matters after an earlier applied receipt or an SDK success already cleared the old barriers while the outbox ACK remained unknown.

Dispatch tokens are ephemeral function arguments, passed through the save/Quick Log/delete producer and replay adapters. A distinct transaction nonce binds the SDK proof. Fresh error wrappers and private WeakMaps/WeakSet prevent transfer through reused Error objects. Each public cache mutation advances the token's private epoch, so retaining a rejection wrapper and rethrowing it after another mutation in the same dispatch cannot cancel later work. These objects never enter payloads, journal batches or server documents.

An ambiguous session failure stays queued with the original ID, descriptor and timestamp. A later exact receipt/tombstone can recover its cache fences and an idempotent replay can accept the intent without another session revision. Certified rejections affect only their captured tickets; same-ID unknown work, unrelated S1 barriers, another UID and other mutation kinds do not inherit the proof. Failed durable settlement also retains the intent. Preflight owner/ABA checks run inside the trusted adapter before the SDK while preserving the original auth scope.

Explicit caller-authorized cancelOperation retains its existing abandonment API and does not settle barriers or prove no Commit; production has no explicit session-abandonment UI. It must not be used as ambiguous-RPC error recovery. The future REST editor needs separate transport proof and explicit wiring; this SDK certificate must not be reused for REST merely because codes match.

## Native scope and intermediate evidence

The private native recipe uses the actual app handlers, native localStorage/IndexedDB, one owned profile and the transaction-capable synthetic SDK. A retained workout is written through the adapter before rejection. Cold cases close the warm app tab and create a fresh module realm with the same profile and retained synthetic backend. Their offline state is checked before reconnect. There are no live Firebase, independent physical-device, human hit-testing, physical iOS or fully disconnected PWA-bootstrap acceptance claims here.

The final native cases cover certified rejection restoring a persisted/offline cache; a lost applied Commit followed by SDK denial retaining barriers and the same queued intent; S1 unknown plus an independent rejected S2; and receipt recovery followed by a new replay read denial preserving an already-applied intent until exact-receipt replay succeeds. The private negative verifier requires completed assertions and a failed child after a deliberate owner-close error following actual cleanup; final status is written only after independent cleanup attempts.

Intermediate logs remain separate. The first full run failed two old unit expectations for the previous three-argument cache wrapper; they now require invocation and both proof callbacks rather than weakening the contract. The first proof run exposed a permission-shaped metrics exception after SDK success being sent through denial retry; the success flag now prevents that. The native-format lint output contains two fixture indentation warnings, fixed without assertion changes. Successful before-* runs and the targeted failing receipt/read reproduction are retained with their original outcomes. The filtered reproduction log's unselected tests are not final skipped-test evidence.

Final check results are recorded in gate-summary.json. Hashes use canonical Git-index LF buffers, preserving UTF-8 BOM where present. Raw supplied inputs remain binary byte-identical, PNGs are -text, and only tracked artifacts enter artifact-manifest.json. Text log padding/EOF normalization is recorded separately. verify-evidence.mjs checks release assets, current native runtime/runner hashes, immutable baseline hashes, raw originals and that every other release source/shared QA file stayed unchanged.

For reruns, create a fresh evidence root and set REJECTION_EVIDENCE_DIR. native-rejection.mjs accepts no flag, --unknown, --split, --read-denied or --baseline; existing output leaves are never overwritten. verify-native-negative.mjs creates its own exclusive verification leaf and starts the deliberate cleanup-negative child. Shared outbox/negative/upgrade runners keep their existing evidence environment variables and original assertions/deadlines.

## Final validated results

| Check | Result | Evidence |
| --- | --- | --- |
| npm ci; release:write/check | PASS, v2.8.6 / 75 assets, no bump | npm-ci.txt; release-write.txt; release-check-final.txt |
| Full coverage gate | PASS, 1280 tests / 84 suites, 171.425 s; statements 82.46% (required 70%) | coverage.txt; coverage-summary.json; full-junit.xml |
| Focused | PASS, 117 tests / 6 suites; 22 new unit tests + 1 app regression | focused-intent-proof.txt |
| App / offline | PASS, 6 / 6 and 2 / 2 | app-final.txt; offline-final.txt |
| Lint / no skipped tests | PASS | lint-final.txt; no-skips-final.txt |
| Native certified rejection / unknown / split / recovered-read-denial | PASS, final source hashes, cleanup empty | native-rejected/; native-unknown/; native-split/; native-read-denied/ |
| New real cleanup-negative | PASS; child exit 1/failed after actual close, assertions complete | negative-verifier/negative-verification.json |
| Unchanged shared native outbox | PASS, 26 scenarios, 30.422 s, cleanup empty | outbox-positive-final/result.json |
| Unchanged shared real cleanup-negative | PASS, 26 scenarios/retained journals, 31.116 s; child exit 1 as intended | outbox-negative-final/negative-verification.json |
| Upgrade | PASS | upgrade-final/evidence.json |

Final full/Jest work ran without concurrent browsers. Shared deadlines and assertions were unchanged. Native checkout/base fields remain the actual uncommitted checkout; per-file hashes bind the final committed runtime bytes. Earlier successful fulls marked before-* and the earlier 2-assertion failure are historical evidence, not claims for this source. No final CI, exact-head judge approval, real Firebase, physical-device or published-release claim is made.
