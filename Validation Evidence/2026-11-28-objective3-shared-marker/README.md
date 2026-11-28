# Shared-generation and measurement corrections after independent rejection

Both independent GPT-6.1-Sol xhigh judges rejected **ec0db603273014cb09ac748ab9833c88b4c7e97c**.
Their original sealed reports and A's native addendum remain in rejected-ec0/. No approval of ec0 is reused.

A independently reproduced concurrent initial loads creating distinct generation tokens. Reverse response
completion could leave snapshot A with marker B while both loads advertised durable/finalizable; a cold
reader then returned invalid/generation with no sessions. A also confirmed this with real Chromium
158.0.8127.36, IndexedDB, localStorage and Web Locks in separate realms. Its own first native harness
failed before correction of server headers; that failure and denied-cleanup profile remain retained.

B independently reproduced a failed invalidate marker write being read back from RAM as durable, followed
by an offline cold miss. B and CodeQL also found unsafe result-file identity handling in both normal and
error paths of the measurement runner. The automatic CodeQL gate had two new high alerts53/54; they are
not dismissed. Root ec0 checks passed **94 suites / 1,417 tests / 83.29%**, but its native Hub gate FAILED
on browser cleanup despite all11 functional scenarios completing. It remains a global failed attempt.

## Corrections

- Initial marker read/adopt/create is serialized by the same UID Web Lock used by mutations and snapshot
  commits. Concurrent first loads adopt one persisted token. Marker authority and commit rechecks use
  persisted entries rather than a tab's cached RAM copy; verified invalidation barriers still apply.
- Explicit eviction and its replacement marker are one locked transition. A new invalidation marker is
  retained as non-durable before attempting storage and becomes durable only after confirmed storage.
  Recovery repairs a failed newer invalidation instead of accepting an older durable generation.
- The measurement child writes only its own new temporary result. The requested destination is exclusively
  created once; its descriptor remains open through measurement and cleanup. Publication uses that same
  descriptor, fsync and a file-identity/link-count check. Existing files are never read or replaced, and
  setup/cleanup errors publish failed-runner through the owned descriptor. Use a new --output path each run.
- Native owned-browser cleanup allows a taskkill disappearance race to settle only when the close event
  proves the launcher and inherited pipes are closed. It retains strict failure for an unclosed tree;
  no timeout threshold, cleanup-negative injection or profile ownership rule was relaxed.

LocalFirstCache itself, the durable outbox, session manager, weekly intent/conflict and routine-selection
runtime sources remain unchanged. The browser lifecycle helper changes only the proven-close error path.
Release metadata is regenerated for still-unpublished **v2.8.7 / 76 assets**.

## Reproductions and renewed checks

Two permanent shared-marker regression tests fail on the original ec0 helper and pass after correction.
The first test-authoring attempt stopped at a CRLF edit anchor before creating its suite, so its subsequent
NoTestsFound log is a harness failure only, not a product baseline. shared-marker-baseline2 is the actual
2FAIL regression baseline; the runner was already WIP but was not executed by those unit tests.

The focused corrected set passed **66 tests / five suites**, including real child-process lifecycle,
NoCommit recovery, app snapshot integration and storage/mutation safety. Two output-publication tests
also pass (existing destination unchanged, setup failure reported truthfully); combined marker/output
four tests pass. Lint ratchet passes with unchanged configuration.

Both five-fixture measurements were rerun with the corrected runner and the exact same controlled clock,
SDK and navigation sequence. Baseline modules were archived from published main **affa033a845b38fffd2c153e2203dc0c06124bea**.
All five retain **5-to-2 weekly query cycles**; fresh candidate navigation adds **zero session queries/reads**.
Raw document counts, metadata/preferences/calendar costs and telemetry reconciliation remain in JSON.
These are controlled measurements, not a billing or real-backend claim.

The source manifest uses canonical Git buffer bytes and identifies the new app/helper/runner/tests.
Original-byte hashes refer to retained raw originals; Git-byte hashes describe canonical committed
copies. Historical scripts are exact bytes under .mjs.txt and are provenance, not project executables.
Final frozen-head13gates, hosted checks/CodeQL and both new same-head independent reviews remain required.
P0 installed-client update and actual iOS criteria remain open; the real installed-v6 profile remains closed
with its original new draft retained for the future v7 rollout.
