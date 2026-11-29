# Paired real saved-workout editor QA

Objective6 remains **unaccepted and unpublished**. Three real Windows/Ubuntu attempts have failed: H2 completed1/27 and2/27; H3 completed0/27 in both roles; H5 completed1/27 and2/27 at the first public-capture server check. H4 was prepared but never dispatched. [Current integration and all retained original records](saved-workout-current-integration.md) distinguish each failure, independent diagnosis and scoped cleanup. No result is upgraded to acceptance. Freeze the corrected source, renew gates and both audits, then obtain a new complete real27/27 run.

## Boundaries and prerequisites

- The project is fixed to `gymm-178fb`. The primary synthetic account is
  `6WE3vNHVpcSE6vPeku9xowLmrXm2`; A also switches to `UJEfXd7U2YZOJckimFs5JkHaZiV2`. No other UID,
  project, emulator, service account or admin credential is accepted.
- The existing global and per-UID sync markers must match `{version: 1, epoch: 'gym-sync-v1-2026-11'}`.
  The **existing global** `runtime_config/saved_edit_protocol` must be
  `{version: 1, epoch: 'gym-saved-edit-v1'}`. No new per-UID edit policy is assumed or created. The primary
  `app_data/session_revision` must contain exactly `revision` and `lastSessionId`; its current value is preserved.
- Both hosts need the same **clean full Git SHA**, a new shared UUID and the same noon-UTC base calendar.
  The actual assets served on loopback are the immutable `git show HEAD:path` bytes verified against `release.json`.
  External Firebase SDKs, authentication and Firestore stay real in live mode. No import map, SDK stub, response
  interception, request rewrite, proxy or private app mutation entry point is installed.
- Use Node 22 and the repository's pinned Chrome for Testing installer and receipt. Both owned browser
  instances use new profiles and owned CDP targets. Linux checks the verified sandbox helper. No user profile
  is opened and the sandbox stays enabled. This is two desktop hosts, not a physical phone, Safari/iOS or an
  installed-PWA acceptance result.
- The primary baseline must have at most 200 persisted sessions with valid raw `fecha` timestamps no later
  than the selected second calendar clock. Two equal complete paginated enumerations (maximum three) establish
  the observed baseline. Lists follow opaque tokens to EOF, reject cycles/duplicates/foreign IDs and have
  page/document/deadline caps. Two observations do not promise a global atomic snapshot.
- The selected **current** week must be unfrozen. Previously frozen outcomes are compared after every phase;
  the runner never edits, deletes or resets them. Choose a later eligible calendar for a subsequent run if needed.

Credentials use only `GYM_LIVE_QA_CREDENTIALS_JSON`, with the existing fixed-account shape described in
[the sync QA guide](live-sync-qa.md). Load it through the root's private mechanism, outside arguments, history,
files and logs. Tokens remain in request memory. The workflow exposes its existing secret only to the explicitly
opted-in live step. The new tooling never reads that secret during authoring or `--validate-run`.

## Commands for the root after integration and review

On Windows A, use a clean checkout of the exact candidate. These commands contain no credentials:

```powershell
npm ci
$runId = [guid]::NewGuid().ToString()
$candidateSha = (git rev-parse HEAD).Trim()
$baseCalendarIso = '2026-11-27T12:00:00.000Z'
$runtimeDirectory = Join-Path $env:TEMP ('gym-real-editor-runtime-' + $runId)
$env:BROWSER_SMOKE_INSTALL_RECEIPT = Join-Path $runtimeDirectory 'browser-install.json'
$env:BROWSER_SMOKE_CACHE_DIR = Join-Path $env:TEMP 'gym-smoke-browser-runtimes'
node scripts/install-smoke-browser.mjs chromium
$runtime = Get-Content -LiteralPath $env:BROWSER_SMOKE_INSTALL_RECEIPT -Raw | ConvertFrom-Json
$env:CHROME_PATH = $runtime.executable
node scripts/live-editor-qa.mjs --validate-run --role A --run-id $runId --expected-sha $candidateSha --base-calendar-iso $baseCalendarIso
```

Privately provide the credential environment, then start A and dispatch B with the same three public values:

```powershell
$qaOutput = Join-Path $env:TEMP ('gym-real-editor-results-' + $runId + '-A')
node scripts/live-editor-qa.mjs --live --role A --run-id $runId --expected-sha $candidateSha --base-calendar-iso $baseCalendarIso --output $qaOutput
```

From a separate terminal, the root may dispatch the already-existing workflow name on the reviewed branch:

```powershell
gh workflow run browser-gates.yml --ref codex/roadmap-06-current -f real_editor_qa=true -f qa_run_id=$runId -f base_calendar_iso=$baseCalendarIso
```

