# Portable history backup format and restore design

Implementation status, November 29: local provisional v2.8.8 on accepted/published v2.8.7 and P0 closure main e652bde. Not published; objective 5 remains under independent review. Settings initializes the owner/auth/REST/cache adapters. The codec, repository and service remain identical to source51302b9 from the [historical real typed/paginated transport verification](../Validation%20Evidence/2026-11-27-objective5-live/README.md). The initial f9 candidate also matched all seven backup modules at historical actual-UI source548e75c. Its successor corrects pending-read classification in the application adapter; the six other modules remain identical. These comparisons do not make the whole application identical.

The guarded current-source runner separately exercises actual SDK/auth/Firestore and ES/EN public downloads. Its scope, failures, renewed checks and required final same-SHA reviews belong in the [integration record](portable-backup-integration.md). Earlier V3/ebd13a provisional-v6 descriptions are historical.

Restoring workout history is **not implemented**. Existing routine clipboard import is separate and cannot restore this file. The schema and restore design below are the normative proposal; they do not authorize or perform restoration writes.

## Version 1 envelope

The file identifies itself with `format: "gym-workout-history-backup"`, integer `schemaVersion: 1` and
`valueEncoding: "firestore-rest-v1-decimal-doubles"`. It includes the application revision, UTC export time,
captured owner UID, source, completeness, consistency interval and per-collection counts/pages/EOF/records.
Only the captured user's `sesiones_entrenamiento`, `routines` and exact `app_data/user_preferences` document
are read. Credentials, authentication storage and the Firebase user object are never enumeration sources.

Each record has its original document `id`, raw typed `fields` and, when returned, server `createTime` and
`updateTime`. The collection path in the envelope determines the record's location; an arbitrary input path
is never accepted. Missing preferences use `exists: false` and zero records, distinct from a stored default.
An unavailable local preference observation uses `exists: null`, distinct from confirmed absence.

