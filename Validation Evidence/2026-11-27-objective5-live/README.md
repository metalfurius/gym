# Backup: actual Firebase transport and root integration

Status: **scoped real-service verification, not final objective acceptance**.
Source checkpoint `51302b951f9c16fee0e2faaaf4bee936d5891cd0` combines Daily Hub
with the backup UI on the `62b71bd` foundation. That foundation still has
independently reported causal-order/partial-enqueue issues under correction.
No new app release, Firebase rule or server attestation was published.

## Actual service, real export modules

Root authenticated the task's existing synthetic accounts using their local
Windows-protected credential files. Passwords and tokens remained in process
memory; no credential values appear in these files. The actual
`backup-repository.js`, `backup-service.js` and `backup-codec.js` made normal
authenticated GET requests to the real `gymm-178fb` Firestore REST service.
No SDK/HTTP mock, request rerouting, imported cache projection or fabricated
server cursor was used in these transport proofs.

The Node transport harness deliberately supplied no durable local store:
`localCopySaved:false` is correct and is asserted. This proof is not a native
UI, account-switch, durable-local-copy, two-device or physical-iOS result.
The separate native Chromium app fixture exercises UI/download/storage with
a synthetic HTTP backend; those two scopes are not conflated.

| Observation | Sessions | Routines | Preferences | Enumeration |
| --- | ---: | ---: | ---: | --- |
| Existing empty synthetic primary | 0 | 0 | missing | Two complete agreeing passes |
| Existing original synthetic account, before test | 0 | 1 | present | Two complete agreeing passes |
| Same original account with controlled temporary fixtures | 2 | 3 | present | **2 session pages + 3 routine pages + preferences per pass**, pageSize 1, real nextPageToken, two agreeing passes |
| Controlled server change after each session enumeration | 2 | 3 | present | Three different observations; `complete:false`, `stable:false`, `changed-during-export` |
| Original account after verified cleanup | 0 | 1 | present | Two complete agreeing passes; every original raw record/ID/server timestamp equals the before file |

The initially observed PowerShell `@($missing.documents).Count` value of 1 was
a null-array counting artifact, not a saved document. The Node enumeration
above establishes the actual empty-primary count of zero; no acceptance relies
on that earlier count.

Each generated cloud JSON was written and independently reopened. Every
record's decoded fields, exact ID, createTime and updateTime were deep-compared
with its actual REST response. Captured product-source hashes in the transport
receipts identify the tested Git blobs. Stability is two observed enumerations,
**not** an atomic cross-collection snapshot. Pending count zero describes this
isolated transport client only; the file explicitly says that queue observation
is incomplete and includes no pending payloads.

## Controlled writes and cleanup

To obtain real pagination and typed values, root created exactly four new
UUID-named documents in the previously task-created synthetic account: two
sessions and two routines. The single atomic seed commit required
`currentDocument.exists:false` for every ID; no existing document was replaced.
Each fixture carried an exact unique run marker. Values included int64 maximum,
NaN/positive and negative infinity, numeric negative zero, bytes, a reference,
unknown nested fields, execution/load variants and literal `%2F`/Unicode IDs.
The real exported file retains `doubleValue:"-0"`, special-double strings and
the exact int64 decimal string. Firestore normalized the seeded 9-digit field
timestamp to microseconds; the exporter preserved that actual server value.

For the concurrent-change case, a separate controlled writer updated one exact
temporary fixture after each session enumeration, using its run marker and
current updateTime. The exporter received no local generation notification.
It detected all three changing observations and correctly returned an
incomplete cloud file after its three-pass bound. The export repository itself
still made GET requests only. This is a real server-change observation, not a
physical two-device run.

Cleanup read only those four exact names, required their exact run marker, and
deleted each using the just-observed updateTime precondition. Every deletion
was followed by a real 404 verification. The latest lifecycle receipt reports
**four creates + three controlled updates + four deletes**, all four fixtures
verified absent. It marks success only after
cleanup. Independent before/during/after saved-file reconciliation proves the
exact added IDs/counts and preserves every original routine/preference field
and server timestamp. No real user account/data was used, and no request
targeted an account-policy/counter or an existing routine/preference document.

The exporter itself performed zero service writes. The fixtures were seeded
directly for backup verification; this does not prove the new synchronization
writer, backend fence, mutation receipts or editor protocol. Administrative
Firebase access remains denied, and the reviewed server rules remain undeployed.

## Included evidence and remaining work

- `empty-primary.json` / `empty-primary-receipt.json`: real empty account export.
- `original-before.json`, `paginated.json`, `original-after.json`: real reopened
  JSONs. Authentication material was explicitly checked absent.
- `paginated-receipt.json`: captured source hashes, safe request metadata,
  page/EOF counts and actual raw-field reconciliation.
- `fixture-lifecycle.json`: create-only IDs, exact run markers, cleanup checks
  and final lifecycle status.
- `concurrent.json` / `concurrent-receipt.json`: real changing server data
  correctly yields an incomplete file after three observations.
- `independent-reconciliation.json`: exact count/ID set differences, unchanged
  original data and file hashes.
- `native-combined-browser.json`: actual current app/keyboard/Blob/download
  fixture at checkpoint 51302b9, with **mock** backend. Full native artifacts
  remain at `C:/tmp/gym-roadmap-05-root-combined-browser/`.

The local transport harnesses are retained at
`C:/tmp/gym-backup-live-proof.mjs` and
`C:/tmp/gym-backup-live-pagination.mjs`; current harness hashes are captured
separately from the product Git blobs. The recorded latest sequence was renewed
after adding the concurrent-case/account/output flags. The earlier exploratory
attempts are not counted as acceptance. The tested product modules were
unchanged throughout.

Final integration still requires corrected objective-2 ordering/enqueue
semantics, renewed final-source gates and app/live journey, real concurrent
observation/owner-switch acceptance where specified, hosted CI/CodeQL and two
independent GPT-6.1-Sol xhigh approvals on the identical final SHA. No restore
action or publication is included in this checkpoint.
