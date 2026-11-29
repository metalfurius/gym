# Editor QA authoring record — 2026-11-28

Status: **local QA tooling prepared; real editor A/B acceptance NOT RUN**. No objective is closed. No Firebase
credentials were read, no actual account/backend was changed, no Actions run was dispatched, and nothing was
pushed or published during this authoring task. The existing real-sync runner and other worktrees are untouched.

The isolated authoring branch is `codex/roadmap-live-editor-qa`, based on objective-6 candidate
`42d42dfb5e7ead470fcd08699aa3d04b55a12144`. This candidate is a dependency snapshot, not the final integrated
or published 02/03/05/06 release. The parent must port the tooling, freeze the final clean SHA and run both real
hosts and both independent exact-SHA reviews. The final authoring commit is reported by Git/handoff, keeping
this evidence independent of its own commit hash.

## Scope

- Added a fixed 27-phase real editor runner, typed REST/oracle adapter, native-input CDP adapter and scenario
  definitions. Coordination is per UUID/SHA/calendar/role; full UI/raw/copy evidence stays in private artifacts.
- Added the `real_editor_qa` manual input and exact objective-6 branch-only Ubuntu B job to Browser Gates.
  The eight existing matrix cases and original real-sync job bodies have canonical hash regressions; their
  bodies were not changed. The old secret-count assertion now accounts for two separately guarded live steps.
- Reused the reviewed 8da private artifact allocator byte-for-byte, including retained exclusive file handles.
  Added new editor-runner failure/late-swap regressions with no service requests.
- Added a **local component** native Chromium probe, with no Firebase SDK/account/backend and external
  connections blocked. It imports the actual editor component with a local service read boundary, tests the
  same CDP keyboard/clipboard driver and rejects a deliberately corrupted Copy fixture with exit 1.
- No application, worker, cached asset, dependency, release version, backend rule or secret changed. The
  unchanged graph has 93 cached assets at v2.8.6; the two-build test also checks a temporary v2.8.7 build without
  changing source version metadata.

See [the operator guide](live-editor-qa.md) for exact setup/commands, protocol markers, fixture-only REST setup,
UI write boundaries, read ceilings, conditional cleanup and EDIT-01–07 coverage mapping.

## Executed local checks

The machine is Windows, Node v22.23.5. Local native probes used the already verified, pinned Chrome for Testing
158.0.8127.36 executable through its existing receipt, with **new profiles owned by each probe**. No installed
user browser/profile was opened. All commands run in this isolated checkout.

Observed gates: full coverage **95 suites / 1423 tests passed**, statements **84.28%** against 70%; focused
editor/QA/application checks **5 suites / 86 tests passed**; lint ratchet **0 warnings**, no-skips and two-build
release check passed. Native component positive exited 0; deliberately corrupted Copy negative exited 1.

The accompanying [authoring evidence directory](../Validation%20Evidence/2026-11-28-live-editor-qa-authoring/)
records exact counts, exits, source hashes, log hashes and synthetic native result/trace hashes. Local Node/DOM/
HTTP-fixture tests do not count as live Firebase evidence. The protocol tests compare the QA hash against the
actual app `editHash`, validate complete pagination, use the real app raw patch for independent oracle tests,
and reject stale aliases, changed identity/date/unknown fields, wrong receipts, false warm budgets and unsafe
artifact writes. DOM render tests wait for actual mutations rather than accepting old visible values.

Native checks cover ES/EN, Tab/Shift+Tab, validation focus and linked errors, Escape keep/discard/focus return,
and actual public Copy followed by Ctrl+C plus `navigator.clipboard`. A known UUID marker is written before any
read. Only text equal to the owned textarea is accepted; unexpected clipboard content is never persisted. An
initial authoring probe exposed Windows clipboard CRLF conversion; the final comparison normalizes those line
endings only and still checks the full JSON. `-0`, int64 and timestamp strings survive the real copy operation.
The deliberately corrupted local Copy case exits 1, and both native terminal results report no cleanup error.

The fresh artifact regression attempts a real late directory/junction swap after the reserved files exist.
Windows may reject the rename because the handles are still open; that is verified as a prevented attack,
with both unrelated files unchanged and failed evidence still readable at the retained location. The POSIX
actual-swap branch of this **new editor runner** remains for Linux CI; the separately reviewed 8da allocator's
historical POSIX results are not relabelled as a new editor run.

## Remaining gates

1. Port onto the final integrated 02/03/05/06 application and refreshed release graph; recheck selectors,
   operation contracts, mutation invalidation and objective-3 telemetry labels/ceilings there.
2. Run the new unit/file-swap paths in actual Linux CI, plus all existing required contexts on the frozen head.
   A Windows local fixture does not establish Ubuntu's real native clipboard or backend behavior.
3. Run the coordinated **real** Windows A + Ubuntu B scenario, same clean SHA/new UUID/calendar, with the root's
   private fixed-account credential mechanism. Compare both results and conditional cleanup; keep all actual
   typed server-before/after, receipt/head/counter, original ID/date, cold storage, conflict/copy and surface/read
   observations. Do not infer a pass from authored phases.
4. Verify the actual backend deployment/protocol prerequisites independently. The parent's external readback
   record is a backend prerequisite, not an editor UI acceptance result from this task.
5. Complete EDIT-01–07 and both independent GPT-6.1-Sol xhigh reviews on the **same final SHA**. Installed PWA,
   physical iOS/Safari and other roadmap device gates remain open; this authoring task proves none of them.