Values follow the [Firestore REST Value union](https://cloud.google.com/firestore/docs/reference/rest/v1/Value)
with one deliberate encoding rule: finite `doubleValue` numbers and geographic coordinates are decimal
**strings** in the file. They round-trip to the same IEEE-754 number, including `"-0"`. `integerValue` remains
an exact int64 decimal string. Timestamps retain the returned UTC fractional digits rather than passing through
JavaScript `Date`, which would discard sub-millisecond precision. Firestore can round timestamps on storage;
export preserves what the server returns and cannot recover precision already discarded by the database.
Strings, booleans, null, bytes, references, arrays and maps retain their types. Unknown document field names,
Spanish/legacy aliases and variant fields are preserved, including names resembling codec tags.
Supplied finite decimal string spellings remain unchanged in the file; a nonzero decimal that would underflow
to zero is rejected rather than silently discarded. Missing document `fields` represents an empty document,
while an explicitly malformed `fields` value is an error.
The valid REST special doubles `"NaN"`, `"Infinity"` and `"-Infinity"` remain strings under `doubleValue`,
as specified by [ProtoJSON](https://protobuf.dev/programming-guides/json/#representation-of-each-type).
The initial finite-only rejection was reproduced and corrected. Raw numeric `-0` becomes `"-0"` before
JSON serialization; native `NaN`/Infinity JS numbers are rejected rather than becoming JSON null. Base64
accepts standard/URL-safe spellings with or without padding and retains the spelling. Document IDs are the
raw `Document.name` suffix, not a URL-decoded path: `literal%2Fid` remains that exact ID, and Unicode remains
unchanged. URL encoding applies only when constructing the owner's HTTP request path.

Examples:

```json
{
  "peso": { "doubleValue": "62.512345678901" },
  "weight": { "stringValue": "62,512345678901" },
  "reps": { "integerValue": "8" },
  "fecha": { "timestampValue": "2026-11-20T10:11:12.123456Z" },
  "legacyUnknown": { "mapValue": { "fields": { "enabled": { "booleanValue": false } } } }
}
```

Number/string/null/missing distinctions are intentional. No session/routine normalizer or display rounding is
used. Unsupported types, nonfinite native JS numbers, malformed typed values and out-of-range int64s raise an error with
the field path; no apparently complete file is produced by silently deleting such data.

## Enumeration, consistency and offline meaning

The dedicated repository uses authenticated [REST server reads](https://firebase.google.com/docs/firestore/use-rest-api#authentication_and_authorization),
subject to the signed-in user's security rules. It pages each entire collection in document-name order with
[`documents.list`](https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/list).
It follows `nextPageToken` to exhaustion even when a page is short or empty; UI query limits and equal workout
dates do not affect enumeration. Preferences are read explicitly. Repeated IDs/cursors, request errors,
cancellation and an auth-generation change abort the operation. A→B→A is also a generation change.

Two complete enumerations must have identical sorted record IDs, typed field values and returned document
metadata. SHA-256 fingerprints include the preference absence/presence state. A change triggers a third pass;
if no two consecutive passes match, the returned file is labelled `complete: false` and `changed-during-export`.
Each source's `complete` flag is also false. Two matching passes mean **observed stability**, not an atomic
cross-collection database snapshot or a guarantee against writes after the last observation.
The consistency envelope records each pass's time interval, per-collection count/pages/EOF and fingerprint.
The REST API supports `readTime`/transaction selectors, but this implementation does not select a trusted
shared server read time or start a read-only transaction. It must not claim those stronger semantics without
separate compatibility/live verification.

Pending unsent mutations are excluded and counted only from matching UID descriptors after awaiting
`restorePersistedQueue()`. `excludedPendingMutations` has `scope: "current-client-queue-observation"`,
`complete: false` and its observation time. The summary warns that other windows may be missing from that
count. The integrated V3 queue reads its durable authoritative journal before this observation; the
count remains a current-client observation, not proof that every device's pending work has been observed.
No pending payload or authentication storage is exported.

The last raw enumeration is cached under an explicit per-UID backup key. Local export uses that observation
only; projected history/progress/dashboard caches cannot supply a lossless full backup. Local files always
say `source: "local-only"` and `complete: false`, retain their original data-as-of time, and warn that newer or
unobserved records can be missing. With no previous raw observation, counts are zero known records, EOF is
false and data-as-of is unknown; this does not mean the cloud collections are empty. A storage-quota failure
must not prevent downloading successfully enumerated cloud data.

The stored observation has two SHA-256 checks: the enumeration fingerprint above and a local observation
fingerprint covering owner, original observation time, records and enumeration metadata. Local export recomputes
both and validates exact collection scope, unique IDs, counts/pages/EOF, raw values/server timestamps and
preference presence/identity. Invalid or future-dated observation metadata cannot be presented as a valid local
copy. Valid persisted workout dates are retained as domain values, including future workout dates. Checksums
detect corruption; they are not signatures or proof against someone who can rewrite local storage and hashes.

Own session writes include the exact backup key in their durable preflight barriers. Routine CRUD/import and
preference transactions evict the previous raw observation before and after their RPCs. A local mutation
generation aborts active exports and clears prepared results; a durable invalidation fingerprint rejects
cross-client late writes while the backup cache write shares the owner lock. RPCs are not held under a new
backup lock, so preference transaction retries still run. Generation/UID guards also reject A→B→A. These
measures invalidate observations; they do not transform a two-pass export into a database-wide transaction.

## Historical preparation checkpoint

Before integration, checkpoint preparation covered 77 tests across codec, repository, service and UI suites.
The observations in this subsection are historical; current results and remaining gates are in the
[integration record](portable-backup-integration.md). Those UI tests used JSDOM,
actual component/button CSS, injected service/auth callbacks and a captured Blob; they do not prove a browser
download or keyboard behavior supplied natively by an actual browser. They exercise ES/EN summaries and progress,
cancel/Escape, errors/retry/focus, A→B→A, download-time generation checking, offline/local/unknown data, source/count
validation, URL cleanup and parsed typed-value payloads. Scoped `[hidden]` rules override global button display
rules. Destroying the UI hides it and removes listeners/subscriptions.

The original `4a0f141` preparation lacked objective 2's `LocalFirstCache.set(..., {requireDurable: true,
ifCurrent})` contract. The integrated candidate now uses the corrected `660aaeb` base instead. Objective 2's
auth adapter is `getAccountOwnerId()` with `captureAccountScope(uid, {mutations: false}).generation`; its
`auth-state.js` getter avoids importing the application bootstrap. Pending counts must explicitly filter queue
entries by `entry.descriptor?.payload?.userId === uid`, never copy another account's count or include queued
payloads in persisted records. Subscribe to every auth transition and unsubscribe on UI destruction. The
application adapters were wired at that checkpoint; current V3/Hub renewal evidence is linked above.

| Criterion | Original preparation evidence | Gate open at that checkpoint (see integration record for current status) |
| --- | --- | --- |
| BACKUP-01 | Explicit typed-value fixtures, int64/fractional timestamps, aliases/unknown fields and malformed-value errors | Raw live saved-value reconciliation and independent final-head review |
| BACKUP-02 | Multiple pages/equal dates, empty/short cursor pages and missing preferences; two stable enumerations, maximum three passes | Designated real account with multiple session/routine pages |
| BACKUP-03 | Mid-page failure/cancel/change cases; local checksums/counts/chronology/preferences; honest incomplete UI | Integrated complete/local screenshots and live concurrent-change evidence |
| BACKUP-04 | Owner/generation and corrupt cache tests; scoped repository and download guard | Real adapter wiring, queue filtering and inspected downloaded file |
| BACKUP-05 | ES/EN component, focus/cancel/error/progress and Blob parse tests | Actual browser keyboard/download/reopen and offline journeys |
| BACKUP-06 | Restore design and worked decisions below; no restore action | Both independent reviewers must assess the final design |
| BACKUP-07 | Focused tests and lint/no-skips | Integration on current main, shared app/offline/coverage/CodeQL, regenerated release/PWA graph and upgrade smoke |

Run the focused suites with `node --experimental-vm-modules node_modules/jest/bin/jest.js --runInBand
tests/unit/backup-codec.test.js tests/unit/backup-repository.test.js tests/unit/backup-service.test.js
tests/unit/backup-export-ui.test.js`. That original checkpoint used no browser or live account. The later
integration uses only owned ephemeral browser profiles and synthetic loopback fixtures, and regenerates local
v2.8.5 metadata without publishing or bumping a version. No criterion is closed by the historical ledger.

## Restore design — separate future implementation

The future importer must be individually implemented, tested and approved by both required judges. This
section defines its contract; it does not add a restore action or claim that files are currently importable.

1. Parse without executing content. Enforce file-size, nesting, record-count and field-size budgets before any
   writes; reject duplicate JSON keys through a parser capable of detecting them. Accept only explicitly
   implemented format/schema/encoding versions. Future migrations must be pure, versioned and previewed;
   an unknown version is an error, never an automatic guess.
2. Validate envelope ownership, each document ID, supported collection, typed value, reference and domain
   invariant. Reject path traversal, arbitrary `app_data` documents, foreign-owner paths and unsupported types
   with actionable field errors. Recompute fingerprints/counts; an exported `complete` flag is not trust evidence.
   Retain compatible unknown fields and aliases; if a backend or migration cannot store one losslessly, stop
   and identify it instead of silently dropping it. Warn about conflicting legacy aliases before proceeding.
3. Default to same-account restoration. A different owner UID is rejected. Cross-account transfer requires a
   distinct explicit transfer mode with an owner-remapping preview, validation of embedded `userId` fields and
   document references, and separate approval. Replacing only the envelope UID is insufficient.
4. Produce a dry-run preview with per-collection new/equivalent/conflicting/invalid/missing-reference counts,
   exact field diffs for collisions, partial/local-only warnings and the server observation time. No writes
   occur during dry run. Missing records in a file never imply deletion from the cloud.
5. Match original IDs. For equivalent typed field data, skip the record without a write. For divergent same-ID
   collisions, require an explicit per-record choice between keeping the server and restoring the backup.
   Default to keeping the server; never create an automatic duplicate or silently overwrite a collision.
   The exported server `createTime`/`updateTime` are audit metadata, not writable document fields. A session's
   original `fecha`, execution/load fields and raw compatibility data remain exact domain values.
6. Re-read each selected target in an atomic transaction or use a verified update-time precondition. If it
   changed since preview, stop that item as a new conflict; require a refreshed decision. Write bounded batches
   with stable import/record receipt IDs and persist progress. Retry/reload resumes acknowledged records
   idempotently. Mark failed/pending records explicitly; do not display whole-import success after partial failure.
7. Restore routines before sessions that reference them. Preserve a dangling reference if explicitly accepted
   in the preview, or require a selected mapping; never fabricate a routine silently. Restore weekly preferences
   through the reviewed atomic preference contract: preserve unrelated newer weeks and frozen outcomes, report
   collisions, advance live revision metadata and retain the original backup values in the import audit. A
   backup's old revision cannot become the concurrency authority. Recompute derived displays after successful
   writes through the common mutation invalidation contract; incomplete files cannot finalize historical outcomes.

Worked decisions:

| Input and current server | Preview and required behavior |
| --- | --- |
| Same owner, session `s1`, identical typed fields | Equivalent: skip; rerunning remains a no-op |
| Same owner, `s1` has 62.5 in backup and 65 on server | Conflict: keep server by default; restoring 62.5 needs an explicit choice and fresh precondition |
| `s1` uses a string weight alias alongside a numeric canonical field | Preserve both; show conflicting legacy meaning when applicable, without normalizer loss |
| Foreign owner, `../other-user` ID or unsupported typed value | Invalid: no writes; report exact location |
| File has sessions but no observation of routines/preferences | Partial: show missing scope, never delete or infer defaults |
| Batch 1 acknowledged, batch 2 network failure | Show partial progress; retry skips acknowledged receipt IDs and rechecks pending server revisions |
| Same-week live preference edit occurs after preview | Conflict: refresh preview; no blind overwrite of the newer acknowledged edit |
| `NaN`, `Infinity`, `-Infinity`, int64 bounds or `-0` | Validate their typed encoding before comparison; preserve exact int64s and distinguish `-0` where the wire/backend supports it. Never convert special doubles to null. A backend normalization must be shown before any write. |
| Raw ID `literal%2Fid` | It is one literal ID, not a nested path. Escape it at the HTTP boundary without decoding it into `/`. |

Proposed importer resource budgets are 64 MiB input and 50,000 records per file, plus current Firestore
document/value/depth limits. Exceeding a budget is a preflight error with no writes; a future reviewed importer
may offer explicitly split files. These are design proposals, not limits imposed on this lossless export.
