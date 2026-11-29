# Saved-workout editing contract

Status November 29: current implementation is integrated on accepted v2.8.8, but **not accepted or published**. [Current composition and remaining acceptance](saved-workout-current-integration.md). Final same-SHA reviews, required gates and actual paired editor acceptance remain mandatory.

Historical starting point: the original local work began at `ff4ba4d1a2abb31e8a1edab5cf9b3608c3f37bbb` above old objective-2 candidate `62b71bdf8831b1d5140c2f6103aceca370ad4d7e`; those dependencies and pending-rebase descriptions are superseded by the current integration record. The normative allowed-path and protocol contract below remains applicable.

## Allowed corrections and preserved data

The history list/detail opens a separate editor over a **raw Firestore REST
Document**, never over a lossy chart/history projection. The editor keeps the
original document while typing and submits only fields whose values were
changed. The raw patch helper revalidates every restored intent.

| Intent field | Raw destination | Validation |
| --- | --- | --- |
| `label` | `nombreEntrenamiento` | Nonblank string, at most 200 UTF-16 units; intentional whitespace retained |
| `notes` | `notas` | String up to 10,000 units |
| `exerciseNotes` | `ejercicios[i].notasEjercicio` | String up to 10,000 units |
| `weight` | `ejercicios[i].sets[j].peso` | Shared comma/dot parser, at most 2 decimal input places, capture rounding to 1; 0..500 kg, or -500..500 for explicitly saved bodyweight type |
| `reps` | `ejercicios[i].sets[j].reps` | Whole 0..1000, with no fractional truncation |
| `recordedDurationSeconds` | `ejercicios[i].duracionRegistradaSegundos` | Optional measured seconds, whole 0..604800 |

`objetivoDuracion` is a routine goal. Existing `duration`/`duracion` can be goals,
strings or distances with ambiguous units; they are preserved and never treated
as measured-duration aliases. Rest time, date, owner, session identity, routine
identity, exercise count/order, execution/load modes, frozen weekly outcomes and
unknown fields cannot be selected by a client patch. Up to 500 changed fields
are permitted in one user save; that save remains **one atomic commit**.

Only present `weight`/`repeticiones` aliases are synchronized when the associated
canonical value is edited. A changed bodyweight load recalculates `pesoTotal`
and synchronizes existing known `totalWeight`/`total_load` aliases. If the saved
bodyweight cannot establish a total, all three known derived fields are removed
so a fallback cannot revive an obsolete value. Unknown fields keep their names
and typed values; absent aliases are not introduced. Load classification uses
the same resolver as capture/display, including `tipoCarga`, `loadType`,
`load_type`, `tipo_carga`, nullish fallback and case/whitespace handling. Other
malformed untouched values remain available in the raw draft inspection.

`createEditPayload`, `decodeEditPayload`, `encodeEditDocument`, `decodeEditDocument`
and `projectEdit` in `saved-workout-wire.js` use objective 5's typed codec for the
baseline, durable journal and replacement REST fields. Int64 values remain
exact decimal strings, negative zero is encoded as `doubleValue: "-0"`, special
REST doubles stay strings, and timestamps, bytes, references, aliases and unknown
maps survive. Numeric display projections are never written back as a source
Document. Document resource names use literal IDs; `%2F` is not URL-decoded into
a different identity. Tokens live only in request headers.

## Atomic REST protocol

