# Daily Hub: root integration checks

This ledger supplements the historical 660-based handoff. Root verified all
25 canonical staged source hashes with BOM preserved, checkpointed it at
`3b7956c203d908f1af44a5071a5b559f18276fc1`, then rebased onto objective 2
`62b71bdf8831b1d5140c2f6103aceca370ad4d7e`. Only attributes/package-script
unions required conflict resolution. Regenerated unpublished v2.8.5 contains
74 cached assets, including both snapshot and outbox helpers.

At integration checkpoint `7822c812426b7ab18639e1d74310487c39969132`:

- Multiple-pending actual-module probe passes (`pending-probe.json`): S1
  acknowledgement unknown + unrelated S2 accepted leaves rendered data
  available but durable/persisted/finalization false. Storage is a deterministic
  localStorage adapter, not a service proof.
- Snapshot/helper/cache suites: **3 suites / 75 tests pass** (`focused.txt`).
- Native Chromium smoke after the harness cleanup correction passes
  (`browser-positive.json`), including actual app/helper code, real
  localStorage/IndexedDB, full-process offline restarts, empty/foreign/corrupt
  data, reconnect and injected unavailable IndexedDB. SDK/remote fixture
  boundaries remain synthetic; no Firebase service/device proof is claimed.
- A cleanup negative executes the real assertions successfully, closes the
  actual owned browser, then injects a cleanup error. It exits **1**, records
  final JSON **failed**, retains the trace and attempts the remaining server/
  profile cleanups (`cleanup-negative.json`). This closes an evidence risk
  found while integrating the companion outbox runner: cleanup failures must
  never leave a premature passed receipt or suppress later cleanup/trace.

The shared required Run Tests job now executes the native snapshot smoke and
the exact cleanup negative, validating child exit, completed assertions,
expected cleanup error, failed JSON and a nonempty trace. Artifacts upload
alongside the Chromium upgrade/outbox evidence even when a step fails. The
final integration must obtain actual hosted results; workflow presence is not
a claim that it has executed.

The native records print the base checkout SHA because root's harness/CI/docs
changes were uncommitted during those runs. `source-manifest.json` hashes their
exact canonical staged source separately. Historical 660 budget comparisons
are not relabeled as measurements of this new base. New objective-2 outbox
causal-order and partial-enqueue findings remain open. Final integration,
renewed measurements/gates, real-client backend acceptance and two independent
exact-head reviews remain necessary. Nothing in this ledger authorizes merge,
publication or objective closure.

Later provenance correction: the inherited runner had a hardcoded human-readable
`source` label mentioning 660 even when its checkout SHA and byte hashes
identified a newer source. The runner now describes the actual checkout and
lists current application working-tree changes. Earlier artifacts keep their
original bytes; that label must not override their explicit SHA/hash records.
