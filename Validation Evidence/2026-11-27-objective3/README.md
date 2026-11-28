# Objective 3 local handoff — not objective acceptance

Historical checkpoint **3b7956c203d908f1af44a5071a5b559f18276fc1**, before
root integration. These hashes/measurements describe that handoff, not the
latest integrated head. See the separate root integration ledger for renewed
dependency and harness checks.

November 27, 2026. Worktree head is `b466f8b37158f553319af66dbf9a8e39d0ad0c5d`; application foundation is
`660aaeb534a051c89d809f4903780e4cd197bc74`. Source is uncommitted, unpushed and unreleased. App revision
remains local `v2.8.5`; only `release.json` asset hashes were regenerated. No manifest/app-version bump or
backend/account operation was performed. [Source hashes](source-hashes.json) identify this local diff;
the parent must commit/freeze a final SHA before requesting acceptance.

The [implementation/READ-01–07 matrix](../../docs/daily-hub-snapshot-integration.md) describes behavior and
limitations. [Machine-readable gate results](gate-results.json) and [artifact checksums](artifacts.sha256)
accompany the logs below. These local green gates do not close the failing dependency probe.

Root integration normalized trailing console-table padding and the extra final
blank line in `coverage-gate.txt` / `lint-ratchet.txt` before the checkpoint.
Raw originals remain at `C:/tmp/gym-roadmap-03-handoff-raw-evidence/`; artifact
checksums below identify the normalized committed representations. No test
outcome or application/source byte changed through that normalization.

## Executed checks

Windows 10.0.26200, Node 24.12.0; browser Chrome for Testing 158.0.8127.36. Firebase traffic is synthetic SDK
traffic only. No live Firestore/rules acceptance or physical-device result is claimed.

| Command | Exit / observed result | Artifact |
| --- | --- | --- |
| `npm ci` | 0, fresh dependency install early in the task; lockfile/dependency versions unchanged | Installer output not retained |
| `npm run lint:ratchet` | 0, zero warnings/errors | [log](lint-ratchet.txt) |
| `npm run test:no-skips` | 0 | [log](no-skips.txt) |
| `npm run test:app` | 0, 6 suites / 6 journeys | [log](app-gate.txt) |
| `npm run test:app:offline` | 0, 2 suites / 2 journeys | [log](app-offline-gate.txt) |
| `npm run test:coverage:gate` | 0, 71 suites / 1,056 tests, statements 80.62% (required 70%), lines 83.03%, functions 86.96%, branches 70.86% | [log](coverage-gate.txt), [summary](coverage-summary.json), [JUnit](junit.xml) |
| Focused helper + integrated app snapshots | 0, 55 tests (43 helper + 12 app), included in the global run | [JUnit](junit.xml) |
| UTC / Europe-Paris / America-Los-Angeles clock matrix | 0, eight snapshot windows in each zone plus shared metrics/DST checks, included in global run | [JUnit](junit.xml) |
| `node scripts/measure-daily-hub.mjs --baseline 660aaeb534a051c89d809f4903780e4cd197bc74 --output …` | 0, 5 fixtures, immutable Git-archive source | [raw record](baseline-660aaeb.json), [log](baseline-measurement.txt) |
| `node scripts/measure-daily-hub.mjs --candidate --output …` | 0, same 5 fixtures/harness/SDK/clock | [raw record](candidate.json), [log](candidate-measurement.txt) |
| `node scripts/compare-daily-hub-measurements.mjs --baseline … --candidate … --output …` | 0, identical fixture/harness assertions and fresh-zero budgets | [comparison](comparison.json) |
| `npm run release:write` | 0, v2.8.5 / 73 assets, no version bump | [release metadata](../../release.json) |
| `npm run release:check` | 0, local two-build coherence | [log](release-check.txt) |
| `npm run test:e2e:daily-hub` | 0, actual app/helper bytes, native IDB+LS, full-process offline restarts, reconnect, empty/foreign/corrupt/failure cases, 390px layout | [record](browser/evidence.json), [trace](browser/trace.json), [log](browser-gate.txt) |
| `npm run test:e2e:upgrade` with explicit `UPGRADE_SMOKE_EVIDENCE_DIR` | 0, synthetic two-release upgrade/offline/recovery in owned Chromium | [record](upgrade-chromium/evidence.json), [log](upgrade-gate.txt) |
| `node tests/fixtures/daily-hub-multiple-pending-probe.mjs` | **1, failed-known-dependency on 660** | [record](pending-barrier-probe-660.json), [log](pending-barrier-probe.txt) |

The final coverage run matches the final application JavaScript. A later width-only adjustment to the new
refresh control and its release hashes was verified again by release check, native app/browser and upgrade
smoke; it changes no JavaScript data flow. All gates must run again on the parent's integrated/frozen head.

## Observed budgets and storage behavior

The comparison sequence contains both fresh navigation and a separate genuinely expired overlap. Weekly
queries change **5→2** overall: login **2→1**, expiry **3→1**. Corrected 660 already performs **0→0** during
the named fresh navigation/language/routine phases, including empty accounts. Empty/old-only latest fallback
queries change **3→2**. Exact/over-cap delivered weekly document reads are **7,500→3,000** and
**7,505→3,002**. Protocol/UID/counter metadata is counted separately in the complete comparison, as are
preferences, Calendar, History and exercise work. Raw delivered reads are authoritative where baseline
telemetry discards stale responses. This is not a billing result.

Browser evidence is based on unchanged candidate app/helper source with synthetic Firebase imports and
fixture-only worker URL/hash adaptation. The native IndexedDB and localStorage snapshots are identical. A full
browser-process restart offline restores stale data with the same fetched timestamp and zero SDK reads;
reconnect performs one Hub cycle and observes changed sessions. Empty data survives another full process
restart offline. Another owner, corrupt/foreign entries and an injected IDB-open failure cannot produce a
verified saved timestamp. Screenshots are local fixture renderings, including the app's transient notices.

## Failing dependency and unexecuted acceptance

The additional real-module probe reproduces the known 660 foundation defect: after S1 has an unknown RPC
acknowledgement and independent S2 succeeds, the one-record barrier loses S1. Observed `durable`, `persisted`
and `canFinalize` are all **true**, while the correct result is **false** for all three until S1 has receipt or
tombstone proof. The helper's single-pending regression passes its conservative guard; it cannot restore a
barrier that the underlying foundation has already discarded.

The parent owns the prerequisite at `62b71bdf8831b1d5140c2f6103aceca370ad4d7e`. It also fixes the independently
reported global whole-array outbox overwrite across tabs. Neither correction is integrated in this worktree.
Do not classify the 1,056 passing tests as cross-tab/unknown-RPC closure. After integration, run the same
multiple-pending probe and require exit 0, then renew all affected budgets and gates.

Still **not run here**: parent rebase/integration; final-SHA CI/CodeQL; the two independent GPT-6.1-Sol xhigh
judgments of the same final commit; deployed backend protocol/rules acceptance and the parent's real two-client
verification; physical iOS Safari/Home Screen checks. Backend prerequisite merge/emulator results are not
deployment evidence. No objective is marked complete by this handoff.