The branch name was checked locally against the source branch during authoring. The Ubuntu job runs only for
`workflow_dispatch`, `real_editor_qa == true` and that exact branch. PR/push/tag/fork runs receive no editor
credentials. The eight original browser matrix cases and original real-sync job body are preserved. Actions
remain pinned; checkout does not persist its token. Confirm B's actual `github.sha` equals A's expected SHA.
The B job always uploads its own SHA/run/role artifacts, even when guards or the live command fail.

The calendar reuses the bounded fixture protocol: the second date is exactly seven days after the base,
Europe/Paris timezone applies and only `__GYM_WEEKLY_TARGET_NOW_ISO` is overridden. Native `Date`, token
expiry and SDK clocks are unchanged. Seed dates are second-clock +1/+2/+3/+4 seconds; three public normal
captures use +11/+12/+13 seconds on that same calendar day. The runner returns to the second clock before
surface comparisons. The matching source/calendar/nonce/platform barrier finishes before fixture writes/login.

## What the 27 phases will check when executed

[The fixed phase list](../scripts/live-editor-qa-scenarios.mjs) is not a remote command interpreter. Each host
publishes only its own ready/done/error field under `users/{primaryUid}/qa_editor_runs/{runUUID}`. Initial claims
are create/CAS guarded. Phase waits are bounded, an observed peer failure aborts and one host cannot silently
join a different source/calendar/run. The scenario has a 15-minute budget, then bounded independent cleanup.
Each shared phase record is limited to 4 KiB of fixed dependency metadata and an evidence hash. Full view text,
weekly records and telemetry remain in the retained private artifacts, outside the shared control document.

| Criterion | Authored observable checks | What remains unexecuted |
| --- | --- | --- |
| EDIT-01/02 | Online label/notes/exercise-notes/load/reps/measured duration; full raw before/after equality except allowed paths; immutable ID/date/routine/createTime; legacy aliases, goals, modes and unknown nested typed values; invalid saved bodyweight removes all stale total aliases | Real server/UI observations on the final candidate |
| EDIT-03 | Two distinct same-session offline operations, explicit predecessor, marked overlay, full browser-process cold restart with the **same profile**, offline before navigation, identical IndexedDB journal/intent hashes, reconnect receipts and exact counter +2, reload/reconnect no second application | Real durable replay, including actual backend receipts; this does not force a lost-ACK network failure |
| EDIT-04 | B copies the actual base and types its draft **before A's save**; A verifies B held the current base; stale B save gets immutable conflict receipt and counter +0; explicit Review shows current/local differences; fresh operation resolves once while old receipt stays byte-identical | Actual cross-host edit conflict and user resolution |
| EDIT-04 | B opens/types before A publicly deletes another fixture; B receives deleted receipt, retained draft and native Copy; Review disables Save; no recreation; explicit fenced discard | Actual remote-deletion conflict |
| EDIT-05 | Exact persisted/history ID sets; each fixture's detail label, first-set load/reps/derived total, original date and recorded duration; Progress selector count, weight/reps/volume chart/table/stats; Hub/month/week/calendar counts; actual public previous-values suggestion and cancel | Real refresh/read counts after each server transition |
| EDIT-06 | ES on A, EN on B; Tab/Shift+Tab, comma/dot load, fractional-weight/reps/negative-duration rejection, linked error focus/status, Escape keep/discard and opener focus return; real Ctrl+C and clipboard comparison | Real paired browser language journeys |
| EDIT-07 | Existing app/editor suites and release gates remain separate; local driver regression below | Final integrated shared/CI/upgrade evidence and both exact-SHA judge approvals |

A second account switch proves the primary owned pending edit is hidden from the other account and cannot
write there; returning to primary applies the original operation once. The other account's observed sessions
remain unchanged. No export/import/restore feature or runtime editor code is changed by this QA tooling.

## Raw fixture and receipt evidence

Before either browser logs in, A creates two UUID-marked routines with `exists:false`. Four legacy session
fixtures are then created in **one atomic three-write commit per session**: session `exists:false`, exact
two-field counter update with `updateTime` precondition, canonical immutable create receipt `exists:false`.
This setup is explicitly REST fixture creation, **not** a public UI capture proof. Three additional normal
sessions are created using public Start/Save controls, distinct dates and 50.5/51.5/52.5 kg ×8.

