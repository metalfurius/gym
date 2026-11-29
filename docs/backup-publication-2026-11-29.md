# Portable backup acceptance and v2.8.8 publication

November 29, 2026 UTC. **Objective 5 is accepted and published.** Restoration is **design only**.

## Source and independent acceptance

- Baseline: `e652bdeb5d99ce4919d3af2ae1cb2f22d6eb4962`.
- Reviewed final source: [8da0f44](https://github.com/metalfurius/gym/commit/8da0f44cf34e04a0f232762aa0d0356a93f063ee).
- Normal protected [PR #113](https://github.com/metalfurius/gym/pull/113) squash merge: `88894e6db108ce263198c8b3e75e32ca840709da`, November 29 at 00:21:10Z.
- Reviewed and merged tree: `d2b1f3c79153189ef9c819d79ffb7b18838a6b3c`; exact tree and byte diff verified.
- Two distinct independent **GPT-6.1-Sol / xhigh** judges approved that identical final source before merge, with no blocking findings. Judge A verdict SHA-256 `df971cbdda3898bc05accb2af45109d20a685f19c3bc83dad80ea684feb40e59`; judge B `97faa964f5ab98b6aebbc4a685fc93a5ce6103d3c97a98110bf4abedf3f44c03`.

[Immutable originals, manifest and verification](../Validation%20Evidence/2026-11-29-backup-published-v8/README.md) preserve both full verdicts, the source packet, 135 packet artifacts, merge proof and actual production result. The pre-verdict packet's `formalApproval: false` records its creation time; subsequent formal judge verdicts and the two-approval certificate provide final acceptance.

## Criteria

| Criterion | Accepted evidence and scope |
| --- | --- |
| BACKUP-01 | Reversible typed Firestore representation preserves IDs, raw fields, aliases, numbers and timestamp nanoseconds; independent fixtures and actual raw-value reconciliation. |
| BACKUP-02 | Full enumeration to true EOF, equal-date and multi-page tests, empty/missing preferences. Both judges accepted composed evidence: historical actual populated paginated transport with the same byte-identical codec/repository/service, plus current whole-app actual UI/auth/Firestore. Current live account had zero sessions/routines and one preference; second account had zero sessions/routines and absent preferences. This is not a fresh populated current-head live run. |
| BACKUP-03 | Bounded repeated full enumerations expose observed stability, without claiming an atomic snapshot; cancel/failure/concurrent-change tests and explicit local-only/incomplete files. Known routines.fetch read retries are excluded from pending writes; own writes remain counted. |
| BACKUP-04 | Captured UID/generation fencing, actual two-account files and unchanged raw domain readbacks; excludes credentials/foreign data and queue payloads. Pending mutation count is explicitly current-client scope. |
| BACKUP-05 | Four current-source actual-service downloads: ES and EN cloud, local-only/incomplete, second-account cloud. Keyboard, offline cloud-disabled, Escape cancellation and logout invalidation; eight visible cropped images, four summaries with all collection/as-of rows visible. |
| BACKUP-06 | **Design only:** validation, migrations, dry-run/preview, equivalent/divergent/malformed/foreign-owner examples, duplicates/conflicts, partial failure, reference and frozen-outcome handling. No history-restoration implementation. |
| BACKUP-07 | All current shared/native/release gates and read comparisons below, plus independent judge reruns. |

## Frozen-source verification

All 15 root gate groups completed with terminal exit 0: npm ci; zero-warning lint ratchet; no-skips; backup positive/negative controls; app and offline journeys; full coverage; Hub positive/negative; outbox positive/negative; normal and 1,500-ms delayed upgrades; release integrity and two-build check. Full coverage: **1,515 tests / 103 suites / 84.35% statements**. All **16 required hosted checks succeeded on exact 8da0f44**. CodeQL analysis `2269881311` inspected an exact-tree merge of base and source; new fixture-parser alert 55 is fixed, not dismissed. Existing baseline alerts remain disclosed.

Five fixtures / 40 phases compared accepted v7 baseline e652bde against 8da0f44: all telemetry labels/request/document counters identical, weekly cycles 2 → 2 and fresh session reads 0 → 0. This is controlled read-budget evidence, not real billing.

The current actual-service helper used real Firebase SDK/auth/Firestore on its owned loopback app server with the exact frozen source and 84 release assets; it did not substitute HTTP/SDK mocks. It proves the scoped app/service journey, **not production-origin UI or physical-device behavior**. Chrome for Testing 158.0.8127.36; Windows. Each owned browser/profile/server was closed; domain before/after readbacks match.

## Actual production delivery

- [Pages run 46205968740](https://github.com/metalfurius/gym/actions/runs/46205968740): deployment `8137744008`, successful status `23403238467`, 00:22:13Z, target/control `88894e6db108ce263198c8b3e75e32ca840709da`.
- [Real cache workflow 46206019748](https://github.com/metalfurius/gym/actions/runs/46206019748): active account token, expected Gym rule/order verified, **87 URLs / four purge batches**, two **87-response** HTTPS canonical sweeps **5,833 ms** apart. No query cache-buster; all responses 200 with v2.8.8 verdict; all 170 non-HTML response hashes independently match Git bytes. HTML is validated by revision because the CDN transforms it. Eight deployment checkpoints name the same successful target/deployment/status.
- Live release metadata is deeply equal to the reviewed `release.json`: **v2.8.8 / 84 cached assets**. No separate installed-v7 → v8 update journey is claimed. Objective 1's accepted retained-v6 → v7 proof remains unchanged.
- [Immutable artifact 15287945603](https://github.com/metalfurius/gym/actions/runs/46206019748/artifacts/15287945603): ZIP 18,060 bytes, SHA-256 `70af35a26a327046d41353b16a7e558abc4ee381d0da40bd6865e40c9014a367`, verified **before extraction**. Raw JSON SHA-256 `ce43c36707df4e58436d399e8336af38594e739b2874688f3772cb513c53b1d0`. Transport: `cloudflare-challenge-browser`.
- All nine main workflows completed successfully: Pages, Create Release, cache verification, Tests, CodeQL, Firestore Rules, Browser Gates, Lint and Format Check.

## Retained failures and next work

The initial f9 candidate was rejected by both judges; its 21 failed four-prefix test oracles, read-retry counting defect, clipped captures and CodeQL fixture regex alert remain in the [renewal ledger](../Validation%20Evidence/2026-11-29-objective5-renewal/README.md). Its results were not relabelled as passing. Source fixes and complete renewed gates/reviews preceded the accepted final head. Historical typed-live proof and earlier PWA failures keep their stated scopes.

The active order is physical iOS acceptance (objective 4, device access still open), saved-workout editing (6, next independent implementation), then module boundaries (7). Restoration implementation and deferred social/nutrition scope are not added to the seven-objective delivery queue.
