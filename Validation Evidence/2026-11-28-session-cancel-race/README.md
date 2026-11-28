# Session cancellation race — local correction

Base: `c872d978bd1504869ee1802b82b242af5f4cb9d2`. Isolated branch:
`codex/session-cancel-race`, worktree `C:/tmp/gym-session-cancel-race`.
This is an unpublished objective-2 correction. No backend, production data, credentials,
rules, journal format, version number or other worktree was changed. Local release metadata
remains provisional v2.8.6 / 75 cached assets. Independent reviews, integration and real
acceptance of the resulting combined SHA belong to the parent; no objective is closed here.

## Reproduced baseline

The judge's unit probe failed on exact `c872`: the same durable queue ID was acknowledged
`cancelled` after another dispatcher had committed its session. Its copied native probe
also reproduced revision 1 / create receipt `changed:true`, then cold `cancelled`, pending 0,
8 pending barrier copies, real IndexedDB and WebLocks. That first local browser was
Chrome 158.0.8127.37; the supplied original Chrome .36 result is retained byte-for-byte.

The new positive runner uses the existing pinned Chrome 158.0.8127.36 executable and serves
the baseline through `git show c872:<path>`. It pauses A after its own attempt cleanup but
before the error reaches the outbox. B restores exactly the same queue ID, commits and loses
the SDK acknowledgement. After A resumes, the old code writes cancellation. The complete
receipt, cold state and immutable intent are recorded before the positive assertion fails.
`native-baseline/result.json` is deliberately **failed**, exit 1, cleanup errors empty;
it is baseline evidence, not a passing candidate gate. Native storage has two copies per
ticket (localStorage + IndexedDB), so four logical tickets appear as eight rows.

`baseline-regression-wired.txt` records the same failure in all six actual-module variants:
session save, Quick Log and delete, each direct and replay. `baseline-regression.txt` is an
earlier inadequate harness which discarded the former dispatch-token argument, and therefore
passed six tests; it is retained but is not counted as a baseline reproduction. The wired
probe corrected that fixture before runtime edits. The supplied originals and their source
paths, sizes and hashes are under `original-inputs/`; no original bytes were edited.

## Change and interfaces

Session save, Quick Log and delete never automatically cancel their durable intent on any
write error. Proven enqueue aborts before an intent commits retain the existing staging rollback.
Direct write errors return the existing `sync/queued` result with the same ID and cause;
replay retains the intent and reports its failed attempt through existing queue handling.
Later acceptance/receipt replay still acknowledges the stable identity exactly once. Other
operation types retain their error policy. Explicit caller-authorized `cancelOperation`
still means abandonment and never releases cache fences; there is no new abandonment UI.

The local proof only authorizes settlement of the four tickets created by its own barrier ID.
It cannot certify that another dispatcher will not commit that intent after proof issuance.
The stronger cancellation proof, `canCancelError`, consumption API, dispatch tokens and
epochs were removed rather than introducing leases, global locks or another schema.
SessionStore retains a private per-call nonce for trusted `runOwnedTransaction` verification
and passes only `{isNoCommitError}` into the cache. Original owner/ABA checks, SDK callback
inventory, earlier unknown tickets, exact receipts/tombstones and cache publisher contracts
are preserved. [Current adapter and future 06/07 interface](../../docs/session-rejection-proof.md).

Only six runtime files change: `offline-manager`, `local-first-cache`, `owned-transaction`,
`session-store`, `session-manager` and `history-manager`. The outbox journal/DAG/storage,
app, Progress, backend rules, shared native26 runner, SDK mock and browser app fixtures are
byte-identical to the base. The seal verifies these protected sources from Git bytes.

## Executed checks

Final checks and timings are recorded in the accompanying logs and `checks.json`.
The full isolated coverage gate passes 1,338 tests / 87 suites, statements 82.59% (125.732 s).
The app (6/6), offline (2/2), lint/no-skips, native26 positive (22.704 s), native26 cleanup
negative (21.937 s), upgrade and local release75 gates pass. The focused run passes 128 tests across 7 suites. It includes the six multi-dispatch races,
four permanent-error retention cases, explicit abandonment/non-session policy, earlier
unknown attempts, concurrent errors, owner ABA, post-commit/presentation/read failures,
exact receipt recovery and the existing session/offline/cache suites.