Seeded Values include literal double `-0`, NaN/±Infinity strings, int64 max, nanosecond timestamp input, bytes,
reference, nested unknown maps, `name/type` aliases, case/space/null-fallback load variants and measured-versus-goal
context. Requested and actual stored raw documents are recorded separately. Firestore documents microsecond
timestamp storage precision, so only documented extra fractional-digit truncation is accepted during seeding.
Every edit compares against the **actual returned raw baseline**, not the requested nanosecond value.
No typed field is routed through a projected app model or JSON numeric coercion. See the official
[Value contract](https://firebase.google.com/docs/firestore/reference/rest/v1/Value).

Applied edit proof checks the exact ten-field immutable receipt, full intent hash using the application's
code-point canonical key ordering, after-fields hash, operation/predecessor/base identity, head and exact
counter increment. Conflict/deleted receipts preserve the operation and do not advance the counter. Fresh
resolution uses a new operation. Atomic setup uses REST [commit](https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/commit)
and [preconditions](https://firebase.google.com/docs/firestore/reference/rest/v1/Precondition); no third-party-auth
read/write `beginTransaction` assumption is made.

## Read budget and artifact handling

Application `firebaseUsageTracker` totals/events are read, never reset or replaced. Each phase records its
observed telemetry delta separately from Node QA verification request/document counts. An explicit browser
restart that changes telemetry epoch is labelled and cannot establish a cross-epoch saving. Missing/truncated
event history fails a comparable delta. These are application telemetry counts, **not Firestore billing**.

Known per-query session read ceilings stay at Hub/month-calendar 1501, latest/detail 1, history 11, minimum
calendar 10, Progress 301, suggestions build 200 and integrity 10. Warm public navigation is primed first;
read-only MutationObservers are installed **before** each navigation and await its actual public render, then
are removed. The original snapshot timestamp and its age at sample end are recorded; the entire sample must
remain inside the 30-second TTL. Repeated History/Hub/Routines/Hub within 25 seconds must deliver zero additional
session-read events/documents. Other labels and QA REST enumeration/verification requests remain separately visible.
An empty fresh result is valid. Final objective-3 integrated read budgets need execution after porting.

Artifact output must be a **new leaf outside the checkout with an existing trusted parent**. Do not pre-create
the output leaf. Omitting `--output` allocates a fresh private OS-temp directory. The byte-identical allocator
from reviewed `8da62faf1c3609e0be938e926d240839b1d37722` creates a private directory and reserves both
`trace.json`/`result.json` handles before network/long awaits; final writes use those retained descriptors.
It rejects aliases, existing files/roots, unsafe POSIX modes/owners, unexpected hardlinks and changed identities.
A late directory swap cannot redirect writes to foreign files. The authoring regressions exercise an actual
swap where the OS permits it and the Windows kernel's blocked-rename path where open handles prevent it.

`trace.json` holds method-name CDP metadata, fixed-enum/boolean login-failure diagnostics, owned raw fixtures/operations/copies and at most eight PNG
screenshots embedded as base64. Screenshots are clipped to the editor dialog, excluding login/account headers;
no unsafe late screenshot path write is added. Copy grants clipboard permissions only for the owned browser's
loopback origin, writes a known UUID marker **before any read**, invokes public Copy then native Ctrl+C, compares
with the owned selected textarea and clears it back to the marker. Unexpected clipboard text is never returned
or persisted. Windows CRLF line endings are normalized; JSON/typed content must otherwise match exactly.
[CDP permission scope](https://chromedevtools.github.io/devtools-protocol/tot/Browser/#method-grantPermissions)
is limited to that fresh owned profile/origin.

Both roles fence/discard only their own UUID edits before A's cleanup. A deletes only acknowledged UUID fixtures
whose raw version still matches the recorded known state, through public UI deletion; routines use unchanged
body/updateTime CAS and must have no remaining session references. Unproven/changed fixtures are retained and
the run fails. Preexisting sessions are compared with the full baseline. Policies, counters, preferences,
receipts, edit heads and ledgers are never reset or deleted. Browser/profile/server cleanup is independent;
cleanup/artifact failures prevent passed status. A peer failure can leave fixtures for explicit root inspection.

## Local authoring checks, without services

```powershell
npm test -- --runInBand tests/unit/live-editor-qa.test.js tests/unit/live-editor-qa-browser.test.js tests/unit/live-sync-qa.test.js tests/unit/saved-workout-editor.test.js tests/integration/app-saved-workout-editing.test.js
npm run lint:ratchet
npm run test:no-skips
npm run release:check
```

The protocol/HTTP-fixture tests are not Firebase evidence. DOM render tests use an explicit local render
boundary. A separate native Chromium component fixture imports the real editor component with a local read
boundary, blocks external connections and has **no SDK/account/backend**. It exercises the same QA keyboard,
field, validation and real clipboard driver, including `-0`/int64/timestamp Copy, with a fresh owned profile:

```powershell
node scripts/browser-live-editor-driver-smoke.mjs
node scripts/browser-live-editor-driver-smoke.mjs --negative-corrupt-copy
```

Use the pinned runtime/receipt environment above. The second command must exit **1**: its deliberately corrupted
local Copy fixture must fail the raw-copy oracle. Each command reserves a fresh private artifact leaf; optionally
set `GYM_EDITOR_DRIVER_OUTPUT` to another new leaf. Both print their output location after cleanup. These results
prove local driver behavior, not live editor replay, Firebase security rules or actual A/B acceptance. The latest
authoring ledger contains exact commands, counts, hashes and remaining gates; no existing historical evidence is
overwritten or upgraded into a new claim.

## Routine discovery contract and first failed actual run

Both create-only QA routines must contain createdAt as a Firestore Timestamp, because the public app orders routines by that field. The helper checks the complete typed creation reply, exact document name and timestamp instant/precision, retains original raw authority, and requires an actual enabled matching option plus applied selection and enabled Start. Unchanged body/metadata and updateTime CAS remain mandatory for cleanup. Missing-field fixtures must be excluded by the actual-engine regression query.

The first actual27 on 25dee16 failed before public captures completed; it is not accepted. Its [originals, two independent rejection reviews, scoped postfailure cleanup and regression](../Validation%20Evidence/2026-11-29-editor-live-fixture-renewal/README.md) are retained permanently. Never reuse that UUID or upgrade its status. The next attempt requires a fresh UUID, unused calendar pair, fresh account baseline and renewed exact-source gates/reviews.

## Initial authentication readiness and safe diagnosis

The HTML auth view is initially visible before the initial SDK observer has necessarily settled. EditorBrowser waits for the real Auth.authStateReady promise before delegating the existing public field/click login, avoiding the reproduced initial signed-out form-reset race. This is a helper correction; the cause of the second actual timeout remains unproven. Shared sync tooling and product assets are unchanged.

A failed login adds only fixed-stage/owner classifications, boolean project/view/error/field/button/network states and a fixed document-ready-state enum to the trace. No account IDs, field values, auth-error text, URLs/headers/console or exception payloads are retained. Diagnostic collection is best effort and never replaces the original failure. Existing timeouts and final acceptance criteria remain unchanged.

Field-presence diagnostics use fixed neutral keys loginIdentifierPresent/loginSecretPresent so the unchanged credential redactor preserves their boolean values. The regression checks the final serialized/redacted artifact, not just the raw event. [Original H4 review and failing pipeline record](../Validation%20Evidence/2026-11-29-editor-auth-redaction-renewal/README.md).

## Fresh capture compatibility and failure observation

Legacy strength routines may omit duration; the QA fixture deliberately retains that case. The actual collector must omit undefined optional goal fields rather than handing undefined to the real SDK. Existing0/blank/null goals remain unchanged and measured duration stays distinct. [Third failed run, real no-Save diagnosis, SDK probes and regression](../Validation%20Evidence/2026-11-29-editor-capture-goals-renewal/README.md).

Before teardown on failure, result.json retains a best-effort failureObservation using the existing all-operation queue metadata snapshot. Its separate form probe runs only for the two owned UUID routines and returns validation booleans and bounded counts, including own undefined goal counts; absent optional goals count zero. Form values/text are excluded. An unavailable observation never masks the primary error or triggers replay, reset or a longer deadline. The original failed H5 run lacked this snapshot, so its particular queue condition remains unproven.

## Persisted legacy read acceptance

Actual27 must check raw alias-only SDK reads before and after acknowledgement; an overlay-only projection is insufficient. Do not normalize QA server fixtures to hide the alias boundary, rewrite stored legacy names/types, recalculate untouched totals or relax the first-set oracle. The [fourth failure and correction record](../Validation%20Evidence/2026-11-29-editor-legacy-read-renewal/README.md) retains both independent diagnoses and successful normal cleanup without converting the run into a pass.

Persisted-read regressions must also include null nested entries beside valid sessions/sets, without rewriting raw authorities. Metric availability is independent: a malformed rep count cannot erase a valid saved weight, a malformed weight cannot erase valid reps, and volume requires valid values on the same set. Actual27 expectations remain unchanged. [H7 pre-live rejection and correction](../Validation%20Evidence/2026-11-29-editor-read-availability-renewal/README.md).

## Local native smoke recovery boundary

The synthetic browser-saved-workout smoke keeps REST unavailable until any auth/restore replay is idle, then verifies three exact queued IDs/descriptors and unchanged revision/writecount before availability changes. Its one recovery call therefore belongs to the available phase rather than joining an earlier failed pass. Existing empty-queue/raw/receipt/count/conflict/copy assertions and deadlines stay unchanged; no retries or private resets are added. This is local fixture orchestration, not actual27 or live account evidence. [H8 red gate, both independent probes and correction](../Validation%20Evidence/2026-11-29-editor-smoke-replay-renewal/README.md).