Firebase's [read-write TransactionOptions](https://docs.cloud.google.com/firestore/docs/reference/rest/v1/TransactionOptions)
exclude third-party-auth requests. This implementation uses the supported REST
[atomic commit](https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/commit)
and [preconditions](https://firebase.google.com/docs/firestore/reference/rest/v1/Precondition),
with no `beginTransaction` assumption.

A captured UID/auth generation guards token acquisition, reads, replies and UI
application, including A -> B -> A. Every request has a 20-second deadline and
can accept cancellation. Before a write the client requires an authenticated,
server-read `runtime_config/saved_edit_protocol` marker with
`{version: 1, epoch: "gym-saved-edit-v1"}` and matching global/owned sync protocol
version/epoch. Absence fails closed; it never falls back to a legacy write.

Each save has a cryptographically random immutable operation ID. The repository
checks `users/UID/session_edits/operationId` before testing an old baseline. An
existing receipt must have the same owner path, session, operation and SHA-256
intent hash. A matching applied receipt acknowledges replay without applying the
patch again. A mismatched payload cannot reuse the ID.

The normal commit contains exactly four writes:

1. The existing session's allowed top-level fields with its read `updateTime`
   precondition. Arrays are replaced as preserved raw Values.
2. The existing two-field `app_data/session_revision` counter, incremented once,
   guarded by its own `updateTime`. Its schema stays compatible with objective 2.
3. `session_edit_heads/sessionId` with session ID, last operation ID and revision,
   guarded by the old head's `updateTime`, or `exists:false` for the first edit.
4. A strict immutable `session_edits/operationId` receipt with `exists:false`.

The receipt contains session/operation identity, kind `edit`, status,
`intentHash`, `afterHash`, revision, baseline time, predecessor ID and changed
position proof. SHA-256 canonicalizes map-key order over the encoded Values, not
over a JSON round trip that could erase negative zero. A malformed success reply
is not acknowledged: the same ID remains available for receipt recovery.

A counter-only race retries the identical intent at most four times. A 403 is
retried only after authoritative evidence of a concurrent counter/session change
or a matching receipt and a renewed protocol check. A permanent denial is not
retried blindly. An edited baseline becomes a conflict; a missing document is
never recreated.

## Server enforcement boundary

`firestore.rules` enforces owner-only access, protected collection boundaries,
immutable edit receipts, the head/counter/receipt atomic relationship and the
unchanged document identity/date/routine/other top-level capture context. It
allows session updates only through the three top-level correction fields and
keeps the exercise-array length unchanged. Fenced owners cannot use a legacy
counter-only edit or a nested permissive path to bypass the ledger. Session
creation/deletion retain their existing objective 2 receipts.

The strict client patcher owns detailed nested fidelity and input semantics:
untouched goals, modes, rest times, legacy aliases and unknown exercise/set data
are deep-compared by tests and the actual outgoing request. Rules do **not**
duplicate an unbounded nested UI validator against an owner deliberately editing
their own data with another client. A first deeply duplicated rules prototype
hit the engine's 1,000-expression budget. The selected boundary keeps full user
save atomicity; a real engine test edits 400 sets in a 20-by-20 session in one
commit. No user save is split to work around that budget.

The deployment marker is administrator-owned and read-only to clients. Merely
merging these files does not deploy rules or publish that marker. The parent must
review and verify the actual rules before publishing the marker; this worktree
has made **no live backend write or deployment**.

## Durable offline edits, conflicts and recovery

`session.edit` is an account operation that cannot register as global or execute
without its descriptor's UID. The queue persists the encoded owner/session/raw
baseline/changes/opID before a durable-success state is shown. Storage failure
keeps the form draft and cannot acknowledge cloud success. Closing is prevented
only while that sole form draft is awaiting its save result; read loading can be
cancelled. Authentication changes always clear the visible form and results.

Successive offline saves are distinct immutable intents. The second baseline is
the first projected result and includes `predecessorOperationId`. Replay follows
that explicit edge, regardless of queue timestamp/random-ID order. It verifies
the acknowledged predecessor, head and current raw after-hash before rebasing
only the effective metadata time. It never changes a possibly transmitted
payload under its old ID. Cycles fail closed. Parent objective 2's general causal
outbox fix still needs its final rebase; the editor adds its own explicit chain.

A same-UID overlay is restored from durable descriptors after a cold reload and
is marked pending/conflicted. It replaces a matching existing displayed ID and
does not add a session to counts, monthly membership or charts. A separate
pending-drafts panel keeps an edit reachable even if the remote session was
deleted and is no longer in persisted history. Concurrent branches remain
inspectable separately. Selecting a branch changes both the visible fields and
the source used by Copy. Switching with unsaved typing requires an explicit
keep/discard choice; saving creates a new immutable edit against the selected
branch. Copy is regenerated on every activation: a pristine branch yields its
encoded raw Document; unsaved fields yield `{document, changes,
sourceOperationId}` so typing is distinguishable from the saved projection.
The copied JSON is an inspection draft, not a server acknowledgement or a
portable-backup snapshot. Authentication changes clear the form and copy source.

A conflict/deletion is fenced with an immutable rejection receipt under the old
opID. It changes neither session nor counter. This also stops a delayed old
attempt from arriving after a user resolution. Review reads current data and
shows the selected draft's intended fields beside the server values. Saving
uses a **fresh operation ID and fresh baseline**, preserving unrelated remote
fields. Only the selected branch/ancestors are superseded; other drafts stay
stored for separate review. Explicit discard fences the selected pending work
before acknowledging its removal. A deletion supports inspection/copy, never
recreation. Offline discard cannot assume that a possibly sent request is safe.

`withSessionMutation`/recovery settle edit barriers only for the exact immutable
`{sessionId, kind: "edit", operationId}`. Another successful edit to the same
session cannot settle an unknown older RPC. Unique per-attempt tickets and both
expected durable replicas keep the objective 2 conservative failure behavior.
Recovery requires a strict server receipt and rejects cached/pending snapshots.

## Display and cache integration

The raw REST Document remains the only patch, persistence and copy source.
Visual overlays use the existing database-to-session normalizer so legacy
`name`/`type` and load/set aliases retain canonical exercise identity and metrics
in detail, Progress and suggestions. Additional display fields are retained;
the normalized numeric projection is never written back over typed raw fields.

Acknowledged edits invalidate history, Progress, calendar, Daily Hub, exercise
suggestions and portable-backup observations through the existing mutation
contract. Pending overlays update history/detail, Progress values/selectors,
Daily Hub labels and previous-workout suggestions without becoming authoritative
raw caches. Older optional suggestion rows lacking session IDs are not shown as
duplicate copies of an edited workout. Calendar date/type/count context is
immutable. Daily Hub outcome finalization is disabled while a local edit remains.
All existing query ceilings remain in place. Objective 3's final snapshot/read
budget integration is a parent rebase gate, not a completed measurement here.

The editor has ES/EN labels/errors, linked field errors and an announced status,
native dialog focus containment, Escape/discard, focus return after history nodes
are replaced, progress/error/pending/conflict states and a raw draft selection
for copying. Goals are shown as context; measured duration has its own unit.
A viewport emulation is not an iOS-device result.

## Executable verification and remaining acceptance

- `npm test -- --runInBand tests/unit/saved-workout-*.test.js` covers raw/wire,
  actual local cache/outbox, chained replay, persistence failure, ack loss,
  account ABA, branch retention, conflict/deletion, field errors and ES/EN focus.
- `npm test -- --runInBand tests/integration/app-saved-workout-editing.test.js`
  uses the actual app modules with an independent deterministic REST CAS fixture
  and SDK mocks. It is also in `test:app:only`.
- From `tests/firestore`, `npm ci --ignore-scripts` then `npm test` executes the
  real rules engine with a demo project only. Its strict reporter rejects empty,
  skipped, TODO, cancelled or failed runs. Tests include replay, same/different
  session contention, immutable/fenced paths, forged identity/date/routine writes
  and one 20-by-20 atomic edit. Java 21 and Node 22.23.5 (or supported later Node)
  are required. The configured loopback emulator port is 8189.
- `npm run test:e2e:saved-workout` launches a fresh owned Chromium profile/port
  against loopback app/REST fixtures and blocks external app network requests.
  `node scripts/browser-saved-workout-smoke.mjs --verify-negative` requires a real
  runner exit 1 when the fixture corrupts an unknown field. Both retain JSON,
  screenshots and trace under `BROWSER_SMOKE_EVIDENCE_DIR`, or a new timestamped
  `tmp/browser-gates/` directory. CI executes both without allow-failure.
- Shared lint/no-skips/app/offline/coverage>=70%, release integrity and two-version
  upgrade gates remain required. Source metadata stays local unpublished v2.8.5.

The emulator normalizes its initial REST `doubleValue: "-0"` seed to +0. Its
before/after edit comparison therefore preserves the **returned** baseline.
Independent typed-wire and native-browser fixtures prove a genuine -0 baseline
through durable JSON and the actual POST as `"-0"`. Parent objective 5's separate
live export evidence observed Google REST retaining -0 and canonicalizing a
nanosecond seed to its stored microsecond timestamp; that is typed-transport
context, **not live-editor acceptance**.

See [the local validation record](saved-workout-editing-validation.md). Actual
end-user Firebase edits with deployed strict rules, two real clients, offline
reopen/reconnect, raw before/after comparisons, final objective 3 read ceilings,
actual iOS/device results and two same-head independent reviews remain **open**.
Backup restore remains design only and is not implemented by this editor.