The new pinned native runner passes all three mutation types in separate origins in one
owned profile. Each case keeps A/B/cold storage shared: A rejection cleans only its tickets;
B commits with acknowledgement lost; A reports queued; cold retains one intent and eight
barrier rows; replay by immutable receipt accepts it, clears the matching tickets and does
not advance revision again. Duplicate replay performs no extra transaction; another cold
tab sees the accepted tombstone. Payload and original queue timestamp remain equal.
Every scenario closes its pages only after its concurrency/cold assertions finish.

`native-negative-verification.json` passes only after a real child completes those three
cases, closes its owner, then injects a cleanup exception. The child must publish `failed`,
exit 1, no primary error, exactly that cleanup error, three closed servers and matching-run
trace cleanup. Final success is never written before cleanup.

The app regression intentionally keeps the denied intent queued and the existing saved
workout unchanged. At this base, auth refresh followed by denied replay can invalidate the
snapshot it just fetched while the warm Hub memory remains fresh. The original failed
`focused-final.txt` preserves this separate integration dependency. The passing app case
explicitly invokes the existing connectivity refresh after replay, then proves the cache
can persist again, cold/offline retains the saved workout, and later allowed replay accepts
the original queued intent. **This extra trigger does not establish automatic auth-only
snapshot recovery.** The parent owns the separate Hub correction and its integrated test.

Other retained development failures are test-maintenance/harness findings: first focused
expectations still assumed cancellation/one accepted intent or referenced the removed API;
four later test assertions incorrectly assumed `queueOperation` accepted an external queue
timestamp (it captures `Date.now`); lint initially included a verbatim historical runner and
two multiline test calls. The original logs remain. The first pinned-runner attempt failed
with a local HTTP headers-sent error on a missing asset; the handler now reads before sending
headers. Its orphan profile was removed using the validated owned-profile helper after
checking no matching browser process remained. That failure is not attributed to the app.

## Scope by sync criterion

| Criterion | Local evidence and limit |
| --- | --- |
| SYNC-01 | Existing latest-result/account suite retained; no selection implementation changed. |
| SYNC-02 | Existing owner/ABA negatives retained; no tokens or account data enter descriptors. |
| SYNC-03 | Direct/replay × save/Quick Log/delete races; cold same-ID receipt recovery and no revision duplication. |
| SYNC-04 | Weekly/journal sources unchanged; shared tests/gates are regressions, not new real two-device acceptance. |
| SYNC-05 | Original payload and queue timestamps compared across error, cold restore and replay; clock sources unchanged. |
| SYNC-06 | Own-attempt cleanup preserves independent unknown fences; auth-only Hub durable recovery remains a separate parent integration dependency. |
| SYNC-07 | Focused/full/common/native26±/upgrade/release results in `checks.json`; no release/version bump or publication. |

All browser results here use actual application modules/storage and synthetic SDK/auth fixtures.
They are not real Firebase responses, another physical device, a deployed release, or acceptance
of the prior/next combined candidate. No service was started beyond owned temporary loopback
fixture servers. No production API/account/credential was accessed. No emulator rerun was
needed for byte-identical rules. Real backend, combined 60-phase driver, physical device,
CI/CodeQL and both independent identical-SHA reviews remain parent-owned acceptance work.

## Reproduction and byte provenance

Run `npm ci`, then the commands in `checks.json`. Set `CHROME_PATH` and
`CHROME_EXPECTED_VERSION=158.0.8127.36` to an already verified local Chrome runtime.
`node "Validation Evidence/2026-11-28-session-cancel-race/native-race.mjs"` runs the positive
probe; add `--baseline` for the expected failing immutable baseline, or run
`verify-native-negative.mjs` for the real cleanup negative. Outputs use exclusive directories;
the positive/baseline runner accepts `CANCEL_RACE_EVIDENCE_DIR` for a fresh evidence root.
The cleanup-negative wrapper uses this checkout's default evidence directory.

`source-manifest.json` hashes the 75 assets and relevant source/fixtures from the Git index,
preserving BOM and binary bytes. `artifact-manifest.json` covers only tracked artifacts,
excluding itself, the source manifest and verification to avoid self-reference. Raw originals
are binary; text uses LF and any PNG is `-text`. `seal-evidence.mjs` verifies the six-file
runtime scope, protected unchanged files, native-source hashes, all release hashes and exact
original inputs. The commit containing this record identifies the candidate; no artifact
claims to hash its own future commit ID.
